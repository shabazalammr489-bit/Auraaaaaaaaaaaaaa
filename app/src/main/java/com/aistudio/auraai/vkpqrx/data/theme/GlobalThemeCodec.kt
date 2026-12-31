package Shabaz.aura.ai.data.theme

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Maps global theme domain objects to/from Firebase Realtime Database maps and JSON cache.
 * Preserves snake_case RTDB field names (`app_config/active_theme`, `theme_settings`, etc.)
 * while validating all color tokens and schedules safely on read.
 */
object GlobalThemeCodec {

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun encodeCachedBundle(bundle: GlobalThemeCachedBundle): String = json.encodeToString(bundle)

    fun decodeCachedBundle(raw: String): GlobalThemeCachedBundle? =
        runCatching { json.decodeFromString<GlobalThemeCachedBundle>(raw) }.getOrNull()

    fun activeRecordToMap(record: ActiveThemeRecord): Map<String, Any?> = buildMap {
        put("theme_id", record.themeId)
        put("theme_type", record.themeType)
        put("theme_version", record.themeVersion)
        put("updated_at", record.updatedAt)
        put("updated_by", record.updatedBy)
        put("previous_theme_id", record.previousThemeId)
        record.snapshot?.let { put("snapshot_json", json.encodeToString(it)) }
    }

    fun activeRecordFromMap(map: Map<String, Any?>?): ActiveThemeRecord? {
        if (map == null) return null
        val themeId = map.str("theme_id") ?: map.str("themeId") ?: return null
        val snapshotRaw = map.str("snapshot_json") ?: map.str("snapshotJson")
        val snapshot = snapshotRaw?.let { raw ->
            runCatching { json.decodeFromString<GlobalThemeConfig>(raw) }.getOrNull()
        }?.let { ThemeResolutionEngine.sanitizeThemeOrNull(it) }
        return ActiveThemeRecord(
            themeId = themeId,
            themeType = map.str("theme_type") ?: map.str("themeType") ?: "default",
            themeVersion = map.num("theme_version")?.toInt() ?: map.num("themeVersion")?.toInt() ?: 1,
            updatedAt = map.num("updated_at") ?: map.num("updatedAt") ?: 0L,
            updatedBy = map.str("updated_by") ?: map.str("updatedBy") ?: "",
            previousThemeId = map.str("previous_theme_id") ?: map.str("previousThemeId") ?: DEFAULT_THEME_ID,
            snapshot = snapshot,
        )
    }

    fun settingsToMap(settings: GlobalThemeSettings): Map<String, Any?> = buildMap {
        put("auto_monthly_enabled", settings.autoMonthlyEnabled)
        put("manual_override", settings.manualOverride)
        put("default_monthly_theme_id", settings.defaultMonthlyThemeId)
        put("festival_priority", settings.festivalPriority)
        put("timezone", settings.timezone)
        settings.activationAt?.let { put("activation_at", it) }
        settings.expirationAt?.let { put("expiration_at", it) }
        settings.scheduledTargetThemeId?.let { put("scheduled_target_theme_id", it) }
        put("updated_at", settings.updatedAt)
        put("updated_by", settings.updatedBy)
    }

    fun settingsFromMap(map: Map<String, Any?>?): GlobalThemeSettings? {
        if (map == null) return null
        return GlobalThemeSettings(
            autoMonthlyEnabled = map.bool("auto_monthly_enabled") ?: map.bool("autoMonthlyEnabled") ?: false,
            manualOverride = map.bool("manual_override") ?: map.bool("manualOverride") ?: false,
            defaultMonthlyThemeId = map.str("default_monthly_theme_id") ?: map.str("defaultMonthlyThemeId") ?: "january",
            festivalPriority = map.str("festival_priority") ?: map.str("festivalPriority")
                ?: FestivalPriorityStrategy.HIGHER_PRIORITY_FIRST.name,
            timezone = map.str("timezone") ?: "Asia/Kolkata",
            activationAt = map.num("activation_at") ?: map.num("activationAt"),
            expirationAt = map.num("expiration_at") ?: map.num("expirationAt"),
            scheduledTargetThemeId = map.str("scheduled_target_theme_id") ?: map.str("scheduledTargetThemeId"),
            updatedAt = map.num("updated_at") ?: map.num("updatedAt") ?: 0L,
            updatedBy = map.str("updated_by") ?: map.str("updatedBy") ?: "",
        )
    }

