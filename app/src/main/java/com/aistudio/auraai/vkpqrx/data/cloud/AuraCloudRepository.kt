package Shabaz.aura.ai.data.cloud

import com.google.firebase.database.ServerValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Realtime Database-backed profile, usage, platform and admin data for Aura AI.
 *
 * Every number shown in the admin panel comes from a database read here. When
 * Firebase is unreachable or the rules reject the call the UI shows that error
 * instead of a placeholder number.
 */
class AuraCloudRepository {

    data class UserProfile(
        val uid: String,
        val email: String?,
        val displayName: String?,
        val photoUrl: String?,
        val role: String,
        val status: String,
        val freezeReason: String,
        val aiNotice: String,
        val aiEnabled: Boolean,
        val dailyLimitTokens: Long?,
        val extraDailyTokens: Long,
        val createdAt: Long,
        val lastLoginAt: Long,
        val totalRequests: Long,
        val totalInputTokens: Long,
        val totalOutputTokens: Long,
        val failedRequests: Long,
        val wallet: TokenWallet = TokenWallet(),
        val riskScore: Int = 0,
        val riskFlags: List<String> = emptyList(),
    )

    data class AiAccess(
        val allowed: Boolean,
        val message: String? = null,
        val usedTokens: Long = 0L,
        val limitTokens: Long? = null,
    )

    data class UserControlState(
        val status: String = "active",
        val freezeReason: String = "",
        val aiEnabled: Boolean = true,
        val aiNotice: String = "",
        val adminNotice: String = "",
        val adminNoticeAt: Long = 0L,
        val seenBroadcastKeys: Set<String> = emptySet(),
    )

    data class UsageEvent(
        val id: String,
        val uid: String,
        val email: String?,
        val model: String,
        val provider: String,
        val inputTokens: Long,
        val outputTokens: Long,
        val cachedTokens: Long,
        val cacheWriteTokens: Long,
        val totalTokens: Long,
        val task: String?,
        val status: String,
        val errorType: String?,
        val httpStatus: Int?,
        val durationMs: Long,
        val createdAt: Long,
    )

    data class UsagePeriod(val todayTokens: Long, val monthTokens: Long)

    data class PlatformSettings(
        val maintenanceMode: Boolean = false,
        val registrationEnabled: Boolean = true,
        val aiEnabled: Boolean = true,
        val dailyTokenLimit: Long? = null,
        val freeLimitMessage: String = "Your free daily limit has been used. Please wait for it to reset or contact support.",
        val minAppVersion: String = "4.1",
        val welcomeMessage: String = "",
        val announcementTitle: String = "",
        val announcementBody: String = "",
        val announcementLevel: String = "info",
        val updatedAt: Long = 0L,
        val updatedBy: String = "",
    )

    data class RouterConfig(
        val autoSelect: Boolean = true,
        val autoFallback: Boolean = true,
        val autoRotation: Boolean = true,
        val rateLimitManagement: Boolean = true,
        val providerHealthMonitoring: Boolean = true,
        val maintenanceMode: Boolean = false,
        val disabledModels: Map<String, Boolean> = emptyMap(),
        val disabledProviders: Map<String, Boolean> = emptyMap(),
        val priorities: Map<String, Int> = emptyMap(),
        val preferredModelByTask: Map<String, String> = emptyMap(),
        val updatedAt: Long = 0L,
        val updatedBy: String = "",
    )

    data class Announcement(
        val id: String,
        val title: String,
        val body: String,
        val level: String,
        val published: Boolean,
        val createdAt: Long,
        val isPopup: Boolean = true,
        val ctaLabel: String = "",
        val ctaUrl: String = "",
        val dismissible: Boolean = true,
    )

    data class AuditEntry(
        val id: String,
        val adminEmail: String,
        val action: String,
        val target: String,
        val note: String,
        val success: Boolean,
        val createdAt: Long,
    )

    // ---------------------------------------------------------------- users

