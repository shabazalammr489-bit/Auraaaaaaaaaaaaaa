package Shabaz.aura.ai.data.cloud

import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Unified token accounting constants and data models for Aura AI.
 *
 * Every registered user gets an independent 1,000,000 (10 Lakh) free token allowance per
 * 24-hour cycle. Referral, Bonus, and Paid tokens are stored and accounted separately.
 */
object AuraTokenPolicy {
    const val DEFAULT_FREE_DAILY_TOKENS = FirebaseContract.Wallet.DEFAULT_FREE_ALLOWANCE
    const val LEGACY_FREE_DAILY_TOKENS = 100_000L
    const val CYCLE_DURATION_MS = FirebaseContract.Wallet.RESET_PERIOD_MS
    const val GRANT_SOURCE_ADMIN = "ADMIN_GRANT"
    const val GRANT_SOURCE_SYSTEM = "SYSTEM_RESET"

    /** Consumption priority: daily free, referral, bonus, then paid. */
    val CONSUMPTION_ORDER = FirebaseContract.Wallet.CONSUMPTION_ORDER.map { TokenCategory.fromKey(it) }

    fun format(amount: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(amount.coerceAtLeast(0L))

    fun formatWithLakhHint(amount: Long): String {
        val safe = amount.coerceAtLeast(0L)
        val formatted = format(safe)
        if (safe < 100_000L) return formatted
        val lakhs = safe / 100_000.0
        val lakhLabel = if (safe % 100_000L == 0L) {
            "${(safe / 100_000L)} Lakh"
        } else {
            String.format(Locale.US, "%.2f", lakhs).trimEnd('0').trimEnd('.') + " Lakh"
        }
        return "$formatted ($lakhLabel)"
    }

    fun formatCountdown(targetEpochMs: Long, nowEpochMs: Long = System.currentTimeMillis()): String {
        val diff = (targetEpochMs - nowEpochMs).coerceAtLeast(0L)
        if (diff == 0L) return "Ready to reset"
        val hours = TimeUnit.MILLISECONDS.toHours(diff)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(diff) % 60
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m"
            else -> "< 1m"
        }
    }
}

enum class TokenCategory(val key: String, val label: String) {
    FREE_DAILY("free_daily", "Daily Free"),
    REFERRAL("referral", "Referral Tokens"),
    BONUS("bonus", "Bonus Tokens"),
    PAID("paid", "Paid Tokens");

    companion object {
        fun fromKey(raw: String?): TokenCategory = entries.firstOrNull { it.key == raw } ?: FREE_DAILY
    }
}

enum class TokenDeductScope(val key: String, val label: String, val shortLabel: String) {
    AUTO("auto", "All Available (Auto)", "Auto"),
    FREE_DAILY("free_daily", "Daily Free", "Daily Free"),
    REFERRAL("referral", "Referral Tokens", "Referral"),
    BONUS("bonus", "Bonus Tokens", "Bonus"),
    PAID("paid", "Paid Tokens", "Paid");
}

enum class TokenTransactionType(val key: String, val label: String) {
    CONSUME("consume", "AI Usage"),
    GRANT_BONUS("grant_bonus", "Bonus Grant"),
    GRANT_PAID("grant_paid", "Paid Grant"),
    REFERRAL_REWARD("referral_reward", "Referral Reward"),
    DEDUCT("deduct", "Admin Deduction"),
    RESET("reset", "24h Free Reset"),
    EXPIRE("expire", "Bonus Expired");

    companion object {
        fun fromKey(raw: String?): TokenTransactionType = entries.firstOrNull { it.key == raw } ?: CONSUME
    }
}

data class TokenWallet(
    val freeAllowance: Long = AuraTokenPolicy.DEFAULT_FREE_DAILY_TOKENS,
    val freeRemaining: Long = AuraTokenPolicy.DEFAULT_FREE_DAILY_TOKENS,
    val freeUsedInCycle: Long = 0L,
    val cycleStartedAt: Long = 0L,
    val nextResetAt: Long = 0L,
    val referralBalance: Long = 0L,
    val bonusBalance: Long = 0L,
    val bonusExpiresAt: Long? = null,
    val paidBalance: Long = 0L,
    val totalReferralGranted: Long = 0L,
    val totalReferralConsumed: Long = 0L,
    val totalPaidGranted: Long = 0L,
    val totalPaidConsumed: Long = 0L,
    val totalBonusGranted: Long = 0L,
    val totalBonusConsumed: Long = 0L,
    val totalFreeConsumed: Long = 0L,
    val totalAdminGranted: Long = 0L,
    val totalAdminDeducted: Long = 0L,
) {
    fun effectiveBonus(nowMillis: Long = System.currentTimeMillis()): Long {
        val expiry = bonusExpiresAt
        return if (expiry != null && expiry > 0L && nowMillis >= expiry) 0L else bonusBalance.coerceAtLeast(0L)
    }

    fun totalAvailable(nowMillis: Long = System.currentTimeMillis()): Long =
        freeRemaining.coerceAtLeast(0L) + referralBalance.coerceAtLeast(0L) +
            effectiveBonus(nowMillis) + paidBalance.coerceAtLeast(0L)

    val freeFractionRemaining: Float
        get() = if (freeAllowance <= 0L) 0f else (freeRemaining.toFloat() / freeAllowance.toFloat()).coerceIn(0f, 1f)
}

