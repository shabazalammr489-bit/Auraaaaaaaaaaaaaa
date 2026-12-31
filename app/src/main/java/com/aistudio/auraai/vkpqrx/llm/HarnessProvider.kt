package Shabaz.aura.ai.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Proxy
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import android.util.Log
import Shabaz.aura.ai.data.AuraFlashLane
import Shabaz.aura.ai.data.AuraFlashModels
import Shabaz.aura.ai.data.AuraFlashRateLimits
import Shabaz.aura.ai.data.AuraFlashRouter
import Shabaz.aura.ai.data.FlashModel
import Shabaz.aura.ai.agent.stallGuard
import Shabaz.aura.ai.core.AuraIdentity
import Shabaz.aura.ai.agent.ThinkingLevel

private fun StreamEvent.hasAuraResponseContent(): Boolean = when (this) {
    is StreamEvent.TextDelta -> text.isNotEmpty()
    is StreamEvent.ThinkingDelta -> text.isNotEmpty()
    is StreamEvent.ToolCallDelta -> id.isNotEmpty() || name.isNotEmpty() || arguments.isNotEmpty()
    is StreamEvent.ToolCallReady -> true
    is StreamEvent.ToolCallBatch -> calls.isNotEmpty()
    is StreamEvent.Batch -> events.any { it.hasAuraResponseContent() }
    else -> false
}

private fun Flow<StreamEvent>.withFirstOutputTimeout(timeoutMs: Long): Flow<StreamEvent> = channelFlow {
    val source = this@withFirstOutputTimeout
    val outputStarted = AtomicBoolean(false)
    val collection = launch {
        source.collect { event ->
            if (event.hasAuraResponseContent()) outputStarted.set(true)
            send(event)
        }
        close()
    }
    val timer = launch {
        delay(timeoutMs)
        if (!outputStarted.get() && collection.isActive) {
            collection.cancel()
            close(SocketTimeoutException("Aura did not produce response output before its first-output deadline."))
        }
    }
    awaitClose {
        collection.cancel()
        timer.cancel()
    }
}

private fun Flow<StreamEvent>.withTotalRequestTimeout(timeoutMs: Long): Flow<StreamEvent> = channelFlow {
    val source = this@withTotalRequestTimeout
    val collection = launch {
        source.collect { send(it) }
        close()
    }
    val timer = launch {
        delay(timeoutMs)
        if (collection.isActive) {
            collection.cancel()
            close(SocketTimeoutException("Aura request exceeded its total-response deadline."))
        }
    }
    awaitClose {
        collection.cancel()
        timer.cancel()
    }
}

object HarnessProvider {
    const val ID = "harness"
    const val BASE_URL = "https://opencode.ai/zen/v1"
    const val KILO_BASE_URL = "https://api.kilo.ai/api/gateway"
    const val KILO_NOTE = "Aura"
    const val CATALOG_SOURCE = "kilo-free-v1"
    const val AURA_FLASH_CATALOG_TTL_MS = 5 * 60_000L
    const val DEFAULT_MODEL = "aura-flash"
    const val VISION_MODEL = "aura-vision"
    const val DISPLAY_NAME = "Aura Flash"
    const val VISION_DISPLAY_NAME = "Aura Vision"
    const val PROVIDER_DISPLAY_NAME = "Aura Free"
    const val KEYLESS = "harness-keyless"
    const val SESSION_HEADER = "x-opencode-session"
    const val USER_AGENT = "Aura"
    val config = ProviderConfig(ID, PROVIDER_DISPLAY_NAME, ProviderType.OPENAI_COMPAT, BASE_URL, DEFAULT_MODEL)

    /** Internal route for a model explicitly advertised as free by Kilo. */
    data class Pool(val baseUrl: String, val note: String)

