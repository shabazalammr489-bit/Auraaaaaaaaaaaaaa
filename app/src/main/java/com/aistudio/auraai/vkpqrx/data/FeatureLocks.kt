package Shabaz.aura.ai.data

import Shabaz.aura.ai.data.cloud.AuraCloudRepository
import Shabaz.aura.ai.data.cloud.AuraAdminCallables
import Shabaz.aura.ai.data.cloud.FirebaseContract
import Shabaz.aura.ai.data.cloud.AuraRealtimeDatabase
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Registered lockable features in Aura AI.
 * Admin Panel itself is intentionally NOT listed here so administrators can
 * always open Aura Command to unlock features.
 */
enum class FeatureId(val key: String, val title: String) {
    LEARN("learn_android_harness", "Learn Aura"),
    NEW_SECTION("new_section", "New section"),
    MODELS("models_providers", "Models & providers"),
    CONNECTED_ACCOUNTS("connected_accounts", "Connected accounts"),
    LOCAL_MODELS("local_models", "Local models"),
    NINE_ROUTER("router_9", "9Router"),
    MCP("connected_tools", "Connected tools"),
    GITHUB("github", "GitHub"),
    TELEGRAM("telegram", "Telegram"),
    APPEARANCE("appearance", "Appearance"),
    LANGUAGE("app_language", "App language"),
    RUMBLE("ah_rumble", "Aura Rumble"),
    PRIVACY("privacy_security", "Privacy & security"),
    BACKGROUND("background_notifications", "Background & notifications"),
    STORAGE("storage", "Storage"),
    BACKUP("backups", "Backups"),
    SYNC("ftp_sftp_sync", "FTP / SFTP sync"),
    FTP_SERVER("ftp_server", "FTP server"),
    USAGE("usage", "Usage"),
    TROUBLESHOOTING("troubleshooting", "Troubleshooting"),
    PROVIDER_DEBUG("provider_request_log", "Provider request log"),
    SETUP("setup_guide", "Setup guide"),
    UPDATES("updates", "Updates"),
    ABOUT("about", "About");

    companion object {
        val all: List<FeatureId> = entries.toList()
        fun fromKey(key: String): FeatureId? = entries.firstOrNull { it.key == key }
    }
}

enum class FeatureLockReason(
    val key: String,
    val label: String,
    val defaultTitle: String,
    val defaultMessage: String,
) {
    DEVELOPMENT(
        key = "development",
        label = "Under Development",
        defaultTitle = "Under Development",
        defaultMessage = "This feature is currently under development and will be available soon.",
    ),
    UNAVAILABLE(
        key = "unavailable",
        label = "Temporarily Unavailable",
        defaultTitle = "Feature Unavailable",
        defaultMessage = "This feature is temporarily unavailable right now. Please try again later.",
    ),
    MAINTENANCE(
        key = "maintenance",
        label = "Maintenance",
        defaultTitle = "Under Maintenance",
        defaultMessage = "This feature is currently undergoing maintenance. Please check back shortly.",
    ),
    RESTRICTED(
        key = "restricted",
        label = "Access Restricted",
        defaultTitle = "Access Restricted",
        defaultMessage = "This feature has been temporarily restricted by an administrator.",
    );

    companion object {
        fun fromKey(raw: String?): FeatureLockReason {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.key == normalized } ?: UNAVAILABLE
        }
    }
}

@Immutable
data class FeatureLockEntry(
    val locked: Boolean = false,
    val reason: FeatureLockReason = FeatureLockReason.UNAVAILABLE,
    val message: String = "",
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
) {
    fun resolvedTitle(): String = reason.defaultTitle
    fun resolvedMessage(): String = message.trim().ifBlank { reason.defaultMessage }
}

@Immutable
data class FeatureLockPrompt(
    val feature: FeatureId?,
    val featureTitle: String,
    val title: String,
    val message: String,
    val reason: FeatureLockReason,
)

enum class FeatureLockSyncState {
    IDLE,
    CONNECTING,
    LIVE,
    FALLBACK,
    ERROR,
}

/**
 * Pure parsing and merge logic separated for unit testing and deterministic behavior.
 */
object FeatureLockCodec {
    const val MAX_CUSTOM_MESSAGE_LENGTH = 500

    fun sanitizeMessage(raw: String): String =
        raw.trim().take(MAX_CUSTOM_MESSAGE_LENGTH)

