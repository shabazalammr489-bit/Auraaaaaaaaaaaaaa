package Shabaz.aura.ai.llm

import Shabaz.aura.ai.core.ChatExperience
import Shabaz.aura.ai.core.ChatMessage
import Shabaz.aura.ai.core.ImageData
import Shabaz.aura.ai.core.Role
import Shabaz.aura.ai.data.AuraFlashLane
import Shabaz.aura.ai.data.AuraFlashModels
import Shabaz.aura.ai.data.AuraFlashRateLimits
import Shabaz.aura.ai.data.AuraFlashRouter
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for Aura Free (Kilo) fast lane routing, the dedicated Aura-Vision model,
 * instant image/file lane jumping, fail-fast timeouts, quota short-circuiting, and streaming safety.
 */
class KiloFreeModelsTest {

    // Mirrors the real live https://api.kilo.ai/api/gateway/models schema (14 isFree=true + paid decoys).
    private val liveLikeCatalogJson = """
        {"data":[
            {"id":"liquid/lfm-3-1.7b:free","isFree":true,"context_length":262144,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"scaledown/toolcall:free","isFree":true,"context_length":1000000,"supported_parameters":["tool_choice","tools"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"stealth/glyph-cluster","isFree":true,"context_length":256000,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"reflection/beam-contributor","isFree":true,"context_length":1048576,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"~recursive/flint-latest:free","isFree":true,"context_length":262144,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"recursive/flint-v1.1:free","isFree":true,"context_length":262144,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"upstage/solar-mini-4-5-free","isFree":true,"context_length":524288,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"prime-intellect/intellect-4:free","isFree":true,"context_length":1048576,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"openrouter/free","isFree":true,"context_length":200000,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text","image"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"particle-ai/particle-1:free","isFree":true,"context_length":1048576,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text","image"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free","isFree":true,"context_length":256000,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text","audio","image","video"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"kilo-auto/free","isFree":true,"context_length":256000,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"nvidia/nemotron-3.5-super-vl:free","isFree":true,"context_length":1000000,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text","image","video"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"nvidia/nemotron-3.5-lightning:free","isFree":true,"context_length":1000000,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0"}},
            {"id":"google/lyria-4","isFree":false,"context_length":64000,"supported_parameters":["tools"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]},"pricing":{"prompt":"0","completion":"0","request":"0.1"}},
            {"id":"paid/model-with-fake-free:free","isFree":false,"context_length":128000,"supported_parameters":["tools"],"architecture":{"input_modalities":["text","image"],"output_modalities":["text"]},"pricing":{"prompt":"1","completion":"2"}}
        ]}
    """.trimIndent()

    @After
    fun tearDown() {
        HarnessProvider.resetAuraFlashStateForTests()
        HarnessProvider.customModelIds = emptySet()
    }

    private fun restoreLiveCatalog() {
        HarnessProvider.restoreModels(HarnessProvider.parseKiloCatalog(liveLikeCatalogJson))
    }

    private fun sseOk(text: String, finishReason: String = "stop"): String =
        "data: {\"choices\":[{\"delta\":{\"content\":\"$text\"},\"finish_reason\":\"$finishReason\"}]}\n\ndata: [DONE]\n\n"

