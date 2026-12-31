package Shabaz.aura.ai.data.theme

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure, deterministic validation, contrast calculation, HEX parsing, and theme resolution
 * engine. Shared by runtime synchronization and unit tests without Android dependencies.
 */
object ThemeResolutionEngine {

    private val HEX_REGEX = Regex("^#?(?:[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")

    fun parseArgbOrNull(hex: String): Long? {
        val cleaned = hex.trim()
        if (!HEX_REGEX.matches(cleaned)) return null
        val raw = cleaned.removePrefix("#")
        val normalized = when (raw.length) {
            6 -> "FF$raw"
            8 -> raw
            else -> return null
        }
        return normalized.toLongOrNull(16)?.and(0xFFFFFFFFL)
    }

    fun formatHex(argb: Long, includeAlpha: Boolean = false): String {
        val rgb = argb and 0xFFFFFFL
        val a = (argb ushr 24) and 0xFFL
        return if (includeAlpha && a != 0xFFL) {
            String.format(Locale.US, "#%08X", argb and 0xFFFFFFFFL)
        } else {
            String.format(Locale.US, "#%06X", rgb)
        }
    }

    fun relativeLuminance(argb: Long): Double {
        fun channel(shift: Int): Double {
            val srgb = ((argb ushr shift) and 0xFFL) / 255.0
            return if (srgb <= 0.03928) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    fun contrastRatio(fgArgb: Long, bgArgb: Long): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun contrastRatioHex(fgHex: String, bgHex: String): Double? {
        val fg = parseArgbOrNull(fgHex) ?: return null
        val bg = parseArgbOrNull(bgHex) ?: return null
        return contrastRatio(fg, bg)
    }

    fun validateColorSet(colors: GlobalThemeColorSet, label: String): List<String> {
        val errors = mutableListOf<String>()
        val fields = listOf(
            "primary" to colors.primaryHex,
            "secondary" to colors.secondaryHex,
            "accent" to colors.accentHex,
            "background" to colors.backgroundHex,
            "secondaryBackground" to colors.secondaryBackgroundHex,
            "surface" to colors.surfaceHex,
            "cardSurface" to colors.cardSurfaceHex,
            "textPrimary" to colors.textPrimaryHex,
            "textSecondary" to colors.textSecondaryHex,
            "buttonBackground" to colors.buttonBackgroundHex,
            "buttonText" to colors.buttonTextHex,
            "border" to colors.borderHex,
            "userBubble" to colors.userBubbleHex,
            "userBubbleBorder" to colors.userBubbleBorderHex,
            "assistantSurface" to colors.assistantSurfaceHex,
            "navigationBackground" to colors.navigationBackgroundHex,
            "navigationSelected" to colors.navigationSelectedHex,
            "inputBackground" to colors.inputBackgroundHex,
            "inputText" to colors.inputTextHex,
            "gradientStart" to colors.gradientStartHex,
            "gradientEnd" to colors.gradientEndHex,
        )
        fields.forEach { (field, value) ->
            if (parseArgbOrNull(value) == null) {
                errors += "$label.$field has invalid HEX color '$value'"
            }
        }
        val textContrast = contrastRatioHex(colors.textPrimaryHex, colors.backgroundHex)
        if (textContrast != null && textContrast < 3.0) {
            errors += "$label textPrimary on background has low contrast (${String.format(Locale.US, "%.2f", textContrast)}:1)"
        }
        val buttonContrast = contrastRatioHex(colors.buttonTextHex, colors.buttonBackgroundHex)
        if (buttonContrast != null && buttonContrast < 2.2) {
            errors += "$label buttonText on buttonBackground has low contrast (${String.format(Locale.US, "%.2f", buttonContrast)}:1)"
        }
        return errors
    }

    fun validateThemeConfig(config: GlobalThemeConfig): List<String> {
        val errors = mutableListOf<String>()
        if (config.id.isBlank()) errors += "Theme id cannot be blank"
        if (config.name.isBlank()) errors += "Theme name cannot be blank"
        if (config.category == GlobalThemeCategory.MONTHLY) {
            val m = config.monthNumber
            if (m == null || m !in 1..12) errors += "Monthly theme requires monthNumber 1..12"
        }
        if (config.festivalStartEpochMs != null && config.festivalEndEpochMs != null &&
            config.festivalEndEpochMs <= config.festivalStartEpochMs
        ) {
            errors += "Festival end date must be after start date"
        }
        if (config.styling.cornerRadiusDp !in 0f..36f) errors += "Corner radius must be between 0dp and 36dp"
        if (config.styling.cardElevationDp !in 0f..24f) errors += "Card elevation must be between 0dp and 24dp"
        if (config.styling.cardBorderWidthDp !in 0f..6f) errors += "Card border width must be between 0dp and 6dp"
        if (config.styling.decorativeIntensity !in 0f..1f) errors += "Decorative intensity must be between 0 and 1"
        errors += validateColorSet(config.lightColors, "lightColors")
        errors += validateColorSet(config.darkColors, "darkColors")
        return errors
    }

    fun sanitizeThemeOrNull(config: GlobalThemeConfig?): GlobalThemeConfig? {
        if (config == null) return null
        return if (validateThemeConfig(config).isEmpty()) config else null
    }

    fun validateScheduleEntry(entry: ScheduledThemeEntry): List<String> {
        val errors = mutableListOf<String>()
        if (entry.id.isBlank()) errors += "Schedule id cannot be blank"
        if (entry.festivalName.isBlank()) errors += "Festival name cannot be blank"
        if (entry.themeId.isBlank()) errors += "Target theme id cannot be blank"
        if (entry.endAt <= entry.startAt) errors += "Schedule end time must be after start time"
        if (entry.priority < 0) errors += "Priority must be >= 0"
        return errors
    }

    fun zoneOrDefault(timezone: String): ZoneId =
        runCatching { ZoneId.of(timezone.trim().ifBlank { "UTC" }) }.getOrDefault(ZoneId.systemDefault())

    /**
     * Resolves which theme should render at [nowMillis] across the entire application.
     *
     * Priority rules:
     * 1. Active non-cancelled **Scheduled Festival** (either [ScheduledThemeEntry.manualActivated]
     *    or within `[startAt, endAt]` with `autoActivate = true`). Overlaps are broken via
     *    [GlobalThemeSettings.priorityStrategy].
     * 2. Explicit **Manual Admin Override** (`settings.manualOverride == true`). Automatic
     *    monthly switching NEVER overrides a manual admin selection.
     * 3. Scheduled global activation/expiration window on [settings] (`scheduledTargetThemeId`).
     * 4. **Automatic Monthly Theme** (`settings.autoMonthlyEnabled == true`) computed in [settings.timezone].
     * 5. Last valid [activeRecord] theme -> [BuiltInThemesCatalog.DEFAULT_AURA_THEME].
     */
    fun resolveEffectiveTheme(
        nowMillis: Long,
        activeRecord: ActiveThemeRecord,
        settings: GlobalThemeSettings,
        monthlyThemes: Map<String, GlobalThemeConfig>,
        festivalThemes: Map<String, GlobalThemeConfig>,
        customThemes: Map<String, GlobalThemeConfig> = emptyMap(),
        schedules: List<ScheduledThemeEntry> = emptyList(),
    ): ResolvedThemeResult {
        val catalogById = buildCatalogMap(monthlyThemes, festivalThemes, customThemes, activeRecord.snapshot)

        // 1. Evaluate scheduled festivals
        val activeSchedules = schedules.filter { entry ->
            !entry.cancelled && (entry.manualActivated || (entry.autoActivate && nowMillis in entry.startAt..entry.endAt))
        }
        if (activeSchedules.isNotEmpty()) {
            val winner = pickScheduleWinner(activeSchedules, settings.priorityStrategy())
            val targetTheme = catalogById[winner.themeId] ?: BuiltInThemesCatalog.findBuiltInById(winner.themeId)
            if (targetTheme != null) {
                return ResolvedThemeResult(
                    theme = targetTheme,
                    source = ThemeResolutionSource.SCHEDULED_FESTIVAL,
                    activeSchedule = winner,
                )
            }
        }

        // Check if a recently ended schedule should trigger restoration when its theme is still active
        val expiredScheduleToRestore = schedules
            .filter { !it.cancelled && !it.manualActivated && it.autoRestorePrevious && nowMillis > it.endAt }
            .maxByOrNull { it.endAt }
            ?.takeIf { expired ->
                expired.themeId == activeRecord.themeId && !settings.manualOverride
            }

        // 2. Manual admin override is sacred until explicitly cleared or overridden by a scheduled festival
        if (settings.manualOverride) {
            val manualTheme = catalogById[activeRecord.themeId]
                ?: sanitizeThemeOrNull(activeRecord.snapshot)
                ?: BuiltInThemesCatalog.findBuiltInById(activeRecord.themeId)
            if (manualTheme != null) {
                return ResolvedThemeResult(
                    theme = manualTheme,
                    source = ThemeResolutionSource.MANUAL_OVERRIDE,
                )
            }
        }

        // 3. Settings-level scheduled target window
        val windowTargetId = settings.scheduledTargetThemeId
        if (!windowTargetId.isNullOrBlank()) {
            val startsOk = settings.activationAt == null || nowMillis >= settings.activationAt
            val endsOk = settings.expirationAt == null || nowMillis <= settings.expirationAt
            if (startsOk && endsOk) {
                val windowTheme = catalogById[windowTargetId] ?: BuiltInThemesCatalog.findBuiltInById(windowTargetId)
                if (windowTheme != null) {
                    return ResolvedThemeResult(
                        theme = windowTheme,
                        source = ThemeResolutionSource.SCHEDULED_WINDOW,
                        expiredScheduleToRestore = expiredScheduleToRestore,
                    )
                }
            }
        }

        // 4. Automatic monthly theme switching
        if (settings.autoMonthlyEnabled) {
            val zone = zoneOrDefault(settings.timezone)
            val currentMonth = Instant.ofEpochMilli(nowMillis).atZone(zone).monthValue
            val monthTheme = monthlyThemes.values.firstOrNull { it.monthNumber == currentMonth }
                ?: BuiltInThemesCatalog.monthlyThemeForMonth(currentMonth)
            val fallbackMonthly = catalogById[settings.defaultMonthlyThemeId]
            return ResolvedThemeResult(
                theme = sanitizeThemeOrNull(monthTheme) ?: fallbackMonthly ?: BuiltInThemesCatalog.DEFAULT_AURA_THEME,
                source = ThemeResolutionSource.AUTO_MONTHLY,
                expiredScheduleToRestore = expiredScheduleToRestore,
            )
        }

        // 5. Fallback to expired schedule restore target or active record or default Aura theme
        val restoreId = expiredScheduleToRestore?.restoreThemeId
        val fallbackTheme = restoreId?.let { catalogById[it] ?: BuiltInThemesCatalog.findBuiltInById(it) }
            ?: catalogById[activeRecord.themeId]
            ?: sanitizeThemeOrNull(activeRecord.snapshot)
            ?: BuiltInThemesCatalog.findBuiltInById(activeRecord.themeId)
            ?: BuiltInThemesCatalog.DEFAULT_AURA_THEME

        return ResolvedThemeResult(
            theme = fallbackTheme,
            source = ThemeResolutionSource.DEFAULT_FALLBACK,
            expiredScheduleToRestore = expiredScheduleToRestore,
        )
    }

    fun pickScheduleWinner(
        activeSchedules: List<ScheduledThemeEntry>,
        strategy: FestivalPriorityStrategy,
    ): ScheduledThemeEntry = when (strategy) {
        FestivalPriorityStrategy.HIGHER_PRIORITY_FIRST -> activeSchedules.maxWith(
            compareBy<ScheduledThemeEntry> { it.manualActivated }
                .thenBy { it.priority }
                .thenBy { it.startAt }
                .thenBy { it.createdAt },
        )
        FestivalPriorityStrategy.LATEST_SCHEDULE_WINS -> activeSchedules.maxWith(
            compareBy<ScheduledThemeEntry> { it.manualActivated }
                .thenBy { it.startAt }
                .thenBy { it.createdAt }
                .thenBy { it.priority },
        )
        FestivalPriorityStrategy.SPECIFIC_ORDER -> activeSchedules.maxWith(
            compareBy<ScheduledThemeEntry> { it.manualActivated }
                .thenByDescending { it.createdAt }
                .thenBy { it.priority },
        )
    }

    private fun buildCatalogMap(
        monthlyThemes: Map<String, GlobalThemeConfig>,
        festivalThemes: Map<String, GlobalThemeConfig>,
        customThemes: Map<String, GlobalThemeConfig>,
        snapshot: GlobalThemeConfig?,
    ): Map<String, GlobalThemeConfig> = buildMap {
        BuiltInThemesCatalog.allThemesIncludingDefault.forEach { put(it.id, it) }
        monthlyThemes.forEach { (k, v) -> sanitizeThemeOrNull(v)?.let { put(k, it) } }
        festivalThemes.forEach { (k, v) -> sanitizeThemeOrNull(v)?.let { put(k, it) } }
        customThemes.forEach { (k, v) -> sanitizeThemeOrNull(v)?.let { put(k, it) } }
        sanitizeThemeOrNull(snapshot)?.let { put(it.id, it) }
    }
}
