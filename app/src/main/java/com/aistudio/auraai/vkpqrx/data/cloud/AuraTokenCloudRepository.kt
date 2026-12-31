package Shabaz.aura.ai.data.cloud

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Query
import com.google.firebase.database.ServerValue
import com.google.firebase.database.Transaction
import com.google.firebase.functions.FirebaseFunctions
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * RTDB-backed token repository. Wallet balance mutations are exclusively performed by
 * trusted callable Functions; this class only reads/listens to balances and usage.
 */
class AuraTokenCloudRepository internal constructor(
    private val database: FirebaseDatabase,
    private val functions: FirebaseFunctions,
) {
    constructor() : this(
        FirebaseDatabase.getInstance(FirebaseContract.DATABASE_URL),
        FirebaseFunctions.getInstance(FirebaseContract.FUNCTIONS_REGION),
    )

    private fun ref(path: String): DatabaseReference = database.getReference(path)

    private suspend fun readMap(path: String): Map<String, Any?>? =
        ref(path).get().await().value.asStringMap()

    private suspend fun call(name: String, data: Map<String, Any?>): Map<String, Any?> {
        require(name in FirebaseContract.Callables.ALL) { "Callable $name is not in the Firebase contract." }
        val result = functions.getHttpsCallable(name).call(data).await().getData()
        return result.asStringMap()
            ?: error("Callable $name returned an invalid response.")
    }

    // --------------------------------------------------------- wallet mapping

    fun observeWallet(uid: String): Flow<TokenWallet> = callbackFlow {
        if (uid.isBlank()) {
            trySend(TokenWallet())
            close()
            return@callbackFlow
        }
        val walletRef = ref(FirebaseContract.Paths.wallet(uid))
        val registration = walletRef
            .addValueEventListener(object : com.google.firebase.database.ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    trySend(snapshot.value.asStringMap()?.let(::walletFromMap) ?: TokenWallet())
                }

                override fun onCancelled(error: DatabaseError) {
                    close(error.toException())
                }
            })
        awaitClose { walletRef.removeEventListener(registration) }
    }

    suspend fun getWallet(uid: String): TokenWallet {
        if (uid.isBlank()) return TokenWallet()
        return readMap(FirebaseContract.Paths.wallet(uid))?.let(::walletFromMap) ?: TokenWallet()
    }

    /**
     * Reset/init is a trusted-server operation. The callable must return its actual
     * server time; device time is never treated as proof that a 24-hour cycle elapsed.
     */
    suspend fun ensureWalletAndCheckReset(uid: String): TokenWallet =
        ensureWalletAndCheckResetWithServerTime(uid).first

    suspend fun ensureWalletAndCheckResetWithServerTime(uid: String): Pair<TokenWallet, Long> {
        require(uid.isNotBlank()) { "Account ID is required." }
        val response = call(FirebaseContract.Callables.ENSURE_WALLET_AND_CHECK_RESET, mapOf("uid" to uid))
        val walletData = response["wallet"].asStringMap()
            ?: error("ensureWalletAndCheckReset must return a wallet object.")
        val serverNowMs = response["serverNowMs"].asLong()
            .takeIf { it > 0L }
            ?: error("ensureWalletAndCheckReset must return serverNowMs.")
        return walletFromMap(walletData) to serverNowMs
    }

    // --------------------------------------------------- grant & deduct (admin)

    suspend fun grantTokens(
        uid: String,
        category: TokenCategory,
        amount: Long,
        reason: String,
        adminEmail: String,
        expiresAtMs: Long? = null,
    ): String {
        require(uid.isNotBlank()) { "Target user ID is required." }
        require(category == TokenCategory.BONUS || category == TokenCategory.PAID) {
            "Only Bonus or Paid tokens may be granted by administrators."
        }
        require(amount > 0L) { "Token amount must be greater than zero." }
        require(amount <= 1_000_000_000L) { "Token amount exceeds the allowed maximum per grant." }
        val cleanReason = reason.trim().ifBlank {
            if (category == TokenCategory.PAID) "Granted by administrator" else "Bonus reward from Aura AI"
        }.take(400)

        val args = linkedMapOf<String, Any?>(
            "uid" to uid,
            "category" to category.key,
            "amount" to amount,
            "reason" to cleanReason,
            "adminEmail" to adminEmail,
            "expiresAtMs" to expiresAtMs,
        )
        val response = call(FirebaseContract.Callables.GRANT_TOKENS, args)
        return response["notificationId"] as? String
            ?: error("grantTokens must return the server-created notificationId.")
    }

    suspend fun deductTokensFromScope(
        uid: String,
        scope: TokenDeductScope,
        amount: Long,
        reason: String,
        adminEmail: String,
    ): TokenWallet {
        require(uid.isNotBlank()) { "Target user ID is required." }
        require(amount > 0L) { "Deduction amount must be greater than zero." }
        val cleanReason = reason.trim().ifBlank { "Adjusted by administrator" }.take(400)
        call(
            FirebaseContract.Callables.DEDUCT_TOKENS_FROM_SCOPE,
            mapOf(
                "uid" to uid,
                "scope" to scope.key,
                "amount" to amount,
                "reason" to cleanReason,
                "adminEmail" to adminEmail,
            ),
        )
        return getWallet(uid)
    }

    suspend fun deductTokens(
        uid: String,
        category: TokenCategory,
        amount: Long,
        reason: String,
        adminEmail: String,
    ): TokenWallet = deductTokensFromScope(
        uid = uid,
        scope = when (category) {
            TokenCategory.FREE_DAILY -> TokenDeductScope.FREE_DAILY
            TokenCategory.REFERRAL -> TokenDeductScope.REFERRAL
            TokenCategory.BONUS -> TokenDeductScope.BONUS
            TokenCategory.PAID -> TokenDeductScope.PAID
        },
        amount = amount,
        reason = reason,
        adminEmail = adminEmail,
    )

    // --------------------------------------------------- idempotent consumption

    /**
     * The callable owns the idempotency key and performs the complete balance and
     * usage update atomically. `consumed` is true only for the first successful charge.
     */
    suspend fun consumeTokensIdempotent(
        requestId: String,
        uid: String,
        totalTokens: Long,
        model: String,
        provider: String,
        createdAtMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val safeRequestId = requestId.trim()
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .take(120)
        if (uid.isBlank() || safeRequestId.isBlank() || totalTokens <= 0L) return false
        val response = call(
            FirebaseContract.Callables.CONSUME_TOKENS_IDEMPOTENT,
            mapOf(
                "requestId" to safeRequestId,
                "uid" to uid,
                "totalTokens" to totalTokens,
                "model" to model,
                "provider" to provider,
                "createdAtMs" to createdAtMs,
            ),
        )
        return response["consumed"] as? Boolean
            ?: error("consumeTokensIdempotent must return consumed (false for duplicate requests).")
    }

    // --------------------------------------------------- history & analytics

    suspend fun userTransactions(uid: String, limit: Int = 100): List<TokenTransaction> {
        if (uid.isBlank() || limit <= 0) return emptyList()
        val snapshot = ref(FirebaseContract.Paths.TOKEN_TRANSACTIONS)
            .orderByChild("uid")
            .equalTo(uid)
            .limitToLast(maxOf(limit * 2, 200))
            .get()
            .await()
        return snapshot.children.mapNotNull { child ->
            child.value.asStringMap()?.let { it.toTokenTransaction(child.key.orEmpty()) }
        }.sortedByDescending { it.createdAt }.take(limit)
    }

    suspend fun userAnalytics(uid: String): UserTokenAnalytics {
        if (uid.isBlank()) return UserTokenAnalytics()
        val wallet = getWallet(uid)
        val usage = readMap(FirebaseContract.Paths.userUsageRoot(uid)).orEmpty()
        val byDay = usage.mapNotNull { (date, raw) ->
            val map = raw.asStringMap() ?: return@mapNotNull null
            val total = map["totalTokens"].asLong()
            val free = map["freeTokens"].asLongOrNull() ?: total
            date to DailyUsagePoint(
                dateKey = date,
                totalTokens = total,
                freeTokens = free,
                bonusTokens = map["bonusTokens"].asLong(),
                paidTokens = map["paidTokens"].asLong(),
                referralTokens = map["referralTokens"].asLong(),
                requests = map["requests"].asLong(),
            )
        }.toMap()
        val today = LocalDate.now(ZoneOffset.UTC)
        val todayPoint = byDay[today.toString()]
        val last7 = (6 downTo 0).map { offset ->
            val key = today.minusDays(offset.toLong()).toString()
            byDay[key] ?: DailyUsagePoint(key, 0L)
        }
        val last30 = (29 downTo 0).map { offset ->
            val key = today.minusDays(offset.toLong()).toString()
            byDay[key] ?: DailyUsagePoint(key, 0L)
        }
        val activeDays = byDay.values.filter { it.totalTokens > 0L }
        val lifetimeFree = maxOf(wallet.totalFreeConsumed, byDay.values.sumOf { it.freeTokens })
        val lifetimeBonus = maxOf(wallet.totalBonusConsumed, byDay.values.sumOf { it.bonusTokens })
        val lifetimePaid = maxOf(wallet.totalPaidConsumed, byDay.values.sumOf { it.paidTokens })
        val lifetimeReferral = maxOf(wallet.totalReferralConsumed, byDay.values.sumOf { it.referralTokens })
        val lifetimeTotal = maxOf(activeDays.sumOf { it.totalTokens }, lifetimeFree + lifetimeReferral + lifetimeBonus + lifetimePaid)
        val last7Total = last7.sumOf { it.totalTokens }
        val last30Total = last30.sumOf { it.totalTokens }
        return UserTokenAnalytics(
            todayTotal = todayPoint?.totalTokens ?: 0L,
            todayFree = todayPoint?.freeTokens ?: 0L,
            todayBonus = todayPoint?.bonusTokens ?: 0L,
            todayPaid = todayPoint?.paidTokens ?: 0L,
            todayReferral = todayPoint?.referralTokens ?: 0L,
            last7Total = last7Total,
            last7AveragePerDay = last7Total / 7L,
            last7Points = last7,
            last30Total = last30Total,
            last30AveragePerDay = last30Total / 30L,
            last30Points = last30,
            lifetimeTotal = lifetimeTotal,
            lifetimeFree = lifetimeFree,
            lifetimeBonus = lifetimeBonus,
            lifetimePaid = lifetimePaid,
            lifetimeReferral = lifetimeReferral,
            lifetimeActiveDays = activeDays.size,
            lifetimeAveragePerActiveDay = if (activeDays.isNotEmpty()) lifetimeTotal / activeDays.size else 0L,
            totalAdminGranted = wallet.totalAdminGranted,
            totalAdminDeducted = wallet.totalAdminDeducted,
        )
    }

    // --------------------------------------------------------- notifications

    suspend fun sendUserNotification(
        uid: String,
        title: String,
        message: String,
        type: AuraNotificationType,
        adminEmail: String,
        tokenAmount: Long = 0L,
        deepLink: String = "",
    ): String {
        require(uid.isNotBlank()) { "Account ID is required." }
        val cleanTitle = title.trim().take(120)
        val cleanMessage = message.trim().take(600)
        require(cleanTitle.isNotBlank() && cleanMessage.isNotBlank()) { "Title and message are required." }
        val response = call(
            FirebaseContract.Callables.SEND_USER_NOTIFICATION,
            mapOf(
                "uid" to uid,
                "title" to cleanTitle,
                "message" to cleanMessage,
                "type" to type.key,
                "adminEmail" to adminEmail,
                "tokenAmount" to tokenAmount,
                "deepLink" to deepLink,
            ),
        )
        return response["notificationId"] as? String
            ?: error("sendUserNotification must return the server-created notificationId.")
    }

    fun observePendingNotifications(uid: String): Flow<List<UserNotificationRecord>> = callbackFlow {
        if (uid.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val listener = object : com.google.firebase.database.ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(
                    snapshot.children.mapNotNull { child ->
                        child.value.asStringMap()?.toUserNotification(child.key.orEmpty(), uid)
                    }.filter { !it.dismissed && !it.inAppShown }.sortedBy { it.createdAt },
                )
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        val notificationRef = ref(FirebaseContract.Paths.userNotifications(uid))
        notificationRef.addValueEventListener(listener)
        awaitClose { notificationRef.removeEventListener(listener) }
    }

    suspend fun userNotificationsHistory(uid: String, limit: Int = 50): List<UserNotificationRecord> {
        if (uid.isBlank() || limit <= 0) return emptyList()
        return ref(FirebaseContract.Paths.userNotifications(uid)).get().await().children
            .mapNotNull { child ->
                child.value.asStringMap()?.toUserNotification(child.key.orEmpty(), uid)
            }
            .sortedByDescending { it.createdAt }
            .take(limit)
    }

    suspend fun markNotificationShown(uid: String, notificationId: String): Boolean {
        if (uid.isBlank() || notificationId.isBlank()) return false
        val notificationRef = ref(FirebaseContract.Paths.notification(uid, notificationId))
        val current = notificationRef.get().await()
        if (!current.exists() || current.child("inAppShown").getValue(Boolean::class.java) == true ||
            current.child("dismissed").getValue(Boolean::class.java) == true
        ) return false

        val claimed = suspendCancellableCoroutine<Boolean> { continuation ->
            notificationRef.child("inAppShown").runTransaction(object : Transaction.Handler {
                override fun doTransaction(currentData: MutableData): Transaction.Result {
                    if (currentData.getValue(Boolean::class.java) != false) return Transaction.abort()
                    currentData.value = true
                    return Transaction.success(currentData)
                }

                override fun onComplete(error: DatabaseError?, committed: Boolean, currentData: DataSnapshot?) {
                    if (!continuation.isActive) return
                    if (error != null) continuation.resumeWithException(error.toException())
                    else continuation.resume(committed)
                }
            })
        }
        if (!claimed) return false
        notificationRef.child("shownAt").setValue(ServerValue.TIMESTAMP).await()
        return true
    }

    suspend fun markNotificationRead(uid: String, notificationId: String) {
        if (uid.isBlank() || notificationId.isBlank()) return
        val notificationRef = ref(FirebaseContract.Paths.notification(uid, notificationId))
        if (!notificationRef.get().await().exists()) return
        notificationRef.child("inAppShown").setValue(true).await()
        notificationRef.child("read").setValue(true).await()
        notificationRef.child("readAt").setValue(ServerValue.TIMESTAMP).await()
        deleteUserNotification(uid, notificationId)
    }

    suspend fun markNotificationDismissed(uid: String, notificationId: String) {
        if (uid.isBlank() || notificationId.isBlank()) return
        val notificationRef = ref(FirebaseContract.Paths.notification(uid, notificationId))
        if (!notificationRef.get().await().exists()) return
        notificationRef.child("inAppShown").setValue(true).await()
        notificationRef.child("dismissed").setValue(true).await()
        notificationRef.child("dismissedAt").setValue(ServerValue.TIMESTAMP).await()
        deleteUserNotification(uid, notificationId)
    }

    suspend fun deleteUserNotification(uid: String, notificationId: String) {
        if (uid.isBlank() || notificationId.isBlank()) return
        ref(FirebaseContract.Paths.notification(uid, notificationId)).removeValue().await()
    }

    suspend fun cleanupShownNotifications(uid: String) {
        if (uid.isBlank()) return
        val items = ref(FirebaseContract.Paths.userNotifications(uid)).get().await()
        for (child in items.children) {
            val map = child.value.asStringMap() ?: continue
            if (map["inAppShown"] == true || map["dismissed"] == true || map["read"] == true) {
                child.ref.removeValue().await()
            }
        }
    }

    // ------------------------------------------------------------- appeals

    suspend fun submitAppeal(
        userId: String,
        fullName: String,
        verifiedEmail: String,
        message: String,
        accountStatusSnapshot: String = "blocked",
    ): AccountAppeal {
        require(userId.isNotBlank()) { "Account ID is required." }
        val cleanName = fullName.trim().take(120)
        val cleanMessage = message.trim().take(1500)
        require(cleanName.isNotBlank()) { "Please enter your full name." }
        require(cleanMessage.length >= 10) { "Please explain your situation clearly (at least 10 characters)." }
        val appeals = ref(FirebaseContract.Paths.ACCOUNT_APPEALS).orderByChild("userId").equalTo(userId).get().await()
        val hasOpenAppeal = appeals.children.any { child ->
            val values = child.value.asStringMap() ?: return@any false
            values["userId"] == userId &&
                AppealStatus.fromKey(values["status"] as? String) in setOf(AppealStatus.PENDING, AppealStatus.UNDER_REVIEW)
        }
        require(!hasOpenAppeal) {
            "You already have an active appeal. Please wait for an administrator to review it."
        }
        val appealRef = ref(FirebaseContract.Paths.ACCOUNT_APPEALS).push()
        val now = System.currentTimeMillis()
        val appeal = AccountAppeal(
            id = appealRef.key ?: error("Could not allocate appeal ID."),
            userId = userId,
            fullName = cleanName,
            verifiedEmail = verifiedEmail.trim(),
            message = cleanMessage,
            status = AppealStatus.PENDING,
            createdAt = now,
            accountStatusSnapshot = accountStatusSnapshot,
        )
        appealRef.setValue(appeal.toMap()).await()
        return appeal
    }

    fun userAppealsFlow(uid: String): Flow<List<AccountAppeal>> =
        if (uid.isBlank()) flowOf(emptyList())
        else appealFlow(ref(FirebaseContract.Paths.ACCOUNT_APPEALS).orderByChild("userId").equalTo(uid)) { it.userId == uid }

    fun appealsFlow(limit: Int = 200): Flow<List<AccountAppeal>> =
        if (limit <= 0) flowOf(emptyList())
        else appealFlow(ref(FirebaseContract.Paths.ACCOUNT_APPEALS).limitToLast(limit)) { true }.map { it.take(limit) }

    private fun appealFlow(query: Query, predicate: (AccountAppeal) -> Boolean): Flow<List<AccountAppeal>> = callbackFlow {
        val listener = object : com.google.firebase.database.ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(
                    snapshot.children.mapNotNull { child ->
                        child.value.asStringMap()?.toAppeal(child.key.orEmpty())
                    }.filter(predicate).sortedByDescending { it.createdAt },
                )
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        query.addValueEventListener(listener)
        awaitClose { query.removeEventListener(listener) }
    }

    suspend fun updateAppeal(
        appeal: AccountAppeal,
        newStatus: AppealStatus,
        adminResponse: String,
        adminEmail: String,
        unblockUser: Boolean,
    ) {
        call(
            FirebaseContract.Callables.REVIEW_ACCOUNT_APPEAL,
            mapOf(
                "appealId" to appeal.id,
                "decision" to when (newStatus) {
                    AppealStatus.APPROVED -> "approve"
                    AppealStatus.REJECTED -> "reject"
                    AppealStatus.UNDER_REVIEW -> "under_review"
                    else -> error("Only an active appeal can be reviewed.")
                },
                "reason" to adminResponse.trim().take(800).ifBlank { "Reviewed by administrator." },
                "adminEmail" to adminEmail,
                "unblockUser" to (unblockUser && newStatus == AppealStatus.APPROVED),
            ),
        )
    }

    // --------------------------------------------------- privacy-safe risk

    suspend fun recordInstallRiskSignal(uid: String, installHash: String) {
        if (uid.isBlank() || installHash.isBlank()) return
        call(
            FirebaseContract.Callables.RECORD_INSTALL_RISK_SIGNAL,
            mapOf("uid" to uid, "installHash" to installHash),
        )
    }

    suspend fun userRiskSignal(uid: String): AccountRiskSignal {
        if (uid.isBlank()) return AccountRiskSignal()
        val result = call(FirebaseContract.Callables.GET_USER_RISK_SIGNAL, mapOf("uid" to uid))
        return AccountRiskSignal(
            installHash = (result["installHash"] as? String).orEmpty(),
            riskScore = result["riskScore"].asLong().toInt().coerceIn(0, 100),
            riskFlags = (result["riskFlags"] as? List<*>).orEmpty().filterIsInstance<String>(),
            associatedAccountsCount = result["associatedAccountsCount"].asLong().toInt().coerceAtLeast(0),
            lastCheckedAt = result["lastCheckedAt"].asLong(),
        )
    }

    // --------------------------------------------------- mapping
}

