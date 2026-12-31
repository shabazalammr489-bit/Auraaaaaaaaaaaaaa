package Shabaz.aura.ai.data.theme

import android.content.Context
import android.util.Log
import Shabaz.aura.ai.data.auth.AuthRepository
import Shabaz.aura.ai.data.cloud.AuraRealtimeDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.UUID

data class GlobalThemeState(
    val resolved: ResolvedThemeResult = ResolvedThemeResult(
        theme = BuiltInThemesCatalog.DEFAULT_AURA_THEME,
        source = ThemeResolutionSource.DEFAULT_FALLBACK,
    ),
    val activeRecord: ActiveThemeRecord = ActiveThemeRecord(),
    val settings: GlobalThemeSettings = GlobalThemeSettings(),
    val monthlyThemes: Map<String, GlobalThemeConfig> = BuiltInThemesCatalog.monthlyThemes.associateBy { it.id },
    val festivalThemes: Map<String, GlobalThemeConfig> = BuiltInThemesCatalog.festivalThemes.associateBy { it.id },
    val customThemes: Map<String, GlobalThemeConfig> = emptyMap(),
    val schedules: List<ScheduledThemeEntry> = emptyList(),
    val history: List<ThemeHistoryEntry> = emptyList(),
    val isFirebaseConnected: Boolean = false,
    val lastSyncedAt: Long = 0L,
    val syncError: String? = null,
    val isLoaded: Boolean = false,
) {
    val allThemes: List<GlobalThemeConfig>
        get() = buildList {
            add(BuiltInThemesCatalog.DEFAULT_AURA_THEME)
            addAll(
                BuiltInThemesCatalog.monthlyThemes.map { monthlyThemes[it.id] ?: it }
                    .sortedBy { it.monthNumber ?: 99 },
            )
            addAll(
                BuiltInThemesCatalog.festivalThemes.map { festivalThemes[it.id] ?: it },
            )
            val builtInIds = BuiltInThemesCatalog.allThemesIncludingDefault.mapTo(mutableSetOf()) { it.id }
            addAll(
                (monthlyThemes.values + festivalThemes.values + customThemes.values)
                    .filter { it.id !in builtInIds }
                    .distinctBy { it.id }
                    .sortedByDescending { it.updatedAt },
            )
        }

    fun findThemeById(id: String): GlobalThemeConfig? =
        customThemes[id]
            ?: festivalThemes[id]
            ?: monthlyThemes[id]
            ?: BuiltInThemesCatalog.findBuiltInById(id)
}

/**
 * Single source of truth for Aura AI's Global 24-Theme Management System.
 *
 * - Immediately loads last valid cached theme bundle from disk for zero-flicker startup.
 * - Subscribes to Firebase RTDB paths (`app_config/active_theme`, `theme_settings`,
 *   `themes/monthly`, `themes/festivals`, `saved_custom_themes`, `scheduled_themes`,
 *   `theme_history`) when signed in, updating all screens in real time.
 * - Runs a lightweight 30-second schedule ticker so festival start/end windows and
 *   automatic monthly transitions apply seamlessly without restarting the app.
 */