    fun themeToMap(config: GlobalThemeConfig): Map<String, Any?> = buildMap {
        put("id", config.id)
        put("name", config.name)
        put("category", config.category.name)
        put("description", config.description)
        config.monthNumber?.let { put("month_number", it) }
        config.festivalDefaultMonth?.let { put("festival_default_month", it) }
        config.festivalDefaultDay?.let { put("festival_default_day", it) }
        config.festivalStartEpochMs?.let { put("festival_start_epoch_ms", it) }
        config.festivalEndEpochMs?.let { put("festival_end_epoch_ms", it) }
        put("version", config.version)
        put("updated_at", config.updatedAt)
        put("updated_by", config.updatedBy)
        put("is_custom_saved", config.isCustomSaved)
        put("light_colors", colorSetToMap(config.lightColors))
        put("dark_colors", colorSetToMap(config.darkColors))
        put("styling", stylingToMap(config.styling))
        // Compact JSON fallback guarantees lossless round-trip on nested maps
        put("config_json", json.encodeToString(config))
    }

    fun themeFromMap(id: String, map: Map<String, Any?>?): GlobalThemeConfig? {
        if (map == null) return null
        val embeddedJson = map.str("config_json")
        if (embeddedJson != null) {
            val decoded = runCatching { json.decodeFromString<GlobalThemeConfig>(embeddedJson) }.getOrNull()
            if (decoded != null) {
                val fixed = if (decoded.id.isBlank()) decoded.copy(id = id) else decoded
                return ThemeResolutionEngine.sanitizeThemeOrNull(fixed)
            }
        }
        val name = map.str("name") ?: return null
        val category = GlobalThemeCategory.entries.firstOrNull {
            it.name.equals(map.str("category"), ignoreCase = true)
        } ?: GlobalThemeCategory.CUSTOM
        val fallbackTemplate = BuiltInThemesCatalog.findBuiltInById(id) ?: BuiltInThemesCatalog.DEFAULT_AURA_THEME
        val lightColors = colorSetFromMap(map["light_colors"].asMap(), fallbackTemplate.lightColors)
        val darkColors = colorSetFromMap(map["dark_colors"].asMap(), fallbackTemplate.darkColors)
        val styling = stylingFromMap(map["styling"].asMap(), fallbackTemplate.styling)
        val parsed = GlobalThemeConfig(
            id = map.str("id") ?: id,
            name = name,
            category = category,
            description = map.str("description") ?: "",
            monthNumber = map.num("month_number")?.toInt(),
            festivalDefaultMonth = map.num("festival_default_month")?.toInt(),
            festivalDefaultDay = map.num("festival_default_day")?.toInt(),
            festivalStartEpochMs = map.num("festival_start_epoch_ms"),
            festivalEndEpochMs = map.num("festival_end_epoch_ms"),
            lightColors = lightColors,
            darkColors = darkColors,
            styling = styling,
            version = map.num("version")?.toInt() ?: 1,
            updatedAt = map.num("updated_at") ?: 0L,
            updatedBy = map.str("updated_by") ?: "",
            isCustomSaved = map.bool("is_custom_saved") ?: false,
        )
        return ThemeResolutionEngine.sanitizeThemeOrNull(parsed)
    }

    fun themesMapFromRtdb(rootMap: Map<String, Any?>?): Map<String, GlobalThemeConfig> {
        if (rootMap == null) return emptyMap()
        return buildMap {
            rootMap.forEach { (key, value) ->
                val child = value.asMap() ?: return@forEach
                themeFromMap(key, child)?.let { put(key, it) }
            }
        }
    }

    fun scheduleToMap(entry: ScheduledThemeEntry): Map<String, Any?> = buildMap {
        put("id", entry.id)
        put("festival_name", entry.festivalName)
        put("theme_id", entry.themeId)
        put("start_at", entry.startAt)
        put("end_at", entry.endAt)
        put("priority", entry.priority)
        put("auto_activate", entry.autoActivate)
        put("auto_restore_previous", entry.autoRestorePrevious)
        entry.restoreThemeId?.let { put("restore_theme_id", it) }
        put("manual_activated", entry.manualActivated)
        put("cancelled", entry.cancelled)
        put("created_at", entry.createdAt)
        put("created_by", entry.createdBy)
    }

