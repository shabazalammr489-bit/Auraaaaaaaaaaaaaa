package Shabaz.aura.ai.data

import Shabaz.aura.ai.data.cloud.FirebaseContract
import android.util.Log
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * One user-facing Aura-Flash model backed by hidden Kilo candidates. Candidates
 * are enabled only when the live catalog reports them free and their task
 * capabilities match the request. Upstream selections are not exposed in the UI.
 */
data class FlashModel(
    val id: String,
    val provider: String,
    val contextTokens: Int,
    val tools: Boolean,
    val thinking: Boolean,
    val images: Boolean,
    val exactIdKnown: Boolean,
    val text: Boolean = true,
)

enum class AuraFlashLane {
    FAST_CHAT,
    VISION,
    FILES,
}

object AuraFlashModels {
    const val DEFAULT_MODEL_ID = "kilo-auto/free"
    const val PARTICLE_MODEL_ID = "particle-ai/particle-1:free"
    const val SOLAR_MINI_MODEL_ID = "upstage/solar-mini-4-5-free"
    const val BEAM_MODEL_ID = "reflection/beam-contributor"
    const val LIGHTNING_MODEL_ID = "nvidia/nemotron-3.5-lightning:free"
    const val OPENROUTER_FREE_MODEL_ID = "openrouter/free"
    const val SUPER_VL_MODEL_ID = "nvidia/nemotron-3.5-super-vl:free"
    const val KILO_AUTO_MODEL_ID = "kilo-auto/free"
    const val NANO_OMNI_MODEL_ID = "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free"

    /**
     * Fastest live-verified free models for everyday chat, questions, and building.
     * Remaining newly discovered `isFree == true` models automatically follow.
     */
    val FAST_CHAT_PRIORITY_ORDER: List<String> = listOf(
        KILO_AUTO_MODEL_ID,                    // ~0.82s live (256K ctx, thinking, tools)
        PARTICLE_MODEL_ID,                     // ~0.82s live (1M ctx, thinking, tools, images)
        SOLAR_MINI_MODEL_ID,                   // ~1.11s live (524K ctx, instant direct output)
        BEAM_MODEL_ID,                         // ~1.05s live (1M ctx, thinking, tools)
        LIGHTNING_MODEL_ID,                    // ~1.72s live (1M ctx, thinking, tools)
        // Secondary free fallbacks
        "recursive/flint-v1.1:free",
        "~recursive/flint-latest:free",
        "recursive/flint-latest:free",
        "stealth/glyph-cluster",
        "prime-intellect/intellect-4:free",
        "scaledown/toolcall:free",
        OPENROUTER_FREE_MODEL_ID,
        SUPER_VL_MODEL_ID,
        NANO_OMNI_MODEL_ID,
        "liquid/lfm-3-1.7b:free",              // ~8.19s live (keep last)
    )

    /**
     * Dedicated fast lane for Aura-Vision and any request containing attached images.
     * Starts with live-verified working vision models instead of failing/hanging routes.
     */
    val VISION_PRIORITY_ORDER: List<String> = listOf(
        OPENROUTER_FREE_MODEL_ID,              // ~1.79s live, vision verified
        PARTICLE_MODEL_ID,                     // ~3.91s live, vision verified, 1M ctx
        SUPER_VL_MODEL_ID,                     // 1M ctx vision fallback when upstream recovers
        NANO_OMNI_MODEL_ID,                    // 256K ctx vision fallback
    )

    /**
     * Dedicated fast lane for file attachments and long documents (without images).
     * Prioritizes fast 1M / 512K context models so large files read quickly.
     */
    val FILE_PRIORITY_ORDER: List<String> = listOf(
        PARTICLE_MODEL_ID,                     // 1M ctx, ~0.82s live
        BEAM_MODEL_ID,                         // 1M ctx, ~1.05s live
        LIGHTNING_MODEL_ID,                    // 1M ctx, ~1.72s live
        SOLAR_MINI_MODEL_ID,                   // 524K ctx, ~1.11s live
    ) + FAST_CHAT_PRIORITY_ORDER.filterNot {
        it == PARTICLE_MODEL_ID || it == BEAM_MODEL_ID || it == LIGHTNING_MODEL_ID || it == SOLAR_MINI_MODEL_ID
    }

    /** Alias kept for callers referencing the default chat priority sequence. */
    val PRIORITY_ORDER: List<String> = FAST_CHAT_PRIORITY_ORDER

    private fun indexMapFor(order: List<String>): Map<String, Int> = buildMap {
        order.forEachIndexed { index, id ->
            putIfAbsent(id, index)
            putIfAbsent(id.removePrefix("~"), index)
        }
    }