    suspend fun syncUserProfile(
        uid: String,
        email: String?,
        displayName: String?,
        photoUrl: String?,
    ) {
        val path = FirebaseContract.Paths.user(uid)
        val snap = AuraRealtimeDatabase.read(path)
        val now = System.currentTimeMillis()
        if (snap == null) {
            AuraRealtimeDatabase.write(
                path,
                mapOf(
                    "uid" to uid,
                    "email" to (email ?: ""),
                    "displayName" to (displayName ?: ""),
                    "photoUrl" to (photoUrl ?: ""),
                    "lastLoginAt" to now,
                    "updatedAt" to ServerValue.TIMESTAMP,
                ),
            )
            runCatching { AuraTokenCloudRepository().ensureWalletAndCheckReset(uid) }
            return
        }
        val patch = linkedMapOf<String, Any>(
            "uid" to uid,
            "email" to (email ?: ""),
            "displayName" to (displayName ?: ""),
            "photoUrl" to (photoUrl ?: ""),
            "lastLoginAt" to now,
            "updatedAt" to ServerValue.TIMESTAMP,
        )
        AuraRealtimeDatabase.write(path, patch)
        runCatching { AuraTokenCloudRepository().ensureWalletAndCheckReset(uid) }
    }

    suspend fun profile(uid: String): UserProfile? =
        AuraRealtimeDatabase.read(FirebaseContract.Paths.user(uid))?.toProfile(uid)

    suspend fun aiAccess(uid: String, nowMillis: Long = System.currentTimeMillis()): AiAccess {
        val user = try {
            AuraRealtimeDatabase.read(FirebaseContract.Paths.user(uid))
        } catch (_: Exception) {
            return AiAccess(false, "Unable to verify your token balance. Please check your internet connection and try again.")
        }
        if (user == null) {
            return AiAccess(false, "Your account profile was not found. Sign out and sign in again.")
        }
        val platform = try {
            AuraRealtimeDatabase.read(FirebaseContract.Paths.adminConfig("platform"))?.toPlatformSettings(PlatformSettings())
                ?: return AiAccess(false, "Unable to verify service availability. Please check your internet connection and try again.")
        } catch (_: Exception) {
            return AiAccess(false, "Unable to verify service availability. Please check your internet connection and try again.")
        }
        val status = user.stringValue("status") ?: "active"
        val freezeReason = user.stringValue("freezeReason").orEmpty().trim()
        val aiNotice = user.stringValue("aiNotice").orEmpty().trim()
        if (status == "frozen" || status == "blocked") {
            val reason = freezeReason.ifBlank { "No reason was provided." }
            return AiAccess(false, "Your account has been blocked by an administrator.\nReason: $reason")
        }
        if (status == "ai_restricted" || !(user.booleanValue("aiEnabled") ?: true)) {
            return AiAccess(false, aiNotice.ifBlank { "AI access has been temporarily restricted for your account by an administrator." })
        }
        if (!platform.aiEnabled || platform.maintenanceMode) {
            return AiAccess(false, platform.freeLimitMessage.ifBlank { "AI is temporarily unavailable. Please try again later." })
        }

        // Enforce 3-bucket wallet (Daily Free 10 Lakh / 24h + Bonus + Paid) using verified server time
        val (wallet, verifiedNowMs) = try {
            AuraTokenCloudRepository().ensureWalletAndCheckResetWithServerTime(uid)
        } catch (_: Exception) {
            return AiAccess(false, "Unable to verify your daily 24-hour token limit. Please check your connection and try again.")
        }
        val effectiveNow = maxOf(verifiedNowMs, nowMillis).takeIf { verifiedNowMs > 0L } ?: verifiedNowMs
        val checkNow = if (verifiedNowMs > 0L) verifiedNowMs else effectiveNow
        val totalAvailable = wallet.totalAvailable(checkNow)
        val cycleUsed = wallet.freeUsedInCycle
        if (totalAvailable <= 0L) {
            val countdown = if (wallet.nextResetAt > checkNow) {
                " Your 10 Lakh daily free tokens reset in ${AuraTokenPolicy.formatCountdown(wallet.nextResetAt, checkNow)}."
            } else {
                ""
            }
            return AiAccess(
                allowed = false,
                message = "Your 24-hour token limit has been reached.$countdown",
                usedTokens = cycleUsed,
                limitTokens = wallet.freeAllowance,
            )
        }
        return AiAccess(true, usedTokens = cycleUsed, limitTokens = wallet.freeAllowance)
    }

    fun userControlFlow(uid: String): Flow<UserControlState> =
        AuraRealtimeDatabase.observe(FirebaseContract.Paths.adminUserControls(uid))
            .map { it?.toUserControlState(UserControlState()) ?: UserControlState() }

