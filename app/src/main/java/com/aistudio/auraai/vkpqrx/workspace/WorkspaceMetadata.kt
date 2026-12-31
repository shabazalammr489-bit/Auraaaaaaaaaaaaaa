package Shabaz.aura.ai.workspace

import Shabaz.aura.ai.tools.ToolFailure
import java.security.MessageDigest

internal object WorkspaceMetadata {
    const val DIRECTORY = ".aura"
    private const val LEGACY_DIRECTORY = ".harness"

    fun canonicalPath(path: String): String = when {
        path == LEGACY_DIRECTORY -> DIRECTORY
        path.startsWith("$LEGACY_DIRECTORY/") -> DIRECTORY + path.removePrefix(LEGACY_DIRECTORY)
        else -> path
    }

    /**
     * Moves the old app metadata directory without overwriting user data. If an
     * interrupted migration left both directories, non-conflicting entries are
     * moved and conflicting files are left in the legacy directory for recovery.
     */
    fun migrateLegacyDirectory(fs: WorkspaceFs) {
        val legacy = fs.resolve(LEGACY_DIRECTORY)
        if (!legacy.exists) return
        val current = fs.resolve(DIRECTORY)
        if (!current.exists) {
            if (!legacy.renameTo(DIRECTORY)) {
                throw ToolFailure("Could not rename $LEGACY_DIRECTORY to $DIRECTORY. Its contents were not changed.")
            }
            return
        }
        if (!legacy.isDirectory || !current.isDirectory) {
            throw ToolFailure("Both $LEGACY_DIRECTORY and $DIRECTORY exist, and one is not a directory. Neither was changed.")
        }
        mergeDirectories(fs, LEGACY_DIRECTORY, DIRECTORY)
    }

    private fun mergeDirectories(fs: WorkspaceFs, legacyPath: String, currentPath: String) {
        val legacy = fs.resolve(legacyPath)
        val current = fs.resolve(currentPath)
        if (!legacy.isDirectory || !current.isDirectory) {
            throw ToolFailure("Cannot safely migrate '$legacyPath': destination '$currentPath' is not a directory.")
        }
        for (source in legacy.list()) {
            ensureInsideWorkspace(source)
            val targetPath = "$currentPath/${source.name}"
            val target = fs.resolve(targetPath)
            when {
                source.isDirectory && !target.exists -> {
                    target.mkdirs()
                    if (!target.isDirectory) {
                        throw ToolFailure("Could not create '$targetPath' during workspace migration. Legacy data was kept.")
                    }
                }
                source.isDirectory && target.isDirectory -> mergeDirectories(fs, source.relPath, targetPath)
                source.isDirectory -> throw ToolFailure(
                    "Could not migrate '${source.relPath}': '$targetPath' already exists as a file. Legacy data was kept.",
                )
                source.isFile -> migrateFile(source, target)
                else -> throw ToolFailure("Could not migrate '${source.relPath}': unsupported file type. Legacy data was kept.")
            }
            if (source.isDirectory && target.isDirectory && source.exists) {
                mergeDirectories(fs, source.relPath, targetPath)
            }
        }
        if (legacy.exists && !legacy.delete()) {
            throw ToolFailure("Migration is incomplete: could not remove empty '$legacyPath'.")
        }
    }

    private fun migrateFile(source: FsNode, target: FsNode) {
        if (target.exists) {
            if (!target.isFile || !sameContents(source, target)) {
                throw ToolFailure("Could not migrate '${source.relPath}': a different '$target' already exists. Legacy data was kept.")
            }
            if (!source.delete()) throw ToolFailure("Could not remove duplicate legacy file '${source.relPath}'.")
            return
        }

        try {
            val input = source.openInputStream()
                ?: throw ToolFailure("Could not read '${source.relPath}' during workspace migration.")
            input.use(target::writeFrom)
            if (!target.isFile || source.length != target.length || !sameContents(source, target)) {
                throw ToolFailure("Could not verify migrated file '${source.relPath}'. The original was kept.")
            }
            if (!source.delete()) throw ToolFailure("Could not remove migrated legacy file '${source.relPath}'.")
        } catch (e: Exception) {
            if (target.exists) target.delete()
            if (e is ToolFailure) throw e
            throw ToolFailure("Could not migrate '${source.relPath}': ${e.message ?: "filesystem error"}. Legacy data was kept.")
        }
    }

    private fun sameContents(first: FsNode, second: FsNode): Boolean =
        digest(first) contentEquals digest(second)

    private fun digest(node: FsNode): ByteArray {
        ensureInsideWorkspace(node)
        val input = node.openInputStream()
            ?: throw ToolFailure("Could not read '${node.relPath}' to verify workspace migration.")
        val digest = MessageDigest.getInstance("SHA-256")
        input.use {
            val buffer = ByteArray(8_192)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest()
    }

    private fun ensureInsideWorkspace(node: FsNode) {
        if (node.relPath.startsWith("/") || node.relPath == ".." || node.relPath.startsWith("../")) {
            throw ToolFailure("Refusing to migrate linked workspace path '${node.relPath}'.")
        }
    }
}