    private val fastChatRankMap = indexMapFor(FAST_CHAT_PRIORITY_ORDER)
    private val visionRankMap = indexMapFor(VISION_PRIORITY_ORDER)
    private val fileRankMap = indexMapFor(FILE_PRIORITY_ORDER)

    fun laneFor(
        hasImages: Boolean,
        hasFiles: Boolean = false,
        forceVisionLane: Boolean = false,
    ): AuraFlashLane = when {
        hasImages -> AuraFlashLane.VISION
        hasFiles -> AuraFlashLane.FILES
        forceVisionLane -> AuraFlashLane.VISION
        else -> AuraFlashLane.FAST_CHAT
    }

    /** Returns the deterministic fallback rank for the given lane; unknown live free models follow after known tiers. */
    fun priorityRank(modelId: String, lane: AuraFlashLane = AuraFlashLane.FAST_CHAT): Int {
        val clean = modelId.removePrefix("~")
        return when (lane) {
            AuraFlashLane.FAST_CHAT ->
                fastChatRankMap[modelId] ?: fastChatRankMap[clean] ?: FAST_CHAT_PRIORITY_ORDER.size
            AuraFlashLane.VISION ->
                visionRankMap[modelId] ?: visionRankMap[clean]
                    ?: (VISION_PRIORITY_ORDER.size + (fastChatRankMap[modelId] ?: fastChatRankMap[clean] ?: FAST_CHAT_PRIORITY_ORDER.size))
            AuraFlashLane.FILES ->
                fileRankMap[modelId] ?: fileRankMap[clean] ?: FILE_PRIORITY_ORDER.size
        }
    }

    /**
     * Fail closed while the catalog is unavailable. Only exact IDs advertised
     * as free with text input are routed; task-specific capabilities are kept
     * per model and checked again before each request.
     */
    val chain: List<FlashModel> = emptyList()

    fun routeCandidates(
        models: List<FlashModel>,
        hasTools: Boolean,
        hasImages: Boolean,
        requiresReasoning: Boolean = false,
        contextTokensRequired: Int = 0,
        hasFiles: Boolean = false,
        forceVisionLane: Boolean = false,
        lane: AuraFlashLane = laneFor(hasImages = hasImages, hasFiles = hasFiles, forceVisionLane = forceVisionLane),
    ): List<FlashModel> {
        val compatible = models.filter {
            it.exactIdKnown && it.text &&
                (!hasTools || it.tools) &&
                (!hasImages || it.images) &&
                (!requiresReasoning || it.thinking) &&
                (contextTokensRequired <= 0 || it.contextTokens <= 0 || it.contextTokens >= contextTokensRequired)
        }
        if (compatible.isEmpty()) return emptyList()
        return compatible.withIndex().sortedWith(
            compareBy<IndexedValue<FlashModel>> {
                if (lane == AuraFlashLane.VISION && !hasImages && !it.value.images) 1 else 0
            }.thenBy { priorityRank(it.value.id, lane) }
                .thenBy { it.index },
        ).map { it.value }
    }