    suspend fun markBroadcastSeen(uid: String, key: String) {
        if (uid.isBlank() || key.isBlank()) return
        val safeKey = key.replace(Regex("[^A-Za-z0-9_:-]"), "_").take(120)
        AuraRealtimeDatabase.write(
            FirebaseContract.Paths.adminUserControls(uid) + "/seenBroadcasts",
            mapOf(safeKey to System.currentTimeMillis()),
        )
    }

    suspend fun clearAdminNoticeForUser(uid: String) {
        if (uid.isBlank()) return
        AuraRealtimeDatabase.updateMultiPath(
            mapOf(
                FirebaseContract.Paths.adminUserControls(uid) + "/adminNotice" to null,
                FirebaseContract.Paths.adminUserControls(uid) + "/adminNoticeAt" to null,
            ),
        )
    }

    suspend fun users(limit: Int = 500): List<UserProfile> =
        AuraRealtimeDatabase.read(FirebaseContract.Paths.USERS).orEmpty().mapNotNull { (uid, raw) ->
            raw.asStringMap()?.toProfile(uid)
        }.sortedByDescending { it.createdAt }.take(limit)

    fun usersFlow(limit: Int = 500): Flow<List<UserProfile>> =
        AuraRealtimeDatabase.observe(FirebaseContract.Paths.USERS).map { users ->
            users.orEmpty().mapNotNull { (uid, raw) -> raw.asStringMap()?.toProfile(uid) }
                .sortedByDescending { it.createdAt }.take(limit)
        }

    suspend fun updateUser(
        uid: String,
        patch: Map<String, Any?>,
        adminEmail: String,
        action: String,
        note: String = "",
    ) {
        AuraAdminCallables.call(
            FirebaseContract.Callables.ADMIN_UPDATE_USER,
            mapOf("uid" to uid, "patch" to patch, "action" to action, "note" to note),
        )
    }

    /** Requests a server-authorized account and usage-data deletion. */
    suspend fun deleteUserData(uid: String, adminEmail: String, note: String) {
        AuraAdminCallables.call(FirebaseContract.Callables.ADMIN_DELETE_USER_DATA, mapOf("uid" to uid, "note" to note))
    }

    // ---------------------------------------------------------------- usage

    suspend fun recordUsage(event: UsageEvent, requestId: String? = null) {
        val idempotencyKey = requestId?.takeIf { it.isNotBlank() }
            ?: "${event.uid}_${event.createdAt}_${event.model}"
        val eventId = "evt_" + java.security.MessageDigest.getInstance("SHA-256")
            .digest(idempotencyKey.toByteArray(Charsets.UTF_8))
            .take(32)
            .joinToString("") { "%02x".format(it) }
        val data = linkedMapOf<String, Any>(
            "uid" to event.uid,
            "email" to (event.email ?: ""),
            "model" to event.model,
            "provider" to event.provider,
            "inputTokens" to event.inputTokens,
            "outputTokens" to event.outputTokens,
            "cachedTokens" to event.cachedTokens,
            "cacheWriteTokens" to event.cacheWriteTokens,
            "totalTokens" to event.totalTokens,
            "task" to (event.task ?: ""),
            "status" to event.status,
            "errorType" to (event.errorType ?: ""),
            "httpStatus" to (event.httpStatus ?: 0),
            "durationMs" to event.durationMs,
            "clientCreatedAt" to event.createdAt,
            "createdAt" to ServerValue.TIMESTAMP,
        )
        val totals = linkedMapOf<String, Any>(
            "totalRequests" to 1L,
            "totalInputTokens" to event.inputTokens,
            "totalOutputTokens" to event.outputTokens,
        )
        if (event.status == "failed") {
            totals["failedRequests"] = 1L
        }
        val day = java.time.Instant.ofEpochMilli(event.createdAt)
            .atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()
        val eventRef = AuraRealtimeDatabase.reference("usageEvents/$eventId")
        val transaction = eventRef.runTransaction(object : com.google.firebase.database.Transaction.Handler {
            override fun doTransaction(currentData: com.google.firebase.database.MutableData): com.google.firebase.database.Transaction.Result {
                if (currentData.exists()) return com.google.firebase.database.Transaction.abort()
                currentData.value = data
                return com.google.firebase.database.Transaction.success(currentData)
            }

            override fun onComplete(
                error: com.google.firebase.database.DatabaseError?,
                committed: Boolean,
                currentData: com.google.firebase.database.DataSnapshot?,
            ) = Unit
        }).await()
        if (transaction.committed) {
            incrementCounters(FirebaseContract.Paths.user(event.uid), totals)
            AuraRealtimeDatabase.write(FirebaseContract.Paths.user(event.uid), mapOf("lastUsageAt" to ServerValue.TIMESTAMP))
            incrementCounters(
                FirebaseContract.Paths.dailyUsage(event.uid, day),
                mapOf(
                    "totalTokens" to event.totalTokens,
                    "inputTokens" to event.inputTokens,
                    "outputTokens" to event.outputTokens,
                    "requests" to 1L,
                ),
            )
        }

        // Atomically consume from 3-bucket wallet (Free -> Bonus -> Paid) with idempotency
        val idempotencyKey = requestId?.takeIf { it.isNotBlank() }
            ?: "${event.uid}_${event.createdAt}_${event.model}"
        if (event.totalTokens > 0L && event.status != "failed") {
            AuraTokenCloudRepository().consumeTokensIdempotent(
                requestId = idempotencyKey,
                uid = event.uid,
                totalTokens = event.totalTokens,
                model = event.model,
                provider = event.provider,
                createdAtMs = event.createdAt,
            )
        }
    }

