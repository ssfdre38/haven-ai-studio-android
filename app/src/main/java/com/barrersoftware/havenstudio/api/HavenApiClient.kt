package com.barrersoftware.havenstudio.api

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class HavenApiClient {

    private val probeHttp = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .writeTimeout(2500, TimeUnit.MILLISECONDS)
        .build()

    private val quickHttp = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val streamHttp = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun normalizeBase(url: String): String {
        val trimmed = url.trim().trimEnd('/')
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    private fun Request.Builder.withAuth(token: String): Request.Builder {
        if (token.isNotBlank() && token != "noauth") {
            header("Authorization", "Bearer $token")
        }
        return this
    }

    private fun checkAuthFailure(resp: Response) {
        if (resp.code == 401) {
            throw HavenAuthExpiredException()
        }
    }

    // ── QR Payload Parsing & Multi-IP Parallel Auto-Discovery ────────────────

    fun parseQrPayload(raw: String): QrPairingPayload? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val j = JSONObject(trimmed)
            val code = j.optString("code", "").trim().uppercase()
            if (code.length < 4) return null
            val port = j.optInt("port", 18799)
            val username = j.optString("username", "")
            val meshProvider = j.optString("mesh_provider", "").trim()
            val meshFqdn = j.optString("mesh_fqdn", "").trim()
            val ips = mutableListOf<String>()
            if (meshFqdn.isNotBlank()) ips.add(meshFqdn)
            j.optJSONArray("ips")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).trim().takeIf { it.isNotBlank() && !it.startsWith("169.254.") }?.let { ips.add(it) }
                }
            }
            val singleIp = j.optString("ip", "").trim()
            if (singleIp.isNotBlank() && singleIp !in ips) ips.add(singleIp)
            val singleHost = j.optString("host", "").trim()
            if (singleHost.isNotBlank() && singleHost !in ips) ips.add(singleHost)
            if (ips.isEmpty()) return null
            QrPairingPayload(
                ips = ips.distinct(),
                port = port,
                code = code,
                username = username,
                meshProvider = meshProvider,
                meshFqdn = meshFqdn
            )
        }.getOrNull()
    }

    suspend fun raceReachableServerUrl(ips: List<String>, port: Int): String? = withContext(Dispatchers.IO) {
        coroutineScope {
            val candidates = ips
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("169.254.") }
                .map { ip ->
                    if (ip.startsWith("http://", true) || ip.startsWith("https://", true)) {
                        ip.trimEnd('/')
                    } else {
                        "http://$ip:$port"
                    }
                }
                .distinct()

            if (candidates.isEmpty()) return@coroutineScope null

            val results = Channel<String?>(candidates.size)
            val jobs = candidates.map { candidate ->
                launch {
                    val reachable = runCatching {
                        val req = Request.Builder()
                            .url("$candidate/api/auth/config")
                            .get()
                            .build()
                        probeHttp.newCall(req).execute().use { it.isSuccessful }
                    }.getOrDefault(false)
                    results.trySend(if (reachable) candidate else null)
                }
            }

            var winner: String? = null
            repeat(candidates.size) {
                val res = results.receive()
                if (res != null && winner == null) {
                    winner = res
                    jobs.forEach { if (it.isActive) it.cancel() }
                    return@coroutineScope winner
                }
            }
            winner
        }
    }

    // ── Authentication & Mobile Pairing ──────────────────────────────────────

    suspend fun getAuthConfig(serverUrl: String): Result<AuthConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBase(serverUrl)}/api/auth/config")
                .get()
                .build()
            quickHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Server returned HTTP ${resp.code}")
                val j = JSONObject(resp.body?.string() ?: "{}")
                AuthConfig(
                    requireAuth = j.optBoolean("require_auth", true),
                    allowRegistration = j.optBoolean("allow_registration", true),
                    hasUsers = j.optBoolean("has_users", true),
                    version = j.optString("version", "")
                )
            }
        }
    }

    suspend fun login(serverUrl: String, username: String, password: String): Result<UserSession> =
        authFormCall(serverUrl, "/api/auth/login", username, password, null)

    suspend fun register(
        serverUrl: String,
        username: String,
        password: String,
        email: String? = null
    ): Result<UserSession> = authFormCall(serverUrl, "/api/auth/register", username, password, email)

    private suspend fun authFormCall(
        serverUrl: String,
        endpoint: String,
        username: String,
        password: String,
        email: String?
    ): Result<UserSession> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBase(serverUrl)
            val fb = FormBody.Builder()
                .add("username", username.trim())
                .add("password", password)
            if (!email.isNullOrBlank()) fb.add("email", email.trim())

            val req = Request.Builder()
                .url("$base$endpoint")
                .post(fb.build())
                .build()

            quickHttp.newCall(req).execute().use { resp ->
                val raw = resp.body?.string() ?: "{}"
                val j = runCatching { JSONObject(raw) }.getOrNull()
                if (!resp.isSuccessful) {
                    error(j?.optString("error")?.ifBlank { null } ?: "Auth failed (HTTP ${resp.code})")
                }
                val token = j?.optString("access_token").orEmpty()
                val userObj = j?.optJSONObject("user")
                val uName = userObj?.optString("username")?.ifBlank { username.trim() } ?: username.trim()
                val isAdmin = userObj?.optBoolean("is_admin", false) ?: false
                if (token.isBlank()) error("No access token returned by server.")
                UserSession(serverUrl = base, token = token, username = uName, isAdmin = isAdmin)
            }
        }
    }

    suspend fun confirmPairing(serverUrl: String, code: String): Result<UserSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizeBase(serverUrl)
                val deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                val payload = JSONObject()
                    .put("code", code.trim().uppercase())
                    .put("device_name", deviceLabel)
                    .toString()

                val req = Request.Builder()
                    .url("$base/api/auth/mobile/pair/confirm")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()

                quickHttp.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string() ?: "{}"
                    val j = runCatching { JSONObject(raw) }.getOrNull()
                    if (!resp.isSuccessful) {
                        error(j?.optString("error")?.ifBlank { null } ?: "Pairing failed (HTTP ${resp.code})")
                    }
                    val token = j?.optString("token").orEmpty()
                    val userObj = j?.optJSONObject("user")
                    val uName = userObj?.optString("username")?.ifBlank { "User" } ?: "User"
                    val isAdmin = userObj?.optBoolean("is_admin", false) ?: false
                    if (token.isBlank()) error("Pairing returned no token.")
                    UserSession(serverUrl = base, token = token, username = uName, isAdmin = isAdmin)
                }
            }
        }

    // ── Synced SQLite Conversations ──────────────────────────────────────────

    suspend fun listConversations(session: UserSession): Result<List<ConversationSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/conversations")
                    .withAuth(session.token)
                    .get()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val arr = JSONArray(resp.body?.string()?.trim()?.ifBlank { "[]" } ?: "[]")
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val id = o.optString("id")
                            if (id.isNotBlank()) {
                                add(
                                    ConversationSummary(
                                        id = id,
                                        title = o.optString("title", "Conversation").ifBlank { "Conversation" },
                                        updatedAt = o.optString("updated_at", o.optString("created_at", ""))
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

    suspend fun getConversationMessages(session: UserSession, conversationId: String): Result<List<ChatUiMessage>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val enc = URLEncoder.encode(conversationId, "UTF-8")
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/conversations/$enc/messages")
                    .withAuth(session.token)
                    .get()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val arr = JSONArray(resp.body?.string()?.trim()?.ifBlank { "[]" } ?: "[]")
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val role = o.optString("role", "assistant")
                            val content = o.optString("content", "")
                            if (role == "user" || role == "assistant") {
                                add(
                                    ChatUiMessage(
                                        id = "db_${o.optInt("id", i)}_$i",
                                        role = role,
                                        content = content
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

    suspend fun deleteConversation(session: UserSession, conversationId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val enc = URLEncoder.encode(conversationId, "UTF-8")
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/conversations/$enc")
                    .withAuth(session.token)
                    .delete()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                }
            }
        }

    // ── Companion & Stack Status ─────────────────────────────────────────────

    suspend fun getCompanion(session: UserSession): Result<CompanionProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/companion")
                    .withAuth(session.token)
                    .get()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    parseCompanion(JSONObject(resp.body?.string() ?: "{}"))
                }
            }
        }

    suspend fun updateCompanion(session: UserSession, profile: CompanionProfile): Result<CompanionProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val traitsArr = JSONArray()
                profile.traits.forEach { traitsArr.put(it) }
                val body = JSONObject()
                    .put("name", profile.name)
                    .put("avatar", profile.avatar)
                    .put("tagline", profile.tagline)
                    .put("personality", profile.personality)
                    .put("traits", traitsArr)
                    .put("system_prompt", profile.systemPrompt)
                    .toString()

                val req = Request.Builder()
                    .url("${session.serverUrl}/api/companion")
                    .withAuth(session.token)
                    .put(body.toRequestBody(jsonMediaType))
                    .build()

                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    val raw = resp.body?.string() ?: "{}"
                    val j = JSONObject(raw)
                    if (!resp.isSuccessful) error(j.optString("error", "Update failed (HTTP ${resp.code})"))
                    parseCompanion(j.optJSONObject("companion") ?: j)
                }
            }
        }

    private fun parseCompanion(j: JSONObject): CompanionProfile {
        val traits = mutableListOf<String>()
        j.optJSONArray("traits")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { traits.add(it) }
            }
        }
        return CompanionProfile(
            name = j.optString("name", "Haven").ifBlank { "Haven" },
            avatar = j.optString("avatar", "✦").ifBlank { "✦" },
            tagline = j.optString("tagline", "Your local sovereign AI companion — running 100% on your hardware."),
            personality = j.optString("personality", ""),
            traits = traits,
            systemPrompt = j.optString("system_prompt", "")
        )
    }

    suspend fun getStackStatus(session: UserSession): Result<StackStatus> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/stack/status")
                    .withAuth(session.token)
                    .get()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val j = JSONObject(resp.body?.string() ?: "{}")
                    val cp = j.optJSONObject("control_plane")
                    val llm = j.optJSONObject("llm")
                    val diff = j.optJSONObject("diffusion")
                    val hmb = j.optJSONObject("hmb")
                    val hmbStats = hmb?.optJSONObject("stats")
                    val agy = j.optJSONObject("agy")
                    StackStatus(
                        controlPlaneVersion = cp?.optString("version", "2.0.5") ?: "2.0.5",
                        llmOnline = llm?.optBoolean("online", false) ?: false,
                        llmEngine = llm?.optString("engine", "haven-cpp") ?: "haven-cpp",
                        llmUrl = llm?.optString("url", "") ?: "",
                        llmModelCount = llm?.optInt("model_count", 0) ?: 0,
                        diffusionOnline = diff?.optBoolean("online", false) ?: false,
                        diffusionEngine = diff?.optString("engine", "haven-diffusion") ?: "haven-diffusion",
                        diffusionUrl = diff?.optString("url", "") ?: "",
                        diffusionModelCount = diff?.optInt("model_count", 0) ?: 0,
                        diffusionLoraCount = diff?.optInt("lora_count", 0) ?: 0,
                        hmbOnline = hmb?.optBoolean("online", false) ?: false,
                        hmbTotalMemories = hmbStats?.optInt("total_memories", 0) ?: 0,
                        hmbBinaryBytes = hmbStats?.optLong("binary_hmb_bytes", 0L) ?: 0L,
                        agyDetected = agy?.optBoolean("detected", false) ?: false,
                        agyActive = agy?.optBoolean("active", false) ?: false,
                        agyPermissionMode = agy?.optString("permission_mode", "sandbox") ?: "sandbox",
                        agyModelCount = agy?.optInt("model_count", 0) ?: 0,
                        agyRawModelCount = agy?.optInt("raw_model_count", 0) ?: 0,
                        agyActiveWorkers = agy?.optInt("active_workers", 0) ?: 0,
                        agySyncIntervalMin = agy?.optInt("sync_interval_minutes", 30) ?: 30
                    )
                }
            }
        }

    suspend fun listModels(session: UserSession): Result<List<LlmModelItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/models")
                    .withAuth(session.token)
                    .get()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val raw = resp.body?.string()?.trim() ?: "[]"
                    val list = mutableListOf<LlmModelItem>()
                    val arr = if (raw.startsWith("[")) JSONArray(raw)
                    else JSONObject(raw).optJSONArray("models") ?: JSONObject(raw).optJSONArray("data") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val el = arr.opt(i)
                        if (el is JSONObject) {
                            val id = el.optString("id").ifBlank { el.optString("name") }
                            val name = el.optString("name").ifBlank { id }
                            val backend = el.optString("backend_name", "")
                            val backendType = el.optString("backend_type", "")
                            val efforts = buildList {
                                el.optJSONArray("efforts")?.let { ea ->
                                    for (j in 0 until ea.length()) {
                                        ea.optString(j).takeIf { it.isNotBlank() }?.let { add(it) }
                                    }
                                }
                            }
                            if (id.isNotBlank()) list.add(LlmModelItem(id, name, backend, efforts, backendType))
                        } else if (el is String && el.isNotBlank()) {
                            list.add(LlmModelItem(el, el))
                        }
                    }
                    list
                }
            }
        }

    // ── SSE Chat Fallback (/v1/chat/completions) ─────────────────────────────

    suspend fun streamChatCompletion(
        session: UserSession,
        model: String,
        companion: CompanionProfile,
        history: List<ChatUiMessage>,
        onDelta: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val msgs = JSONArray()
            val sysParts = buildList {
                add("You are ${companion.name}.")
                if (companion.personality.isNotBlank()) add(companion.personality)
                if (companion.traits.isNotEmpty()) add("Key traits: ${companion.traits.joinToString(", ")}.")
                if (companion.systemPrompt.isNotBlank()) add(companion.systemPrompt)
            }.joinToString("\n\n")
            msgs.put(JSONObject().put("role", "system").put("content", sysParts))

            history.takeLast(20).forEach { m ->
                if (m.role == "user" || m.role == "assistant") {
                    if (m.role == "user" && !m.imageBase64.isNullOrBlank()) {
                        val contentArr = JSONArray()
                        contentArr.put(JSONObject().put("type", "text").put("text", m.content.ifBlank { "Describe this image." }))
                        contentArr.put(
                            JSONObject().put("type", "image_url").put(
                                "image_url",
                                JSONObject().put("url", "data:image/jpeg;base64,${m.imageBase64}")
                            )
                        )
                        msgs.put(JSONObject().put("role", "user").put("content", contentArr))
                    } else if (m.content.isNotBlank()) {
                        msgs.put(JSONObject().put("role", m.role).put("content", m.content))
                    }
                }
            }

            val payload = JSONObject()
                .put("model", model)
                .put("stream", true)
                .put("messages", msgs)
                .toString()

            val req = Request.Builder()
                .url("${session.serverUrl}/v1/chat/completions")
                .withAuth(session.token)
                .header("Accept", "text/event-stream")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            val acc = StringBuilder()
            streamHttp.newCall(req).execute().use { resp ->
                checkAuthFailure(resp)
                if (!resp.isSuccessful) {
                    val errText = resp.body?.string().orEmpty()
                    val errMsg = runCatching { JSONObject(errText).optString("error") }.getOrNull()
                    error(errMsg?.ifBlank { null } ?: "Chat failed (HTTP ${resp.code})")
                }
                val body = resp.body ?: error("Empty response stream")
                val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val clean = line!!.trim().removePrefix("\uFEFF")
                    if (!clean.startsWith("data:")) continue
                    val data = clean.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    runCatching {
                        val chunk = JSONObject(data)
                        val choices = chunk.optJSONArray("choices") ?: return@runCatching
                        if (choices.length() > 0) {
                            val delta = choices.getJSONObject(0).optJSONObject("delta")
                            val token = delta?.optString("content", "") ?: ""
                            if (token.isNotEmpty()) {
                                acc.append(token)
                                onDelta(token)
                            }
                        }
                    }
                }
            }
            acc.toString()
        }
    }

    // ── Haven Diffusion Studio ────────────────────────────────────────────────

    suspend fun getDiffusionModels(session: UserSession): Result<List<String>> =
        fetchStringArray(session, "/api/diffusion/models", "models")

    suspend fun getDiffusionLoras(session: UserSession): Result<List<String>> =
        fetchStringArray(session, "/api/diffusion/loras", "loras")

    suspend fun getDiffusionGallery(session: UserSession): Result<List<String>> =
        fetchStringArray(session, "/api/diffusion/gallery", "images")

    private suspend fun fetchStringArray(session: UserSession, path: String, key: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${session.serverUrl}$path")
                    .withAuth(session.token)
                    .get()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val j = JSONObject(resp.body?.string() ?: "{}")
                    val arr = j.optJSONArray(key) ?: JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }
            }
        }

    suspend fun generateImage(
        session: UserSession,
        prompt: String,
        negativePrompt: String = "",
        model: String = "",
        lora: String = "",
        loraWeight: Float = 0.85f,
        width: Int = 512,
        height: Int = 512,
        steps: Int = 8
    ): Result<GeneratedImageResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("prompt", prompt.trim())
                .put("width", width)
                .put("height", height)
                .put("steps", steps)
            if (negativePrompt.isNotBlank()) body.put("negative_prompt", negativePrompt.trim())
            if (model.isNotBlank()) body.put("model", model)
            if (lora.isNotBlank()) {
                val loras = JSONArray()
                loras.put(JSONObject().put("name", lora).put("weight", loraWeight.toDouble()))
                body.put("loras", loras)
            }

            val req = Request.Builder()
                .url("${session.serverUrl}/api/diffusion/generate")
                .withAuth(session.token)
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()

            streamHttp.newCall(req).execute().use { resp ->
                checkAuthFailure(resp)
                val raw = resp.body?.string() ?: "{}"
                val j = runCatching { JSONObject(raw) }.getOrNull()
                if (!resp.isSuccessful) {
                    error(j?.optString("error")?.ifBlank { null } ?: "Diffusion failed (HTTP ${resp.code})")
                }
                val item = j?.optJSONArray("data")?.optJSONObject(0)
                    ?: error("No image returned by haven-diffusion.")
                val b64 = item.optString("b64_json", "")
                if (b64.isBlank()) error("Generated image missing base64 payload.")
                GeneratedImageResult(prompt = prompt.trim(), base64Png = b64, galleryUrl = item.optString("url", ""))
            }
        }
    }

    suspend fun fetchGalleryImageBytes(session: UserSession, filename: String): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(filename, "UTF-8").replace("+", "%20")
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/diffusion/gallery/$encoded")
                    .withAuth(session.token)
                    .get()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    resp.body?.bytes() ?: error("Empty image")
                }
            }
        }

    // ── Built-In Sovereign Model Hub ──────────────────────────────────────────

    suspend fun getModelHub(session: UserSession): Result<HubOverview> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/models/hub")
                    .withAuth(session.token)
                    .get()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val j = JSONObject(resp.body?.string() ?: "{}")
                    val hwObj = j.optJSONObject("hardware")
                    val hw = HubHardwareInfo(
                        ramGb = hwObj?.optDouble("ram_gb", 0.0) ?: 0.0,
                        cpuCores = hwObj?.optInt("cpu_cores", 0) ?: 0,
                        hasCuda = hwObj?.optBoolean("has_cuda", false) ?: false,
                        freeSpaceGb = if (hwObj != null && !hwObj.isNull("free_space_gb")) hwObj.optDouble("free_space_gb") else null,
                        recommendedLlmId = hwObj?.optString("recommended_llm_id", "gemma4.5-e4b-vision") ?: "gemma4.5-e4b-vision",
                        recommendedDiffusionId = hwObj?.optString("recommended_diffusion_id", "dreamshaper8-lcm-safetensors") ?: "dreamshaper8-lcm-safetensors"
                    )

                    val models = mutableListOf<HubModelItem>()
                    j.optJSONArray("models")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val m = arr.getJSONObject(i)
                            models.add(
                                HubModelItem(
                                    id = m.optString("id"),
                                    name = m.optString("name"),
                                    family = m.optString("family"),
                                    category = m.optString("category", "llm"),
                                    repo = m.optString("repo"),
                                    filename = m.optString("filename"),
                                    sizeLabel = m.optString("size_label"),
                                    minRamGb = m.optInt("min_ram_gb", 8),
                                    hasVision = m.optBoolean("has_vision", false),
                                    recommended = m.optBoolean("recommended", false),
                                    badge = m.optString("badge"),
                                    description = m.optString("description"),
                                    fitsHardware = m.optBoolean("fits_hardware", true),
                                    hardwareNote = m.optString("hardware_note"),
                                    installed = m.optBoolean("installed", false),
                                    canDelete = m.optBoolean("can_delete", false),
                                    activeJobId = m.optString("active_job_id").takeIf { it.isNotBlank() && it != "null" },
                                    activeStatus = m.optString("active_status").takeIf { it.isNotBlank() && it != "null" },
                                    activePercent = m.optDouble("active_percent", 0.0)
                                )
                            )
                        }
                    }

                    val downloads = mutableListOf<HubDownloadJob>()
                    j.optJSONArray("downloads")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val d = arr.getJSONObject(i)
                            downloads.add(
                                HubDownloadJob(
                                    id = d.optString("id"),
                                    modelId = d.optString("model_id"),
                                    name = d.optString("name"),
                                    filename = d.optString("filename"),
                                    category = d.optString("category", "llm"),
                                    status = d.optString("status"),
                                    bytesDownloaded = d.optLong("bytes_downloaded", 0L),
                                    totalBytes = d.optLong("total_bytes", 0L),
                                    percent = d.optDouble("percent", 0.0),
                                    speedMbps = d.optDouble("speed_mbps", 0.0),
                                    etaSeconds = d.optDouble("eta_seconds", 0.0),
                                    error = d.optString("error").takeIf { it.isNotBlank() && it != "null" },
                                    loadResult = d.optString("load_result").takeIf { it.isNotBlank() && it != "null" }
                                )
                            )
                        }
                    }

                    HubOverview(
                        hardware = hw,
                        installedCount = j.optInt("installed_count", models.count { it.installed }),
                        models = models,
                        downloads = downloads
                    )
                }
            }
        }

    suspend fun startHubDownload(
        session: UserSession,
        modelId: String? = null,
        customUrl: String? = null,
        category: String = "llm",
        starterPack: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("auto_load", true)
            if (starterPack) body.put("starter_pack", true)
            if (!modelId.isNullOrBlank()) body.put("model_id", modelId)
            if (!customUrl.isNullOrBlank()) {
                body.put("url", customUrl.trim())
                body.put("category", category)
            }

            val req = Request.Builder()
                .url("${session.serverUrl}/api/models/hub/download")
                .withAuth(session.token)
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()

            quickHttp.newCall(req).execute().use { resp ->
                checkAuthFailure(resp)
                val raw = resp.body?.string() ?: "{}"
                val j = runCatching { JSONObject(raw) }.getOrNull()
                if (!resp.isSuccessful) error(j?.optString("error")?.ifBlank { null } ?: "HTTP ${resp.code}")
                j?.optString("message")?.ifBlank { "Download started on server!" } ?: "Download started!"
            }
        }
    }

    suspend fun cancelHubDownload(session: UserSession, jobId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/models/hub/cancel/$jobId")
                    .withAuth(session.token)
                    .post("{}".toRequestBody(jsonMediaType))
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                }
            }
        }

    suspend fun activateHubModel(session: UserSession, modelId: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().put("model", modelId).toString()
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/models/hub/activate")
                    .withAuth(session.token)
                    .post(body.toRequestBody(jsonMediaType))
                    .build()
                streamHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    val raw = resp.body?.string() ?: "{}"
                    val j = runCatching { JSONObject(raw) }.getOrNull()
                    if (!resp.isSuccessful) error(j?.optString("error")?.ifBlank { null } ?: "HTTP ${resp.code}")
                    j?.optString("message", "Model loaded into haven-cpp!") ?: "Loaded!"
                }
            }
        }

    suspend fun deleteHubModel(session: UserSession, modelId: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val enc = URLEncoder.encode(modelId, "UTF-8")
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/models/hub/local?model=$enc")
                    .withAuth(session.token)
                    .delete()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    val raw = resp.body?.string() ?: "{}"
                    val j = runCatching { JSONObject(raw) }.getOrNull()
                    if (!resp.isSuccessful) error(j?.optString("error")?.ifBlank { null } ?: "HTTP ${resp.code}")
                    j?.optString("message", "Deleted local model.") ?: "Deleted."
                }
            }
        }

    // ── Shared 64-Bit HMB Memory Vault ────────────────────────────────────────

    suspend fun searchHmb(session: UserSession, query: String): Result<List<HmbMemoryEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val enc = URLEncoder.encode(query.trim(), "UTF-8")
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/hmb/search?q=$enc")
                    .withAuth(session.token)
                    .get()
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    val raw = resp.body?.string() ?: "{}"
                    if (!resp.isSuccessful) error("HMB search failed (HTTP ${resp.code})")
                    val j = JSONObject(raw)
                    val arr = j.optJSONArray("matches") ?: j.optJSONArray("memories") ?: JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val m = arr.getJSONObject(i)
                            add(
                                HmbMemoryEntry(
                                    concept = m.optString("concept", "Memory Anchor"),
                                    content = m.optString("content", ""),
                                    category = m.optString("category", "EPISODIC"),
                                    salience = m.optDouble("salience", 0.9)
                                )
                            )
                        }
                    }
                }
            }
        }

    suspend fun saveHmbMemory(
        session: UserSession,
        concept: String,
        content: String,
        category: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("concept", concept.trim().ifBlank { "Mobile Anchor" })
                .put("content", content.trim())
                .put("category", category.trim().uppercase())
                .toString()
            val req = Request.Builder()
                .url("${session.serverUrl}/api/hmb/memories")
                .withAuth(session.token)
                .post(body.toRequestBody(jsonMediaType))
                .build()
            quickHttp.newCall(req).execute().use { resp ->
                checkAuthFailure(resp)
                if (!resp.isSuccessful) error("HMB save failed (HTTP ${resp.code})")
                "Committed [$category] anchor to shared 64-bit HMB vault."
            }
        }
    }

    // ── Antigravity CLI (AGY) Subsystem Controls ──────────────────────────────

    suspend fun refreshAgyModels(session: UserSession): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${session.serverUrl}/api/agy/refresh-models")
                .withAuth(session.token)
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            quickHttp.newCall(req).execute().use { resp ->
                checkAuthFailure(resp)
                val raw = resp.body?.string() ?: "{}"
                val j = runCatching { JSONObject(raw) }.getOrNull()
                if (!resp.isSuccessful) error(j?.optString("error")?.ifBlank { null } ?: "HTTP ${resp.code}")
                val count = j?.optInt("count", 0) ?: 0
                "Synced $count live AGY model variant(s)!"
            }
        }
    }

    suspend fun recycleAgyWorkers(session: UserSession): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${session.serverUrl}/api/agy/workers/recycle")
                .withAuth(session.token)
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            quickHttp.newCall(req).execute().use { resp ->
                checkAuthFailure(resp)
                val raw = resp.body?.string() ?: "{}"
                val j = runCatching { JSONObject(raw) }.getOrNull()
                if (!resp.isSuccessful) error(j?.optString("error")?.ifBlank { null } ?: "HTTP ${resp.code}")
                val rec = j?.optInt("recycled", 0) ?: 0
                "Recycled $rec warm AGY worker(s)."
            }
        }
    }

    // ── Voice STT & TTS (/api/voice/*) ───────────────────────────────────────

    suspend fun getVoiceStatus(session: UserSession): Result<VoiceStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${session.serverUrl}/api/voice/status")
                .withAuth(session.token)
                .get()
                .build()
            quickHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val j = JSONObject(resp.body?.string() ?: "{}")
                VoiceStatus(
                    ttsAvailable = j.optBoolean("tts_available", false),
                    ttsEngine = j.optString("tts_engine", "none"),
                    sttAvailable = j.optBoolean("stt_available", false),
                    sttEngine = j.optString("stt_engine", "none")
                )
            }
        }
    }

    suspend fun synthesizeSpeechWav(session: UserSession, text: String): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("text", text.take(2000))
                    .put("format", "wav")
                    .toString()
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/voice/speak")
                    .withAuth(session.token)
                    .post(body.toRequestBody(jsonMediaType))
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    if (!resp.isSuccessful) error("TTS unavailable (HTTP ${resp.code})")
                    resp.body?.bytes() ?: error("Empty audio response")
                }
            }
        }

    suspend fun transcribeAudioBase64(session: UserSession, audioBase64: String, mimeType: String = "audio/mp4"): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("audio_base64", audioBase64)
                    .put("mime_type", mimeType)
                    .toString()
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/voice/transcribe")
                    .withAuth(session.token)
                    .post(body.toRequestBody(jsonMediaType))
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    val raw = resp.body?.string() ?: "{}"
                    val j = runCatching { JSONObject(raw) }.getOrNull()
                    if (!resp.isSuccessful) error(j?.optString("error")?.ifBlank { null } ?: "STT unavailable (HTTP ${resp.code})")
                    j?.optString("text", "").orEmpty().trim()
                }
            }
        }

    // ── Mesh VPN & Compute Grid Telemetry ────────────────────────────────────

    suspend fun getMeshSummary(session: UserSession): Result<MeshSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${session.serverUrl}/api/admin/network/mesh")
                .withAuth(session.token)
                .get()
                .build()
            quickHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val j = JSONObject(resp.body?.string() ?: "{}")
                val peers = j.optJSONArray("peers")
                MeshSummary(
                    active = j.optBoolean("active", false),
                    provider = j.optString("provider", "none"),
                    displayName = j.optString("display_name", j.optString("provider", "None")),
                    ip = j.optString("ip", ""),
                    fqdn = j.optString("fqdn", j.optString("tailnet", "")),
                    peersCount = peers?.length() ?: 0,
                    meshOnly = j.optBoolean("mesh_only", false)
                )
            }
        }
    }

    suspend fun getGridSummary(session: UserSession): Result<GridSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${session.serverUrl}/api/admin/grid/nodes")
                .withAuth(session.token)
                .get()
                .build()
            quickHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val j = JSONObject(resp.body?.string() ?: "{}")
                val sum = j.optJSONObject("cluster_summary")
                GridSummary(
                    onlineCount = sum?.optInt("online_count", j.optInt("online_count", 0)) ?: j.optInt("online_count", 0),
                    registeredCount = sum?.optInt("registered_count", j.optInt("registered_count", 0)) ?: 0,
                    totalCpuCores = sum?.optInt("total_cpu_cores", 0) ?: 0,
                    totalRamGb = sum?.optDouble("total_ram_gb", 0.0) ?: 0.0,
                    gpuNodes = sum?.optInt("gpu_nodes", 0) ?: 0,
                    totalVramGb = sum?.optDouble("total_vram_gb", 0.0) ?: 0.0,
                    totalModels = sum?.optInt("total_models", 0) ?: 0,
                    activeJobs = sum?.optInt("active_jobs", 0) ?: 0
                )
            }
        }
    }

    // ── Proactive Reminders (/api/reminders) ─────────────────────────────────

    suspend fun listReminders(session: UserSession): Result<List<ReminderItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${session.serverUrl}/api/reminders")
                .withAuth(session.token)
                .get()
                .build()
            quickHttp.newCall(req).execute().use { resp ->
                checkAuthFailure(resp)
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val j = JSONObject(resp.body?.string() ?: "{}")
                val arr = j.optJSONArray("reminders") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            ReminderItem(
                                id = o.optInt("id", 0),
                                message = o.optString("message", ""),
                                dueAtUtc = o.optString("due_at_utc", ""),
                                intervalSeconds = o.optInt("interval_seconds", 0),
                                status = o.optString("status", "pending")
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun createReminder(session: UserSession, delayMinutes: Int, message: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("in_minutes", delayMinutes.coerceAtLeast(1))
                    .put("message", message.trim())
                    .toString()
                val req = Request.Builder()
                    .url("${session.serverUrl}/api/reminders")
                    .withAuth(session.token)
                    .post(body.toRequestBody(jsonMediaType))
                    .build()
                quickHttp.newCall(req).execute().use { resp ->
                    checkAuthFailure(resp)
                    val raw = resp.body?.string() ?: "{}"
                    val j = runCatching { JSONObject(raw) }.getOrNull()
                    if (!resp.isSuccessful) error(j?.optString("error")?.ifBlank { null } ?: "HTTP ${resp.code}")
                    "Reminder scheduled in ${delayMinutes}m."
                }
            }
        }

    suspend fun deleteReminder(session: UserSession, id: Int): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${session.serverUrl}/api/reminders/$id")
                .withAuth(session.token)
                .delete()
                .build()
            quickHttp.newCall(req).execute().use { resp ->
                checkAuthFailure(resp)
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
            }
        }
    }
}