    /**
     * Use only models explicitly advertised as free by Kilo (`isFree == true`).
     * Never rely only on `:free` suffixes so eligible free models without the suffix
     * (e.g., `reflection/beam-contributor`, `stealth/glyph-cluster`, `upstage/solar-mini-4-5-free`)
     * are included while paid models with `$0` base token rates are excluded.
     */
    fun resolve(catalogJson: String?): List<FlashModel> {
        if (catalogJson.isNullOrBlank()) return chain
        val discovered = runCatching {
            val arr = Json.parseToJsonElement(catalogJson).jsonObject["data"] as? JsonArray ?: return chain
            val entries = arr.mapNotNull { it as? JsonObject }
            buildList {
                for (model in entries) {
                    if ((model["isFree"] as? JsonPrimitive)?.booleanOrNull != true) continue
                    val id = (model["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: continue
                    val parameters = (model["supported_parameters"] as? JsonArray)
                        .orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    val architecture = model["architecture"] as? JsonObject
                    fun modalities(key: String): Set<String>? {
                        val value = (architecture?.get(key) ?: model[key]) as? JsonArray ?: return null
                        return value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
                    }
                    val inputModalities = modalities("input_modalities") ?: continue
                    val outputModalities = modalities("output_modalities")
                    val text = "text" in inputModalities &&
                        (outputModalities == null || "text" in outputModalities)
                    if (!text) continue
                    val tools = "tools" in parameters
                    val images = "image" in inputModalities
                    val reasoning = parameters.any { it.contains("reasoning", ignoreCase = true) }
                    val contextWindow = model["context_window"] as? JsonObject
                    val contextTokens = (sequenceOf(
                        model["context_length"],
                        model["max_tokens"],
                        contextWindow?.get("tokens"),
                    ).mapNotNull { (it as? JsonPrimitive)?.longOrNull }.firstOrNull() ?: 0L)
                        .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                    add(FlashModel(id, "Kilo", contextTokens, tools, reasoning, images, true, text))
                }
            }
        }.getOrNull() ?: return chain
        return discovered.withIndex().sortedWith(
            compareBy<IndexedValue<FlashModel>> { priorityRank(it.value.id, AuraFlashLane.FAST_CHAT) }
                .thenBy { it.index },
        ).map { it.value }
    }

    const val DISPLAY_NAME = "Aura Flash"
    const val VISION_DISPLAY_NAME = "Aura Vision"
}

object AuraFlashRateLimits {
    const val KILO_POOL_COOLDOWN_KEY = "__kilo-anonymous-pool__"
    const val KILO_POOL_COOLDOWN_MS = 60 * 60_000L
    const val BASE_MODEL_COOLDOWN_MS = 15_000L
    const val RATE_LIMIT_COOLDOWN_MS = 10 * 60_000L
    const val MAX_MODEL_COOLDOWN_MS = 30 * 60_000L
    const val TOTAL_REQUEST_TIMEOUT_MS = 10 * 60_000L
    const val FIRST_OUTPUT_TIMEOUT_MS = 12_000L
    const val THINKING_FIRST_OUTPUT_TIMEOUT_MS = 22_000L
    const val STALL_TIMEOUT_MS = 30_000L
    const val IMAGE_TOKEN_ESTIMATE = 1_024L
}

/**
 * Pure fallback scheduling: given now, cooldowns and a set of exhausted models,
 * pick the next index that is not on cooldown and not exhausted.
 */
object AuraFlashRouter {
    data class Attempt(val model: FlashModel, val index: Int)
    data class Health(
        val consecutiveFailures: Int = 0,
        val averageLatencyMs: Long? = null,
        val lastSuccessAt: Long? = null,
        val lastFailureAt: Long? = null,
    )

    private val health = ConcurrentHashMap<String, Health>()

    fun isKiloPoolOnCooldown(cooldowns: Map<String, Long>, now: Long = System.currentTimeMillis()): Boolean =
        (cooldowns[AuraFlashRateLimits.KILO_POOL_COOLDOWN_KEY] ?: 0L) > now

    fun next(
        chain: List<FlashModel>,
        startIndex: Int,
        cooldowns: Map<String, Long>,
        exhausted: Set<String>,
        now: Long,
    ): Attempt? {
        for (i in startIndex until chain.size) {
            val m = chain[i]
            if (m.id in exhausted) continue
            val until = cooldowns[m.id] ?: 0L
            if (until > now) continue
            if (m.provider == "Kilo" && isKiloPoolOnCooldown(cooldowns, now)) continue
            return Attempt(m, i)
        }
        return null
    }

    /**
     * Preserves the exact lane priority sequence among healthy models,
     * only demoting models with active consecutive failures behind healthy ones.
     */
    fun orderedByHealth(
        models: List<FlashModel>,
        hasImages: Boolean,
        lane: AuraFlashLane = if (hasImages) AuraFlashLane.VISION else AuraFlashLane.FAST_CHAT,
    ): List<FlashModel> =
        models.withIndex().sortedWith(
            compareBy<IndexedValue<FlashModel>> {
                if ((health[it.value.id]?.consecutiveFailures ?: 0) > 0) 1 else 0
            }.thenBy {
                if (lane == AuraFlashLane.VISION && !hasImages && !it.value.images) 1 else 0
            }.thenBy { AuraFlashModels.priorityRank(it.value.id, lane) }
                .thenBy { it.index },
        ).map { it.value }

    fun health(modelId: String): Health = health[modelId] ?: Health()

    fun recordSuccess(modelId: String, latencyMs: Long, now: Long = System.currentTimeMillis()) {
        health.compute(modelId) { _, prior ->
            val old = prior ?: Health()
            val average = old.averageLatencyMs?.let { (it * 4 + latencyMs.coerceAtLeast(0)) / 5 }
                ?: latencyMs.coerceAtLeast(0)
            Health(averageLatencyMs = average, lastSuccessAt = now)
        }
    }

    fun recordFailure(modelId: String, now: Long = System.currentTimeMillis()): Int {
        var failures = 1
        health.compute(modelId) { _, prior ->
            failures = ((prior?.consecutiveFailures ?: 0) + 1).coerceAtMost(20)
            (prior ?: Health()).copy(consecutiveFailures = failures, lastFailureAt = now)
        }
        return failures
    }

    fun cooldownFor(httpCode: Int?, consecutiveFailures: Int = 1, jitterFraction: Double = Random.nextDouble(0.0, 0.2)): Long {
        val base = if (httpCode == 429) AuraFlashRateLimits.RATE_LIMIT_COOLDOWN_MS
        else AuraFlashRateLimits.BASE_MODEL_COOLDOWN_MS
        val multiplier = 1L shl (consecutiveFailures.coerceIn(1, 20) - 1).coerceAtMost(20)
        val exponential = (base * multiplier).coerceAtMost(AuraFlashRateLimits.MAX_MODEL_COOLDOWN_MS)
        return exponential + (exponential * jitterFraction.coerceIn(0.0, 0.2)).toLong()
    }

    fun clearHealthForTests() = health.clear()
}

data class UsageRecord(
    val userId: String,
    val model: String = AuraFlashModels.DISPLAY_NAME,
    val fallbackModelUsed: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val cacheReadTokens: Long,
    val cacheWriteTokens: Long,
    val totalTokens: Long,
    val success: Boolean,
    val at: Long = System.currentTimeMillis(),
)

/**
 * Writes usage to Firebase exactly as specified:
 *   users/{uid}/usage/{date}      { totalTokens, inputTokens, outputTokens, requests }
 *   users/{uid}/usage_total       { lifetimeTokens, lifetimeRequests }
 *   users/{uid}/usage_events/{id} { userId, timestamp, inputTokens, outputTokens,
 *                                  cacheReadTokens, cacheWriteTokens, totalTokens,
 *                                  requestCount, fallbackModelUsed, success }
 * fallbackModelUsed is admin/debug only; never sent to the user's Usage UI.
 */
object AuraFlashUsage {
    private fun dateKey(at: Long): String = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(at), ZoneId.systemDefault()).toString()

    suspend fun record(uid: String, r: UsageRecord) {
        val date = dateKey(r.at)
        val eventId = AuraRealtimeDatabase.reference(FirebaseContract.Paths.usageEvents(uid)).push().key
            ?: java.util.UUID.randomUUID().toString()
        try {
            AuraRealtimeDatabase.replace(
                "${FirebaseContract.Paths.usageEvents(uid)}/$eventId",
                mapOf(
                "userId" to uid,
                "timestamp" to r.at,
                "inputTokens" to r.inputTokens,
                "outputTokens" to r.outputTokens,
                "cacheReadTokens" to r.cacheReadTokens,
                "cacheWriteTokens" to r.cacheWriteTokens,
                "totalTokens" to r.totalTokens,
                "requestCount" to 1,
                "fallbackModelUsed" to r.fallbackModelUsed,
                "success" to r.success,
                ),
            )
            increment(FirebaseContract.Paths.dailyUsage(uid, date), mapOf(
                "totalTokens" to r.totalTokens,
                "inputTokens" to r.inputTokens,
                "outputTokens" to r.outputTokens,
                "requests" to 1L,
            ))
            increment(FirebaseContract.Paths.userUsageTotals(uid), mapOf(
                "lifetimeTokens" to r.totalTokens,
                "lifetimeRequests" to 1L,
            ))
        } catch (e: Exception) {
            Log.w("AuraFlashUsage", "Realtime usage write failed.", e)
        }
    }

    private suspend fun increment(path: String, amounts: Map<String, Long>) {
        AuraRealtimeDatabase.reference(path).runTransaction(object : Transaction.Handler {
            override fun doTransaction(currentData: MutableData): Transaction.Result {
                val old = currentData.value as? Map<*, *> ?: emptyMap<Any?, Any?>()
                val updated = old.entries.mapNotNull { (key, value) ->
                    (key as? String)?.let { it to value }
                }.toMutableMap()
                amounts.forEach { (key, amount) ->
                    updated[key] = ((updated[key] as? Number)?.toLong() ?: 0L) + amount
                }
                currentData.value = updated
                return Transaction.success(currentData)
            }

            override fun onComplete(error: DatabaseError?, committed: Boolean, currentData: DataSnapshot?) = Unit
        }).await()
    }
}

/** Token counting: prefer provider usage; if absent, estimate from text lengths. */
object AuraFlashTokens {
    const val CHARS_PER_TOKEN = 4L

    fun fromProvider(promptTokens: Long?, completionTokens: Long?, cacheRead: Long?, cacheWrite: Long?): Triple<Long, Long, Long>? {
        if (promptTokens == null && completionTokens == null) return null
        val input = promptTokens ?: 0L
        val output = completionTokens ?: 0L
        val read = cacheRead ?: 0L
        val write = cacheWrite ?: 0L
        return Triple(input, output, read + write)
    }

    fun estimate(inputText: String, outputText: String): Triple<Long, Long, Long> {
        val input = (inputText.length / CHARS_PER_TOKEN).toLong()
        val output = (outputText.length / CHARS_PER_TOKEN).toLong()
        return Triple(input, output, 0L)
    }
}