    suspend fun usageForUser(uid: String, limit: Int = 500): List<UsageEvent> =
        AuraRealtimeDatabase.read("usageEvents").orEmpty().mapNotNull { (id, raw) ->
            raw.asStringMap()?.takeIf { it.stringValue("uid") == uid }?.toUsage(id)
        }
            .sortedByDescending { it.createdAt }
            .take(limit)

    suspend fun usagePeriod(
        uid: String,
        today: java.time.LocalDate = java.time.LocalDate.now(java.time.ZoneOffset.UTC),
    ): UsagePeriod {
        val monthStart = today.withDayOfMonth(1).toString()
        val dailyDocs = AuraRealtimeDatabase.read(FirebaseContract.Paths.userUsageRoot(uid)).orEmpty()
            .filterKeys { it >= monthStart && it <= today.toString() }
        return UsagePeriod(
            todayTokens = dailyDocs[today.toString()].asStringMap()?.longValue("totalTokens") ?: 0L,
            monthTokens = dailyDocs.values.sumOf { it.asStringMap()?.longValue("totalTokens") ?: 0L },
        )
    }

    suspend fun usageSince(startMillis: Long, limit: Int = 5000): List<UsageEvent> =
        AuraRealtimeDatabase.read("usageEvents").orEmpty().mapNotNull { (id, raw) ->
            raw.asStringMap()?.toUsage(id)
        }.filter { it.createdAt >= startMillis }.sortedBy { it.createdAt }.take(limit)

    fun usageSinceFlow(startMillis: Long, limit: Int = 5000): Flow<List<UsageEvent>> =
        AuraRealtimeDatabase.observe("usageEvents").map { events ->
            events.orEmpty().mapNotNull { (id, raw) -> raw.asStringMap()?.toUsage(id) }
                .filter { it.createdAt >= startMillis }.sortedBy { it.createdAt }.take(limit)
        }

    suspend fun recentFailures(limit: Int = 200): List<UsageEvent> =
        AuraRealtimeDatabase.read("usageEvents").orEmpty().mapNotNull { (id, raw) ->
            raw.asStringMap()?.takeIf { it.stringValue("status") == "failed" }?.toUsage(id)
        }
            .sortedByDescending { it.createdAt }
            .take(limit)

    fun recentFailuresFlow(limit: Int = 200): Flow<List<UsageEvent>> =
        AuraRealtimeDatabase.observe("usageEvents").map { events ->
            events.orEmpty().mapNotNull { (id, raw) ->
                raw.asStringMap()?.takeIf { it.stringValue("status") == "failed" }?.toUsage(id)
            }.sortedByDescending { it.createdAt }.take(limit)
        }

    private suspend fun incrementCounters(path: String, amounts: Map<String, Any>) {
        for ((key, rawAmount) in amounts) {
            val amount = (rawAmount as Number).toLong()
            AuraRealtimeDatabase.reference("$path/$key")
                .runTransaction(object : com.google.firebase.database.Transaction.Handler {
                    override fun doTransaction(currentData: com.google.firebase.database.MutableData): com.google.firebase.database.Transaction.Result {
                        val current = (currentData.value as? Number)?.toLong() ?: 0L
                        currentData.value = current + amount
                        return com.google.firebase.database.Transaction.success(currentData)
                    }

                    override fun onComplete(
                        error: com.google.firebase.database.DatabaseError?,
                        committed: Boolean,
                        currentData: com.google.firebase.database.DataSnapshot?,
                    ) = Unit
                }).await()
        }
    }

