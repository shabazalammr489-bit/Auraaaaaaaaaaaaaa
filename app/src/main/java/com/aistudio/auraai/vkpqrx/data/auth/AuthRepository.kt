package Shabaz.aura.ai.data.auth

import android.content.Context
import android.util.Log
import Shabaz.aura.ai.data.cloud.AuraCloudRepository
import Shabaz.aura.ai.data.db.AppDatabase
import Shabaz.aura.ai.data.db.AppUserEntity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await

const val ADMIN_EMAIL = "mrshabazalam123@gmail.com"

class AuthRepository(private val context: Context, private val db: AppDatabase) {
    val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance()
    private val cloud = AuraCloudRepository()
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _currentUser = MutableStateFlow<AppUserEntity?>(null)
    val currentUser: StateFlow<AppUserEntity?> = _currentUser.asStateFlow()
    private val _isOwner = MutableStateFlow(false)
    val isOwner: StateFlow<Boolean> = _isOwner.asStateFlow()
    val isAdmin: Boolean get() = _isOwner.value

    /** Publishes the local account immediately; cloud refresh never blocks app navigation. */
    suspend fun loadCurrentUser() {
        val fu = firebaseAuth.currentUser
        if (fu == null) {
            _isOwner.value = false
            _currentUser.value = null
            return
        }
        val isOwner = fu.email.equals(ADMIN_EMAIL, ignoreCase = true) && fu.isEmailVerified
        _isOwner.value = isOwner
        val existing = db.dao().getAppUser(fu.uid)
        val entity = AppUserEntity(
            userId = fu.uid,
            email = fu.email ?: existing?.email,
            displayName = fu.displayName ?: existing?.displayName,
            photoUrl = fu.photoUrl?.toString() ?: existing?.photoUrl,
            role = if (isOwner) "admin" else existing?.role?.takeUnless { it.equals("admin", true) } ?: "user",
            status = existing?.status ?: "active",
            dailyLimitTokens = existing?.dailyLimitTokens,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            lastSignInAt = System.currentTimeMillis(),
        )
        db.dao().upsertAppUser(entity)
        _currentUser.value = entity
        refreshScope.launch { refreshOwnerIdentity() }
        refreshScope.launch { refreshProfileFromCloud(fu.uid, fu.email, fu.displayName, fu.photoUrl?.toString(), existing) }
    }