    /**
     * Parses either the structured lock object `{locked, reason, message, updatedAt, updatedBy}`
     * or a legacy boolean value written by older builds.
     */
    fun parseEntry(raw: Any?): FeatureLockEntry? = when (raw) {
        is Boolean -> FeatureLockEntry(locked = raw)
        is Map<*, *> -> {
            val locked = raw["locked"] as? Boolean ?: return null
            val reason = FeatureLockReason.fromKey(raw["reason"] as? String)
            val message = sanitizeMessage(raw["message"] as? String ?: "")
            val updatedAt = parseEpochMillis(raw["updatedAt"])
            val updatedBy = (raw["updatedBy"] as? String).orEmpty().trim()
            FeatureLockEntry(
                locked = locked,
                reason = reason,
                message = message,
                updatedAt = updatedAt,
                updatedBy = updatedBy,
            )
        }
        else -> null
    }

    fun parseEpochMillis(raw: Any?): Long = when (raw) {
        is Number -> raw.toLong()
        else -> 0L
    }

    /**
     * Merge helper retained for source compatibility; feature locks now use RTDB only.
     */
    fun mergeEntries(
        existingEntries: Map<String, FeatureLockEntry>,
        liveEntries: Map<String, FeatureLockEntry>,
    ): Map<String, FeatureLockEntry> {
        val keys = existingEntries.keys + liveEntries.keys
        return buildMap(keys.size) {
            for (key in keys) {
                val old = existingEntries[key]
                val current = liveEntries[key]
                val winner = when {
                    current != null && old != null -> when {
                        old.updatedAt > current.updatedAt -> old
                        else -> current
                    }
                    current != null -> current
                    else -> old
                }
                if (winner != null) put(key, winner)
            }
        }
    }

    /**
     * Centralized access check applied identically to ALL users including admins.
     * Unknown / unregistered keys return `false` (fail-closed) when strictly checked.
     */
    fun canAccess(
        key: String,
        entries: Map<String, FeatureLockEntry>,
        failClosedOnUnknown: Boolean = false,
    ): Boolean {
        val entry = entries[key]
        if (entry != null) return !entry.locked
        if (failClosedOnUnknown && FeatureId.fromKey(key) == null) return false
        return true
    }
}

/**
 * Centralized global real-time feature lock engine.
 *
 * - Source: Firebase Realtime Database (`admin/feature_locks`)
 * - Enforced globally for EVERY user, INCLUDING administrators.
 *   Only Aura Command itself remains accessible to admins so locks can be managed.
 */
object FeatureLocks {
    private const val TAG = "AuraFeatureLocks"
    private val RTDB_PATH = FirebaseContract.Paths.ADMIN_FEATURE_LOCKS
    private const val RETRY_DELAY_MS = 3_500L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var realtimeJob: Job? = null
    @Volatile private var connectivityJob: Job? = null
    @Volatile private var rtdbConnected: Boolean = false
    @Volatile private var rtdbActive: Boolean = false

    private var realtimeEntries: Map<String, FeatureLockEntry> = emptyMap()

    private val _entries = MutableStateFlow<Map<String, FeatureLockEntry>>(emptyMap())
    /** Structured lock metadata keyed by [FeatureId.key]. */
    val entries: StateFlow<Map<String, FeatureLockEntry>> = _entries.asStateFlow()

    private val _locks = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    /** Legacy boolean map kept in sync with [entries] for existing observers. */
    val state: StateFlow<Map<String, Boolean>> = _locks.asStateFlow()

    private val _syncState = MutableStateFlow(FeatureLockSyncState.IDLE)
    val syncState: StateFlow<FeatureLockSyncState> = _syncState.asStateFlow()

    private val _lastSyncedAt = MutableStateFlow(0L)
    val lastSyncedAt: StateFlow<Long> = _lastSyncedAt.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _blockedPrompt = MutableStateFlow<FeatureLockPrompt?>(null)
    val blockedPrompt: StateFlow<FeatureLockPrompt?> = _blockedPrompt.asStateFlow()

    init {
        start()
    }

    /**
     * Starts the single centralized RTDB listener idempotently.
     * Calling repeatedly never creates duplicate per-screen listeners.
     */
    @Synchronized
    fun start() {
        _syncState.value = FeatureLockSyncState.CONNECTING
        ensureRealtimeJobs()
    }

