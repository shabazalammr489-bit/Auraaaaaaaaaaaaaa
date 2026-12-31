package Shabaz.aura.ai.config

import Shabaz.aura.ai.workspace.FileFs
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HarnessConfigPathsTest {
    @Test
    fun auraConfigurationTakesPrecedenceOverLegacyFile() {
        val root = Files.createTempDirectory("aura-config").toFile()
        try {
            root.resolve("aura.jsonc").writeText("{}")
            root.resolve("harness.json").writeText("{}")

            val config = HarnessConfigLoader().load(FileFs(root))

            assertTrue(config.sources.any { it.id == "Project/aura.jsonc" })
            assertFalse(config.sources.any { it.id == "Project/harness.json" })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun existingLegacyConfigurationRemainsReadable() {
        val root = Files.createTempDirectory("aura-config-legacy").toFile()
        try {
            root.resolve("harness.json").writeText("{}")

            val config = HarnessConfigLoader().load(FileFs(root))

            assertTrue(config.sources.any { it.id == "Project/harness.json" })
        } finally {
            root.deleteRecursively()
        }
    }
}
