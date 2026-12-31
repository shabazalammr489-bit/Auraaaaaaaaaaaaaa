package Shabaz.aura.ai.ui.chat

import Shabaz.aura.ai.llm.ModelCapabilities
import Shabaz.aura.ai.llm.ModelEntry

enum class AttachmentImportStatus { READING, FAILED, TOO_LARGE, UNSUPPORTED }
data class AttachmentImport(val id: String, val name: String, val status: AttachmentImportStatus = AttachmentImportStatus.READING, val detail: String? = null)

internal fun ChatUiState.imageInputSupport(
    provider: Shabaz.aura.ai.llm.ProviderConfig? = activeProvider,
    model: String? = effectiveModel,
): Boolean? {
    provider ?: return null
    val entry = catalogs[provider.id].orEmpty().firstOrNull { it.id == model } ?: ModelEntry(model.orEmpty())
    val capability = ModelCapabilities.of(entry, provider).images
    return if (capability.source in setOf(ModelCapabilities.Source.PROVIDER, ModelCapabilities.Source.CUSTOM) ||
        capability.supported == false) capability.supported else null
}

internal fun ChatUiState.visionFallbackProvider(): Shabaz.aura.ai.llm.ProviderConfig? {
    val provider = providers.firstOrNull { it.id == Shabaz.aura.ai.llm.HarnessProvider.ID } ?: return null
    val visionId = Shabaz.aura.ai.llm.HarnessProvider.VISION_MODEL
    val model = catalogs[provider.id].orEmpty().firstOrNull { it.id == visionId }
        ?: catalogs[provider.id].orEmpty().firstOrNull { it.id == provider.model }
        ?: return null
    return provider.takeIf { ModelCapabilities.of(model, provider).images.supported == true }
        ?.copy(model = model.id)
}

internal fun ChatUiState.visionFallbackProviderFor(
    provider: Shabaz.aura.ai.llm.ProviderConfig,
    model: String?,
    hasImages: Boolean,
): Shabaz.aura.ai.llm.ProviderConfig? =
    if (hasImages && imageInputSupport(provider, model) == false) visionFallbackProvider() else null

/**
 * A sent message open in the editor. Kept files are the message's original
 * blocks, resent verbatim; added files and photos were picked during this
 * edit and are cleaned up if it is abandoned.
 */
data class MessageEditDraft(
    val message: Shabaz.aura.ai.core.ChatMessage,
    val text: String,
    val images: List<Shabaz.aura.ai.core.ImageRef>,
    val keptFiles: List<FileAttachments.SentFile>,
    val addedFiles: List<FileAttachment> = emptyList(),
    val imports: List<AttachmentImport> = emptyList(),
) {
    /** Kept files first, then added ones, as the attachment tray lists them. */
    val trayFiles: List<FileAttachment> get() =
        keptFiles.map { FileAttachment(it.block.name, it.block.mime, it.block.sizeLabel, null, null) } + addedFiles

    /** The message text to resend, file blocks included, without its hidden context wrappers. */
    fun visibleMessage(): String =
        FileAttachments.rejoin(text.trim(), keptFiles.map { it.raw } + addedFiles.map(FileAttachments::block))

    val hasContent: Boolean get() = text.isNotBlank() || images.isNotEmpty() || keptFiles.isNotEmpty() || addedFiles.isNotEmpty()
}