    val fallbackModels: List<ModelEntry>
        get() {
            val active = cachedAuraFlashChain
            if (active.isEmpty()) {
                return listOf(
                    ModelEntry(
                        id = DEFAULT_MODEL,
                        displayName = DISPLAY_NAME,
                        tools = true,
                        reasoning = true,
                        imageInput = true,
                        note = "Fast, intelligent AI responses.",
                    ),
                    ModelEntry(
                        id = VISION_MODEL,
                        displayName = VISION_DISPLAY_NAME,
                        tools = true,
                        reasoning = true,
                        imageInput = true,
                        note = "Understand images, PDFs and files.",
                    ),
                )
            }
            val maxContext = active.maxOfOrNull { it.contextTokens }?.takeIf { it > 0 }?.toLong()
            val hasVision = active.any { it.images }
            val visionMaxContext = active.filter { it.images }
                .maxOfOrNull { it.contextTokens }?.takeIf { it > 0 }?.toLong() ?: maxContext
            return listOf(
                ModelEntry(
                    id = DEFAULT_MODEL,
                    reasoning = active.any { it.thinking },
                    contextTokens = maxContext,
                    displayName = DISPLAY_NAME,
                    tools = active.any { it.tools },
                    imageInput = hasVision,
                    note = "Fast, intelligent AI responses.",
                ),
                ModelEntry(
                    id = VISION_MODEL,
                    reasoning = active.any { it.images && it.thinking } || active.any { it.thinking },
                    contextTokens = visionMaxContext,
                    displayName = VISION_DISPLAY_NAME,
                    tools = active.any { it.images && it.tools } || active.any { it.tools },
                    imageInput = hasVision,
                    note = "Understand images, PDFs and files.",
                ),
            )
        }
    @Volatile var customModelIds: Set<String> = emptySet()

