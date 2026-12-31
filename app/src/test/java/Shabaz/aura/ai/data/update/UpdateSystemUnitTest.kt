package Shabaz.aura.ai.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSystemUnitTest {

    private val validSha = "a".repeat(64)
    private val validCert = "b".repeat(64)
    private val validStoragePath = "app_releases/v45_1735520000000/aura-v4.6-45.apk"
    private val validDownloadUrl =
        "https://firebasestorage.googleapis.com/v0/b/aura-app.appspot.com/o/app_releases%2Fv45.apk?alt=media"

    private fun sampleRelease(
        versionCode: Long = 45L,
        mandatory: Boolean = false,
        minSupportedVersionCode: Long = 0L,
        enabled: Boolean = true,
        packageName: String = UpdateInstallPolicy.EXPECTED_PACKAGE_ID,
    ) = AppUpdateRelease(
        id = "v45_1735520000000",
        versionCode = versionCode,
        versionName = "4.6",
        changelog = "- Firebase APK updater\n- Security hardening",
        packageName = packageName,
        sha256 = validSha,
        signingCertSha256 = validCert,
        sizeBytes = 24_000_000L,
        minSdkVersion = 26,
        supportedAbis = listOf("arm64-v8a"),
        storagePath = validStoragePath,
        downloadUrl = validDownloadUrl,
        mandatory = mandatory,
        minSupportedVersionCode = minSupportedVersionCode,
        enabled = enabled,
        publishedAt = 1_735_520_000_000L,
        publishedBy = "mrshabazalam123@gmail.com",
    )

    @Test
    fun `codec round-trips valid RTDB release and rejects invalid payloads`() {
        val release = sampleRelease(mandatory = true, minSupportedVersionCode = 40L)
        val map = AppUpdateCodec.toRtdbMap(release, useServerTimestamp = false)
        val parsed = AppUpdateCodec.fromMap(release.id, map)

        assertNotNull(parsed)
        assertEquals(45L, parsed!!.versionCode)
        assertEquals("4.6", parsed.versionName)
        assertTrue(parsed.mandatory)
        assertEquals(40L, parsed.minSupportedVersionCode)
        assertEquals(validSha, parsed.sha256)
        assertEquals(validCert, parsed.signingCertSha256)

        // Rejects bad SHA-256
        assertNull(AppUpdateCodec.fromMap(release.id, map + ("sha256" to "short")))
        // Rejects traversal or non-app_releases storage paths
        assertNull(AppUpdateCodec.fromMap(release.id, map + ("storagePath" to "app_releases/../evil.apk")))
        assertNull(AppUpdateCodec.fromMap(release.id, map + ("storagePath" to "other_bucket/evil.apk")))
        // Rejects untrusted non-Firebase download URLs
        assertNull(AppUpdateCodec.fromMap(release.id, map + ("downloadUrl" to "https://evil.example.com/aura.apk")))
        assertNull(AppUpdateCodec.fromMap(release.id, map + ("downloadUrl" to "http://firebasestorage.googleapis.com/a.apk")))
        // Rejects oversized APKs
        assertNull(AppUpdateCodec.fromMap(release.id, map + ("sizeBytes" to (UpdateInstallPolicy.MAX_APK_BYTES + 1L))))
    }

    @Test
    fun `update availability and mandatory enforcement work for versionCode and minSupported`() {
        val optionalRelease = sampleRelease(versionCode = 45L, mandatory = false, minSupportedVersionCode = 42L)
        assertTrue(UpdateInstallPolicy.isUpdateAvailable(44L, optionalRelease))
        assertFalse(UpdateInstallPolicy.isUpdateAvailable(45L, optionalRelease))
        assertFalse(UpdateInstallPolicy.isUpdateAvailable(46L, optionalRelease))

        // Build 44 >= minSupported 42 -> optional
        assertFalse(UpdateInstallPolicy.isUpdateMandatory(44L, optionalRelease))
        // Build 41 < minSupported 42 -> forced mandatory
        assertTrue(UpdateInstallPolicy.isUpdateMandatory(41L, optionalRelease))

        // Explicitly mandatory flag forces even build 44
        val forced = sampleRelease(versionCode = 45L, mandatory = true)
        assertTrue(UpdateInstallPolicy.isUpdateMandatory(44L, forced))

        // Disabled release never prompts as available or mandatory
        val disabled = sampleRelease(versionCode = 45L, mandatory = true, enabled = false)
        assertFalse(UpdateInstallPolicy.isUpdateAvailable(44L, disabled))
        assertFalse(UpdateInstallPolicy.isUpdateMandatory(44L, disabled))
    }

    @Test
    fun `verifyDownloadedRelease validates sha256, package id, versionCode, and signing certificate`() {
        val release = sampleRelease(versionCode = 45L)
        val ok = UpdateInstallPolicy.verifyDownloadedRelease(
            installedPackage = "shabaz.aura.com",
            installedVersion = 44L,
            currentSigners = setOf(validCert),
            candidatePackage = "shabaz.aura.com",
            candidateVersion = 45L,
            candidateSigners = setOf(validCert),
            candidateHistory = setOf(validCert),
            downloadedSha256 = validSha.uppercase(),
            release = release,
        )
        assertTrue(ok.isSuccess)

        // Wrong SHA-256
        assertTrue(
            UpdateInstallPolicy.verifyDownloadedRelease(
                installedPackage = "shabaz.aura.com",
                installedVersion = 44L,
                currentSigners = setOf(validCert),
                candidatePackage = "shabaz.aura.com",
                candidateVersion = 45L,
                candidateSigners = setOf(validCert),
                candidateHistory = setOf(validCert),
                downloadedSha256 = "f".repeat(64),
                release = release,
            ).isFailure,
        )

        // Wrong package ID
        assertTrue(
            UpdateInstallPolicy.verifyDownloadedRelease(
                installedPackage = "shabaz.aura.com",
                installedVersion = 44L,
                currentSigners = setOf(validCert),
                candidatePackage = "com.evil.clone",
                candidateVersion = 45L,
                candidateSigners = setOf(validCert),
                candidateHistory = setOf(validCert),
                downloadedSha256 = validSha,
                release = release,
            ).isFailure,
        )

        // Mismatched signing cert
        val otherCert = "c".repeat(64)
        assertTrue(
            UpdateInstallPolicy.verifyDownloadedRelease(
                installedPackage = "shabaz.aura.com",
                installedVersion = 44L,
                currentSigners = setOf(validCert),
                candidatePackage = "shabaz.aura.com",
                candidateVersion = 45L,
                candidateSigners = setOf(otherCert),
                candidateHistory = setOf(otherCert),
                downloadedSha256 = validSha,
                release = release,
            ).isFailure,
        )

        // Downgrade attempt
        assertTrue(
            UpdateInstallPolicy.verifyDownloadedRelease(
                installedPackage = "shabaz.aura.com",
                installedVersion = 45L,
                currentSigners = setOf(validCert),
                candidatePackage = "shabaz.aura.com",
                candidateVersion = 44L,
                candidateSigners = setOf(validCert),
                candidateHistory = setOf(validCert),
                downloadedSha256 = validSha,
                release = release,
            ).isFailure,
        )
    }

    @Test
    fun `abi compatibility allows universal builds and checks supported device abis`() {
        assertTrue(UpdateInstallPolicy.supportsDeviceAbi(emptyList(), listOf("arm64-v8a")))
        assertTrue(UpdateInstallPolicy.supportsDeviceAbi(listOf("arm64-v8a", "armeabi-v7a"), listOf("arm64-v8a")))
        assertFalse(UpdateInstallPolicy.supportsDeviceAbi(listOf("x86_64"), listOf("arm64-v8a")))
    }
}
