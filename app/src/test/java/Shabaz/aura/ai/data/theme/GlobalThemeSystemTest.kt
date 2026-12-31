package Shabaz.aura.ai.data.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class GlobalThemeSystemTest {

    @Test
    fun `catalog contains 12 distinct monthly themes and 12 distinct festival themes with valid contrast`() {
        assertEquals(12, BuiltInThemesCatalog.monthlyThemes.size)
        assertEquals(12, BuiltInThemesCatalog.festivalThemes.size)
        assertEquals(24, BuiltInThemesCatalog.allBuiltInThemes.size)

        val ids = BuiltInThemesCatalog.allThemesIncludingDefault.map { it.id }
        assertEquals("All built-in theme IDs must be unique", ids.size, ids.toSet().size)

        val monthsCovered = BuiltInThemesCatalog.monthlyThemes.mapNotNull { it.monthNumber }.toSet()
        assertEquals((1..12).toSet(), monthsCovered)

        BuiltInThemesCatalog.allThemesIncludingDefault.forEach { theme ->
            val errors = ThemeResolutionEngine.validateThemeConfig(theme)
            assertTrue("Theme ${theme.id} failed validation: $errors", errors.isEmpty())
        }
    }

    @Test
    fun `validation catches invalid hex colors, bad corner radius, and inverted festival dates`() {
        val base = BuiltInThemesCatalog.festivalThemes.first()
        val invalid = base.copy(
            name = "",
            festivalStartEpochMs = 2000L,
            festivalEndEpochMs = 1000L,
            lightColors = base.lightColors.copy(primaryHex = "NOT_HEX"),
            styling = base.styling.copy(cornerRadiusDp = 99f),
        )
        val errors = ThemeResolutionEngine.validateThemeConfig(invalid)
        assertTrue(errors.any { it.contains("name") })
        assertTrue(errors.any { it.contains("end date") })
        assertTrue(errors.any { it.contains("lightColors.primary") })
        assertTrue(errors.any { it.contains("Corner radius") })
    }

    @Test
    fun `auto monthly theme switches by configured timezone and never overrides active manual override`() {
        val monthlyMap = BuiltInThemesCatalog.monthlyThemes.associateBy { it.id }
        val festivalMap = BuiltInThemesCatalog.festivalThemes.associateBy { it.id }

        // 2026-01-31 20:00 UTC is still January in UTC, but February 1 01:30 in Asia/Kolkata (+05:30)
        val boundaryUtc = Instant.parse("2026-01-31T20:00:00Z").toEpochMilli()

        val utcResult = ThemeResolutionEngine.resolveEffectiveTheme(
            nowMillis = boundaryUtc,
            activeRecord = ActiveThemeRecord(),
            settings = GlobalThemeSettings(autoMonthlyEnabled = true, manualOverride = false, timezone = "UTC"),
            monthlyThemes = monthlyMap,
            festivalThemes = festivalMap,
        )
        assertEquals("january", utcResult.theme.id)
        assertEquals(ThemeResolutionSource.AUTO_MONTHLY, utcResult.source)

        val istResult = ThemeResolutionEngine.resolveEffectiveTheme(
            nowMillis = boundaryUtc,
            activeRecord = ActiveThemeRecord(),
            settings = GlobalThemeSettings(autoMonthlyEnabled = true, manualOverride = false, timezone = "Asia/Kolkata"),
            monthlyThemes = monthlyMap,
            festivalThemes = festivalMap,
        )
        assertEquals("february", istResult.theme.id)
        assertEquals(ThemeResolutionSource.AUTO_MONTHLY, istResult.source)

        // Manual override active -> auto-monthly must NOT replace manual theme
        val manualResult = ThemeResolutionEngine.resolveEffectiveTheme(
            nowMillis = boundaryUtc,
            activeRecord = ActiveThemeRecord(themeId = "diwali", snapshot = festivalMap["diwali"]),
            settings = GlobalThemeSettings(autoMonthlyEnabled = true, manualOverride = true, timezone = "Asia/Kolkata"),
            monthlyThemes = monthlyMap,
            festivalThemes = festivalMap,
        )
        assertEquals("diwali", manualResult.theme.id)
        assertEquals(ThemeResolutionSource.MANUAL_OVERRIDE, manualResult.source)
    }

    @Test
    fun `festival scheduling activates in window, resolves overlaps by priority, and restores after expiration`() {
        val monthlyMap = BuiltInThemesCatalog.monthlyThemes.associateBy { it.id }
        val festivalMap = BuiltInThemesCatalog.festivalThemes.associateBy { it.id }

        val tStart = 1_760_000_000_000L
        val tEnd = tStart + 86_400_000L

        val lowPriority = ScheduledThemeEntry(
            id = "s_navratri",
            festivalName = "Navratri",
            themeId = "navratri",
            startAt = tStart,
            endAt = tEnd,
            priority = 10,
            autoActivate = true,
            autoRestorePrevious = true,
            restoreThemeId = "october",
            createdAt = 100L,
        )
        val highPriority = ScheduledThemeEntry(
            id = "s_diwali",
            festivalName = "Diwali Special",
            themeId = "diwali",
            startAt = tStart + 10_000L,
            endAt = tEnd - 10_000L,
            priority = 50,
            autoActivate = true,
            autoRestorePrevious = true,
            restoreThemeId = "october",
            createdAt = 200L,
        )

        // Before window -> falls back to active record ("october")
        val before = ThemeResolutionEngine.resolveEffectiveTheme(
            nowMillis = tStart - 5000L,
            activeRecord = ActiveThemeRecord(themeId = "october"),
            settings = GlobalThemeSettings(manualOverride = true),
            monthlyThemes = monthlyMap,
            festivalThemes = festivalMap,
            schedules = listOf(lowPriority, highPriority),
        )
        assertEquals("october", before.theme.id)

        // Overlapping window -> HIGHER_PRIORITY_FIRST picks highPriority ("diwali")
        val duringOverlap = ThemeResolutionEngine.resolveEffectiveTheme(
            nowMillis = tStart + 20_000L,
            activeRecord = ActiveThemeRecord(themeId = "october"),
            settings = GlobalThemeSettings(
                manualOverride = true,
                festivalPriority = FestivalPriorityStrategy.HIGHER_PRIORITY_FIRST.name,
            ),
            monthlyThemes = monthlyMap,
            festivalThemes = festivalMap,
            schedules = listOf(lowPriority, highPriority),
        )
        assertEquals("diwali", duringOverlap.theme.id)
        assertEquals(ThemeResolutionSource.SCHEDULED_FESTIVAL, duringOverlap.source)
        assertEquals("s_diwali", duringOverlap.activeSchedule?.id)

        // After all schedules end -> restores previous theme automatically when manualOverride is off
        val afterAll = ThemeResolutionEngine.resolveEffectiveTheme(
            nowMillis = tEnd + 50_000L,
            activeRecord = ActiveThemeRecord(themeId = "navratri"),
            settings = GlobalThemeSettings(manualOverride = false, autoMonthlyEnabled = false),
            monthlyThemes = monthlyMap,
            festivalThemes = festivalMap,
            schedules = listOf(lowPriority, highPriority),
        )
        assertEquals("october", afterAll.theme.id)
        assertNotNull(afterAll.expiredScheduleToRestore)

        // Cancelled schedule is ignored even inside window
        val cancelled = ThemeResolutionEngine.resolveEffectiveTheme(
            nowMillis = tStart + 20_000L,
            activeRecord = ActiveThemeRecord(themeId = "october"),
            settings = GlobalThemeSettings(manualOverride = true),
            monthlyThemes = monthlyMap,
            festivalThemes = festivalMap,
            schedules = listOf(highPriority.copy(cancelled = true)),
        )
        assertEquals("october", cancelled.theme.id)
        assertNull(cancelled.activeSchedule)
    }

    @Test
    fun `codec round-trips theme config, active record, schedule, history, and offline bundle`() {
        val pongal = BuiltInThemesCatalog.festivalThemes.first { it.id == "pongal" }
            .copy(name = "Thai Pongal Edited", version = 4, updatedAt = 123456L, updatedBy = "mrshabazalam123@gmail.com")

        val rtdbThemeMap = GlobalThemeCodec.themeToMap(pongal)
        val decodedTheme = GlobalThemeCodec.themeFromMap("pongal", rtdbThemeMap)
        assertEquals(pongal, decodedTheme)

        val active = ActiveThemeRecord(
            themeId = pongal.id,
            themeType = "festival",
            themeVersion = 4,
            updatedAt = 123456L,
            updatedBy = "mrshabazalam123@gmail.com",
            previousThemeId = "aura_default",
            snapshot = pongal,
        )
        val decodedActive = GlobalThemeCodec.activeRecordFromMap(GlobalThemeCodec.activeRecordToMap(active))
        assertEquals(active, decodedActive)

        val schedule = ScheduledThemeEntry(
            id = "sched_pongal",
            festivalName = "Pongal",
            themeId = "pongal",
            startAt = 1_768_000_000_000L,
            endAt = 1_768_300_000_000L,
            priority = 30,
            autoActivate = true,
            autoRestorePrevious = true,
            restoreThemeId = "january",
            createdAt = 1_767_000_000_000L,
            createdBy = "mrshabazalam123@gmail.com",
        )
        assertEquals(schedule, GlobalThemeCodec.scheduleFromMap("sched_pongal", GlobalThemeCodec.scheduleToMap(schedule)))

        val history = ThemeHistoryEntry(
            id = "hist_1",
            previousThemeId = "aura_default",
            previousThemeName = "Aura Classic",
            newThemeId = "pongal",
            newThemeName = "Thai Pongal Edited",
            themeCategory = "FESTIVAL",
            adminEmail = "mrshabazalam123@gmail.com",
            timestamp = 123456L,
            configVersion = 4,
            status = "published",
            themeSnapshot = pongal,
        )
        assertEquals(history, GlobalThemeCodec.historyFromMap("hist_1", GlobalThemeCodec.historyToMap(history)))

        val bundle = GlobalThemeCachedBundle(
            activeRecord = active,
            settings = GlobalThemeSettings(autoMonthlyEnabled = true, manualOverride = true, timezone = "Asia/Kolkata"),
            festivalThemes = mapOf("pongal" to pongal),
            schedules = mapOf(schedule.id to schedule),
            history = listOf(history),
        )
        val cachedDecoded = GlobalThemeCodec.decodeCachedBundle(GlobalThemeCodec.encodeCachedBundle(bundle))
        assertEquals(bundle, cachedDecoded)
    }
}
