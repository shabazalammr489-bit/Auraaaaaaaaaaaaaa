package Shabaz.aura.ai.ui.update

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.util.Locale
import Shabaz.aura.ai.R
import Shabaz.aura.ai.data.update.UpdateManager
import Shabaz.aura.ai.ui.chat.MarkdownText
import Shabaz.aura.ai.ui.common.AppLinearProgressIndicator
import Shabaz.aura.ai.ui.common.Button
import Shabaz.aura.ai.ui.common.IconButton
import Shabaz.aura.ai.ui.common.OutlinedButton
import Shabaz.aura.ai.ui.common.TextButton
import Shabaz.aura.ai.ui.theme.HarnessMono

/**
 * Update dialog driven by [UpdateManager.Step]. Supports optional and mandatory
 * Firebase-distributed APK releases with SHA-256 verification, live download
 * progress, privileged or system installer handoff, and post-install recheck.
 */
@Composable
fun UpdateDialog(
    step: UpdateManager.Step,
    installedVersionCode: Long = 0L,
    onDismiss: () -> Unit,
    onUpdate: () -> Unit,
    onRecheckInstalledVersion: () -> Unit = {},
    onOpenSystemInstaller: (File) -> Unit = {},
    onOpenUnknownSources: () -> Unit = {},
) {
    var lastRelease by remember { mutableStateOf<UpdateManager.LatestRelease?>(null) }
    val currentRelease = when (step) {
        is UpdateManager.Step.Available -> step.release
        is UpdateManager.Step.Downloading -> step.release
        is UpdateManager.Step.Installing -> step.release
        is UpdateManager.Step.Error -> step.release
        else -> null
    }
    LaunchedEffect(currentRelease) {
        if (currentRelease != null) lastRelease = currentRelease
    }
    val release = currentRelease ?: lastRelease

    val visible = when (step) {
        is UpdateManager.Step.Available -> true
        is UpdateManager.Step.Downloading -> true
        is UpdateManager.Step.Installing -> true
        is UpdateManager.Step.Done -> true
        is UpdateManager.Step.Error -> release != null
        else -> false
    }
    if (!visible) return

    val isBusy = step is UpdateManager.Step.Downloading || step is UpdateManager.Step.Installing
    val isMandatory = release?.isMandatoryFor(installedVersionCode) == true

    if (isMandatory) {
        BackHandler(enabled = true) {
            // Mandatory update blocks back dismissal until installed.
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isBusy && !isMandatory) onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isBusy && !isMandatory,
            dismissOnClickOutside = !isBusy && !isMandatory,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            border = BorderStroke(
                1.dp,
                if (isMandatory) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 480.dp)
                .heightIn(max = 660.dp)
                .testTag("update_dialog_surface"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                UpdateHeader(
                    step = step,
                    isMandatory = isMandatory,
                    isBusy = isBusy,
                    onDismiss = onDismiss,
                )

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        UpdateBodyContent(step = step, release = release, isMandatory = isMandatory)
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(14.dp))

                UpdateActions(
                    step = step,
                    release = release,
                    isMandatory = isMandatory,
                    onDismiss = onDismiss,
                    onUpdate = onUpdate,
                    onRecheckInstalledVersion = onRecheckInstalledVersion,
                )
            }
        }
    }
}

