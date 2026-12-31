package Shabaz.aura.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import Shabaz.aura.ai.ui.common.BiometricAuth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import Shabaz.aura.ai.data.AppSettings
import Shabaz.aura.ai.data.ScreenshotPolicy
import Shabaz.aura.ai.data.update.UpdateIntents
import Shabaz.aura.ai.ui.AppNav
import Shabaz.aura.ai.ui.CrashReportDialog
import Shabaz.aura.ai.ui.common.RefreshRate
import Shabaz.aura.ai.ui.theme.HarnessTheme
import Shabaz.aura.ai.ui.update.UpdateDialog
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import Shabaz.aura.ai.ui.common.Button

class MainActivity : AppCompatActivity() {

    private lateinit var container: AppContainer
    private var isUnlocked by mutableStateOf(false)
    private var promptShownThisResume by mutableStateOf(false)
    private var previousCrashReport by mutableStateOf<String?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        val languageTags = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val canonicalTags = Shabaz.aura.ai.ui.settings.canonicalAppLanguageTags(languageTags)
        if (canonicalTags != languageTags) {
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(canonicalTags),
            )
        }
        super.onCreate(savedInstanceState)
        val pendingFatal = Shabaz.aura.ai.data.diagnostics.AuraErrorMonitor.surfacePendingFatalReportOnLaunch()
        previousCrashReport = pendingFatal?.reportId ?: CrashDiagnostics.readPrevious(this)?.let { "AURA-PREV" }
        enableEdgeToEdge()
        container = (application as HarnessApp).container
        lifecycleScope.launch {
            container.settings.ensureLightThemeDefaultMigration()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                kotlinx.coroutines.delay(2_000)
                container.updates.checkOnForeground()
            }
        }

        lifecycleScope.launch {
            if (container.settings.settings.first().notificationsEnabled && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Open the chat a run-result notification points at, and catch the
        // MCP OAuth redirect when this activity is freshly created for it.
        handleSessionIntent(intent)
        handleMcpOAuth(intent)
        if (savedInstanceState == null) handleShareIntent(intent)

        setContent {
            val settings by container.settings.settings
                .collectAsStateWithLifecycle(initialValue = null)
            val globalThemeState by container.globalThemes.state.collectAsStateWithLifecycle()
            val currentSettings = settings ?: return@setContent

            HarnessTheme(
                themeMode = currentSettings.themeMode,
                dynamicColor = currentSettings.dynamicColor,
                progressBarStyle = currentSettings.progressBarStyle,
                colorPalette = currentSettings.colorPalette,
                customPalette = currentSettings.customPalettes.firstOrNull { it.id == currentSettings.activeCustomPaletteId }
                    .takeUnless { currentSettings.dynamicColor || currentSettings.harnessCanvas.adaptColors },
                canvasSeed = currentSettings.harnessCanvas.takeIf { it.adaptColors && Shabaz.aura.ai.data.HarnessCanvasStore.image(this, it.imageId) != null }?.seed,
                glassEnabled = currentSettings.harnessGlassEnabled,
                liquidGlass = currentSettings.harnessLiquidGlass,
                glassTransparency = currentSettings.harnessGlassTransparency,
                motionBlurEnabled = currentSettings.motionBlurEnabled,
                motionBlurIntensity = currentSettings.motionBlurIntensity,
                chatLayout = currentSettings.chatLayout,
                globalTheme = globalThemeState.resolved.theme,
            ) {
                // Biometric lock prompt on start / when enabled.
                LaunchedEffect(currentSettings.biometricLockEnabled) {
                    if (!currentSettings.biometricLockEnabled) {
                        isUnlocked = true
                    } else if (!isUnlocked) {
                        promptBiometricUnlock()
                    }
                }

                // Screenshots and the recents preview are blocked app wide unless
                // the user allows them, and always blocked while a key or token
                // is on screen (SecureScreenEffect / SecureDialogEffect).
                val credentialScreen by container.screenshotPolicy.credentialScreenVisible
                    .collectAsStateWithLifecycle()
                LaunchedEffect(currentSettings.allowScreenshots, credentialScreen) {
                    if (ScreenshotPolicy.blocked(currentSettings.allowScreenshots, credentialScreen)) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                if (currentSettings.biometricLockEnabled && !isUnlocked) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Lock,
                                contentDescription = "App Locked",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(64.dp),
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                getString(R.string.ui_aura_is_locked),
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                getString(R.string.ui_unlock_with_biometric_or_device_credentials_to),
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(24.dp))
                            Button(onClick = { promptBiometricUnlock() }) {
                                Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(getString(R.string.ui_unlock))
                            }
                        }
                    }
                } else {
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        val host = window.decorView as android.view.ViewGroup
                        container.browser.bindReadCaptureHost(host)
                        onDispose { container.browser.unbindReadCaptureHost(host) }
                    }
                    AppNav(container)
                    Shabaz.aura.ai.ui.common.StorageAccessPrompt()
                }

                // The one global update dialog, above everything else.
                val step by container.updates.step.collectAsStateWithLifecycle()
                UpdateDialog(
                    step = step,
                    installedVersionCode = container.updates.installedVersionCode(),
                    onDismiss = { container.updates.dismiss() },
                    onUpdate = {
                        val s = container.updates.step.value
                        val release = when (s) {
                            is Shabaz.aura.ai.data.update.UpdateManager.Step.Available -> s.release
                            is Shabaz.aura.ai.data.update.UpdateManager.Step.Error -> s.release
                            else -> null
                        }
                        if (release != null) {
                            kotlinx.coroutines.MainScope().launch {
                                container.updates.startUpdate(
                                    release,
                                    onOpenSystemInstaller = { apk ->
                                        UpdateIntents.installApk(this@MainActivity, apk)
                                    },
                                    onOpenUnknownSourcesSettings = {
                                        UpdateIntents.openUnknownSourcesSettings(this@MainActivity)
                                    },
                                )
                            }
                        } else {
                            // Error without release context = check failure; retry the check.
                            kotlinx.coroutines.MainScope().launch { container.updates.check(manual = true) }
                        }
                    },
                    onRecheckInstalledVersion = { container.updates.recheckAfterInstall() },
                    onOpenSystemInstaller = { apk: File -> UpdateIntents.installApk(this, apk) },
                    onOpenUnknownSources = { UpdateIntents.openUnknownSourcesSettings(this) },
                )
                val activeUserError by Shabaz.aura.ai.data.diagnostics.AuraErrorMonitor.activeUserError.collectAsStateWithLifecycle()
                if (!currentSettings.biometricLockEnabled || isUnlocked) {
                    activeUserError?.let { errorEvent ->
                        Shabaz.aura.ai.ui.common.AuraUserErrorPopup(
                            event = errorEvent,
                            onCloseAura = {
                                Shabaz.aura.ai.data.diagnostics.AuraErrorMonitor.dismissUserError()
                                finishAffinity()
                            },
                            onDismiss = {
                                Shabaz.aura.ai.data.diagnostics.AuraErrorMonitor.dismissUserError()
                            },
                        )
                    } ?: previousCrashReport?.let { reportId ->
                        val pendingCount by Shabaz.aura.ai.data.diagnostics.AuraErrorMonitor.pendingReportCount.collectAsStateWithLifecycle()
                        val delivery = if (pendingCount > 0) {
                            Shabaz.aura.ai.data.diagnostics.DeliveryStatus.QUEUED_OFFLINE
                        } else {
                            Shabaz.aura.ai.data.diagnostics.DeliveryStatus.SUBMITTED
                        }
                        CrashReportDialog(
                            reportId = reportId,
                            deliveryStatus = delivery,
                            onCloseAura = { finishAffinity() },
                            onDismiss = {
                                CrashDiagnostics.clearPrevious(this)
                                previousCrashReport = null
                            },
                        )
                    }
                }
            }
        }
    }

    /**
     * A window that states no refresh rate preference is often pinned to
     * 60 Hz by the vendor's policy, so ask for the fastest mode the screen has.
     */
    private fun requestFastestRefreshRate() {
        val modeId = RefreshRate.fastestModeId(this)
        if (window.attributes.preferredDisplayModeId == modeId) return
        window.attributes = window.attributes.apply { preferredDisplayModeId = modeId }
    }

    private var lastPausedTimestamp: Long = 0L

    override fun onStart() {
        super.onStart()
        container.nineRouter.onAppOpen()
    }

    override fun onPause() {
        container.browser.unbindReadCaptureHost(window.decorView as android.view.ViewGroup)
        super.onPause()
        lastPausedTimestamp = System.currentTimeMillis()
    }

    override fun onResume() {
        super.onResume()
        requestFastestRefreshRate()
        container.updates.recheckAfterInstall()
        Shabaz.aura.ai.data.env.adb.WirelessAdbService.resume(this)
        container.shizuku.refresh()
        container.dhizuku.refresh()
        promptShownThisResume = false
        if (isUnlocked && lastPausedTimestamp > 0L) {
            val settings = runCatching {
                kotlinx.coroutines.runBlocking { container.settings.settings.first() }
            }.getOrNull()
            if (settings != null && settings.biometricLockEnabled) {
                val timeoutMillis = settings.biometricLockTimeoutMinutes * 60 * 1000L
                val elapsed = System.currentTimeMillis() - lastPausedTimestamp
                if (elapsed >= timeoutMillis) {
                    isUnlocked = false
                    promptBiometricUnlock()
                }
            }
        }
        if (isUnlocked) container.browser.bindReadCaptureHost(window.decorView as android.view.ViewGroup)
    }

    private fun promptBiometricUnlock() {
        promptShownThisResume = true
        BiometricAuth.prompt(
            activity = this,
            title = getString(R.string.ui_unlock_aura),
            subtitle = getString(R.string.ui_confirm_your_fingerprint_face_or_pin),
            onSuccess = { isUnlocked = true },
            onError = {
                // If biometrics not enrolled or unavailable, fallback unlock so user is not permanently locked out
                if (!BiometricAuth.canAuthenticate(this)) {
                    isUnlocked = true
                }
            },
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSessionIntent(intent)
        handleMcpOAuth(intent)
        handleShareIntent(intent)
    }

    private fun handleSessionIntent(intent: Intent?) {
        when (intent?.getStringExtra(Shabaz.aura.ai.ui.AuraDeepLinks.EXTRA_DEEP_LINK)) {
            Shabaz.aura.ai.ui.AuraDeepLinks.TARGET_PROFILE_TOKENS -> {
                Shabaz.aura.ai.ui.AuraDeepLinks.openProfileTokens.value = true
            }
            Shabaz.aura.ai.ui.AuraDeepLinks.TARGET_SUPPORT_CHAT -> {
                Shabaz.aura.ai.ui.AuraDeepLinks.openSupportChat.value = true
            }
            Shabaz.aura.ai.ui.AuraDeepLinks.TARGET_ADMIN_CHATS -> {
                val cid = intent.getStringExtra(Shabaz.aura.ai.ui.AuraDeepLinks.EXTRA_SUPPORT_CID).orEmpty()
                Shabaz.aura.ai.ui.AuraDeepLinks.openAdminSupportConversationId.value = cid.ifBlank { "__tab__" }
            }
            Shabaz.aura.ai.ui.AuraDeepLinks.TARGET_APP_UPDATE -> {
                Shabaz.aura.ai.ui.AuraDeepLinks.openAppUpdateCheck.value = true
            }
        }
        if (intent?.getStringExtra(Shabaz.aura.ai.telegram.TelegramService.EXTRA_SETTINGS) == "telegram") {
            container.pendingSettingsScroll.value = "telegram"
        }
        val sessionId = intent?.getStringExtra(AgentService.EXTRA_SESSION_ID) ?: return
        intent.getStringExtra(AgentService.EXTRA_SUBAGENT_CALL_ID)?.let { callId ->
            container.pendingSubagentChat.value = sessionId to callId
            return
        }
        // AppNav observes this to deep-link into the session's chat.
        container.pendingSessionId.tryEmit(sessionId)
    }

    /** Completes the MCP OAuth browser round-trip (aura://mcp/oauth?code=…). */
    private fun handleMcpOAuth(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "aura" || data.host != "mcp") return
        kotlinx.coroutines.MainScope().launch {
            container.mcp.completeAuthentication(
                stateParam = data.getQueryParameter("state"),
                code = data.getQueryParameter("code"),
            ).fold(
                onSuccess = { name -> android.util.Log.i("McpOAuth", "authenticated '$name'") },
                onFailure = { e -> android.util.Log.w("McpOAuth", "auth failed: ${e.message}") },
            )
        }
    }

    /** Incoming shares are routed by AppNav into a user-selected regular Chat. */
    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        try {
            Shabaz.aura.ai.data.PendingShare.fromIntent(intent)?.let { container.pendingShare.value = it }
        } catch (_: Exception) {
            android.widget.Toast.makeText(this, R.string.chat_share_failed, android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