    /**
     * Signs in with a Google ID token, publishes the local profile, then syncs it to Realtime Database.
     * Frozen accounts can sign in to see the admin-provided restriction message,
     * but the chat request gate prevents them from using AI.
     */
    suspend fun signInWithGoogleIdToken(idToken: String): AppUserEntity {
        require(idToken.isNotBlank()) { "Google sign-in did not return an ID token. Try again." }
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val fu = firebaseAuth.signInWithCredential(credential).await().user
            ?: error("Google sign-in succeeded but Firebase returned no user. Try again.")
        val isOwner = fu.email.equals(ADMIN_EMAIL, ignoreCase = true) && fu.isEmailVerified
        _isOwner.value = isOwner
        val existing = db.dao().getAppUser(fu.uid)
        val cloudState = withTimeoutOrNull(4_000) {
            coroutineScope {
                val remote = async {
                    try { cloud.profile(fu.uid) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) {
                        Log.w("AuraAuth", "Could not load the cloud profile after Firebase sign-in.", e)
                        null
                    }
                }
                val platform = async {
                    try { cloud.platformSettings() }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) {
                        Log.w("AuraAuth", "Could not load registration settings after Firebase sign-in.", e)
                        null
                    }
                }
                remote.await() to platform.await()
            }
        }
        if (cloudState == null) Log.w("AuraAuth", "Cloud account checks timed out after Google sign-in; continuing with the local account.")
        val (remote, platform) = cloudState ?: (null to null)
        if (remote == null && existing == null && platform?.registrationEnabled == false) {
            firebaseAuth.signOut()
            error("New account registration is currently closed. Please contact support.")
        }
        val entity = AppUserEntity(
            userId = fu.uid,
            email = fu.email,
            displayName = fu.displayName,
            photoUrl = fu.photoUrl?.toString(),
            role = if (isOwner) "admin" else ((remote?.role ?: existing?.role ?: "user").takeUnless { it.equals("admin", true) } ?: "user"),
            status = remote?.status ?: existing?.status ?: "active",
            dailyLimitTokens = remote?.dailyLimitTokens ?: existing?.dailyLimitTokens,
            createdAt = existing?.createdAt ?: remote?.createdAt ?: System.currentTimeMillis(),
            lastSignInAt = System.currentTimeMillis(),
        )
        db.dao().upsertAppUser(entity)
        val saved = db.dao().getAppUser(fu.uid)
            ?: error("Signed-in account was not saved locally. Please try again.")
        _currentUser.value = saved
        refreshScope.launch {
            try {
                withTimeout(4_000) {
                    cloud.syncUserProfile(fu.uid, fu.email, fu.displayName, fu.photoUrl?.toString())
                }
                refreshOwnerIdentity()
                val installHash = Shabaz.aura.ai.data.cloud.AuraSecuritySignals.pseudonymousInstallHash(context)
                Shabaz.aura.ai.data.cloud.AuraTokenCloudRepository().recordInstallRiskSignal(fu.uid, installHash)
            } catch (e: TimeoutCancellationException) {
                Log.w("AuraAuth", "Cloud profile sync timed out after Google sign-in.", e)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AuraAuth", "Could not create or refresh the cloud profile after Firebase sign-in.", e)
            }
        }
        return saved
    }

    private suspend fun refreshProfileFromCloud(
        uid: String,
        email: String?,
        displayName: String?,
        photoUrl: String?,
        existing: AppUserEntity?,
    ) {
        val remote = try {
            withTimeout(4_000) { cloud.profile(uid) }
        } catch (e: TimeoutCancellationException) {
            Log.w("AuraAuth", "Cloud profile lookup timed out during startup.", e)
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AuraAuth", "Could not refresh the cloud profile during startup.", e)
            null
        }
        if (remote != null) {
            val cached = db.dao().getAppUser(uid) ?: existing
            val updated = AppUserEntity(
                userId = uid,
                email = email ?: cached?.email,
                displayName = displayName ?: cached?.displayName,
                photoUrl = photoUrl ?: cached?.photoUrl,
                role = if (_isOwner.value) "admin" else remote.role.takeUnless { it.equals("admin", true) } ?: "user",
                status = remote.status,
                dailyLimitTokens = remote.dailyLimitTokens,
                createdAt = cached?.createdAt ?: remote.createdAt,
                lastSignInAt = cached?.lastSignInAt ?: System.currentTimeMillis(),
            )
            db.dao().upsertAppUser(updated)
            if (firebaseAuth.currentUser?.uid == uid) _currentUser.value = updated
        }
        try {
            withTimeout(4_000) { cloud.syncUserProfile(uid, email, displayName, photoUrl) }
        } catch (e: TimeoutCancellationException) {
            Log.w("AuraAuth", "Cloud profile sync timed out during startup.", e)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AuraAuth", "Could not sync the cloud profile during startup.", e)
        }
    }

    fun signOut() {
        firebaseAuth.signOut()
        _isOwner.value = false
        _currentUser.value = null
    }

    suspend fun refreshOwnerIdentity(): Boolean {
        val firebaseUser = firebaseAuth.currentUser ?: run {
            _isOwner.value = false
            return false
        }
        val owner = firebaseUser.email.equals(ADMIN_EMAIL, ignoreCase = true) && firebaseUser.isEmailVerified
        _isOwner.value = owner
        val local = db.dao().getAppUser(firebaseUser.uid)
        if (local != null && local.role != if (owner) "admin" else "user") {
            val updated = local.copy(role = if (owner) "admin" else "user")
            db.dao().upsertAppUser(updated)
            if (firebaseAuth.currentUser?.uid == firebaseUser.uid) _currentUser.value = updated
        }
        return owner
    }

    suspend fun requireOwnerIdentity(): String {
        val firebaseUser = firebaseAuth.currentUser ?: error("Sign in with the Head Owner account first.")
        require(firebaseUser.email.equals(ADMIN_EMAIL, ignoreCase = true) && firebaseUser.isEmailVerified) {
            "Sign in with the verified Aura Head Owner account."
        }
        return firebaseUser.email ?: ADMIN_EMAIL
    }
}
