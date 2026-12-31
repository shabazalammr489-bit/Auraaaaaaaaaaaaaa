package Shabaz.aura.ai.data.admin

import Shabaz.aura.ai.data.db.AppDatabase
import Shabaz.aura.ai.data.db.AppUserEntity
import Shabaz.aura.ai.data.db.UserDailyUsageEntity

class AdminRepository(private val db: AppDatabase) {
    suspend fun users(): List<AppUserEntity> = db.dao().allAppUsers()
    suspend fun usageForUser(userId: String) = db.dao().userDailyUsage(userId)
    suspend fun usageSince(sinceDate: String) = db.dao().userDailyUsageSince(sinceDate)
    suspend fun freezeUser(userId: String, frozen: Boolean) =
        db.dao().updateAppUserStatus(userId, if (frozen) "frozen" else "active", System.currentTimeMillis())
    suspend fun blockUser(userId: String, blocked: Boolean) =
        db.dao().updateAppUserStatus(userId, if (blocked) "blocked" else "active", System.currentTimeMillis())
    suspend fun setDailyLimit(userId: String, limit: Long?) =
        db.dao().updateAppUserDailyLimit(userId, limit)
    suspend fun recordUsage(userId: String, model: String, input: Long, output: Long) {
        val date = java.time.LocalDate.now().toString()
        val existing = db.dao().userDailyUsageRow(userId, date, model)
        db.dao().upsertUserDailyUsage(
            UserDailyUsageEntity(
                userId = userId, date = date, model = model,
                inputTokens = (existing?.inputTokens ?: 0) + input,
                outputTokens = (existing?.outputTokens ?: 0) + output,
                requests = (existing?.requests ?: 0) + 1,
            )
        )
    }
}