    fun scheduleFromMap(id: String, map: Map<String, Any?>?): ScheduledThemeEntry? {
        if (map == null) return null
        val festivalName = map.str("festival_name") ?: map.str("festivalName") ?: return null
        val themeId = map.str("theme_id") ?: map.str("themeId") ?: return null
        val startAt = map.num("start_at") ?: map.num("startAt") ?: return null
        val endAt = map.num("end_at") ?: map.num("endAt") ?: return null
        return ScheduledThemeEntry(
            id = map.str("id") ?: id,
            festivalName = festivalName,
            themeId = themeId,
            startAt = startAt,
            endAt = endAt,
            priority = map.num("priority")?.toInt() ?: 10,
            autoActivate = map.bool("auto_activate") ?: map.bool("autoActivate") ?: true,
            autoRestorePrevious = map.bool("auto_restore_previous") ?: map.bool("autoRestorePrevious") ?: true,
            restoreThemeId = map.str("restore_theme_id") ?: map.str("restoreThemeId"),
            manualActivated = map.bool("manual_activated") ?: map.bool("manualActivated") ?: false,
            cancelled = map.bool("cancelled") ?: false,
            createdAt = map.num("created_at") ?: map.num("createdAt") ?: 0L,
            createdBy = map.str("created_by") ?: map.str("createdBy") ?: "",
        )
    }

    fun schedulesMapFromRtdb(rootMap: Map<String, Any?>?): Map<String, ScheduledThemeEntry> {
        if (rootMap == null) return emptyMap()
        return buildMap {
            rootMap.forEach { (key, value) ->
                val child = value.asMap() ?: return@forEach
                scheduleFromMap(key, child)?.let { put(key, it) }
            }
        }
    }

    fun historyToMap(entry: ThemeHistoryEntry): Map<String, Any?> = buildMap {
        put("id", entry.id)
        put("previous_theme_id", entry.previousThemeId)
        put("previous_theme_name", entry.previousThemeName)
        put("new_theme_id", entry.newThemeId)
        put("new_theme_name", entry.newThemeName)
        put("theme_category", entry.themeCategory)
        put("admin_email", entry.adminEmail)
        put("timestamp", entry.timestamp)
        put("config_version", entry.configVersion)
        put("status", entry.status)
        entry.themeSnapshot?.let { put("theme_snapshot_json", json.encodeToString(it)) }
    }

    fun historyFromMap(id: String, map: Map<String, Any?>?): ThemeHistoryEntry? {
        if (map == null) return null
        val newId = map.str("new_theme_id") ?: return null
        val newName = map.str("new_theme_name") ?: newId
        val snap = map.str("theme_snapshot_json")?.let { raw ->
            runCatching { json.decodeFromString<GlobalThemeConfig>(raw) }.getOrNull()
        }?.let { ThemeResolutionEngine.sanitizeThemeOrNull(it) }
        return ThemeHistoryEntry(
            id = map.str("id") ?: id,
            previousThemeId = map.str("previous_theme_id") ?: DEFAULT_THEME_ID,
            previousThemeName = map.str("previous_theme_name") ?: "Aura Classic",
            newThemeId = newId,
            newThemeName = newName,
            themeCategory = map.str("theme_category") ?: "DEFAULT",
            adminEmail = map.str("admin_email") ?: "",
            timestamp = map.num("timestamp") ?: 0L,
            configVersion = map.num("config_version")?.toInt() ?: 1,
            status = map.str("status") ?: "published",
            themeSnapshot = snap,
        )
    }

    fun historyListFromRtdb(rootMap: Map<String, Any?>?): List<ThemeHistoryEntry> {
        if (rootMap == null) return emptyList()
        return rootMap.entries.mapNotNull { (k, v) -> historyFromMap(k, v.asMap()) }
            .sortedByDescending { it.timestamp }
    }

    private fun colorSetToMap(c: GlobalThemeColorSet): Map<String, Any?> = mapOf(
        "primary_hex" to c.primaryHex,
        "secondary_hex" to c.secondaryHex,
        "accent_hex" to c.accentHex,
        "background_hex" to c.backgroundHex,
        "secondary_background_hex" to c.secondaryBackgroundHex,
        "surface_hex" to c.surfaceHex,
        "card_surface_hex" to c.cardSurfaceHex,
        "text_primary_hex" to c.textPrimaryHex,
        "text_secondary_hex" to c.textSecondaryHex,
        "button_background_hex" to c.buttonBackgroundHex,
        "button_text_hex" to c.buttonTextHex,
        "border_hex" to c.borderHex,
        "user_bubble_hex" to c.userBubbleHex,
        "user_bubble_border_hex" to c.userBubbleBorderHex,
        "assistant_surface_hex" to c.assistantSurfaceHex,
        "navigation_background_hex" to c.navigationBackgroundHex,
        "navigation_selected_hex" to c.navigationSelectedHex,
        "input_background_hex" to c.inputBackgroundHex,
        "input_text_hex" to c.inputTextHex,
        "gradient_start_hex" to c.gradientStartHex,
        "gradient_end_hex" to c.gradientEndHex,
    )