private fun walletFromMap(data: Map<String, Any?>): TokenWallet {
    val allowance = (data[FirebaseContract.Wallet.FREE_ALLOWANCE].asLongOrNull() ?: AuraTokenPolicy.DEFAULT_FREE_DAILY_TOKENS)
        .coerceAtLeast(0L)
    return TokenWallet(
        freeAllowance = allowance,
        freeRemaining = (data[FirebaseContract.Wallet.FREE_REMAINING].asLongOrNull() ?: allowance).coerceAtLeast(0L),
        freeUsedInCycle = data[FirebaseContract.Wallet.FREE_USED_IN_CYCLE].asLong(),
        cycleStartedAt = data[FirebaseContract.Wallet.CYCLE_STARTED_AT].asLong(),
        nextResetAt = data[FirebaseContract.Wallet.NEXT_RESET_AT].asLong(),
        referralBalance = data[FirebaseContract.Wallet.REFERRAL_BALANCE].asLong(),
        bonusBalance = data[FirebaseContract.Wallet.BONUS_BALANCE].asLong(),
        bonusExpiresAt = data[FirebaseContract.Wallet.BONUS_EXPIRES_AT].asLongOrNull()?.takeIf { it > 0L },
        paidBalance = data[FirebaseContract.Wallet.PAID_BALANCE].asLong(),
        totalReferralGranted = data[FirebaseContract.Wallet.TOTAL_REFERRAL_GRANTED].asLong(),
        totalReferralConsumed = data[FirebaseContract.Wallet.TOTAL_REFERRAL_CONSUMED].asLong(),
        totalPaidGranted = data[FirebaseContract.Wallet.TOTAL_PAID_GRANTED].asLong(),
        totalPaidConsumed = data[FirebaseContract.Wallet.TOTAL_PAID_CONSUMED].asLong(),
        totalBonusGranted = data[FirebaseContract.Wallet.TOTAL_BONUS_GRANTED].asLong(),
        totalBonusConsumed = data[FirebaseContract.Wallet.TOTAL_BONUS_CONSUMED].asLong(),
        totalFreeConsumed = data[FirebaseContract.Wallet.TOTAL_FREE_CONSUMED].asLong(),
        totalAdminGranted = data[FirebaseContract.Wallet.TOTAL_ADMIN_GRANTED].asLong(),
        totalAdminDeducted = data[FirebaseContract.Wallet.TOTAL_ADMIN_DEDUCTED].asLong(),
    )
}

