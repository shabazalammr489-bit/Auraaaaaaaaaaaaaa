package Shabaz.aura.ai.data.theme

import kotlinx.serialization.Serializable

@Serializable
enum class GlobalThemeCategory {
    DEFAULT,
    MONTHLY,
    FESTIVAL,
    CUSTOM,
}

@Serializable
enum class GlobalThemeCardStyle {
    FLAT,
    ELEVATED,
    OUTLINED,
    GLASS,
}

@Serializable
enum class GlobalThemeArtworkStyle {
    NONE,
    AURORA_MESH,
    SNOWFALL,
    BLOSSOM,
    LANTERN_GLOW,
    CONFETTI,
    FIREWORKS,
    TRI_COLOR,
    RANGOLI,
    HEARTS,
    WAVES,
    AUTUMN_LEAVES,
    STARLIGHT,
}

@Serializable
enum class FestivalPriorityStrategy {
    HIGHER_PRIORITY_FIRST,
    LATEST_SCHEDULE_WINS,
    SPECIFIC_ORDER,
}

@Serializable
enum class ThemeResolutionSource {
    MANUAL_OVERRIDE,
    SCHEDULED_FESTIVAL,
    SCHEDULED_WINDOW,
    AUTO_MONTHLY,
    DEFAULT_FALLBACK,
}

/**
 * Full semantic palette for either Light or Dark mode inside a [GlobalThemeConfig].
 * Stored as `#RRGGBB` or `#AARRGGBB` HEX strings so configurations remain human-readable
 * in Firebase RTDB, Theme History, and the Super Admin HEX editor.
 */
@Serializable
data class GlobalThemeColorSet(
    val primaryHex: String,
    val secondaryHex: String,
    val accentHex: String,
    val backgroundHex: String,
    val secondaryBackgroundHex: String,
    val surfaceHex: String,
    val cardSurfaceHex: String,
    val textPrimaryHex: String,
    val textSecondaryHex: String,
    val buttonBackgroundHex: String,
    val buttonTextHex: String,
    val borderHex: String,
    val userBubbleHex: String,
    val userBubbleBorderHex: String,
    val assistantSurfaceHex: String,
    val navigationBackgroundHex: String,
    val navigationSelectedHex: String,
    val inputBackgroundHex: String,
    val inputTextHex: String,
    val gradientStartHex: String,
    val gradientEndHex: String,
)

@Serializable
data class GlobalThemeStyling(
    val cornerRadiusDp: Float = 16f,
    val cardElevationDp: Float = 2f,
    val cardBorderWidthDp: Float = 1f,
    val cardStyle: GlobalThemeCardStyle = GlobalThemeCardStyle.ELEVATED,
    val artworkStyle: GlobalThemeArtworkStyle = GlobalThemeArtworkStyle.AURORA_MESH,
    val gradientEnabled: Boolean = true,
    val gradientAngleDeg: Float = 135f,
    val decorativeIntensity: Float = 0.55f,
    val decorativeLabel: String = "",
)

@Serializable
data class GlobalThemeConfig(
    val id: String,
    val name: String,
    val category: GlobalThemeCategory,
    val description: String = "",
    val monthNumber: Int? = null,
    val festivalDefaultMonth: Int? = null,
    val festivalDefaultDay: Int? = null,
    val festivalStartEpochMs: Long? = null,
    val festivalEndEpochMs: Long? = null,
    val lightColors: GlobalThemeColorSet,
    val darkColors: GlobalThemeColorSet,
    val styling: GlobalThemeStyling = GlobalThemeStyling(),
    val version: Int = 1,
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
    val isCustomSaved: Boolean = false,
)

@Serializable
data class ActiveThemeRecord(
    val themeId: String = DEFAULT_THEME_ID,
    val themeType: String = "default",
    val themeVersion: Int = 1,
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
    val previousThemeId: String = DEFAULT_THEME_ID,
    val snapshot: GlobalThemeConfig? = null,
)

@Serializable
data class GlobalThemeSettings(
    val autoMonthlyEnabled: Boolean = false,
    val manualOverride: Boolean = false,
    val defaultMonthlyThemeId: String = "january",
    val festivalPriority: String = FestivalPriorityStrategy.HIGHER_PRIORITY_FIRST.name,
    val timezone: String = "Asia/Kolkata",
    val activationAt: Long? = null,
    val expirationAt: Long? = null,
    val scheduledTargetThemeId: String? = null,
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
) {
    fun priorityStrategy(): FestivalPriorityStrategy =
        FestivalPriorityStrategy.entries.firstOrNull { it.name == festivalPriority }
            ?: FestivalPriorityStrategy.HIGHER_PRIORITY_FIRST
}

@Serializable
data class ScheduledThemeEntry(
    val id: String,
    val festivalName: String,
    val themeId: String,
    val startAt: Long,
    val endAt: Long,
    val priority: Int = 10,
    val autoActivate: Boolean = true,
    val autoRestorePrevious: Boolean = true,
    val restoreThemeId: String? = null,
    val manualActivated: Boolean = false,
    val cancelled: Boolean = false,
    val createdAt: Long = 0L,
    val createdBy: String = "",
)

@Serializable
data class ThemeHistoryEntry(
    val id: String,
    val previousThemeId: String,
    val previousThemeName: String,
    val newThemeId: String,
    val newThemeName: String,
    val themeCategory: String,
    val adminEmail: String,
    val timestamp: Long,
    val configVersion: Int,
    val status: String,
    val themeSnapshot: GlobalThemeConfig? = null,
)

@Serializable
data class GlobalThemeCachedBundle(
    val activeRecord: ActiveThemeRecord = ActiveThemeRecord(),
    val settings: GlobalThemeSettings = GlobalThemeSettings(),
    val monthlyThemes: Map<String, GlobalThemeConfig> = emptyMap(),
    val festivalThemes: Map<String, GlobalThemeConfig> = emptyMap(),
    val customThemes: Map<String, GlobalThemeConfig> = emptyMap(),
    val schedules: Map<String, ScheduledThemeEntry> = emptyMap(),
    val history: List<ThemeHistoryEntry> = emptyList(),
)

data class ResolvedThemeResult(
    val theme: GlobalThemeConfig,
    val source: ThemeResolutionSource,
    val activeSchedule: ScheduledThemeEntry? = null,
    val expiredScheduleToRestore: ScheduledThemeEntry? = null,
)

const val DEFAULT_THEME_ID = "aura_default"