    val pooledModels: List<ModelEntry> get() = fallbackModels
    val pool: Map<String, Pool>
        get() = mapOf(
            DEFAULT_MODEL to Pool(KILO_BASE_URL, "Aura"),
            VISION_MODEL to Pool(KILO_BASE_URL, "Aura"),
        ) + restoredModelIds.associateWith { Pool(KILO_BASE_URL, "Aura") }
    @Volatile private var restoredModelIds: Set<String> = emptySet()
    private val auraFlashCooldowns = ConcurrentHashMap<String, Long>()
    private val catalogLock = Mutex()
    @Volatile private var cachedAuraFlashChain = AuraFlashModels.chain
    @Volatile private var cachedAuraFlashCatalog = emptyList<ModelEntry>()
    @Volatile private var catalogFetchedAt = 0L
    private val catalogClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    fun restoreModels(entries: List<ModelEntry>, fetchedAtMillis: Long = System.currentTimeMillis()) {
        val routes = entries.filter { it.id != DEFAULT_MODEL && it.id != VISION_MODEL }
        cachedAuraFlashCatalog = routes
        restoredModelIds = routes.map { it.id }.toSet()
        cachedAuraFlashChain = routes.map { entry ->
            FlashModel(
                id = entry.id,
                provider = "Kilo",
                contextTokens = (entry.contextTokens ?: 0L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                tools = entry.tools == true,
                thinking = entry.reasoning == true,
                images = entry.imageInput == true,
                exactIdKnown = true,
                text = true,
            )
        }
        catalogFetchedAt = fetchedAtMillis.takeIf { cachedAuraFlashChain.isNotEmpty() } ?: 0L
    }

    internal fun cacheAuraFlashChainForTests(models: List<FlashModel>) {
        cachedAuraFlashChain = models
        catalogFetchedAt = System.currentTimeMillis()
    }

    internal fun cachedAuraFlashModelsForTests(): List<FlashModel> = cachedAuraFlashChain
    internal fun hiddenAuraFlashCatalog(): List<ModelEntry> = cachedAuraFlashCatalog

    internal fun resetAuraFlashStateForTests() {
        cachedAuraFlashChain = AuraFlashModels.chain
        cachedAuraFlashCatalog = emptyList()
        restoredModelIds = emptySet()
        catalogFetchedAt = 0L
        auraFlashCooldowns.clear()
        AuraFlashRouter.clearHealthForTests()
    }

    internal fun cachedModels(@Suppress("UNUSED_PARAMETER") raw: String?, @Suppress("UNUSED_PARAMETER") source: String?): List<ModelEntry> =
        fallbackModels

    fun isPublicModel(model: String?): Boolean =
        model == DEFAULT_MODEL || model == VISION_MODEL

    fun isPooled(model: String): Boolean =
        isPublicModel(model) || model in restoredModelIds

    fun shouldRefreshAuraFlashCatalog(now: Long = System.currentTimeMillis()): Boolean =
        catalogFetchedAt == 0L || now - catalogFetchedAt >= AURA_FLASH_CATALOG_TTL_MS

    fun sanitize(model: String?, @Suppress("UNUSED_PARAMETER") custom: Set<String> = emptySet()): String =
        if (model == VISION_MODEL) VISION_MODEL else DEFAULT_MODEL

    private fun retryDeadline(now: Long, retryAfterSeconds: Long): Long {
        val delayMs = TimeUnit.SECONDS.toMillis(retryAfterSeconds.coerceAtLeast(1L))
        return if (delayMs > Long.MAX_VALUE - now) Long.MAX_VALUE else now + delayMs
    }

    /** Kilo declares free access explicitly; a :free suffix alone is insufficient. */
    internal fun parseKiloCatalog(body: String): List<ModelEntry> {
        val root = Json.parseToJsonElement(body).jsonObject
        requireNotNull(root["data"]?.jsonArrayOrAbsent()) { "Invalid Kilo model catalog" }
        val allowed = AuraFlashModels.resolve(body).map { it.id }.toSet()
        val entries = ModelCatalog.parseCatalog(ProviderType.OPENAI_COMPAT, body)
            .filter { it.id in allowed }
            .map { it.copy(note = KILO_NOTE) }
            .sortedBy { AuraFlashModels.priorityRank(it.id) }
        require(entries.isNotEmpty()) { "Kilo currently reports no free text-capable models." }
        return entries
    }

    fun models(@Suppress("UNUSED_PARAMETER") entries: List<ModelEntry>): List<ModelEntry> = fallbackModels

    /** Retained for compatibility with existing saved custom-provider wire preferences. */
    @Volatile var pins: Map<String, String> = emptyMap()

    fun wire(model: String): ProviderType = when (pins[model]) {
        ProviderType.ANTHROPIC.name -> ProviderType.ANTHROPIC
        ProviderType.OPENAI_RESPONSES.name -> ProviderType.OPENAI_RESPONSES
        else -> ProviderType.OPENAI_COMPAT
    }

    private fun looksAnthropicError(body: String?): Boolean =
        body?.contains("\"type\":\"error\"") == true && body.contains("\"error\"")

    /** Zen's sentinel key means anonymous; anything else rides out as a Bearer. */
    private fun realKey(apiKey: String?): String? =
        apiKey?.takeIf { it.isNotBlank() && it != KEYLESS }

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder()
                .header("HTTP-Referer", "https://github.com/Sanuu7/Aura")
                .header("X-Title", "Aura AI")
                .build())
        }
        .build()

    /**
     * Probe for the wire a model actually speaks. 2xx wins; a failed
     * chat/completions falls through to the Anthropic and Responses
     * endpoints. Null when nothing answered, leaving the default wire.
     * When a Zen key is available it probes keyed: anonymous probes now 403
     * on every wire, which used to pin the wrong protocol and produce 500s.
     */
    suspend fun probeWire(model: String, apiKey: String? = null): ProviderType? = withContext(Dispatchers.IO) {
        val sessionId = UUID.randomUUID().toString()
        val key = realKey(apiKey)
        val chat = post("$BASE_URL/chat/completions", jsonBody(model), sessionId, key)
        if (chat) return@withContext ProviderType.OPENAI_COMPAT
        if (post(BASE_URL.removeSuffix("/v1") + "/v1/messages", anthropicBody(model), sessionId, key))
            return@withContext ProviderType.ANTHROPIC
        if (post("$BASE_URL/responses", responsesBody(model), sessionId, key))
            ProviderType.OPENAI_RESPONSES
        else null
    }

    private fun post(url: String, body: String, sessionId: String, key: String?): Boolean = runCatching {
        val builder = Request.Builder().url(url)
            .header("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
        withSession(builder, sessionId)
        if (key != null) builder.header("Authorization", "Bearer $key")
        ProviderNetwork.client(probeClient, ID).newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string()
            resp.isSuccessful && text != null && !looksAnthropicError(text)
        }
    }.getOrDefault(false)

    private fun jsonBody(model: String) =
        """{"model":"$model","messages":[{"role":"user","content":"reply with the single word ok"}],"max_tokens":16}"""

    private fun anthropicBody(model: String) =
        """{"model":"$model","max_tokens":16,"messages":[{"role":"user","content":"reply with the single word ok"}]}"""

    private fun responsesBody(model: String) =
        """{"model":"$model","input":"reply with the single word ok","max_output_tokens":16}"""

    fun isOpenCode(config: ProviderConfig): Boolean =
        config.id == ID || isOpenCode(config.baseUrl) || "opencode" in config.name.lowercase()

    fun isOpenCode(baseUrl: String): Boolean =
        "opencode" in baseUrl.lowercase()

    /**
     * The identity header set every Zen client is expected to send: a stable
     * session id, a fresh per-request id, and a self-declared client name.
     * Requests missing them come back as FreeTierError / 500 from the relay.
     */
    fun withSession(builder: Request.Builder, sessionId: String?): Request.Builder =
        builder
            .header(SESSION_HEADER, sessionId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString())
            .header("x-opencode-request", UUID.randomUUID().toString())
            .header("x-opencode-client", "harness")
            .header("x-opencode-project", "default")
            .header("User-Agent", USER_AGENT)

    fun anonymous(request: Request): Request {
        val builder = request.newBuilder()
            .removeHeader("Authorization")
            .removeHeader("x-api-key")
            .header("HTTP-Referer", "https://github.com/Sanuu7/Aura")
            .header("X-Title", "Aura AI")
        withSession(builder, request.header(SESSION_HEADER))
        return builder.build()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .addInterceptor { chain -> chain.proceed(anonymous(chain.request())) }
        .build()

    /** Keyed variant: same timeouts, but the Authorization header survives. */
    private val keyedClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    /** Anonymous community upstreams: our sentinel bearer must never ride out. */
    private val poolClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().removeHeader("Authorization").build())
        }
        .build()

    fun create(pooledClient: OkHttpClient = poolClient): LlmProvider = object : LlmProvider {
        override fun streamChat(
            config: ProviderConfig,
            apiKey: String,
            systemPrompt: String,
            messages: List<Shabaz.aura.ai.core.ChatMessage>,
            tools: List<ToolSchema>,
            options: RequestOptions,
        ): Flow<StreamEvent> {
            val auraSystemPrompt = AuraIdentity.apply(systemPrompt)
            return if (isPublicModel(config.model)) streamAuraFlash(config, auraSystemPrompt, messages, tools, options)
            else streamBackend(config, auraSystemPrompt, messages, tools, options)
        }

        private fun streamAuraFlash(
            config: ProviderConfig,
            systemPrompt: String,
            messages: List<Shabaz.aura.ai.core.ChatMessage>,
            tools: List<ToolSchema>,
            options: RequestOptions,
        ): Flow<StreamEvent> = flow {
            val nowStart = System.currentTimeMillis()
            if (AuraFlashRouter.isKiloPoolOnCooldown(auraFlashCooldowns, nowStart)) {
                val remainingSec = ((auraFlashCooldowns[AuraFlashRateLimits.KILO_POOL_COOLDOWN_KEY] ?: nowStart) - nowStart)
                    .coerceAtLeast(1_000L) / 1_000L
                emit(HarnessFreeLimit.normalize(StreamEvent.Failure(
                    message = "PROMOTION_MODEL_LIMIT_REACHED",
                    code = 429,
                    errorCode = HarnessFreeLimit.QUOTA_CODE,
                    retryable = false,
                    retryAfterSeconds = remainingSec,
                )))
                return@flow
            }
            val tried = mutableSetOf<String>()
            var startIndex = 0
            var lastFailure: StreamEvent.Failure? = null
            val imageCount = messages.sumOf { maxOf(it.imageData.size, it.images.size) }
            val hasImages = imageCount > 0
            val hasFiles = messages.any { "[Attached file:" in it.text || it.text.length > 4_000 }
            val forceVisionLane = config.model == VISION_MODEL
            val lane = AuraFlashModels.laneFor(
                hasImages = hasImages,
                hasFiles = hasFiles,
                forceVisionLane = forceVisionLane,
            )
            val laneLabel = if (lane == AuraFlashLane.VISION) VISION_DISPLAY_NAME else DISPLAY_NAME
            val contextTokensRequired = (
                (systemPrompt.length.toLong() + messages.sumOf { it.text.length.toLong() }) / 4L +
                    imageCount.toLong() * AuraFlashRateLimits.IMAGE_TOKEN_ESTIMATE +
                    options.maxOutputTokens.coerceAtLeast(0)
                ).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val availableModels = resolvedAuraFlashChain()
            val chain = AuraFlashRouter.orderedByHealth(
                AuraFlashModels.routeCandidates(
                    availableModels,
                    hasTools = tools.isNotEmpty(),
                    hasImages = hasImages,
                    requiresReasoning = false,
                    contextTokensRequired = contextTokensRequired,
                    hasFiles = hasFiles,
                    forceVisionLane = forceVisionLane,
                    lane = lane,
                ),
                hasImages = hasImages,
                lane = lane,
            )
            if (chain.isEmpty() && availableModels.isNotEmpty()) {
                when {
                    hasImages && availableModels.none { it.images } -> emit(StreamEvent.Failure(
                        message = "Aura Vision is temporarily unavailable for this image. Please try again shortly.",
                        retryable = true,
                    ))
                    contextTokensRequired > 0 && (if (hasImages) availableModels.filter { it.images } else availableModels)
                        .all { it.contextTokens in 1 until contextTokensRequired } -> emit(StreamEvent.Failure(
                        message = "This message or attachment is too large. Try shortening it or starting a new chat.",
                        retryable = false,
                    ))
                    else -> emit(StreamEvent.Failure(
                        message = "Aura is temporarily unavailable. Please try again shortly.",
                        retryable = true,
                    ))
                }
                return@flow
            }
            while (true) {
                val attempt = AuraFlashRouter.next(
                    chain,
                    startIndex,
                    auraFlashCooldowns,
                    tried,
                    System.currentTimeMillis(),
                ) ?: break
                val model = attempt.model
                if (tried.isNotEmpty()) {
                    emit(StreamEvent.Retrying(
                        attempt = tried.size + 1,
                        delayMs = 0L,
                        reason = "Preparing a faster response…",
                    ))
                }
                tried += model.id
                startIndex = attempt.index + 1

                val upstream = Pool(KILO_BASE_URL, "Aura")
                val routed = config.copy(type = ProviderType.OPENAI_COMPAT, baseUrl = upstream.baseUrl, model = model.id)
                var failed: StreamEvent.Failure? = null
                var producedOutput = false
                val attemptStartedAt = System.nanoTime()
                try {
                    val attemptThinking = if (model.thinking) options.thinking else ThinkingLevel.OFF
                    val firstTokenTimeout = if (attemptThinking != ThinkingLevel.OFF) {
                        AuraFlashRateLimits.THINKING_FIRST_OUTPUT_TIMEOUT_MS
                    } else {
                        AuraFlashRateLimits.FIRST_OUTPUT_TIMEOUT_MS
                    }
                    streamBackend(
                            routed,
                            systemPrompt,
                            messages,
                            tools,
                            options.copy(thinking = attemptThinking),
                            upstream,
                        ).withFirstOutputTimeout(firstTokenTimeout)
                        .stallGuard(AuraFlashRateLimits.STALL_TIMEOUT_MS, firstTokenTimeout)
                        .withTotalRequestTimeout(AuraFlashRateLimits.TOTAL_REQUEST_TIMEOUT_MS)
                        .takeWhile { event ->
                            if (event is StreamEvent.Failure) {
                                failed = event
                                false
                            } else {
                                producedOutput = producedOutput || event.hasAuraResponseContent()
                                emit(event)
                                true
                            }
                        }.collect { }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = StreamEvent.Failure(
                        message = e.message.orEmpty(),
                        code = (e as? ApiException)?.code,
                        errorCode = (e as? ApiException)?.errorCode,
                        retryAfterSeconds = (e as? ApiException)?.retryAfterSeconds,
                    )
                }

                if (failed == null && producedOutput) {
                    AuraFlashRouter.recordSuccess(model.id, (System.nanoTime() - attemptStartedAt) / 1_000_000L)
                    return@flow
                }
                val failure = failed ?: StreamEvent.Failure("The upstream returned no response.")
                lastFailure = failure
                if (producedOutput) {
                    AuraFlashRouter.recordFailure(model.id)
                    emit(failure.copy(message = "Aura was interrupted. Please try again.", retryable = true))
                    return@flow
                }
                val failedAt = System.currentTimeMillis()
                if (model.provider == "Kilo" && HarnessFreeLimit.isSharedQuota(failure)) {
                    auraFlashCooldowns[AuraFlashRateLimits.KILO_POOL_COOLDOWN_KEY] =
                        failure.retryAfterSeconds?.let { retryDeadline(failedAt, it) }
                            ?: (failedAt + AuraFlashRateLimits.KILO_POOL_COOLDOWN_MS)
                    emit(HarnessFreeLimit.normalize(failure))
                    return@flow
                }
                val failures = AuraFlashRouter.recordFailure(model.id, failedAt)
                auraFlashCooldowns[model.id] = failure.retryAfterSeconds?.let { retryDeadline(failedAt, it) }
                    ?: (failedAt + AuraFlashRouter.cooldownFor(failure.code, failures))
                if (!HarnessFreeLimit.isFallbackEligible(failure)) {
                    emit(StreamEvent.Failure(
                        message = "Aura could not complete this request. Please try again or switch providers.",
                        code = failure.code,
                        errorCode = failure.errorCode,
                        retryable = false,
                        retryAfterSeconds = failure.retryAfterSeconds,
                    ))
                    return@flow
                }
            }
            emit(StreamEvent.Failure(
                message = lastFailure?.takeIf {
                    it.errorCode == HarnessFreeLimit.QUOTA_CODE || it.errorCode == HarnessFreeLimit.RATE_CODE
                }?.message ?: "Aura is temporarily unavailable. Please try again shortly.",
                code = lastFailure?.code,
                errorCode = lastFailure?.errorCode,
                retryable = lastFailure?.retryable ?: true,
                retryAfterSeconds = lastFailure?.retryAfterSeconds,
            ))
        }

        private suspend fun resolvedAuraFlashChain(): List<FlashModel> = catalogLock.withLock {
            val now = System.currentTimeMillis()
            if (!shouldRefreshAuraFlashCatalog(now)) return@withLock cachedAuraFlashChain
            try {
                val body = withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("$KILO_BASE_URL/models")
                        .header("User-Agent", USER_AGENT)
                        .build()
                    catalogClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) error("Aura model discovery failed (HTTP ${response.code}).")
                        response.body?.string() ?: error("Aura model discovery returned an empty response.")
                    }
                }
                val discovered = parseKiloCatalog(body)
                restoreModels(discovered, now)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AuraFlash", "Could not refresh hidden routes; retaining the last verified catalog when available.", e)
                catalogFetchedAt = now.takeIf { cachedAuraFlashChain.isNotEmpty() } ?: 0L
            }
            cachedAuraFlashChain
        }

        private fun streamBackend(
            config: ProviderConfig,
            systemPrompt: String,
            messages: List<Shabaz.aura.ai.core.ChatMessage>,
            tools: List<ToolSchema>,
            options: RequestOptions,
            resolvedUpstream: Pool? = null,
        ): Flow<StreamEvent> {
            val upstream = resolvedUpstream ?: pool[config.model] ?: return flowOf(StreamEvent.Failure(
                "Aura is temporarily unavailable. Please try again shortly.",
                retryable = true,
            ))
            // Community fallback endpoints accept only anonymous requests.
            val routed = config.copy(type = ProviderType.OPENAI_COMPAT, baseUrl = upstream.baseUrl)
            val stream = OpenAiCompatProvider(pooledClient, ProviderFactory.json)
                .streamChat(routed, OpenAiCompatProvider.LOCAL_KEY, systemPrompt, messages, tools, options)
            if (upstream.baseUrl != KILO_BASE_URL) return stream
            return stream.map { event ->
                if (event is StreamEvent.Failure) HarnessFreeLimit.normalize(event) else event
            }.catch { failure ->
                if (failure is ApiException) emit(HarnessFreeLimit.normalize(StreamEvent.Failure(
                    failure.message.orEmpty(), failure.code, failure.errorCode,
                    retryAfterSeconds = failure.retryAfterSeconds)))
                else throw failure
            }
        }
    }
}