class GlobalThemeRepository(
    appContext: Context,
    private val auth: AuthRepository,
) {
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val rawBundle = MutableStateFlow(loadInitialBundle())
    private val nowTickerMs = MutableStateFlow(System.currentTimeMillis())
    private val connectedState = MutableStateFlow(false)
    private val lastSyncedState = MutableStateFlow(0L)
    private val errorState = MutableStateFlow<String?>(null)
    private val loadedState = MutableStateFlow(false)

    private val _state = MutableStateFlow(computeState(rawBundle.value, nowTickerMs.value, false, 0L, null, false))
    val state: StateFlow<GlobalThemeState> = _state.asStateFlow()

    init {
        // Recompute resolved theme cleanly whenever bundle, tick, or connectivity updates.
        scope.launch {
            combine(
                rawBundle,
                nowTickerMs,
                connectedState,
                lastSyncedState,
                errorState,
            ) { bundle, tick, connected, syncedAt, err ->
                computeState(
                    bundle = bundle,
                    nowMillis = tick,
                    connected = connected,
                    lastSyncedAt = syncedAt,
                    error = err,
                    isLoaded = loadedState.value || syncedAt > 0L,
                )
            }
                .distinctUntilChanged()
                .collect { next ->
                    _state.value = next
                }
        }

        // Observe Firebase connection indicator safely
        scope.launch {
            runCatching {
                AuraRealtimeDatabase.observeConnected()
                    .catch { emit(false) }
                    .collect { connectedState.value = it }
            }.onFailure {
                connectedState.value = false
            }
        }

        // Periodic schedule & monthly rollover check (every 30s)
        scope.launch {
            while (true) {
                delay(30_000L)
                nowTickerMs.value = System.currentTimeMillis()
            }
        }

        // Start/restart RTDB listeners whenever authentication state changes
        scope.launch {
            auth.currentUser
                .collect { user ->
                    if (user != null) {
                        startRealtimeSync()
                    }
                }
        }
    }

    private var syncStartedForUid: String? = null

    private fun startRealtimeSync() {
        val uid = auth.currentUser.value?.userId ?: return
        if (syncStartedForUid == uid) return
        syncStartedForUid = uid

        observePath("app_config/active_theme") { map ->
            val parsed = GlobalThemeCodec.activeRecordFromMap(map)
            if (parsed != null) {
                updateBundle { it.copy(activeRecord = parsed) }
            }
        }
        observePath("theme_settings") { map ->
            val parsed = GlobalThemeCodec.settingsFromMap(map)
            if (parsed != null) {
                updateBundle { it.copy(settings = parsed) }
            }
        }
        observePath("themes/monthly") { map ->
            val parsed = GlobalThemeCodec.themesMapFromRtdb(map)
            if (parsed.isNotEmpty()) {
                updateBundle { cur ->
                    val merged = BuiltInThemesCatalog.monthlyThemes.associateBy { it.id } + parsed
                    cur.copy(monthlyThemes = merged)
                }
            }
        }
        observePath("themes/festivals") { map ->
            val parsed = GlobalThemeCodec.themesMapFromRtdb(map)
            if (parsed.isNotEmpty()) {
                updateBundle { cur ->
                    val merged = BuiltInThemesCatalog.festivalThemes.associateBy { it.id } + parsed
                    cur.copy(festivalThemes = merged)
                }
            }
        }
        observePath("saved_custom_themes") { map ->
            val parsed = GlobalThemeCodec.themesMapFromRtdb(map)
            updateBundle { it.copy(customThemes = parsed) }
        }
        observePath("scheduled_themes") { map ->
            val parsed = GlobalThemeCodec.schedulesMapFromRtdb(map)
            updateBundle { it.copy(schedules = parsed) }
        }
        observePath("theme_history") { map ->
            val parsed = GlobalThemeCodec.historyListFromRtdb(map).take(80)
            updateBundle { it.copy(history = parsed) }
        }
    }

    private fun observePath(path: String, onMap: (Map<String, Any?>?) -> Unit) {
        scope.launch {
            runCatching {
                AuraRealtimeDatabase.observe(path)
                    .catch { err ->
                        Log.w(TAG, "RTDB listener failed for $path: ${err.message}")
                        errorState.value = err.message
                    }
                    .collect { map ->
                        loadedState.value = true
                        lastSyncedState.value = System.currentTimeMillis()
                        errorState.value = null
                        onMap(map)
                    }
            }.onFailure { err ->
                Log.w(TAG, "Failed to attach RTDB listener for $path", err)
                errorState.value = err.message
            }
        }
    }

    private fun updateBundle(transform: (GlobalThemeCachedBundle) -> GlobalThemeCachedBundle) {
        val next = transform(rawBundle.value)
        rawBundle.value = next
        nowTickerMs.value = System.currentTimeMillis()
        persistBundle(next)
    }

    private fun loadInitialBundle(): GlobalThemeCachedBundle {
        val defaultMonthly = BuiltInThemesCatalog.monthlyThemes.associateBy { it.id }
        val defaultFestivals = BuiltInThemesCatalog.festivalThemes.associateBy { it.id }
        val raw = prefs.getString(KEY_CACHE_JSON, null)
        val decoded = raw?.let { GlobalThemeCodec.decodeCachedBundle(it) }
        return if (decoded != null) {
            decoded.copy(
                monthlyThemes = defaultMonthly + decoded.monthlyThemes,
                festivalThemes = defaultFestivals + decoded.festivalThemes,
            )
        } else {
            GlobalThemeCachedBundle(
                monthlyThemes = defaultMonthly,
                festivalThemes = defaultFestivals,
            )
        }
    }

    private fun persistBundle(bundle: GlobalThemeCachedBundle) {
        runCatching {
            prefs.edit().putString(KEY_CACHE_JSON, GlobalThemeCodec.encodeCachedBundle(bundle)).apply()
        }.onFailure { Log.w(TAG, "Could not cache theme bundle locally", it) }
    }

    private fun computeState(
        bundle: GlobalThemeCachedBundle,
        nowMillis: Long,
        connected: Boolean,
        lastSyncedAt: Long,
        error: String?,
        isLoaded: Boolean,
    ): GlobalThemeState {
        val resolved = ThemeResolutionEngine.resolveEffectiveTheme(
            nowMillis = nowMillis,
            activeRecord = bundle.activeRecord,
            settings = bundle.settings,
            monthlyThemes = bundle.monthlyThemes,
            festivalThemes = bundle.festivalThemes,
            customThemes = bundle.customThemes,
            schedules = bundle.schedules.values.toList(),
        )
        return GlobalThemeState(
            resolved = resolved,
            activeRecord = bundle.activeRecord,
            settings = bundle.settings,
            monthlyThemes = bundle.monthlyThemes,
            festivalThemes = bundle.festivalThemes,
            customThemes = bundle.customThemes,
            schedules = bundle.schedules.values.sortedByDescending { it.startAt },
            history = bundle.history.sortedByDescending { it.timestamp },
            isFirebaseConnected = connected,
            lastSyncedAt = lastSyncedAt,
            syncError = error,
            isLoaded = isLoaded,
        )
    }

    private suspend fun requireAdmin(): String = auth.requireOwnerIdentity()

    private fun themeCollectionPath(category: GlobalThemeCategory): String = when (category) {
        GlobalThemeCategory.MONTHLY -> "themes/monthly"
        GlobalThemeCategory.FESTIVAL -> "themes/festivals"
        GlobalThemeCategory.CUSTOM, GlobalThemeCategory.DEFAULT -> "saved_custom_themes"
    }

    /**
     * Seeds any missing built-in 24 themes into Firebase RTDB idempotently without
     * clobbering existing admin customizations.
     */
    suspend fun ensureBuiltInThemesSeeded(): Result<Unit> = runCatching {
        val adminEmail = requireAdmin()
        val now = System.currentTimeMillis()
        val existingMonthly = AuraRealtimeDatabase.read("themes/monthly").orEmpty()
        val existingFestivals = AuraRealtimeDatabase.read("themes/festivals").orEmpty()
        val updates = mutableMapOf<String, Any?>()

        BuiltInThemesCatalog.monthlyThemes.forEach { preset ->
            if (!existingMonthly.containsKey(preset.id)) {
                updates["themes/monthly/${preset.id}"] = GlobalThemeCodec.themeToMap(
                    preset.copy(updatedAt = now, updatedBy = adminEmail),
                )
            }
        }
        BuiltInThemesCatalog.festivalThemes.forEach { preset ->
            if (!existingFestivals.containsKey(preset.id)) {
                updates["themes/festivals/${preset.id}"] = GlobalThemeCodec.themeToMap(
                    preset.copy(updatedAt = now, updatedBy = adminEmail),
                )
            }
        }
        if (AuraRealtimeDatabase.read("app_config/active_theme") == null) {
            updates["app_config/active_theme"] = GlobalThemeCodec.activeRecordToMap(
                ActiveThemeRecord(
                    themeId = DEFAULT_THEME_ID,
                    themeType = "default",
                    themeVersion = 1,
                    updatedAt = now,
                    updatedBy = adminEmail,
                    previousThemeId = DEFAULT_THEME_ID,
                    snapshot = BuiltInThemesCatalog.DEFAULT_AURA_THEME,
                ),
            )
        }
        if (AuraRealtimeDatabase.read("theme_settings") == null) {
            updates["theme_settings"] = GlobalThemeCodec.settingsToMap(
                GlobalThemeSettings(updatedAt = now, updatedBy = adminEmail),
            )
        }
        if (updates.isNotEmpty()) {
            AuraRealtimeDatabase.updateMultiPath(updates)
        }
    }

    /**
     * Saves a customized theme (either updating its monthly/festival slot or saving as
     * a reusable custom preset) after full validation.
     */
    suspend fun saveThemeCustomization(
        theme: GlobalThemeConfig,
        saveAsNewCustomPreset: Boolean = false,
    ): Result<GlobalThemeConfig> = runCatching {
        val adminEmail = requireAdmin()
        val now = System.currentTimeMillis()
        val sanitized = if (saveAsNewCustomPreset) {
            val newId = "custom_${UUID.randomUUID().toString().take(8)}"
            theme.copy(
                id = newId,
                category = GlobalThemeCategory.CUSTOM,
                monthNumber = null,
                version = 1,
                updatedAt = now,
                updatedBy = adminEmail,
                isCustomSaved = true,
            )
        } else {
            theme.copy(
                version = theme.version + 1,
                updatedAt = now,
                updatedBy = adminEmail,
            )
        }
        val errors = ThemeResolutionEngine.validateThemeConfig(sanitized)
        require(errors.isEmpty()) { errors.joinToString("; ") }

        val path = "${themeCollectionPath(sanitized.category)}/${sanitized.id}"
        AuraRealtimeDatabase.replace(path, GlobalThemeCodec.themeToMap(sanitized))
        updateBundle { bundle ->
            when (sanitized.category) {
                GlobalThemeCategory.MONTHLY -> bundle.copy(monthlyThemes = bundle.monthlyThemes + (sanitized.id to sanitized))
                GlobalThemeCategory.FESTIVAL -> bundle.copy(festivalThemes = bundle.festivalThemes + (sanitized.id to sanitized))
                GlobalThemeCategory.CUSTOM, GlobalThemeCategory.DEFAULT -> bundle.copy(customThemes = bundle.customThemes + (sanitized.id to sanitized))
            }
        }
        sanitized
    }

    /**
     * Atomically validates, saves, updates `app_config/active_theme`, updates
     * `theme_settings.manual_override`, and logs an entry in `theme_history`.
     */
    suspend fun publishTheme(
        theme: GlobalThemeConfig,
        manualOverride: Boolean = true,
        status: String = "published",
    ): Result<ActiveThemeRecord> = runCatching {
        val adminEmail = requireAdmin()
        val now = System.currentTimeMillis()
        val nextTheme = theme.copy(
            version = maxOf(1, theme.version + 1),
            updatedAt = now,
            updatedBy = adminEmail,
        )
        val errors = ThemeResolutionEngine.validateThemeConfig(nextTheme)
        require(errors.isEmpty()) { errors.joinToString("; ") }

        val currentState = state.value
        val previousTheme = currentState.resolved.theme
        val activeRecord = ActiveThemeRecord(
            themeId = nextTheme.id,
            themeType = nextTheme.category.name.lowercase(),
            themeVersion = nextTheme.version,
            updatedAt = now,
            updatedBy = adminEmail,
            previousThemeId = previousTheme.id,
            snapshot = nextTheme,
        )
        val nextSettings = currentState.settings.copy(
            manualOverride = manualOverride,
            updatedAt = now,
            updatedBy = adminEmail,
        )
        val historyId = "hist_${now}_${UUID.randomUUID().toString().take(6)}"
        val historyEntry = ThemeHistoryEntry(
            id = historyId,
            previousThemeId = previousTheme.id,
            previousThemeName = previousTheme.name,
            newThemeId = nextTheme.id,
            newThemeName = nextTheme.name,
            themeCategory = nextTheme.category.name,
            adminEmail = adminEmail,
            timestamp = now,
            configVersion = nextTheme.version,
            status = status,
            themeSnapshot = nextTheme,
        )

        val updates = mutableMapOf<String, Any?>(
            "${themeCollectionPath(nextTheme.category)}/${nextTheme.id}" to GlobalThemeCodec.themeToMap(nextTheme),
            "app_config/active_theme" to GlobalThemeCodec.activeRecordToMap(activeRecord),
            "theme_settings" to GlobalThemeCodec.settingsToMap(nextSettings),
            "theme_history/$historyId" to GlobalThemeCodec.historyToMap(historyEntry),
        )
        AuraRealtimeDatabase.updateMultiPath(updates)

        updateBundle { bundle ->
            bundle.copy(
                activeRecord = activeRecord,
                settings = nextSettings,
                monthlyThemes = if (nextTheme.category == GlobalThemeCategory.MONTHLY) {
                    bundle.monthlyThemes + (nextTheme.id to nextTheme)
                } else bundle.monthlyThemes,
                festivalThemes = if (nextTheme.category == GlobalThemeCategory.FESTIVAL) {
                    bundle.festivalThemes + (nextTheme.id to nextTheme)
                } else bundle.festivalThemes,
                customThemes = if (nextTheme.category == GlobalThemeCategory.CUSTOM) {
                    bundle.customThemes + (nextTheme.id to nextTheme)
                } else bundle.customThemes,
                history = (listOf(historyEntry) + bundle.history).take(80),
            )
        }
        activeRecord
    }

    suspend fun resetThemeToBuiltIn(themeId: String): Result<GlobalThemeConfig> = runCatching {
        val adminEmail = requireAdmin()
        val preset = BuiltInThemesCatalog.findBuiltInById(themeId)
            ?: error("Built-in preset not found for '$themeId'")
        val restored = preset.copy(
            version = (state.value.findThemeById(themeId)?.version ?: 0) + 1,
            updatedAt = System.currentTimeMillis(),
            updatedBy = adminEmail,
        )
        val path = "${themeCollectionPath(restored.category)}/${restored.id}"
        AuraRealtimeDatabase.replace(path, GlobalThemeCodec.themeToMap(restored))
        updateBundle { bundle ->
            when (restored.category) {
                GlobalThemeCategory.MONTHLY -> bundle.copy(monthlyThemes = bundle.monthlyThemes + (restored.id to restored))
                GlobalThemeCategory.FESTIVAL -> bundle.copy(festivalThemes = bundle.festivalThemes + (restored.id to restored))
                else -> bundle
            }
        }
        if (state.value.activeRecord.themeId == restored.id) {
            publishTheme(restored, manualOverride = state.value.settings.manualOverride, status = "reset")
        }
        restored
    }

    suspend fun deleteCustomTheme(customThemeId: String): Result<Unit> = runCatching {
        requireAdmin()
        AuraRealtimeDatabase.delete("saved_custom_themes/$customThemeId")
        updateBundle { it.copy(customThemes = it.customThemes - customThemeId) }
    }

    suspend fun updateThemeSettings(settings: GlobalThemeSettings): Result<GlobalThemeSettings> = runCatching {
        val adminEmail = requireAdmin()
        val next = settings.copy(
            updatedAt = System.currentTimeMillis(),
            updatedBy = adminEmail,
        )
        AuraRealtimeDatabase.replace("theme_settings", GlobalThemeCodec.settingsToMap(next))
        updateBundle { it.copy(settings = next) }
        next
    }

    suspend fun clearManualOverrideAndResumeAutoMonthly(): Result<GlobalThemeSettings> {
        val cur = state.value.settings
        return updateThemeSettings(cur.copy(manualOverride = false, autoMonthlyEnabled = true))
    }

    suspend fun upsertScheduledFestival(entry: ScheduledThemeEntry): Result<ScheduledThemeEntry> = runCatching {
        val adminEmail = requireAdmin()
        val now = System.currentTimeMillis()
        val finalEntry = entry.copy(
            id = entry.id.ifBlank { "sched_${now}_${UUID.randomUUID().toString().take(6)}" },
            restoreThemeId = entry.restoreThemeId ?: state.value.resolved.theme.id,
            createdAt = if (entry.createdAt > 0L) entry.createdAt else now,
            createdBy = entry.createdBy.ifBlank { adminEmail },
        )
        val errors = ThemeResolutionEngine.validateScheduleEntry(finalEntry)
        require(errors.isEmpty()) { errors.joinToString("; ") }

        AuraRealtimeDatabase.replace("scheduled_themes/${finalEntry.id}", GlobalThemeCodec.scheduleToMap(finalEntry))
        updateBundle { it.copy(schedules = it.schedules + (finalEntry.id to finalEntry)) }
        finalEntry
    }

    suspend fun activateScheduledFestival(scheduleId: String): Result<Unit> = runCatching {
        val adminEmail = requireAdmin()
        val entry = rawBundle.value.schedules[scheduleId] ?: error("Schedule not found")
        val updated = entry.copy(manualActivated = true, cancelled = false)
        val theme = state.value.findThemeById(updated.themeId) ?: error("Scheduled theme not found")
        val now = System.currentTimeMillis()
        val historyId = "hist_${now}_${UUID.randomUUID().toString().take(6)}"
        val previous = state.value.resolved.theme
        val historyEntry = ThemeHistoryEntry(
            id = historyId,
            previousThemeId = previous.id,
            previousThemeName = previous.name,
            newThemeId = theme.id,
            newThemeName = theme.name,
            themeCategory = theme.category.name,
            adminEmail = adminEmail,
            timestamp = now,
            configVersion = theme.version,
            status = "scheduled_activated",
            themeSnapshot = theme,
        )
        AuraRealtimeDatabase.updateMultiPath(
            mapOf(
                "scheduled_themes/$scheduleId" to GlobalThemeCodec.scheduleToMap(updated),
                "theme_history/$historyId" to GlobalThemeCodec.historyToMap(historyEntry),
            ),
        )
        updateBundle { bundle ->
            bundle.copy(
                schedules = bundle.schedules + (scheduleId to updated),
                history = (listOf(historyEntry) + bundle.history).take(80),
            )
        }
    }

    suspend fun cancelScheduledFestival(scheduleId: String): Result<Unit> = runCatching {
        requireAdmin()
        val entry = rawBundle.value.schedules[scheduleId] ?: error("Schedule not found")
        val updated = entry.copy(manualActivated = false, cancelled = true)
        AuraRealtimeDatabase.replace("scheduled_themes/$scheduleId", GlobalThemeCodec.scheduleToMap(updated))
        updateBundle { it.copy(schedules = it.schedules + (scheduleId to updated)) }
    }

    suspend fun deleteScheduledFestival(scheduleId: String): Result<Unit> = runCatching {
        requireAdmin()
        AuraRealtimeDatabase.delete("scheduled_themes/$scheduleId")
        updateBundle { it.copy(schedules = it.schedules - scheduleId) }
    }

    suspend fun restorePreviousTheme(): Result<ActiveThemeRecord> {
        val current = state.value
        val previousId = current.activeRecord.previousThemeId
        val fromHistory = current.history.firstOrNull { it.newThemeId == current.activeRecord.themeId }
        val target = current.history.firstOrNull { it.newThemeId == previousId }?.themeSnapshot
            ?: current.findThemeById(fromHistory?.previousThemeId ?: previousId)
            ?: BuiltInThemesCatalog.DEFAULT_AURA_THEME
        return publishTheme(target, manualOverride = true, status = "restored")
    }

    suspend fun revertToDefaultAuraTheme(): Result<ActiveThemeRecord> =
        publishTheme(BuiltInThemesCatalog.DEFAULT_AURA_THEME, manualOverride = true, status = "reverted")

    suspend fun restoreFromHistoryEntry(entry: ThemeHistoryEntry): Result<ActiveThemeRecord> {
        val target = entry.themeSnapshot?.let { ThemeResolutionEngine.sanitizeThemeOrNull(it) }
            ?: state.value.findThemeById(entry.newThemeId)
            ?: BuiltInThemesCatalog.findBuiltInById(entry.newThemeId)
            ?: error("Could not locate configuration for ${entry.newThemeName}")
        return publishTheme(target, manualOverride = true, status = "restored")
    }

    private companion object {
        const val TAG = "GlobalThemeRepo"
        const val PREFS_NAME = "aura_global_theme_cache"
        const val KEY_CACHE_JSON = "cached_bundle_v1"
    }
}
