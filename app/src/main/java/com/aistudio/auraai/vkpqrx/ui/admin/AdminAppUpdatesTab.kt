package Shabaz.aura.ai.ui.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import Shabaz.aura.ai.HarnessApp
import Shabaz.aura.ai.data.update.ApkInspector
import Shabaz.aura.ai.data.update.AppUpdateRelease
import Shabaz.aura.ai.data.update.FirebaseAppUpdateRepository
import Shabaz.aura.ai.data.update.InspectedApkInfo
import Shabaz.aura.ai.ui.common.AppLinearProgressIndicator
import Shabaz.aura.ai.ui.theme.HarnessMono
import Shabaz.aura.ai.ui.theme.LocalAuraThemeTokens
import Shabaz.aura.ai.ui.theme.auraContrastOn

@Composable
internal fun AdminAppUpdatesTab(
    scope: CoroutineScope,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as HarnessApp
    val updateManager = app.container.updates
    val repo = updateManager.repository
    val tokens = LocalAuraThemeTokens.current

    val installedCode = remember(context) { updateManager.installedVersionCode() }
    val installedName = remember(context) { updateManager.installedVersionName().ifBlank { "?" } }

    var streamError by remember { mutableStateOf<String?>(null) }
    val latestRelease by remember(repo) {
        repo.observeLatestRelease().catch { streamError = it.message ?: "Failed to sync latest release" }
    }.collectAsStateWithLifecycle(initialValue = null)

    val allReleases by remember(repo) {
        repo.observeAllReleases().catch { streamError = it.message ?: "Failed to load release history" }
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    var inspectingApk by remember { mutableStateOf(false) }
    var inspectError by remember { mutableStateOf<String?>(null) }
    var inspectedApk by remember { mutableStateOf<InspectedApkInfo?>(null) }

    var changelog by remember { mutableStateOf("") }
    var mandatory by remember { mutableStateOf(false) }
    var minSupportedInput by remember { mutableStateOf("") }
    var publishAsLatest by remember { mutableStateOf(true) }

    var uploadStage by remember { mutableStateOf<FirebaseAppUpdateRepository.UploadStage>(FirebaseAppUpdateRepository.UploadStage.Idle) }
    var busyReleaseId by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<AppUpdateRelease?>(null) }

    val isUploading = uploadStage is FirebaseAppUpdateRepository.UploadStage.Uploading ||
        uploadStage is FirebaseAppUpdateRepository.UploadStage.Verifying ||
        uploadStage is FirebaseAppUpdateRepository.UploadStage.Publishing

    val pickApkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        inspectingApk = true
        inspectError = null
        uploadStage = FirebaseAppUpdateRepository.UploadStage.Idle
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ApkInspector.inspectPickedUri(context, uri)
            }
            inspectingApk = false
            result.fold(
                onSuccess = { info ->
                    inspectedApk = info
                    inspectError = null
                },
                onFailure = { err ->
                    inspectedApk = null
                    inspectError = err.message ?: "Could not inspect selected APK."
                },
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (streamError != null) {
            item {
                AdminStatusBanner(
                    text = streamError.orEmpty(),
                    accent = AdminPalette.Crimson,
                    icon = Icons.Rounded.ErrorOutline,
                )
            }
        }

        item {
            AdminSectionHeader(
                title = "Firebase App Updates",
                subtitle = "Upload signed APKs directly to Firebase Storage and publish verified releases to Realtime Database.",
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AdminMetricCard(
                    label = "This Device",
                    value = "v$installedName",
                    subtitle = "Build $installedCode",
                    icon = Icons.Rounded.Android,
                    accent = AdminPalette.Indigo,
                    modifier = Modifier.weight(1f),
                )
                AdminMetricCard(
                    label = "Live Release",
                    value = latestRelease?.let { "v${it.versionName}" } ?: "None",
                    subtitle = latestRelease?.let {
                        val policy = if (it.mandatory) "Mandatory" else "Optional"
                        "Build ${it.versionCode} · ${if (it.enabled) policy else "Disabled"}"
                    } ?: "No active release",
                    icon = Icons.Rounded.SystemUpdate,
                    accent = if (latestRelease?.enabled == true) AdminPalette.Emerald else AdminPalette.Amber,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Upload & Publish Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = tokens.surface,
                border = BorderStroke(1.dp, tokens.border),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Upload & Publish APK",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Select a signed .apk from device storage. Download links and SHA-256 checksums are generated automatically after upload.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AdminStatusPill(
                            text = "FIREBASE SDK",
                            color = AdminPalette.Cyan,
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            pickApkLauncher.launch(
                                arrayOf(
                                    "application/vnd.android.package-archive",
                                    "application/octet-stream",
                                    "*/*",
                                ),
                            )
                        },
                        enabled = !inspectingApk && !isUploading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_updates_pick_apk_button"),
                    ) {
                        if (inspectingApk) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Inspecting APK signature & SHA-256…")
                        } else {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (inspectedApk == null) "Select APK from Device" else "Choose Different APK")
                        }
                    }

                    if (inspectError != null) {
                        AdminStatusBanner(
                            text = inspectError.orEmpty(),
                            accent = AdminPalette.Crimson,
                            icon = Icons.Rounded.ErrorOutline,
                        )
                    }

                    inspectedApk?.let { info ->
                        InspectedApkCard(info = info, latestPublished = latestRelease)
                    }

                    OutlinedTextField(
                        value = changelog,
                        onValueChange = { changelog = it },
                        label = { Text("Release Notes (Markdown supported)") },
                        placeholder = { Text("- Performance improvements\n- Bug fixes & security hardening") },
                        enabled = !isUploading,
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_updates_changelog_input"),
                    )

                    AdminToggleCard(
                        title = "Mandatory Update",
                        subtitle = "Require users on older builds to update before continuing to use Aura.",
                        icon = Icons.Rounded.Lock,
                        accent = if (mandatory) AdminPalette.Crimson else AdminPalette.Indigo,
                        checked = mandatory,
                        enabled = !isUploading,
                        onCheckedChange = { mandatory = it },
                    )

                    OutlinedTextField(
                        value = minSupportedInput,
                        onValueChange = { txt -> minSupportedInput = txt.filter { it.isDigit() } },
                        label = { Text("Min Supported Build Code (optional)") },
                        placeholder = { Text("e.g. 42 — builds below this are forced to update") },
                        enabled = !isUploading,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_updates_min_supported_input"),
                    )

                    AdminToggleCard(
                        title = "Set as Active Live Release",
                        subtitle = "Immediately notify and prompt users when upload and verification complete.",
                        icon = Icons.Rounded.RocketLaunch,
                        accent = AdminPalette.Emerald,
                        checked = publishAsLatest,
                        enabled = !isUploading,
                        onCheckedChange = { publishAsLatest = it },
                    )

                    // Live Firebase Storage upload progress
                    when (val st = uploadStage) {
                        is FirebaseAppUpdateRepository.UploadStage.Uploading,
                        is FirebaseAppUpdateRepository.UploadStage.Verifying,
                        is FirebaseAppUpdateRepository.UploadStage.Publishing -> {
                            UploadProgressCard(
                                stage = st,
                                onCancel = { repo.cancelActiveUpload() },
                            )
                        }
                        is FirebaseAppUpdateRepository.UploadStage.Completed -> {
                            AdminStatusBanner(
                                text = "Uploaded & published ${st.release.displayVersion} to Firebase.",
                                accent = AdminPalette.Emerald,
                                icon = Icons.Rounded.CheckCircle,
                            )
                        }
                        is FirebaseAppUpdateRepository.UploadStage.Failed -> {
                            AdminStatusBanner(
                                text = st.message,
                                accent = AdminPalette.Crimson,
                                icon = Icons.Rounded.ErrorOutline,
                            )
                        }
                        FirebaseAppUpdateRepository.UploadStage.Idle -> Unit
                    }

                    val canPublish = inspectedApk?.compatibleWithInstalled == true && !inspectingApk && !isUploading
                    Button(
                        onClick = {
                            val apk = inspectedApk ?: return@Button
                            val minSupported = minSupportedInput.toLongOrNull() ?: 0L
                            scope.launch {
                                val res = repo.uploadAndPublishRelease(
                                    apk = apk,
                                    changelog = changelog,
                                    mandatory = mandatory,
                                    minSupportedVersionCode = minSupported,
                                    publishAsLatest = publishAsLatest,
                                    onStage = { uploadStage = it },
                                )
                                res.onSuccess { published ->
                                    onFeedback("Published ${published.displayVersion}")
                                    inspectedApk = null
                                    changelog = ""
                                    minSupportedInput = ""
                                }.onFailure { err ->
                                    onFeedback(err.message ?: "Upload failed")
                                }
                            }
                        },
                        enabled = canPublish,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("admin_updates_publish_button"),
                    ) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isUploading) "Uploading & Publishing…" else "Upload APK & Publish Release",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // Release History
        item {
            AdminSectionHeader(
                title = "Published Releases (${allReleases.size})",
                subtitle = "Manage rollout policy, promote a previous build, or remove retired APKs from Storage and RTDB.",
            )
        }

        if (allReleases.isEmpty()) {
            item {
                AdminEmptyState(
                    icon = Icons.Rounded.SystemUpdate,
                    title = "No releases published yet",
                    subtitle = "Select a signed Aura APK above to upload and publish your first Firebase release.",
                )
            }
        } else {
            items(allReleases, key = { it.id }) { release ->
                val isCurrentLatest = latestRelease?.id == release.id
                val isBusy = busyReleaseId == release.id
                PublishedReleaseCard(
                    release = release,
                    isCurrentLatest = isCurrentLatest,
                    isBusy = isBusy,
                    onCopyHash = {
                        copyToClipboard(context, "APK SHA-256", release.sha256)
                        onFeedback("SHA-256 copied")
                    },
                    onToggleEnabled = { enabled ->
                        busyReleaseId = release.id
                        scope.launch {
                            repo.updateReleasePolicy(
                                release = release,
                                enabled = enabled,
                                mandatory = release.mandatory,
                                minSupportedVersionCode = release.minSupportedVersionCode,
                                alsoUpdateLatestIfMatches = isCurrentLatest,
                            ).onSuccess {
                                onFeedback(if (enabled) "Release enabled" else "Release disabled")
                            }.onFailure {
                                onFeedback(it.message ?: "Failed to update release")
                            }
                            busyReleaseId = null
                        }
                    },
                    onToggleMandatory = { isMand ->
                        busyReleaseId = release.id
                        scope.launch {
                            repo.updateReleasePolicy(
                                release = release,
                                enabled = release.enabled,
                                mandatory = isMand,
                                minSupportedVersionCode = release.minSupportedVersionCode,
                                alsoUpdateLatestIfMatches = isCurrentLatest,
                            ).onSuccess {
                                onFeedback(if (isMand) "Marked mandatory" else "Marked optional")
                            }.onFailure {
                                onFeedback(it.message ?: "Failed to update policy")
                            }
                            busyReleaseId = null
                        }
                    },
                    onPromote = {
                        busyReleaseId = release.id
                        scope.launch {
                            repo.promoteToLatest(release)
                                .onSuccess { onFeedback("${release.displayVersion} is now Live") }
                                .onFailure { onFeedback(it.message ?: "Promote failed") }
                            busyReleaseId = null
                        }
                    },
                    onDelete = { pendingDelete = release },
                )
            }
        }
    }

    pendingDelete?.let { target ->
        val isLatest = latestRelease?.id == target.id
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${target.displayVersion}?") },
            text = {
                Text(
                    if (isLatest) {
                        "This will delete the APK file from Firebase Storage and remove the active live release from Realtime Database."
                    } else {
                        "This will permanently delete the APK file from Firebase Storage and remove its metadata from Realtime Database."
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDelete = null
                        busyReleaseId = target.id
                        scope.launch {
                            repo.deleteRelease(target, isCurrentLatest = isLatest)
                                .onSuccess { onFeedback("Deleted ${target.displayVersion}") }
                                .onFailure { onFeedback(it.message ?: "Delete failed") }
                            busyReleaseId = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.Crimson,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun InspectedApkCard(
    info: InspectedApkInfo,
    latestPublished: AppUpdateRelease?,
) {
    val tokens = LocalAuraThemeTokens.current
    val statusColor = when {
        !info.compatibleWithInstalled -> AdminPalette.Crimson
        info.compatibilityWarning != null -> AdminPalette.Amber
        else -> AdminPalette.Emerald
    }
    val olderThanLatest = latestPublished != null && info.versionCode <= latestPublished.versionCode

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = statusColor.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (info.compatibleWithInstalled) Icons.Rounded.VerifiedUser else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = info.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AdminStatusPill(
                    text = if (info.compatibleWithInstalled) "VALID APK" else "BLOCKED",
                    color = statusColor,
                )
            }

            HorizontalDivider(color = tokens.divider)

            ApkMetaRow("Version", "v${info.versionName} (Build ${info.versionCode})")
            ApkMetaRow("Package ID", info.packageName)
            ApkMetaRow("Size", String.format(Locale.US, "%.2f MB (%d bytes)", info.sizeBytes / 1_048_576f, info.sizeBytes))
            ApkMetaRow("Min SDK / ABIs", "API ${info.minSdkVersion} · ${if (info.supportedAbis.isEmpty()) "Universal" else info.supportedAbis.joinToString()}")
            ApkMetaRow("APK SHA-256", "${info.sha256.take(16)}…${info.sha256.takeLast(12)}", mono = true)
            ApkMetaRow(
                "Signer SHA-256",
                if (info.signingCertSha256.isNotBlank()) "${info.signingCertSha256.take(16)}…${info.signingCertSha256.takeLast(12)}" else "Missing",
                mono = true,
            )

            info.compatibilityError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AdminPalette.Crimson,
                )
            }
            info.compatibilityWarning?.let { warn ->
                Text(
                    text = warn,
                    style = MaterialTheme.typography.bodySmall,
                    color = AdminPalette.Amber,
                )
            }
            if (info.compatibleWithInstalled && latestPublished != null && info.versionCode <= latestPublished.versionCode) {
                Text(
                    text = "Note: Selected build (${info.versionCode}) is not newer than currently live build (${latestPublished.versionCode}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = AdminPalette.Amber,
                )
            }
        }
    }
}