@Composable
private fun UpdateHeader(
    step: UpdateManager.Step,
    isMandatory: Boolean,
    isBusy: Boolean,
    onDismiss: () -> Unit,
) {
    val uiContext = LocalContext.current
    val icon = when (step) {
        is UpdateManager.Step.Downloading -> Icons.Outlined.CloudDownload
        is UpdateManager.Step.Installing -> Icons.Outlined.SystemUpdate
        is UpdateManager.Step.Done -> Icons.Outlined.RocketLaunch
        is UpdateManager.Step.Error -> Icons.Outlined.WarningAmber
        else -> if (isMandatory) Icons.Outlined.Lock else Icons.Outlined.SystemUpdate
    }
    val iconColor = when {
        step is UpdateManager.Step.Error -> MaterialTheme.colorScheme.error
        isMandatory && step is UpdateManager.Step.Available -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val iconBg = when {
        step is UpdateManager.Step.Error -> MaterialTheme.colorScheme.errorContainer
        isMandatory && step is UpdateManager.Step.Available -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = titleFor(step, isMandatory),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (isMandatory) "Required Aura release · SHA-256 verified" else "Aura Cloud Release · SHA-256 verified",
                style = MaterialTheme.typography.labelSmall,
                color = if (isMandatory) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!isBusy && !isMandatory) {
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("update_dialog_close_button")) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = uiContext.getString(R.string.settings_action_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun UpdateBodyContent(
    step: UpdateManager.Step,
    release: UpdateManager.LatestRelease?,
    isMandatory: Boolean,
) {
    when (step) {
        is UpdateManager.Step.Available -> {
            if (release != null) {
                ReleaseAvailableContent(release, isMandatory)
            }
        }
        is UpdateManager.Step.Downloading -> {
            DownloadProgressContent(step)
        }
        is UpdateManager.Step.Installing -> {
            InstallingContent(step)
        }
        is UpdateManager.Step.Done -> {
            DoneContent(step)
        }
        is UpdateManager.Step.Error -> {
            ErrorContent(step)
        }
        else -> {}
    }
}

@Composable
private fun ReleaseAvailableContent(
    release: UpdateManager.LatestRelease,
    isMandatory: Boolean,
) {
    val uiContext = LocalContext.current
    val context = LocalContext.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = "${release.tag} · Build ${release.versionCode}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = HarnessMono,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (release.apkBytes > 0L) {
                    Text(
                        text = String.format(Locale.US, "%.1f MB", release.apkBytes / 1_048_576f),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = HarnessMono,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (isMandatory) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = "REQUIRED",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "SHA-256 & signing certificate verified before install",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isMandatory) {
                Text(
                    text = "This update contains critical changes and must be installed before continuing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    Text(
        text = uiContext.getString(R.string.ui_what_s_new),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )

    val body = release.body.trim()
    if (body.isBlank()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = uiContext.getString(R.string.ui_no_release_notes_provided),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    } else {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.padding(14.dp)) {
                MarkdownText(
                    text = body,
                    media = false,
                    onOpenUrl = { url ->
                        if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun DownloadProgressContent(step: UpdateManager.Step.Downloading) {
    val animatedProgress by animateFloatAsState(
        targetValue = step.percent / 100f,
        animationSpec = tween(220),
        label = "update-download",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Downloading ${step.release.tag} from Firebase Storage…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        AppLinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${step.percent}%",
                style = MaterialTheme.typography.titleSmall,
                fontFamily = HarnessMono,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = String.format(Locale.US, "%.1f / %.1f MB", step.mb, step.totalMb),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = HarnessMono,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InstallingContent(step: UpdateManager.Step.Installing) {
    val uiContext = LocalContext.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 3.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (step.viaRoot || step.viaShizuku) {
                        uiContext.getString(R.string.update_installing_via, if (step.viaRoot) "Root" else "Shizuku")
                    } else {
                        uiContext.getString(R.string.ui_opening_system_installer)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (step.viaRoot || step.viaShizuku) {
                        uiContext.getString(R.string.update_install_privileged_hint)
                    } else {
                        uiContext.getString(R.string.ui_confirm_the_package_installer_prompt_to_finish)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DoneContent(step: UpdateManager.Step.Done) {
    val uiContext = LocalContext.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (step.viaRoot || step.viaShizuku) {
                        uiContext.getString(R.string.ui_installation_complete)
                    } else {
                        uiContext.getString(R.string.ui_ready_to_install)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (step.viaRoot || step.viaShizuku) {
                        uiContext.getString(R.string.update_installed_via, if (step.viaRoot) "Root" else "Shizuku")
                    } else {
                        uiContext.getString(R.string.ui_apk_staged_follow_installer_instructions)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ErrorContent(step: UpdateManager.Step.Error) {
    val uiContext = LocalContext.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = uiContext.getString(R.string.ui_something_went_wrong),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = step.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun UpdateActions(
    step: UpdateManager.Step,
    release: UpdateManager.LatestRelease?,
    isMandatory: Boolean,
    onDismiss: () -> Unit,
    onUpdate: () -> Unit,
    onRecheckInstalledVersion: () -> Unit,
) {
    val uiContext = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (step) {
            is UpdateManager.Step.Available -> {
                if (!isMandatory) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("update_later_button"),
                    ) {
                        Text(uiContext.getString(R.string.ui_later))
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Button(
                    onClick = onUpdate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("update_now_button"),
                ) {
                    Icon(
                        Icons.Outlined.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(uiContext.getString(R.string.ui_update_to, release?.tag ?: "latest"))
                }
            }

            is UpdateManager.Step.Downloading -> {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("update_cancel_download_button"),
                ) {
                    Text(stringResource(R.string.settings_action_cancel))
                }
            }

            is UpdateManager.Step.Installing -> {
                if (!step.viaRoot && !step.viaShizuku) {
                    OutlinedButton(
                        onClick = onRecheckInstalledVersion,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("update_recheck_version_button"),
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Recheck Version")
                    }
                } else {
                    Text(
                        uiContext.getString(R.string.ui_installing_update),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is UpdateManager.Step.Done -> {
                Button(
                    onClick = onRecheckInstalledVersion,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("update_done_button"),
                ) {
                    Text(uiContext.getString(R.string.settings_action_done))
                }
            }

            is UpdateManager.Step.Error -> {
                if (!isMandatory) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(uiContext.getString(R.string.settings_action_close))
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Button(
                    onClick = onUpdate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("update_retry_button"),
                ) {
                    Text(
                        if (step.message == UpdateManager.NEED_INSTALL_PERMISSION) {
                            uiContext.getString(R.string.settings_action_try_again)
                        } else {
                            uiContext.getString(R.string.ui_retry)
                        },
                    )
                }
            }

            else -> {
                if (!isMandatory) {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(uiContext.getString(R.string.settings_action_close))
                    }
                }
            }
        }
    }
}

private fun titleFor(step: UpdateManager.Step, isMandatory: Boolean): String = when (step) {
    is UpdateManager.Step.Checking -> "Checking for updates…"
    is UpdateManager.Step.UpToDate -> "You're up to date"
    is UpdateManager.Step.Available -> if (isMandatory) "Mandatory update required" else "Update available"
    is UpdateManager.Step.Downloading -> "Downloading update"
    is UpdateManager.Step.Installing -> when {
        step.viaRoot -> "Installing via Root…"
        step.viaShizuku -> "Installing via Shizuku…"
        else -> "Opening installer…"
    }
    is UpdateManager.Step.Done -> if (step.viaRoot || step.viaShizuku) "Installed!" else "Handed to installer"
    is UpdateManager.Step.Error -> "Update error"
    else -> "Update"
}