data class TokenTransaction(
    val id: String,
    val uid: String,
    val type: TokenTransactionType,
    val category: TokenCategory,
    val amount: Long, // positive = credit, negative = debit
    val freeDelta: Long = 0L,
    val referralDelta: Long = 0L,
    val bonusDelta: Long = 0L,
    val paidDelta: Long = 0L,
    val balanceAfterFree: Long = 0L,
    val balanceAfterReferral: Long = 0L,
    val balanceAfterBonus: Long = 0L,
    val balanceAfterPaid: Long = 0L,
    val reason: String = "",
    val grantSource: String = "",
    val adminEmail: String = "",
    val model: String = "",
    val provider: String = "",
    val expiresAt: Long? = null,
    val createdAt: Long = 0L,
)

data class DailyUsagePoint(
    val dateKey: String, // yyyy-MM-dd UTC
    val totalTokens: Long,
    val freeTokens: Long = 0L,
    val bonusTokens: Long = 0L,
    val paidTokens: Long = 0L,
    val referralTokens: Long = 0L,
    val requests: Long = 0L,
)

data class UserTokenAnalytics(
    val todayTotal: Long = 0L,
    val todayFree: Long = 0L,
    val todayBonus: Long = 0L,
    val todayPaid: Long = 0L,
    val todayReferral: Long = 0L,
    val last7Total: Long = 0L,
    val last7AveragePerDay: Long = 0L,
    val last7Points: List<DailyUsagePoint> = emptyList(),
    val last30Total: Long = 0L,
    val last30AveragePerDay: Long = 0L,
    val last30Points: List<DailyUsagePoint> = emptyList(),
    val lifetimeTotal: Long = 0L,
    val lifetimeFree: Long = 0L,
    val lifetimeBonus: Long = 0L,
    val lifetimePaid: Long = 0L,
    val lifetimeReferral: Long = 0L,
    val lifetimeActiveDays: Int = 0,
    val lifetimeAveragePerActiveDay: Long = 0L,
    val totalAdminGranted: Long = 0L,
    val totalAdminDeducted: Long = 0L,
)

enum class AuraNotificationType(val key: String) {
    ADMIN_NOTICE("admin_notice"),
    PAID_TOKEN_REWARD("paid_token_reward"),
    BONUS_TOKEN_REWARD("bonus_token_reward"),
    ACCOUNT_STATUS("account_status"),
    APPEAL_UPDATE("appeal_update"),
    BROADCAST("broadcast");

    companion object {
        fun fromKey(raw: String?): AuraNotificationType = entries.firstOrNull { it.key == raw } ?: ADMIN_NOTICE
    }
}

data class UserNotificationRecord(
    val id: String,
    val targetUserId: String,
    val title: String,
    val message: String,
    val type: AuraNotificationType,
    val tokenAmount: Long = 0L,
    val deepLink: String = "",
    val createdAt: Long = 0L,
    val createdBy: String = "",
    val delivered: Boolean = true,
    val inAppShown: Boolean = false,
    val read: Boolean = false,
    val dismissed: Boolean = false,
    val pushSentAt: Long = 0L,
)

enum class AppealStatus(val key: String, val label: String) {
    PENDING("pending", "Pending"),
    UNDER_REVIEW("under_review", "Under Review"),
    APPROVED("approved", "Approved"),
    REJECTED("rejected", "Rejected");

    companion object {
        fun fromKey(raw: String?): AppealStatus = entries.firstOrNull { it.key == raw } ?: PENDING
    }
}

data class AccountAppeal(
    val id: String,
    val userId: String,
    val fullName: String,
    val verifiedEmail: String,
    val message: String,
    val status: AppealStatus,
    val adminResponse: String = "",
    val reviewedBy: String = "",
    val createdAt: Long = 0L,
    val reviewedAt: Long = 0L,
    val accountStatusSnapshot: String = "blocked",
)

data class AccountRiskSignal(
    val installHash: String = "",
    val riskScore: Int = 0, // 0..100
    val riskFlags: List<String> = emptyList(),
    val associatedAccountsCount: Int = 1,
    val lastCheckedAt: Long = 0L,
)