@Composable
private fun ApkMetaRow(
    label: String,
    value: String,
    mono: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) HarnessMono else MaterialTheme.typography.bodySmall.fontFamily,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UploadProgressCard(
    stage: FirebaseAppUpdateRepository.UploadStage,
    onCancel: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    val (label, fraction, rightText) = when (stage) {
        is FirebaseAppUpdateRepository.UploadStage.Uploading -> Triple(
            "Uploading APK to Firebase Storage… ${stage.percent}%",
            (stage.percent / 100f).coerceIn(0f, 1f),
            String.format(Locale.US, "%.1f / %.1f MB", stage.uploadedMb, stage.totalMb),
        )
        is FirebaseAppUpdateRepository.UploadStage.Verifying -> Triple(
            "Verifying uploaded APK & obtaining download reference…",
            0.96f,
            "Verifying",
        )
        is FirebaseAppUpdateRepository.UploadStage.Publishing -> Triple(
            "Publishing verified release metadata to RTDB…",
            0.99f,
            "Publishing",
        )
        else -> Triple("", 0f, "")
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, tokens.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = rightText,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = HarnessMono,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            AppLinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            if (stage is FirebaseAppUpdateRepository.UploadStage.Uploading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onCancel) {
                        Text("Cancel Upload", color = AdminPalette.Crimson)
                    }
                }
            }
        }
    }
}

