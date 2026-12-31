package Shabaz.aura.ai.data.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RtdbKeyCodecTest {
    @Test
    fun encodesForbiddenRealtimeDatabaseCharactersAndRoundTripsUtf8() {
        val original = "vendor/model.a#b\$c[d] / λ"
        val encoded = RtdbKeyCodec.encode(original)

        assertTrue(encoded.startsWith("__rtdb_b64__"))
        assertEquals(original, RtdbKeyCodec.decode(encoded))
        assertTrue(encoded.none { it in ".#$[]/" })
    }

    @Test
    fun leavesSafeKeysUnchanged() {
        assertEquals("autoSelect", RtdbKeyCodec.encode("autoSelect"))
        assertEquals("autoSelect", RtdbKeyCodec.decode("autoSelect"))
    }

    @Test
    fun encodesPrefixKeysToAvoidDecodeCollisions() {
        val original = "__rtdb_b64__not-an-encoded-key"
        val encoded = RtdbKeyCodec.encode(original)

        assertNotEquals(original, encoded)
        assertEquals(original, RtdbKeyCodec.decode(encoded))
    }
}