private fun Map<String, Any?>.toTokenTransaction(id: String): TokenTransaction {
    return TokenTransaction(
        id = id,
        uid = this["uid"] as? String ?: "",
        type = TokenTransactionType.fromKey(this["type"] as? String),
        category = TokenCategory.fromKey(this["category"] as? String),
        amount = this["amount"].asLong(),
        freeDelta = this["freeDelta"].asLong(),
        referralDelta = this["referralDelta"].asLong(),
        bonusDelta = this["bonusDelta"].asLong(),
        paidDelta = this["paidDelta"].asLong(),
        balanceAfterFree = this["balanceAfterFree"].asLong(),
        balanceAfterReferral = this["balanceAfterReferral"].asLong(),
        balanceAfterBonus = this["balanceAfterBonus"].asLong(),
        balanceAfterPaid = this["balanceAfterPaid"].asLong(),
        reason = this["reason"] as? String ?: "",
        grantSource = this["grantSource"] as? String ?: "",
        adminEmail = this["adminEmail"] as? String ?: "",
        model = this["model"] as? String ?: "",
        provider = this["provider"] as? String ?: "",
        expiresAt = this["expiresAt"].asLongOrNull()?.takeIf { it > 0L },
        createdAt = (this["createdAt"].asLongOrNull() ?: this["clientCreatedAt"].asLong()).coerceAtLeast(0L),
    )
}