@Composable
private fun PublishedReleaseCard(
    release: AppUpdateRelease,
    isCurrentLatest: Boolean,
    isBusy: Boolean,
    onCopyHash: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleMandatory: (Boolean) -> Unit,
    onPromote: () -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = LocalAuraThemeTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = tokens.surface,
        border = BorderStroke(
            1.dp,
            if (isCurrentLatest) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else tokens.border,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = release.displayVersion,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (isCurrentLatest) {
                            AdminStatusPill("LIVE", AdminPalette.Emerald)
                        }
                        if (release.mandatory) {
                            AdminStatusPill("MANDATORY", AdminPalette.Crimson)
                        }
                        if (!release.enabled) {
                            AdminStatusPill("DISABLED", AdminPalette.Amber)
                        }
                    }
                    Text(
                        text = "${String.format(Locale.US, "%.1f MB", release.sizeBytes / 1_048_576f)} · Published ${fmtDate(release.publishedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete release",
                            tint = AdminPalette.Crimson,
                        )
                    }
                }
            }

            if (release.changelog.isNotBlank()) {
                Text(
                    text = release.changelog,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable(onClick = onCopyHash)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.GppGood,
                    contentDescription = null,
                    tint = AdminPalette.Emerald,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "SHA-256: ${release.sha256.take(18)}…${release.sha256.takeLast(12)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = HarnessMono,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy SHA-256",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp),
                )
            }

            if (release.minSupportedVersionCode > 0L) {
                Text(
                    text = "Minimum supported build: ${release.minSupportedVersionCode} (older builds forced to update)",
                    style = MaterialTheme.typography.labelSmall,
                    color = AdminPalette.Amber,
                )
            }

            HorizontalDivider(color = tokens.divider)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Enabled", style = MaterialTheme.typography.labelMedium)
                    Switch(
                        checked = release.enabled,
                        onCheckedChange = onToggleEnabled,
                        enabled = !isBusy,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = AdminPalette.Emerald,
                            checkedThumbColor = auraContrastOn(AdminPalette.Emerald),
                        ),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Mandatory", style = MaterialTheme.typography.labelMedium)
                    Switch(
                        checked = release.mandatory,
                        onCheckedChange = onToggleMandatory,
                        enabled = !isBusy,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = AdminPalette.Crimson,
                            checkedThumbColor = auraContrastOn(AdminPalette.Crimson),
                        ),
                    )
                }
            }

            if (!isCurrentLatest) {
                OutlinedButton(
                    onClick = onPromote,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Icon(Icons.Rounded.Publish, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Promote to Live Release")
                }
            }
        }
    }
}

@Composable
private fun AdminStatusBanner(
    text: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.40f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