    // ------------------------------------------------------------- settings

    suspend fun platformSettings(): PlatformSettings {
        return AuraRealtimeDatabase.read(FirebaseContract.Paths.adminConfig("platform"))
            ?.toPlatformSettings(PlatformSettings()) ?: PlatformSettings()
    }

    fun platformSettingsFlow(): Flow<PlatformSettings> =
        AuraRealtimeDatabase.observe(FirebaseContract.Paths.adminConfig("platform"))
            .map { it?.toPlatformSettings(PlatformSettings()) ?: PlatformSettings() }

    suspend fun savePlatformSettings(
        patch: Map<String, Any?>,
        adminEmail: String,
    ): PlatformSettings {
        AuraAdminCallables.call(FirebaseContract.Callables.ADMIN_SAVE_PLATFORM_SETTINGS, mapOf("patch" to patch, "adminEmail" to adminEmail))
        return platformSettings()
    }

    suspend fun routerConfig(): RouterConfig {
        return AuraRealtimeDatabase.read(FirebaseContract.Paths.adminConfig("ai"))?.toRouterConfig(RouterConfig()) ?: RouterConfig()
    }

    fun routerConfigFlow(): Flow<RouterConfig> =
        AuraRealtimeDatabase.observe(FirebaseContract.Paths.adminConfig("ai"))
            .map { it?.toRouterConfig(RouterConfig()) ?: RouterConfig() }

    suspend fun saveRouterConfig(
        patch: Map<String, Any>,
        adminEmail: String,
    ): RouterConfig {
        AuraAdminCallables.call(
            FirebaseContract.Callables.ADMIN_SAVE_ROUTER_CONFIG,
            mapOf("patch" to encodeConfigPatch(patch), "adminEmail" to adminEmail),
        )
        return routerConfig()
    }

    // --------------------------------------------------------- announcements

    suspend fun announcements(limit: Int = 100): List<Announcement> =
        AuraRealtimeDatabase.read(FirebaseContract.Paths.ADMIN_ANNOUNCEMENTS).orEmpty()
            .mapNotNull { (id, value) -> value.asStringMap()?.toAnnouncement(id) }
            .sortedByDescending { it.createdAt }.take(limit)

    fun announcementsFlow(limit: Int = 100): Flow<List<Announcement>> =
        AuraRealtimeDatabase.observe(FirebaseContract.Paths.ADMIN_ANNOUNCEMENTS).map { values ->
            values.orEmpty().mapNotNull { (id, value) -> value.asStringMap()?.toAnnouncement(id) }
                .sortedByDescending { it.createdAt }.take(limit)
        }

    suspend fun activeAnnouncement(): Announcement? =
        announcements().firstOrNull { it.published }

    fun activeAnnouncementFlow(): Flow<Announcement?> =
        announcementsFlow().map { items -> items.firstOrNull { it.published } }

    suspend fun saveAnnouncement(
        id: String?,
        title: String,
        body: String,
        level: String,
        published: Boolean,
        adminEmail: String,
        isPopup: Boolean = true,
        ctaLabel: String = "",
        ctaUrl: String = "",
        dismissible: Boolean = true,
    ): Announcement {
        val now = System.currentTimeMillis()
        val announcementId = id ?: java.util.UUID.randomUUID().toString()
        val announcement = Announcement(
            id = announcementId,
            title = title,
            body = body,
            level = level,
            published = published,
            createdAt = now,
            isPopup = isPopup,
            ctaLabel = ctaLabel,
            ctaUrl = ctaUrl,
            dismissible = dismissible,
        )
        AuraAdminCallables.call(
            FirebaseContract.Callables.ADMIN_SAVE_ANNOUNCEMENT,
            mapOf(
                "id" to announcementId,
                "create" to (id == null),
                "fields" to mapOf(
                    "title" to title,
                    "body" to body,
                    "level" to level,
                    "published" to published,
                    "isPopup" to isPopup,
                    "ctaLabel" to ctaLabel,
                    "ctaUrl" to ctaUrl,
                    "dismissible" to dismissible,
                ),
                "adminEmail" to adminEmail,
            ),
        )
        return announcement
    }