    private fun colorSetFromMap(map: Map<String, Any?>?, fb: GlobalThemeColorSet): GlobalThemeColorSet {
        if (map == null) return fb
        return GlobalThemeColorSet(
            primaryHex = map.str("primary_hex") ?: fb.primaryHex,
            secondaryHex = map.str("secondary_hex") ?: fb.secondaryHex,
            accentHex = map.str("accent_hex") ?: fb.accentHex,
            backgroundHex = map.str("background_hex") ?: fb.backgroundHex,
            secondaryBackgroundHex = map.str("secondary_background_hex") ?: fb.secondaryBackgroundHex,
            surfaceHex = map.str("surface_hex") ?: fb.surfaceHex,
            cardSurfaceHex = map.str("card_surface_hex") ?: fb.cardSurfaceHex,
            textPrimaryHex = map.str("text_primary_hex") ?: fb.textPrimaryHex,
            textSecondaryHex = map.str("text_secondary_hex") ?: fb.textSecondaryHex,
            buttonBackgroundHex = map.str("button_background_hex") ?: fb.buttonBackgroundHex,
            buttonTextHex = map.str("button_text_hex") ?: fb.buttonTextHex,
            borderHex = map.str("border_hex") ?: fb.borderHex,
            userBubbleHex = map.str("user_bubble_hex") ?: fb.userBubbleHex,
            userBubbleBorderHex = map.str("user_bubble_border_hex") ?: fb.userBubbleBorderHex,
            assistantSurfaceHex = map.str("assistant_surface_hex") ?: fb.assistantSurfaceHex,
            navigationBackgroundHex = map.str("navigation_background_hex") ?: fb.navigationBackgroundHex,
            navigationSelectedHex = map.str("navigation_selected_hex") ?: fb.navigationSelectedHex,
            inputBackgroundHex = map.str("input_background_hex") ?: fb.inputBackgroundHex,
            inputTextHex = map.str("input_text_hex") ?: fb.inputTextHex,
            gradientStartHex = map.str("gradient_start_hex") ?: fb.gradientStartHex,
            gradientEndHex = map.str("gradient_end_hex") ?: fb.gradientEndHex,
        )
    }

    private fun stylingToMap(s: GlobalThemeStyling): Map<String, Any?> = mapOf(
        "corner_radius_dp" to s.cornerRadiusDp.toDouble(),
        "card_elevation_dp" to s.cardElevationDp.toDouble(),
        "card_border_width_dp" to s.cardBorderWidthDp.toDouble(),
        "card_style" to s.cardStyle.name,
        "artwork_style" to s.artworkStyle.name,
        "gradient_enabled" to s.gradientEnabled,
        "gradient_angle_deg" to s.gradientAngleDeg.toDouble(),
        "decorative_intensity" to s.decorativeIntensity.toDouble(),
        "decorative_label" to s.decorativeLabel,
    )

    private fun stylingFromMap(map: Map<String, Any?>?, fb: GlobalThemeStyling): GlobalThemeStyling {
        if (map == null) return fb
        return GlobalThemeStyling(
            cornerRadiusDp = map.dbl("corner_radius_dp")?.toFloat() ?: fb.cornerRadiusDp,
            cardElevationDp = map.dbl("card_elevation_dp")?.toFloat() ?: fb.cardElevationDp,
            cardBorderWidthDp = map.dbl("card_border_width_dp")?.toFloat() ?: fb.cardBorderWidthDp,
            cardStyle = GlobalThemeCardStyle.entries.firstOrNull {
                it.name.equals(map.str("card_style"), ignoreCase = true)
            } ?: fb.cardStyle,
            artworkStyle = GlobalThemeArtworkStyle.entries.firstOrNull {
                it.name.equals(map.str("artwork_style"), ignoreCase = true)
            } ?: fb.artworkStyle,
            gradientEnabled = map.bool("gradient_enabled") ?: fb.gradientEnabled,
            gradientAngleDeg = map.dbl("gradient_angle_deg")?.toFloat() ?: fb.gradientAngleDeg,
            decorativeIntensity = map.dbl("decorative_intensity")?.toFloat() ?: fb.decorativeIntensity,
            decorativeLabel = map.str("decorative_label") ?: fb.decorativeLabel,
        )
    }

    private fun Any?.asMap(): Map<String, Any?>? {
        val m = this as? Map<*, *> ?: return null
        return m.entries.mapNotNull { (k, v) -> (k as? String)?.let { it to v } }.toMap()
    }

    private fun Map<String, Any?>.str(key: String): String? = this[key] as? String
    private fun Map<String, Any?>.bool(key: String): Boolean? = this[key] as? Boolean
    private fun Map<String, Any?>.num(key: String): Long? = (this[key] as? Number)?.toLong()
    private fun Map<String, Any?>.dbl(key: String): Double? = (this[key] as? Number)?.toDouble()
}