private fun Map<String, Any?>.toUserNotification(id: String, uid: String): UserNotificationRecord =
    UserNotificationRecord(
        id = id,
        targetUserId = (this["targetUserId"] as? String).orEmpty().ifBlank { uid },
        title = this["title"] as? String ?: "",
        message = this["message"] as? String ?: "",
        type = AuraNotificationType.fromKey(this["type"] as? String),
        tokenAmount = this["tokenAmount"].asLong(),
        deepLink = this["deepLink"] as? String ?: "",
        createdAt = (this["createdAt"].asLongOrNull() ?: this["clientCreatedAt"].asLong()).coerceAtLeast(0L),
        createdBy = this["createdBy"] as? String ?: "",
        delivered = this["delivered"] as? Boolean ?: true,
        inAppShown = this["inAppShown"] as? Boolean ?: false,
        read = this["read"] as? Boolean ?: false,
        dismissed = this["dismissed"] as? Boolean ?: false,
        pushSentAt = this["pushSentAt"].asLong(),
    )

private fun Map<String, Any?>.toAppeal(id: String): AccountAppeal =
    AccountAppeal(
        id = id,
        userId = this["userId"] as? String ?: "",
        fullName = this["fullName"] as? String ?: "",
        verifiedEmail = this["verifiedEmail"] as? String ?: "",
        message = this["message"] as? String ?: "",
        status = AppealStatus.fromKey(this["status"] as? String),
        adminResponse = this["adminResponse"] as? String ?: "",
        reviewedBy = this["reviewedBy"] as? String ?: "",
        createdAt = (this["createdAt"].asLongOrNull() ?: this["clientCreatedAt"].asLong()).coerceAtLeast(0L),
        reviewedAt = (this["reviewedAt"].asLongOrNull() ?: this["clientReviewedAt"].asLong()).coerceAtLeast(0L),
        accountStatusSnapshot = this["accountStatusSnapshot"] as? String ?: "blocked",
    )

private fun AccountAppeal.toMap(): Map<String, Any?> = mapOf(
    "userId" to userId,
    "fullName" to fullName,
    "verifiedEmail" to verifiedEmail,
    "message" to message,
    "status" to status.key,
    "adminResponse" to adminResponse,
    "reviewedBy" to reviewedBy,
    "accountStatusSnapshot" to accountStatusSnapshot,
    "createdAt" to ServerValue.TIMESTAMP,
    "clientCreatedAt" to createdAt,
    "reviewedAt" to 0L,
)

private fun Any?.asStringMap(): Map<String, Any?>? {
    val map = this as? Map<*, *> ?: return null
    return map.entries.mapNotNull { (key, value) ->
        (key as? String)?.let { it to value }
    }.toMap()
}

private fun Any?.asLongOrNull(): Long? = (this as? Number)?.toLong()
private fun Any?.asLong(): Long = asLongOrNull() ?: 0L
