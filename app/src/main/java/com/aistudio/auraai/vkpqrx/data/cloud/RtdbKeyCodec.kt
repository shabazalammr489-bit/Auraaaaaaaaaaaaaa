package Shabaz.aura.ai.data.cloud

internal object RtdbKeyCodec {
    private const val PREFIX = "__rtdb_b64__"

    fun encode(key: String): String =
        if (key.startsWith(PREFIX) || key.any { it in ".#$[]/" }) {
            PREFIX + java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(key.toByteArray(Charsets.UTF_8))
        } else key

    fun decode(key: String): String =
        if (!key.startsWith(PREFIX)) key else runCatching {
            String(
                java.util.Base64.getUrlDecoder().decode(key.removePrefix(PREFIX)),
                Charsets.UTF_8,
            )
        }.getOrDefault(key)
}
