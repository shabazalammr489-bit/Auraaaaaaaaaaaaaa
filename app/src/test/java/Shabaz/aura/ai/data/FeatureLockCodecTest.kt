package Shabaz.aura.ai.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureLockCodecTest {

    @Test
    fun parseLegacyBoolean() {
        val locked = FeatureLockCodec.parseEntry(true)
        assertNotNull(locked)
        assertTrue(locked!!.locked)
        assertEquals(FeatureLockReason.UNAVAILABLE, locked.reason)
        assertEquals(FeatureLockReason.UNAVAILABLE.defaultMessage, locked.resolvedMessage())

        val open = FeatureLockCodec.parseEntry(false)
        assertNotNull(open)
        assertFalse(open!!.locked)
    }

    @Test
    fun parseStructuredEntryWithCustomMessage() {
        val raw = mapOf(
            "locked" to true,
            "reason" to "maintenance",
            "message" to "  Upgrading servers until 18:00 UTC.  ",
            "updatedAt" to 1_700_000_000_000L,
            "updatedBy" to "mrshabazalam123@gmail.com",
        )
        val entry = FeatureLockCodec.parseEntry(raw)
        assertNotNull(entry)
        assertTrue(entry!!.locked)
        assertEquals(FeatureLockReason.MAINTENANCE, entry.reason)
        assertEquals("Under Maintenance", entry.resolvedTitle())
        assertEquals("Upgrading servers until 18:00 UTC.", entry.resolvedMessage())
        assertEquals(1_700_000_000_000L, entry.updatedAt)
        assertEquals("mrshabazalam123@gmail.com", entry.updatedBy)
    }

    @Test
    fun parseInvalidEntryReturnsNull() {
        assertNull(FeatureLockCodec.parseEntry("locked"))
        assertNull(FeatureLockCodec.parseEntry(mapOf("reason" to "maintenance")))
    }

    @Test
    fun mergePrefersNewerTimestampAndRtdbOnTie() {
        val oldRt = FeatureLockEntry(locked = false, reason = FeatureLockReason.UNAVAILABLE, updatedAt = 100L)
        val newerFs = FeatureLockEntry(locked = true, reason = FeatureLockReason.RESTRICTED, updatedAt = 200L)
        val merged1 = FeatureLockCodec.mergeEntries(
            existingEntries = mapOf("github" to newerFs),
            liveEntries = mapOf("github" to oldRt),
        )
        assertTrue(merged1["github"]!!.locked)
        assertEquals(FeatureLockReason.RESTRICTED, merged1["github"]!!.reason)

        val tieRt = FeatureLockEntry(locked = true, reason = FeatureLockReason.DEVELOPMENT, updatedAt = 200L)
        val merged2 = FeatureLockCodec.mergeEntries(
            existingEntries = mapOf("github" to newerFs),
            liveEntries = mapOf("github" to tieRt),
        )
        assertEquals(FeatureLockReason.DEVELOPMENT, merged2["github"]!!.reason)
    }

    @Test
    fun canAccessRespectsLocksAndFailClosedOnUnknown() {
        val entries = mapOf(
            FeatureId.GITHUB.key to FeatureLockEntry(locked = true, reason = FeatureLockReason.MAINTENANCE),
            FeatureId.LEARN.key to FeatureLockEntry(locked = false),
        )
        assertFalse(FeatureLockCodec.canAccess(FeatureId.GITHUB.key, entries))
        assertTrue(FeatureLockCodec.canAccess(FeatureId.LEARN.key, entries))
        assertTrue(FeatureLockCodec.canAccess(FeatureId.ABOUT.key, entries, failClosedOnUnknown = true))
        assertFalse(FeatureLockCodec.canAccess("unknown_unregistered_feature", entries, failClosedOnUnknown = true))
    }

    @Test
    fun sanitizeMessageTrimsAndTruncates() {
        val longMsg = "a".repeat(600)
        assertEquals(FeatureLockCodec.MAX_CUSTOM_MESSAGE_LENGTH, FeatureLockCodec.sanitizeMessage(longMsg).length)
    }

    @Test
    fun unknownReasonFallsBackToUnavailable() {
        assertEquals(FeatureLockReason.UNAVAILABLE, FeatureLockReason.fromKey("something_else"))
        assertEquals(FeatureLockReason.DEVELOPMENT, FeatureLockReason.fromKey(" DEVELOPMENT "))
    }

    @Test
    fun allFeatureIdsHaveUniqueKeys() {
        val keys = FeatureId.all.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }
}