    private fun mockClient(handler: (Request, String) -> Response): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = req.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }.orEmpty()
            handler(req, body)
        }.build()

    private fun jsonResponse(req: Request, code: Int, body: String, mediaType: String = "application/json", retryAfter: String? = null): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .apply { if (retryAfter != null) header("Retry-After", retryAfter) }
            .body(body.toResponseBody(mediaType.toMediaType()))
            .build()

    private fun modelIdOf(body: String): String =
        Json.parseToJsonElement(body).jsonObject["model"]!!.jsonPrimitive.content

    @Test
    fun `catalog parses all 14 free entries in fast-chat order and exposes Aura-Flash plus Aura-Vision`() {
        val parsed = HarnessProvider.parseKiloCatalog(liveLikeCatalogJson)
        assertEquals(14, parsed.size)
        val ids = parsed.map { it.id }

        // Fastest live-verified chat/build priority order
        assertEquals("kilo-auto/free", ids[0])
        assertEquals("particle-ai/particle-1:free", ids[1])
        assertEquals("upstage/solar-mini-4-5-free", ids[2])
        assertEquals("reflection/beam-contributor", ids[3])
        assertEquals("nvidia/nemotron-3.5-lightning:free", ids[4])
        assertEquals("liquid/lfm-3-1.7b:free", ids.last())

        // Non-:free suffix models are included via isFree == true
        assertTrue("reflection/beam-contributor" in ids)
        assertTrue("stealth/glyph-cluster" in ids)
        assertTrue("upstage/solar-mini-4-5-free" in ids)
        assertTrue("~recursive/flint-latest:free" in ids)
        assertTrue("scaledown/toolcall:free" in ids)

        // Paid models excluded even with $0 base price or :free suffix
        assertFalse("google/lyria-4" in ids)
        assertFalse("paid/model-with-fake-free:free" in ids)

        // Public branding exposes Aura-Flash + separate Aura-Vision model
        assertEquals("Aura Free", HarnessProvider.PROVIDER_DISPLAY_NAME)
        val publicModels = HarnessProvider.fallbackModels
        assertEquals(listOf("aura-flash", "aura-vision"), publicModels.map { it.id })
        assertEquals(listOf("Aura-Flash", "Aura-Vision"), publicModels.map { it.displayName })
        assertEquals("Aura-Flash", ChatExperience.modelLabel(HarnessProvider.DEFAULT_MODEL))
        assertEquals("Aura-Vision", ChatExperience.modelLabel(HarnessProvider.VISION_MODEL))
        assertEquals("Aura-Vision", ChatExperience.providerModelLabel(HarnessProvider.ID, HarnessProvider.VISION_MODEL))
        assertEquals("aura-vision", HarnessProvider.sanitize("aura-vision"))
        assertEquals("aura-flash", HarnessProvider.sanitize("some-old-raw-id"))
        assertTrue(HarnessProvider.isPooled(HarnessProvider.VISION_MODEL))
    }

    @Test
    fun `fast chat default model works first and preserves anonymous headers`() = runBlocking {
        restoreLiveCatalog()
        val tried = mutableListOf<String>()
        val client = mockClient { req, body ->
            assertEquals("${HarnessProvider.KILO_BASE_URL}/chat/completions", req.url.toString())
            assertNull(req.header("Authorization"))
            assertNull(req.header(HarnessProvider.SESSION_HEADER))
            tried += modelIdOf(body)
            jsonResponse(req, 200, sseOk("Fast reply"), "text/event-stream")
        }

        val events = HarnessProvider.create(client).streamChat(
            HarnessProvider.config,
            HarnessProvider.KEYLESS,
            "System prompt",
            listOf(ChatMessage(Role.USER, "Hi there")),
            emptyList(),
            RequestOptions(),
        ).toList()

        assertEquals(listOf("kilo-auto/free"), tried)
        assertEquals("Fast reply", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
        assertFalse(events.any { it is StreamEvent.Failure })
        assertFalse(events.any { it is StreamEvent.Retrying })
    }

    @Test
    fun `fast chat fallback follows fastest verified models before secondary ones`() = runBlocking {
        restoreLiveCatalog()
        val tried = mutableListOf<String>()
        val client = mockClient { req, body ->
            tried += modelIdOf(body)
            when (tried.size) {
                1 -> jsonResponse(req, 500, """{"error":"internal error"}""")
                2 -> jsonResponse(req, 502, """{"error":"bad gateway"}""")
                3 -> jsonResponse(req, 503, """{"error":"service unavailable"}""")
                4 -> jsonResponse(req, 504, """{"error":"gateway timeout"}""")
                else -> jsonResponse(req, 200, sseOk("Fallback succeeded"))
            }
        }

        val events = HarnessProvider.create(client).streamChat(
            HarnessProvider.config,
            HarnessProvider.KEYLESS,
            "System",
            listOf(ChatMessage(Role.USER, "Build a simple counter widget")),
            emptyList(),
            RequestOptions(),
        ).toList()

        assertEquals(
            listOf(
                "kilo-auto/free",
                "particle-ai/particle-1:free",
                "upstage/solar-mini-4-5-free",
                "reflection/beam-contributor",
                "nvidia/nemotron-3.5-lightning:free",
            ),
            tried,
        )
        assertEquals("Fallback succeeded", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
        val retries = events.filterIsInstance<StreamEvent.Retrying>()
        assertEquals(4, retries.size)
        assertTrue(retries.none { it.reason.contains("nemotron") || it.reason.contains("kilo-auto") || it.reason.contains("particle") || it.reason.contains("solar") || it.reason.contains("beam") })
    }

    @Test
    fun `image attached on Aura-Flash instantly jumps to fast vision lane and preserves all images`() = runBlocking {
        restoreLiveCatalog()
        val tried = mutableListOf<String>()
        val sentBodies = mutableListOf<String>()
        val sampleImage = ImageData(mime = "image/png", base64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")
        val secondImage = ImageData(mime = "image/jpeg", base64 = "/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAP//////////////////////////////////////////////////////////////////////////////////////wgALCAABAAEBAREA/8QAFBABAAAAAAAAAAAAAAAAAAAAAP/aAAgBAQABPxA=")
        val client = mockClient { req, body ->
            tried += modelIdOf(body)
            sentBodies += body
            if (tried.size == 1) {
                jsonResponse(req, 503, """{"error":{"message":"Provider temporarily busy"}}""")
            } else {
                jsonResponse(req, 200, sseOk("Saw both images"))
            }
        }

        val events = HarnessProvider.create(client).streamChat(
            HarnessProvider.config,
            HarnessProvider.KEYLESS,
            "You are helpful.",
            listOf(
                ChatMessage(
                    role = Role.USER,
                    text = "Solve this math problem from both photos",
                    images = emptyList(),
                    imageData = listOf(sampleImage, secondImage),
                ),
            ),
            emptyList(),
            RequestOptions(),
        ).toList()

        // Must jump straight to live-verified fast vision models (openrouter/free -> particle-1:free), skipping text-only AND broken super-vl/nano-omni
        assertEquals(
            listOf(
                "openrouter/free",
                "particle-ai/particle-1:free",
            ),
            tried,
        )
        for (body in sentBodies) {
            assertTrue(body.contains("data:image/png;base64,${sampleImage.base64}"))
            assertTrue(body.contains("data:image/jpeg;base64,${secondImage.base64}"))
            assertTrue(body.contains("Solve this math problem from both photos"))
        }
        assertEquals("Saw both images", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
        val retry = events.filterIsInstance<StreamEvent.Retrying>().single()
        assertTrue(retry.reason.contains("Aura-Vision"))
        assertFalse(retry.reason.contains("openrouter"))
    }

    @Test
    fun `explicit Aura-Vision model routes directly to vision lane even for text follow-ups`() = runBlocking {
        restoreLiveCatalog()
        val tried = mutableListOf<String>()
        val client = mockClient { req, body ->
            tried += modelIdOf(body)
            jsonResponse(req, 200, sseOk("Vision lane active"))
        }

        val events = HarnessProvider.create(client).streamChat(
            HarnessProvider.config.copy(model = HarnessProvider.VISION_MODEL),
            HarnessProvider.KEYLESS,
            "System",
            listOf(ChatMessage(Role.USER, "Explain that diagram further")),
            emptyList(),
            RequestOptions(),
        ).toList()

        assertEquals(listOf("openrouter/free"), tried)
        assertEquals("Vision lane active", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
    }

    @Test
    fun `file attachments jump directly to fast 1M-context file lane`() = runBlocking {
        restoreLiveCatalog()
        val tried = mutableListOf<String>()
        val client = mockClient { req, body ->
            tried += modelIdOf(body)
            when (tried.size) {
                1 -> jsonResponse(req, 429, """{"error":"busy"}""")
                2 -> jsonResponse(req, 503, """{"error":"down"}""")
                else -> jsonResponse(req, 200, sseOk("Read attached file"))
            }
        }

        val events = HarnessProvider.create(client).streamChat(
            HarnessProvider.config,
            HarnessProvider.KEYLESS,
            "System",
            listOf(ChatMessage(Role.USER, "Summarize this\n[Attached file: report.pdf | 12 KB]\nKey metrics...")),
            emptyList(),
            RequestOptions(),
        ).toList()

        assertEquals(
            listOf(
                "particle-ai/particle-1:free",
                "reflection/beam-contributor",
                "nvidia/nemotron-3.5-lightning:free",
            ),
            tried,
        )
        assertEquals("Read attached file", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
    }

    @Test
    fun `fail-fast timeouts are tightened for responsive switching`() {
        assertEquals(12_000L, AuraFlashRateLimits.FIRST_OUTPUT_TIMEOUT_MS)
        assertEquals(22_000L, AuraFlashRateLimits.THINKING_FIRST_OUTPUT_TIMEOUT_MS)
        assertEquals(30_000L, AuraFlashRateLimits.STALL_TIMEOUT_MS)
    }

    @Test
    fun `image-only request omits empty text block and refuses text-only catalog honestly`() = runBlocking {
        val image = ImageData(mime = "image/png", base64 = "AAAA")
        val bodyJson = OpenAiCompatProvider(OkHttpClient(), ProviderFactory.json).buildRequestBody(
            HarnessProvider.config.copy(model = "openrouter/free"),
            "System",
            listOf(ChatMessage(role = Role.USER, text = "", imageData = listOf(image))),
            emptyList(),
            RequestOptions(),
        )
        val userContent = bodyJson["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonArray
        assertEquals(1, userContent.size)
        assertEquals("image_url", userContent[0].jsonObject["type"]!!.jsonPrimitive.content)

        val textOnlyCatalog = """{"data":[
            {"id":"nvidia/nemotron-3.5-lightning:free","isFree":true,"context_length":1000000,"supported_parameters":["tools","reasoning"],"architecture":{"input_modalities":["text"],"output_modalities":["text"]}}
        ]}"""
        HarnessProvider.restoreModels(HarnessProvider.parseKiloCatalog(textOnlyCatalog))
        assertTrue(HarnessProvider.fallbackModels.all { it.imageInput == false })

        var networkCalled = false
        val client = mockClient { req, _ ->
            networkCalled = true
            jsonResponse(req, 200, sseOk("Should never happen"))
        }
        val events = HarnessProvider.create(client).streamChat(
            HarnessProvider.config.copy(model = HarnessProvider.VISION_MODEL),
            HarnessProvider.KEYLESS,
            "System",
            listOf(ChatMessage(role = Role.USER, text = "", imageData = listOf(image))),
            emptyList(),
            RequestOptions(),
        ).toList()

        assertFalse(networkCalled)
        val failure = events.filterIsInstance<StreamEvent.Failure>().single()
        assertTrue(failure.message.contains("vision-capable", ignoreCase = true))
    }

    @Test
    fun `model specific 429 falls back but PROMOTION_MODEL_LIMIT_REACHED stops immediately`() = runBlocking {
        restoreLiveCatalog()

        val rateTried = mutableListOf<String>()
        val rateClient = mockClient { req, body ->
            rateTried += modelIdOf(body)
            if (rateTried.size == 1) {
                jsonResponse(req, 429, """{"error":{"message":"Too many requests for this model"}}""", retryAfter = "30")
            } else {
                jsonResponse(req, 200, sseOk("Recovered on Particle"))
            }
        }
        val rateEvents = HarnessProvider.create(rateClient).streamChat(
            HarnessProvider.config,
            HarnessProvider.KEYLESS,
            "System",
            listOf(ChatMessage(Role.USER, "Hello")),
            emptyList(),
            RequestOptions(),
        ).toList()
        assertEquals(listOf("kilo-auto/free", "particle-ai/particle-1:free"), rateTried)
        assertEquals("Recovered on Particle", rateEvents.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })

        HarnessProvider.resetAuraFlashStateForTests()
        restoreLiveCatalog()
        val quotaTried = mutableListOf<String>()
        val quotaClient = mockClient { req, body ->
            quotaTried += modelIdOf(body)
            jsonResponse(
                req,
                429,
                """{"error":{"code":"PROMOTION_MODEL_LIMIT_REACHED","message":"Free allowance exhausted"}}""",
                retryAfter = "1800",
            )
        }
        val quotaEvents = HarnessProvider.create(quotaClient).streamChat(
            HarnessProvider.config,
            HarnessProvider.KEYLESS,
            "System",
            listOf(ChatMessage(Role.USER, "Hello")),
            emptyList(),
            RequestOptions(),
        ).toList()
        assertEquals(1, quotaTried.size)
        val quotaFailure = quotaEvents.filterIsInstance<StreamEvent.Failure>().single()
        assertEquals(HarnessFreeLimit.QUOTA_CODE, quotaFailure.errorCode)
        assertEquals(false, quotaFailure.retryable)
        assertTrue(quotaFailure.message.contains("1800"))
        assertFalse(quotaFailure.message.contains("kilo-auto"))

        var calledAgain = false
        val skippedEvents = HarnessProvider.create(mockClient { req, _ ->
            calledAgain = true
            jsonResponse(req, 200, sseOk("nope"))
        }).streamChat(
            HarnessProvider.config,
            HarnessProvider.KEYLESS,
            "System",
            listOf(ChatMessage(Role.USER, "Hello again")),
            emptyList(),
            RequestOptions(),
        ).toList()
        assertFalse(calledAgain)
        assertEquals(HarnessFreeLimit.QUOTA_CODE, skippedEvents.filterIsInstance<StreamEvent.Failure>().single().errorCode)
    }

    @Test
    fun `empty response triggers fallback and chat history is preserved`() = runBlocking {
        restoreLiveCatalog()
        val tried = mutableListOf<String>()
        var secondBody = ""
        val client = mockClient { req, body ->
            tried += modelIdOf(body)
            if (tried.size == 1) {
                jsonResponse(req, 200, "data: [DONE]\n\n", "text/event-stream")
            } else {
                secondBody = body
                jsonResponse(req, 200, sseOk("History intact"), "text/event-stream")
            }
        }

        val events = HarnessProvider.create(client).streamChat(
            HarnessProvider.config,
            HarnessProvider.KEYLESS,
            "Keep context",
            listOf(
                ChatMessage(Role.USER, "My favorite number is 42"),
                ChatMessage(Role.ASSISTANT, "Got it, 42!"),
                ChatMessage(Role.USER, "What is my favorite number?"),
            ),
            emptyList(),
            RequestOptions(),
        ).toList()

        assertEquals(listOf("kilo-auto/free", "particle-ai/particle-1:free"), tried)
        assertTrue(secondBody.contains("My favorite number is 42"))
        assertTrue(secondBody.contains("Got it, 42!"))
        assertTrue(secondBody.contains("What is my favorite number?"))
        assertEquals("History intact", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
    }

    @Test
    fun `health ordering preserves lane priority for healthy models and demotes failing ones`() {
        restoreLiveCatalog()
        val base = AuraFlashModels.resolve(liveLikeCatalogJson)

        AuraFlashRouter.recordSuccess("liquid/lfm-3-1.7b:free", 50L)
        AuraFlashRouter.recordSuccess("kilo-auto/free", 500L)
        val orderedChat = AuraFlashRouter.orderedByHealth(base, hasImages = false, lane = AuraFlashLane.FAST_CHAT)
        assertEquals("kilo-auto/free", orderedChat[0].id)
        assertEquals("particle-ai/particle-1:free", orderedChat[1].id)
        assertEquals("upstage/solar-mini-4-5-free", orderedChat[2].id)
        assertEquals("reflection/beam-contributor", orderedChat[3].id)

        val visionCandidates = AuraFlashModels.routeCandidates(base, hasTools = false, hasImages = true)
        val orderedVision = AuraFlashRouter.orderedByHealth(visionCandidates, hasImages = true, lane = AuraFlashLane.VISION)
        assertEquals(
            listOf(
                "openrouter/free",
                "particle-ai/particle-1:free",
                "nvidia/nemotron-3.5-super-vl:free",
                "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
            ),
            orderedVision.map { it.id },
        )

        AuraFlashRouter.recordFailure("kilo-auto/free")
        val afterFailure = AuraFlashRouter.orderedByHealth(base, hasImages = false, lane = AuraFlashLane.FAST_CHAT)
        assertEquals("particle-ai/particle-1:free", afterFailure[0].id)
        assertEquals("kilo-auto/free", afterFailure.last().id)
    }

    @Test
    fun `partial streamed output does not duplicate answer via fallback`() = runBlocking {
        restoreLiveCatalog()
        val tried = mutableListOf<String>()
        val client = mockClient { req, body ->
            tried += modelIdOf(body)
            val partial = "data: {\"choices\":[{\"delta\":{\"content\":\"Partial answer \"}}]}\n\n" +
                "data: {\"error\":{\"code\":503,\"message\":\"Stream dropped\"}}\n\n"
            jsonResponse(req, 200, partial, "text/event-stream")
        }

        val events = HarnessProvider.create(client).streamChat(
            HarnessProvider.config,
            HarnessProvider.KEYLESS,
            "System",
            listOf(ChatMessage(Role.USER, "Explain gravity")),
            emptyList(),
            RequestOptions(),
        ).toList()

        assertEquals(1, tried.size)
        assertEquals("Partial answer ", events.filterIsInstance<StreamEvent.TextDelta>().joinToString("") { it.text })
        assertNotNull(events.filterIsInstance<StreamEvent.Failure>().singleOrNull())
    }

    @Test
    fun `custom user-added providers are completely unaffected`() {
        val custom = ProviderConfig("custom-openai-1", "My OpenAI", ProviderType.OPENAI_COMPAT, "https://api.openai.com/v1", "gpt-4o")
        val req = ModelCatalog.buildRequest(custom, "sk-user-secret")
        assertEquals("https://api.openai.com/v1/models", req.url.toString())
        assertEquals("Bearer sk-user-secret", req.header("Authorization"))
        assertNull(req.header(HarnessProvider.SESSION_HEADER))
        assertFalse(HarnessProvider.isOpenCode(custom))
        assertFalse(custom.id == HarnessProvider.ID)
    }
}