    @Synchronized
    private fun ensureRealtimeJobs() {
        if (connectivityJob == null || connectivityJob?.isActive != true) {
            connectivityJob = scope.launch {
                AuraRealtimeDatabase.observeConnected()
                    .catch { emit(false) }
                    .collect { connected ->
                        rtdbConnected = connected
                        updateSyncState()
                    }
            }
        }
        if (realtimeJob == null || realtimeJob?.isActive != true) {
            realtimeJob = scope.launch {
                while (true) {
                    try {
                        AuraRealtimeDatabase.observe(RTDB_PATH).collect { rawMap ->
                            rtdbActive = true
                            _lastError.value = null
                            realtimeEntries = buildMap {
                                rawMap.orEmpty().forEach { (key, raw) ->
                                    val parsed = FeatureLockCodec.parseEntry(raw)
                                    if (parsed != null) put(key, parsed)
                                }
                            }
                            _lastSyncedAt.value = System.currentTimeMillis()
                            updateSyncState()
                            publishEntries()
                        }
                        // Stream completed unexpectedly; retry after backoff.
                        rtdbActive = false
                        updateSyncState()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        rtdbActive = false
                        _lastError.value = e.message ?: "Realtime lock stream disconnected."
                        Log.w(TAG, "Realtime feature-lock listener failed. Retrying.", e)
                        updateSyncState()
                    }
                    delay(RETRY_DELAY_MS)
                }
            }
        }
    }

    /** Forces a fresh listener reconnect if the stream dropped or errored. */
    @Synchronized
    fun reconnect() {
        realtimeJob?.cancel()
        realtimeJob = null
        _syncState.value = FeatureLockSyncState.CONNECTING
        ensureRealtimeJobs()
    }

    /** Tears down listeners if explicitly required by lifecycle cleanup. */
    @Synchronized
    fun stop() {
        realtimeJob?.cancel()
        realtimeJob = null
        connectivityJob?.cancel()
        connectivityJob = null
        rtdbActive = false
        rtdbConnected = false
        _syncState.value = FeatureLockSyncState.IDLE
    }

    private fun updateSyncState() {
        _syncState.value = when {
            rtdbActive && rtdbConnected -> FeatureLockSyncState.LIVE
            _lastError.value != null -> FeatureLockSyncState.ERROR
            rtdbActive -> FeatureLockSyncState.CONNECTING
            else -> FeatureLockSyncState.CONNECTING
        }
    }

    @Synchronized
    private fun publishEntries() {
        val merged = realtimeEntries
        _entries.value = merged
        _locks.value = merged.mapValues { (_, entry) -> entry.locked }
    }

    /** Returns the structured entry for [feature], or null if never configured. */
    fun entryFor(feature: FeatureId): FeatureLockEntry? = _entries.value[feature.key]

    /** Returns the structured entry for [key], or null if never configured. */
    fun entryFor(key: String): FeatureLockEntry? = _entries.value[key]

    /** Returns true if [key] is currently locked. Applies globally including admins. */
    fun isLocked(key: String): Boolean = _entries.value[key]?.locked == true

    /** Returns true if [feature] is currently locked. Applies globally including admins. */
    fun isLocked(feature: FeatureId): Boolean = isLocked(feature.key)

    /** Global access check for ALL users including admins. */
    fun canAccessFeature(feature: FeatureId): Boolean = !isLocked(feature)

    /** Global access check by key; fails closed on unknown keys when [failClosedOnUnknown] is true. */
    fun canAccessFeature(key: String, failClosedOnUnknown: Boolean = true): Boolean =
        FeatureLockCodec.canAccess(key, _entries.value, failClosedOnUnknown)

    /**
     * Checks whether [feature] can be opened. If locked, displays the global
     * unavailable dialog immediately and returns `false`.
     */
    fun requestAccess(feature: FeatureId): Boolean {
        val entry = _entries.value[feature.key]
        if (entry?.locked == true) {
            showLockedPrompt(feature, entry)
            return false
        }
        return true
    }

    /** Checks access for a [SettingsPage] enum name. Unmapped pages remain open. */
    fun requestAccessForPage(pageName: String): Boolean {
        val feature = featureForPageName(pageName) ?: return true
        return requestAccess(feature)
    }

