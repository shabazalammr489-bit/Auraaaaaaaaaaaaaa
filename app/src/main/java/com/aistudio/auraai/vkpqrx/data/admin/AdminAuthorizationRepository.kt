package Shabaz.aura.ai.data.admin

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import Shabaz.aura.ai.data.cloud.FirebaseContract
import kotlinx.coroutines.tasks.await

data class AdminAccessSnapshot(
    val authorized: Boolean,
    val isOwner: Boolean,
    val uid: String,
    val status: String,
    val displayName: String,
    val email: String,
    val roleId: String,
    val roleName: String,
    val permissions: Set<String>,
    val emergencyLockdown: Boolean,
    val invitationAvailable: Boolean,
)

class AdminAuthorizationRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance(FirebaseContract.FUNCTIONS_REGION),
) {
    suspend fun claimOrVerifyOwner(): Boolean {
        val user = auth.currentUser ?: return false
        val result = call(FirebaseContract.Callables.CLAIM_HEAD_OWNER)
        val isOwner = result["isOwner"] == true && result["uid"] == user.uid
        if (isOwner) user.getIdToken(true).await()
        return isOwner
    }

    suspend fun currentAccess(): AdminAccessSnapshot {
        val result = call(FirebaseContract.Callables.GET_MY_ADMIN_ACCESS)
        return AdminAccessSnapshot(
            authorized = result["authorized"] == true,
            isOwner = result["isOwner"] == true,
            uid = result["uid"] as? String ?: "",
            status = result["status"] as? String ?: "not_admin",
            displayName = result["displayName"] as? String ?: "",
            email = result["email"] as? String ?: "",
            roleId = result["roleId"] as? String ?: "",
            roleName = result["roleName"] as? String ?: "",
            permissions = (result["permissions"] as? List<*>)
                .orEmpty()
                .filterIsInstance<String>()
                .toSet(),
            emergencyLockdown = result["emergencyLockdown"] == true,
            invitationAvailable = result["invitationAvailable"] == true,
        )
    }

    suspend fun consoleSnapshot(
        pageSize: Int = 50,
        adminCursor: String? = null,
    ): Map<*, *> = call(
        FirebaseContract.Callables.GET_ADMIN_CONSOLE_SNAPSHOT,
        buildMap {
            put("pageSize", pageSize)
            adminCursor?.takeIf(String::isNotBlank)?.let { put("adminCursor", it) }
        },
    )

    suspend fun createRole(name: String, description: String, permissions: Set<String>): String {
        val result = call(
            FirebaseContract.Callables.CREATE_ADMIN_ROLE,
            mapOf(
                "name" to name,
                "description" to description,
                "permissions" to permissions.toList(),
            ),
        )
        return result["roleId"] as? String ?: error("The server did not return the new role ID.")
    }

    suspend fun updateRole(
        roleId: String,
        name: String,
        description: String,
        permissions: Set<String>,
        enabled: Boolean,
    ) {
        call(
            FirebaseContract.Callables.UPDATE_ADMIN_ROLE,
            mapOf(
                "roleId" to roleId,
                "name" to name,
                "description" to description,
                "permissions" to permissions.toList(),
                "status" to if (enabled) "active" else "disabled",
            ),
        )
    }

    suspend fun inviteAdmin(
        email: String,
        displayName: String,
        description: String,
        roleId: String,
        expiresAt: Long? = null,
        adminExpiresAt: Long? = null,
    ): String {
        val result = call(
            FirebaseContract.Callables.CREATE_ADMIN_INVITATION,
            buildMap {
                put("email", email)
                put("displayName", displayName)
                put("description", description)
                put("roleId", roleId)
                expiresAt?.let { put("expiresAt", it) }
                adminExpiresAt?.let { put("adminExpiresAt", it) }
            },
        )
        return result["invitationId"] as? String
            ?: error("The server did not return the invitation ID.")
    }

    suspend fun setAdminStatus(adminUid: String, status: String) {
        call(FirebaseContract.Callables.SET_ADMIN_STATUS, mapOf("adminUid" to adminUid, "status" to status))
    }

    suspend fun revokeInvitation(invitationId: String) {
        call(FirebaseContract.Callables.REVOKE_ADMIN_INVITATION, mapOf("invitationId" to invitationId))
    }

    suspend fun updateAdminAssignment(
        adminUid: String,
        roleId: String,
        displayName: String,
        description: String,
        permissionOverrides: Map<String, Boolean>,
        expiresAt: Long? = null,
    ) {
        call(
            FirebaseContract.Callables.UPDATE_ADMIN_ASSIGNMENT,
            mapOf(
                "adminUid" to adminUid,
                "roleId" to roleId,
                "displayName" to displayName,
                "description" to description,
                "permissionOverrides" to permissionOverrides,
                "expiresAt" to expiresAt,
            ),
        )
    }

    suspend fun setApprovalPolicy(adminUid: String, policy: Map<String, Any?>) {
        call(FirebaseContract.Callables.SET_ADMIN_APPROVAL_POLICY, mapOf("adminUid" to adminUid, "policy" to policy))
    }

    suspend fun reviewApproval(requestId: String, decision: String, reason: String) {
        call(
            FirebaseContract.Callables.REVIEW_ADMIN_ACTION,
            mapOf(
                "requestId" to requestId,
                "decision" to decision,
                "reason" to reason,
            ),
        )
    }

    suspend fun setEmergencyLockdown(enabled: Boolean, reason: String) {
        call(FirebaseContract.Callables.SET_EMERGENCY_LOCKDOWN, mapOf("enabled" to enabled, "reason" to reason))
    }

    suspend fun setSecuritySettings(settings: Map<String, Any>) {
        call(FirebaseContract.Callables.SET_ADMIN_SECURITY_SETTINGS, mapOf("settings" to settings))
    }

    suspend fun acceptInvitation() {
        call(FirebaseContract.Callables.ACCEPT_ADMIN_INVITATION)
    }

    suspend fun requestAction(
        actionType: String,
        targetUid: String,
        reason: String,
        idempotencyKey: String,
    ): Map<*, *> {
        val result = call(
            FirebaseContract.Callables.REQUEST_ADMIN_ACTION,
            mapOf(
                "actionType" to actionType,
                "targetUid" to targetUid,
                "reason" to reason,
                "idempotencyKey" to idempotencyKey,
            ),
        )
        return result
    }

    private suspend fun call(
        name: String,
        data: Map<String, Any?> = emptyMap(),
    ): Map<*, *> {
        require(name in FirebaseContract.Callables.ALL) { "Callable $name is not in the Firebase contract." }
        val result = functions.getHttpsCallable(name).call(data).await().getData()
        return result as? Map<*, *>
            ?: error("The Aura admin service returned an invalid response for $name.")
    }
}
