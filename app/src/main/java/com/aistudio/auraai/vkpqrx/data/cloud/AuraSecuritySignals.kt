package Shabaz.aura.ai.data.cloud

import android.content.Context
import java.security.MessageDigest
import java.util.UUID

/**
 * Privacy-preserving app-installation risk helper.
 *
 * Strictly avoids permanent hardware identifiers (no IMEI, MAC, serial, or
 * unrestricted device fingerprints). Instead stores a random, app-scoped
 * installation ID inside private preferences and derives a salted SHA-256
 * pseudonymous hash for rate-limiting and replacement-account risk scoring.
 */
object AuraSecuritySignals {
    private const val PREFS_NAME = "aura_install_signal"
    private const val KEY_INSTALL_ID = "install_uuid_v1"
    private const val SALT = "aura.ai.install.risk.v1"

    fun pseudonymousInstallHash(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawId = prefs.getString(KEY_INSTALL_ID, null)?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString().also { generated ->
                prefs.edit().putString(KEY_INSTALL_ID, generated).apply()
            }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$SALT:$rawId".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}