    suspend fun deleteAnnouncement(id: String, adminEmail: String) {
        AuraAdminCallables.call(FirebaseContract.Callables.ADMIN_DELETE_ANNOUNCEMENT, mapOf("id" to id, "adminEmail" to adminEmail))
    }

    // ----------------------------------------------------------------- audit

    suspend fun auditLog(limit: Int = 200): List<AuditEntry> {
        return AuraRealtimeDatabase.read(FirebaseContract.Paths.ADMIN_AUDIT).orEmpty()
            .mapNotNull { (id, value) -> value.asStringMap()?.toAudit(id) }
            .sortedByDescending { it.createdAt }.take(limit)
    }

    fun auditLogFlow(limit: Int = 200): Flow<List<AuditEntry>> =
        AuraRealtimeDatabase.observe(FirebaseContract.Paths.ADMIN_AUDIT).map { audits ->
            audits.orEmpty().mapNotNull { (id, value) -> value.asStringMap()?.toAudit(id) }
                .sortedByDescending { it.createdAt }.take(limit)
        }

    suspend fun recordFeatureLockAudit(
        adminEmail: String,
        featureKey: String,
        featureTitle: String,
        previousLocked: Boolean,
        newLocked: Boolean,
        previousReason: String,
        newReason: String,
        customMessage: String,
    ) {
        val action = when {
            !previousLocked && newLocked -> "lockFeature"
            previousLocked && !newLocked -> "unlockFeature"
            else -> "updateFeatureLock"
        }
        val note = buildString {
            append(featureTitle)
            if (newLocked) {
                append(" · reason=").append(newReason)
                if (customMessage.isNotBlank()) append(" · msg=").append(customMessage)
            }
        }
        writeAudit(
            adminEmail = adminEmail,
            action = action,
            target = featureKey,
            before = mapOf("locked" to previousLocked, "reason" to previousReason),
            after = mapOf("locked" to newLocked, "reason" to newReason, "message" to customMessage),
            note = note,
        )
    }

    private suspend fun writeAudit(
        adminEmail: String,
        action: String,
        target: String,
        before: Map<String, Any?>,
        after: Map<String, Any?>,
        note: String,
    ) {
        AuraAdminCallables.call(
            FirebaseContract.Callables.ADMIN_WRITE_AUDIT_ENTRY,
            mapOf(
                "adminEmail" to adminEmail,
                "action" to action,
                "target" to target,
                "before" to before,
                "after" to after,
                "note" to note,
            ),
        )
    }

    // --------------------------------------------------------------- mapping