    /** Opens the global unavailable dialog for [feature] using its live lock metadata. */
    fun showLockedPrompt(feature: FeatureId, entryOverride: FeatureLockEntry? = null) {
        val entry = entryOverride ?: _entries.value[feature.key] ?: FeatureLockEntry(locked = true)
        _blockedPrompt.value = FeatureLockPrompt(
            feature = feature,
            featureTitle = feature.title,
            title = entry.resolvedTitle(),
            message = entry.resolvedMessage(),
            reason = entry.reason,
        )
    }

    fun dismissPrompt() {
        _blockedPrompt.value = null
    }

    /**
     * Admin-only write. Waits for real Firebase confirmation before returning success
     * (never fakes optimistic success). The callable validates admin authority
     * server-side and writes the RTDB lock plus audit record.
     */
    suspend fun setLock(
        feature: FeatureId,
        locked: Boolean,
        adminEmail: String,
        reason: FeatureLockReason = FeatureLockReason.UNAVAILABLE,
        customMessage: String = "",
        cloud: AuraCloudRepository? = null,
    ): Result<FeatureLockEntry> = runCatching {
        val cleanMessage = if (locked) FeatureLockCodec.sanitizeMessage(customMessage) else ""
        val effectiveReason = if (locked) reason else FeatureLockReason.UNAVAILABLE
        val previous = _entries.value[feature.key]
        val now = System.currentTimeMillis()

        AuraAdminCallables.call(
            FirebaseContract.Callables.ADMIN_SET_FEATURE_LOCK,
            mapOf(
                "featureKey" to feature.key,
                "locked" to locked,
                "reason" to effectiveReason.key,
                "message" to cleanMessage,
                "adminEmail" to adminEmail,
            ),
        )

        val confirmed = FeatureLockEntry(
            locked = locked,
            reason = effectiveReason,
            message = cleanMessage,
            updatedAt = now,
            updatedBy = adminEmail,
        )
        synchronized(this@FeatureLocks) {
            realtimeEntries = realtimeEntries + (feature.key to confirmed)
            _lastSyncedAt.value = now
            _lastError.value = null
            publishEntries()
        }

        // The authorized callable records the corresponding audit entry atomically.

        confirmed
    }

    /** Backwards-compatible wrapper that throws if Firebase fails to confirm the write. */
    suspend fun setLocked(feature: FeatureId, locked: Boolean, adminEmail: String) {
        setLock(feature = feature, locked = locked, adminEmail = adminEmail).getOrThrow()
    }

    /** Maps a SettingsPage enum name to its lockable feature, or null when not lockable. */
    fun featureForPageName(name: String): FeatureId? = when (name) {
        "LEARN" -> FeatureId.LEARN
        "MODELS" -> FeatureId.MODELS
        "CONNECTED_ACCOUNTS" -> FeatureId.CONNECTED_ACCOUNTS
        "LOCAL_MODELS" -> FeatureId.LOCAL_MODELS
        "NINE_ROUTER" -> FeatureId.NINE_ROUTER
        "MCP" -> FeatureId.MCP
        "GITHUB" -> FeatureId.GITHUB
        "TELEGRAM" -> FeatureId.TELEGRAM
        "APPEARANCE" -> FeatureId.APPEARANCE
        "LANGUAGE" -> FeatureId.LANGUAGE
        "RUMBLE" -> FeatureId.RUMBLE
        "PRIVACY" -> FeatureId.PRIVACY
        "BACKGROUND" -> FeatureId.BACKGROUND
        "STORAGE" -> FeatureId.STORAGE
        "BACKUP" -> FeatureId.BACKUP
        "SYNC" -> FeatureId.SYNC
        "FTP_SERVER" -> FeatureId.FTP_SERVER
        "USAGE" -> FeatureId.USAGE
        "TROUBLESHOOTING" -> FeatureId.TROUBLESHOOTING
        "PROVIDER_DEBUG" -> FeatureId.PROVIDER_DEBUG
        "SETUP" -> FeatureId.SETUP
        "UPDATES" -> FeatureId.UPDATES
        "ABOUT" -> FeatureId.ABOUT
        else -> null
    }

    /** Convenience: returns a flow of the current boolean lock map for UI collectors. */
    fun locksFlow(): Flow<Map<String, Boolean>> = state
}