    private fun Map<String, Any?>.toProfile(uid: String): UserProfile? {
        if (!containsKey("email") && !containsKey("uid")) return null
        return UserProfile(
            uid = uid,
            email = stringValue("email"),
            displayName = stringValue("displayName"),
            photoUrl = stringValue("photoUrl"),
            role = stringValue("role") ?: "user",
            status = stringValue("status") ?: "active",
            freezeReason = stringValue("freezeReason") ?: "",
            aiNotice = stringValue("aiNotice") ?: "",
            aiEnabled = booleanValue("aiEnabled") ?: true,
            dailyLimitTokens = longValue("dailyLimitTokens"),
            extraDailyTokens = longValue("extraDailyTokens") ?: 0L,
            createdAt = longValue("createdAt") ?: 0L,
            lastLoginAt = longValue("lastLoginAt") ?: 0L,
            totalRequests = longValue("totalRequests") ?: 0L,
            totalInputTokens = longValue("totalInputTokens") ?: 0L,
            totalOutputTokens = longValue("totalOutputTokens") ?: 0L,
            failedRequests = longValue("failedRequests") ?: 0L,
            wallet = (this["wallet"].asStringMap() ?: this).let { wallet ->
                TokenWallet(
                    freeAllowance = wallet.longValue("freeAllowance") ?: AuraTokenPolicy.DEFAULT_FREE_DAILY_TOKENS,
                    freeRemaining = wallet.longValue("freeRemaining") ?: AuraTokenPolicy.DEFAULT_FREE_DAILY_TOKENS,
                    freeUsedInCycle = wallet.longValue("freeUsedInCycle") ?: 0L,
                    cycleStartedAt = wallet.longValue("cycleStartedAt") ?: 0L,
                    nextResetAt = wallet.longValue("nextResetAt") ?: 0L,
                    bonusBalance = wallet.longValue("bonusBalance") ?: 0L,
                    bonusExpiresAt = wallet.longValue("bonusExpiresAt"),
                    paidBalance = wallet.longValue("paidBalance") ?: 0L,
                    totalPaidGranted = wallet.longValue("totalPaidGranted") ?: 0L,
                    totalPaidConsumed = wallet.longValue("totalPaidConsumed") ?: 0L,
                    totalBonusGranted = wallet.longValue("totalBonusGranted") ?: 0L,
                    totalBonusConsumed = wallet.longValue("totalBonusConsumed") ?: 0L,
                    totalFreeConsumed = wallet.longValue("totalFreeConsumed") ?: 0L,
                    totalAdminGranted = wallet.longValue("totalAdminGranted") ?: 0L,
                    totalAdminDeducted = wallet.longValue("totalAdminDeducted") ?: 0L,
                )
            },
            riskScore = (longValue("riskScore") ?: 0L).toInt(),
            riskFlags = (this["riskFlags"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
        )
    }

    private fun Map<String, Any?>.toUsage(id: String): UsageEvent? {
        val createdAt = longValue("clientCreatedAt") ?: longValue("createdAt") ?: 0L
        return UsageEvent(
            id = id,
            uid = stringValue("uid") ?: "",
            email = stringValue("email"),
            model = stringValue("model") ?: "unknown",
            provider = stringValue("provider") ?: "unknown",
            inputTokens = longValue("inputTokens") ?: 0L,
            outputTokens = longValue("outputTokens") ?: 0L,
            cachedTokens = longValue("cachedTokens") ?: 0L,
            cacheWriteTokens = longValue("cacheWriteTokens") ?: 0L,
            totalTokens = longValue("totalTokens") ?: (longValue("inputTokens") ?: 0L) + (longValue("outputTokens") ?: 0L),
            task = stringValue("task"),
            status = stringValue("status") ?: "success",
            errorType = stringValue("errorType"),
            httpStatus = (this["httpStatus"] as? Number)?.toInt(),
            durationMs = longValue("durationMs") ?: 0L,
            createdAt = createdAt,
        )
    }

    private fun Map<String, Any?>.toUserControlState(fallback: UserControlState): UserControlState {
        val rtdbSeen = (this["seenBroadcasts"] as? Map<*, *>)
            ?.keys
            ?.mapNotNull { it as? String }
            ?.toSet()
            .orEmpty()
        return UserControlState(
            status = stringValue("status") ?: fallback.status,
            freezeReason = stringValue("freezeReason") ?: fallback.freezeReason,
            aiEnabled = booleanValue("aiEnabled") ?: fallback.aiEnabled,
            aiNotice = stringValue("aiNotice") ?: fallback.aiNotice,
            adminNotice = stringValue("adminNotice") ?: fallback.adminNotice,
            adminNoticeAt = longValue("adminNoticeAt") ?: fallback.adminNoticeAt,
            seenBroadcastKeys = fallback.seenBroadcastKeys + rtdbSeen,
        )
    }

    private fun Map<String, Any?>.toPlatformSettings(fallback: PlatformSettings): PlatformSettings = PlatformSettings(
        maintenanceMode = booleanValue("maintenanceMode") ?: fallback.maintenanceMode,
        registrationEnabled = booleanValue("registrationEnabled") ?: fallback.registrationEnabled,
        aiEnabled = booleanValue("aiEnabled") ?: fallback.aiEnabled,
        dailyTokenLimit = longValue("dailyTokenLimit") ?: fallback.dailyTokenLimit,
        freeLimitMessage = stringValue("freeLimitMessage")
            ?: fallback.freeLimitMessage,
        minAppVersion = stringValue("minAppVersion") ?: fallback.minAppVersion,
        welcomeMessage = stringValue("welcomeMessage") ?: fallback.welcomeMessage,
        announcementTitle = stringValue("announcementTitle") ?: fallback.announcementTitle,
        announcementBody = stringValue("announcementBody") ?: fallback.announcementBody,
        announcementLevel = stringValue("announcementLevel") ?: fallback.announcementLevel,
        updatedAt = longValue("updatedAt") ?: fallback.updatedAt,
        updatedBy = stringValue("updatedBy") ?: fallback.updatedBy,
    )

    private fun Map<String, Any?>.toRouterConfig(fallback: RouterConfig): RouterConfig = RouterConfig(
        autoSelect = booleanValue("autoSelect") ?: fallback.autoSelect,
        autoFallback = booleanValue("autoFallback") ?: fallback.autoFallback,
        autoRotation = booleanValue("autoRotation") ?: fallback.autoRotation,
        rateLimitManagement = booleanValue("rateLimitManagement") ?: fallback.rateLimitManagement,
        providerHealthMonitoring = booleanValue("providerHealthMonitoring") ?: fallback.providerHealthMonitoring,
        maintenanceMode = booleanValue("maintenanceMode") ?: fallback.maintenanceMode,
        disabledModels = booleanMap("disabledModels").takeIf { it.isNotEmpty() } ?: fallback.disabledModels,
        disabledProviders = booleanMap("disabledProviders").takeIf { it.isNotEmpty() } ?: fallback.disabledProviders,
        priorities = intMap("priorities").takeIf { it.isNotEmpty() } ?: fallback.priorities,
        preferredModelByTask = stringMap("preferredModelByTask").takeIf { it.isNotEmpty() } ?: fallback.preferredModelByTask,
        updatedAt = longValue("updatedAt") ?: fallback.updatedAt,
        updatedBy = stringValue("updatedBy") ?: fallback.updatedBy,
    )

    private fun Map<String, Any?>.toAnnouncement(id: String): Announcement = Announcement(
        id = id,
        title = stringValue("title").orEmpty(),
        body = stringValue("body").orEmpty(),
        level = stringValue("level") ?: "info",
        published = booleanValue("published") ?: false,
        createdAt = longValue("createdAt") ?: 0L,
        isPopup = booleanValue("isPopup") ?: true,
        ctaLabel = stringValue("ctaLabel").orEmpty(),
        ctaUrl = stringValue("ctaUrl").orEmpty(),
        dismissible = booleanValue("dismissible") ?: true,
    )

    private fun Map<String, Any?>.toAudit(id: String): AuditEntry = AuditEntry(
        id = id,
        adminEmail = stringValue("adminEmail").orEmpty(),
        action = stringValue("action").orEmpty(),
        target = stringValue("target").orEmpty(),
        note = stringValue("note").orEmpty(),
        success = booleanValue("success") ?: true,
        createdAt = longValue("createdAt") ?: 0L,
    )

    private fun Map<String, Any?>.stringValue(key: String): String? = this[key] as? String
    private fun Map<String, Any?>.booleanValue(key: String): Boolean? = this[key] as? Boolean
    private fun Map<String, Any?>.longValue(key: String): Long? = (this[key] as? Number)?.toLong()

    private fun Map<String, Any?>.booleanMap(key: String): Map<String, Boolean> =
        (this[key] as? Map<*, *>)?.entries?.mapNotNull { (name, value) ->
            val k = (name as? String)?.let(RtdbKeyCodec::decode) ?: return@mapNotNull null
            val v = value as? Boolean ?: return@mapNotNull null
            k to v
        }?.toMap().orEmpty()

    private fun Map<String, Any?>.intMap(key: String): Map<String, Int> =
        (this[key] as? Map<*, *>)?.entries?.mapNotNull { (name, value) ->
            val k = (name as? String)?.let(RtdbKeyCodec::decode) ?: return@mapNotNull null
            val v = value as? Number ?: return@mapNotNull null
            k to v.toInt()
        }?.toMap().orEmpty()

    private fun Map<String, Any?>.stringMap(key: String): Map<String, String> =
        (this[key] as? Map<*, *>)?.entries?.mapNotNull { (name, value) ->
            val k = (name as? String)?.let(RtdbKeyCodec::decode) ?: return@mapNotNull null
            val v = value as? String ?: return@mapNotNull null
            k to v
        }?.toMap().orEmpty()

    private fun Any?.asStringMap(): Map<String, Any?>? {
        val map = this as? Map<*, *> ?: return null
        return map.entries.mapNotNull { (key, value) ->
            (key as? String)?.let { it to value }
        }.toMap()
    }

    private fun encodeConfigPatch(patch: Map<String, Any>): Map<String, Any> = patch.mapValues { (field, value) ->
        if (field !in setOf("disabledModels", "disabledProviders", "priorities", "preferredModelByTask")) {
            value
        } else {
            (value as? Map<*, *>)?.entries?.mapNotNull { (key, entry) ->
                (key as? String)?.let { RtdbKeyCodec.encode(it) to entry }
            }?.toMap().orEmpty()
        }
    }

}
