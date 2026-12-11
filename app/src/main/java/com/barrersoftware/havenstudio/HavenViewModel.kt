package com.barrersoftware.havenstudio

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.media.MediaPlayer
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import java.io.File
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.barrersoftware.havenstudio.api.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class StudioTab(val label: String) {
    CHAT("Chat"),
    STUDIO("Studio"),
    MODELS("Models"),
    MEMORY("Memory"),
    STACK("Stack")
}

data class HavenStudioUiState(
    val session: UserSession = UserSession(),
    val isConnected: Boolean = false,
    val authBusy: Boolean = false,
    val authError: String? = null,
    val activeTab: StudioTab = StudioTab.CHAT,
    val statusBanner: String? = null,

    val wsState: WsConnectionState = WsConnectionState.DISCONNECTED,
    val companion: CompanionProfile = CompanionProfile(),
    val stackStatus: StackStatus = StackStatus(),

    // Chat & Synced Conversations
    val conversations: List<ConversationSummary> = emptyList(),
    val activeConversationId: String? = null,
    val agentModeEnabled: Boolean = false,
    val models: List<LlmModelItem> = emptyList(),
    val selectedModelId: String = "",
    val selectedEffort: String = "high",
    val messages: List<ChatUiMessage> = emptyList(),
    val isStreaming: Boolean = false,
    val pendingImageBase64: String? = null,

    // Diffusion Studio
    val diffusionModels: List<String> = emptyList(),
    val diffusionLoras: List<String> = emptyList(),
    val diffusionGallery: List<String> = emptyList(),
    val selectedDiffModel: String = "",
    val selectedDiffLora: String = "",
    val isGeneratingImage: Boolean = false,
    val lastGeneratedImage: GeneratedImageResult? = null,

    // Model Hub
    val hubOverview: HubOverview = HubOverview(),
    val hubCategoryFilter: String = "all",
    val hubBusy: Boolean = false,

    // 64-Bit HMB Memory
    val hmbQuery: String = "",
    val hmbResults: List<HmbMemoryEntry> = emptyList(),
    val hmbBusy: Boolean = false,

    // v1.2.0: Voice, Mesh VPN, Compute Grid & Proactive Reminders
    val voiceStatus: VoiceStatus = VoiceStatus(),
    val speakingMessageId: String? = null,
    val isTranscribingVoice: Boolean = false,
    val meshSummary: MeshSummary = MeshSummary(),
    val gridSummary: GridSummary = GridSummary(),
    val reminders: List<ReminderItem> = emptyList()
)

class HavenViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("haven_studio_prefs", Context.MODE_PRIVATE)
    val api = HavenApiClient()

    private val _ui = MutableStateFlow(HavenStudioUiState())
    val ui: StateFlow<HavenStudioUiState> = _ui.asStateFlow()

    private var hubPollJob: Job? = null
    private var activeWsReplyId: String? = null
    private val activeWsBuffer = StringBuilder()
    private var mediaPlayer: MediaPlayer? = null

    private val wsClient = HavenWebSocketClient(viewModelScope) { event ->
        handleWsEvent(event)
    }

    init {
        val savedUrl = prefs.getString("server_url", "") ?: ""
        val savedToken = prefs.getString("token", "") ?: ""
        val savedUser = prefs.getString("username", "") ?: ""
        val savedAdmin = prefs.getBoolean("is_admin", false)
        val savedEffort = prefs.getString("thinking_effort", "high") ?: "high"
        if (savedUrl.isNotBlank() && savedToken.isNotBlank()) {
            val s = UserSession(savedUrl, savedToken, savedUser, savedAdmin)
            _ui.update { it.copy(session = s, isConnected = true, selectedEffort = savedEffort) }
            wsClient.connect(s)
            refreshAll()
        } else {
            _ui.update { it.copy(selectedEffort = savedEffort) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        wsClient.disconnect()
        hubPollJob?.cancel()
        stopAudioPlayback()
    }

    fun selectTab(tab: StudioTab) {
        _ui.update { it.copy(activeTab = tab) }
        when (tab) {
            StudioTab.STUDIO -> refreshDiffusionLists()
            StudioTab.MODELS -> refreshModelHub()
            StudioTab.MEMORY -> searchMemories(_ui.value.hmbQuery)
            StudioTab.STACK -> refreshStackAndCompanion()
            StudioTab.CHAT -> {
                if (_ui.value.models.isEmpty()) refreshModels()
                refreshConversations()
            }
        }
    }

    fun clearBanner() = _ui.update { it.copy(statusBanner = null) }
    private fun showBanner(msg: String) = _ui.update { it.copy(statusBanner = msg) }

    private fun handleApiError(e: Throwable, fallback: String) {
        if (e is HavenAuthExpiredException) {
            expireSession(e.message ?: "Session expired — please sign in or scan QR to reconnect.")
        } else {
            showBanner("$fallback: ${e.message}")
        }
    }

    private fun expireSession(reason: String) {
        wsClient.disconnect()
        hubPollJob?.cancel()
        prefs.edit().remove("token").apply()
        val prevUrl = _ui.value.session.serverUrl
        _ui.value = HavenStudioUiState(
            session = UserSession(serverUrl = prevUrl),
            authError = reason
        )
    }

    // ── WebSocket Event Stream ────────────────────────────────────────────────

    private fun handleWsEvent(event: WsEvent) {
        when (event) {
            is WsEvent.StateChanged -> {
                _ui.update { it.copy(wsState = event.state) }
            }
            is WsEvent.AuthOk -> {
                refreshConversations()
            }
            is WsEvent.AuthExpired -> {
                expireSession("Session expired or revoked — scan QR or sign in to reconnect.")
            }
            is WsEvent.ConversationId -> {
                _ui.update { it.copy(activeConversationId = event.id) }
                refreshConversations()
            }
            is WsEvent.Token -> {
                val replyId = activeWsReplyId ?: return
                activeWsBuffer.append(event.text)
                replaceMessage(replyId, activeWsBuffer.toString(), null, true)
            }
            is WsEvent.AgentToolCall -> {
                val replyId = activeWsReplyId ?: return
                appendToolCall(replyId, AgentToolTrace(tool = event.tool, args = event.args, iteration = event.iteration))
            }
            is WsEvent.AgentToolResult -> {
                val replyId = activeWsReplyId ?: return
                attachToolResult(replyId, event.tool, event.iteration, event.result)
            }
            is WsEvent.Typing -> {
                if (!event.active && activeWsReplyId != null) {
                    val replyId = activeWsReplyId!!
                    val finalText = activeWsBuffer.toString().ifBlank { "(empty reply)" }
                    replaceMessage(replyId, finalText, null, false)
                }
            }
            is WsEvent.Done -> {
                val replyId = activeWsReplyId
                if (replyId != null) {
                    val finalText = activeWsBuffer.toString().ifBlank { "(empty reply)" }
                    replaceMessage(replyId, finalText, null, false)
                }
                activeWsReplyId = null
                activeWsBuffer.clear()
                _ui.update { it.copy(isStreaming = false) }
                refreshConversations()
            }
            is WsEvent.Warning -> {
                if (event.message.isNotBlank()) showBanner(event.message)
            }
            is WsEvent.ModelsUpdated -> {
                refreshModels()
                refreshStackAndCompanion()
                val parts = buildList {
                    if (event.addedCount > 0) add("+${event.addedCount} new")
                    if (event.removedCount > 0) add("-${event.removedCount} discontinued")
                }
                if (parts.isNotEmpty()) {
                    showBanner("⚡ AGY models synced (${parts.joinToString(", ")})")
                }
            }
            is WsEvent.Error -> {
                val replyId = activeWsReplyId
                if (replyId != null) {
                    replaceMessage(replyId, "⚠️ ${event.message}", null, false)
                } else {
                    showBanner("⚠️ ${event.message}")
                }
                activeWsReplyId = null
                activeWsBuffer.clear()
                _ui.update { it.copy(isStreaming = false) }
            }
        }
    }

    // ── Onboarding / Auth / QR Pairing ───────────────────────────────────────

    fun connectWithQrPayload(rawQrText: String) {
        val parsed = api.parseQrPayload(rawQrText)
        if (parsed == null) {
            _ui.update { it.copy(authError = "Not a valid Haven AI Suite pairing QR code.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(authBusy = true, authError = null) }
            val bestUrl = api.raceReachableServerUrl(parsed.ips, parsed.port)
            if (bestUrl == null) {
                val tried = parsed.ips.joinToString(", ") { "$it:${parsed.port}" }
                _ui.update {
                    it.copy(
                        authBusy = false,
                        authError = "Could not reach Haven Server on any QR address ($tried). Verify phone & PC share Wi-Fi or Mesh VPN (NetBird/Tailscale/ZeroTier/WireGuard) and port ${parsed.port} is allowed."
                    )
                }
                return@launch
            }
            api.confirmPairing(bestUrl, parsed.code)
                .onSuccess { session ->
                    onAuthenticated(session)
                    val meshTag = if (parsed.meshProvider.isNotBlank()) " via ${parsed.meshProvider.uppercase()}" else ""
                    showBanner("Paired$meshTag with $bestUrl!")
                }
                .onFailure { e ->
                    _ui.update {
                        it.copy(
                            authBusy = false,
                            session = it.session.copy(serverUrl = bestUrl),
                            authError = e.message ?: "QR pairing failed"
                        )
                    }
                }
        }
    }

    fun connectWithPairingCode(serverUrl: String, code: String) {
        viewModelScope.launch {
            _ui.update { it.copy(authBusy = true, authError = null) }
            api.confirmPairing(serverUrl, code)
                .onSuccess { session -> onAuthenticated(session) }
                .onFailure { e -> _ui.update { it.copy(authBusy = false, authError = e.message ?: "Pairing failed") } }
        }
    }

    fun connectWithCredentials(serverUrl: String, username: String, password: String, isRegister: Boolean) {
        viewModelScope.launch {
            _ui.update { it.copy(authBusy = true, authError = null) }
            val result = if (isRegister) api.register(serverUrl, username, password)
            else api.login(serverUrl, username, password)
            result
                .onSuccess { session -> onAuthenticated(session) }
                .onFailure { e -> _ui.update { it.copy(authBusy = false, authError = e.message ?: "Login failed") } }
        }
    }

    fun probeServerConfig(serverUrl: String, onResult: (AuthConfig?) -> Unit) {
        viewModelScope.launch {
            val cfg = api.getAuthConfig(serverUrl).getOrNull()
            onResult(cfg)
        }
    }

    fun connectWithoutAuth(serverUrl: String) {
        val base = api.normalizeBase(serverUrl)
        onAuthenticated(UserSession(serverUrl = base, token = "noauth", username = "local", isAdmin = true))
    }

    private fun onAuthenticated(session: UserSession) {
        prefs.edit()
            .putString("server_url", session.serverUrl)
            .putString("token", session.token)
            .putString("username", session.username)
            .putBoolean("is_admin", session.isAdmin)
            .apply()
        _ui.update {
            it.copy(
                session = session,
                isConnected = true,
                authBusy = false,
                authError = null,
                activeTab = StudioTab.CHAT
            )
        }
        wsClient.connect(session)
        refreshAll()
    }

    fun signOut() {
        wsClient.disconnect()
        hubPollJob?.cancel()
        prefs.edit().remove("token").apply()
        _ui.value = HavenStudioUiState(session = UserSession(serverUrl = _ui.value.session.serverUrl))
    }

    fun reconnectWebSocket() {
        val s = _ui.value.session
        if (s.serverUrl.isNotBlank() && s.token.isNotBlank()) {
            wsClient.connect(s)
        }
    }

    // ── Data Refresh & Synced Conversations ──────────────────────────────────

    fun refreshAll() {
        refreshStackAndCompanion()
        refreshModels()
        refreshConversations()
        refreshDiffusionLists()
        refreshModelHub()
    }

    fun refreshConversations() {
        val s = _ui.value.session
        if (s.serverUrl.isBlank()) return
        viewModelScope.launch {
            api.listConversations(s)
                .onSuccess { list -> _ui.update { it.copy(conversations = list) } }
                .onFailure { e -> if (e is HavenAuthExpiredException) handleApiError(e, "Conversations") }
        }
    }

    fun selectConversation(conversationId: String) {
        val s = _ui.value.session
        if (s.serverUrl.isBlank() || _ui.value.isStreaming) return
        viewModelScope.launch {
            api.getConversationMessages(s, conversationId)
                .onSuccess { msgs ->
                    _ui.update {
                        it.copy(
                            activeConversationId = conversationId,
                            messages = msgs,
                            pendingImageBase64 = null
                        )
                    }
                }
                .onFailure { e -> handleApiError(e, "Failed to load conversation") }
        }
    }

    fun startNewConversation() {
        if (_ui.value.isStreaming) return
        _ui.update {
            it.copy(
                activeConversationId = null,
                messages = emptyList(),
                pendingImageBase64 = null
            )
        }
    }

    fun deleteConversation(conversationId: String) {
        val s = _ui.value.session
        viewModelScope.launch {
            api.deleteConversation(s, conversationId)
                .onSuccess {
                    if (_ui.value.activeConversationId == conversationId) {
                        _ui.update { it.copy(activeConversationId = null, messages = emptyList()) }
                    }
                    refreshConversations()
                    showBanner("Deleted conversation.")
                }
                .onFailure { e -> handleApiError(e, "Delete failed") }
        }
    }

    fun toggleAgentMode() = _ui.update { it.copy(agentModeEnabled = !it.agentModeEnabled) }

    fun refreshStackAndCompanion() {
        val s = _ui.value.session
        if (s.serverUrl.isBlank()) return
        viewModelScope.launch {
            api.getCompanion(s).onSuccess { c -> _ui.update { it.copy(companion = c) } }
            api.getStackStatus(s).onSuccess { st -> _ui.update { it.copy(stackStatus = st) } }
            api.getVoiceStatus(s).onSuccess { vs -> _ui.update { it.copy(voiceStatus = vs) } }
            api.listReminders(s).onSuccess { rem -> _ui.update { it.copy(reminders = rem) } }
            if (s.isAdmin) {
                api.getMeshSummary(s).onSuccess { ms -> _ui.update { it.copy(meshSummary = ms) } }
                api.getGridSummary(s).onSuccess { gs -> _ui.update { it.copy(gridSummary = gs) } }
            }
        }
    }

    fun refreshModels() {
        val s = _ui.value.session
        if (s.serverUrl.isBlank()) return
        viewModelScope.launch {
            api.listModels(s).onSuccess { list ->
                _ui.update { cur ->
                    val chosen = cur.selectedModelId.takeIf { id -> list.any { it.id == id } }
                        ?: list.firstOrNull()?.id.orEmpty()
                    cur.copy(models = list, selectedModelId = chosen)
                }
            }
        }
    }

    fun selectModel(modelId: String) {
        _ui.update { cur ->
            val model = cur.models.firstOrNull { it.id == modelId }
            val nextEffort = if (model != null && model.efforts.isNotEmpty() && cur.selectedEffort !in model.efforts) {
                when {
                    "high" in model.efforts -> "high"
                    "medium" in model.efforts -> "medium"
                    else -> model.efforts.first()
                }
            } else cur.selectedEffort
            cur.copy(selectedModelId = modelId, selectedEffort = nextEffort)
        }
    }

    fun selectEffort(effort: String) {
        prefs.edit().putString("thinking_effort", effort).apply()
        _ui.update { it.copy(selectedEffort = effort) }
    }

    fun refreshAgyModels() {
        viewModelScope.launch {
            showBanner("Syncing live models from agy CLI…")
            api.refreshAgyModels(_ui.value.session)
                .onSuccess { msg -> showBanner(msg); refreshModels(); refreshStackAndCompanion() }
                .onFailure { e -> handleApiError(e, "AGY sync failed") }
        }
    }

    fun recycleAgyWorkers() {
        viewModelScope.launch {
            api.recycleAgyWorkers(_ui.value.session)
                .onSuccess { msg -> showBanner(msg); refreshStackAndCompanion() }
                .onFailure { e -> handleApiError(e, "Recycle failed") }
        }
    }

    fun setPendingImage(base64: String?) = _ui.update { it.copy(pendingImageBase64 = base64) }

    fun clearChat() = startNewConversation()

    // ── Chat (Live Synced WebSocket + SSE Fallback + /imagine + Vision) ──────

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        val img = _ui.value.pendingImageBase64
        if (text.isBlank() && img == null) return
        if (_ui.value.isStreaming) return

        val effectiveText = text.ifBlank { "Describe this image." }
        val s = _ui.value.session
        val userMsg = ChatUiMessage(role = "user", content = effectiveText, imageBase64 = img)
        _ui.update { it.copy(messages = it.messages + userMsg, pendingImageBase64 = null, isStreaming = true) }

        // Native inline /imagine shortcut straight to haven-diffusion
        if (effectiveText.startsWith("/imagine ", ignoreCase = true)) {
            val prompt = effectiveText.substring(9).trim()
            viewModelScope.launch {
                val placeholder = ChatUiMessage(role = "assistant", content = "🎨 Generating \"$prompt\" locally via Haven Diffusion…", isStreaming = true)
                _ui.update { it.copy(messages = it.messages + placeholder) }
                api.generateImage(s, prompt = prompt)
                    .onSuccess { res ->
                        replaceMessage(placeholder.id, "🎨 Generated locally via **Haven Diffusion**: *$prompt*", res.base64Png, false)
                    }
                    .onFailure { e ->
                        if (e is HavenAuthExpiredException) handleApiError(e, "Diffusion")
                        else replaceMessage(placeholder.id, "⚠️ Haven Diffusion error: ${e.message}", null, false)
                    }
                _ui.update { it.copy(isStreaming = false) }
            }
            return
        }

        val model = _ui.value.selectedModelId.ifBlank { _ui.value.models.firstOrNull()?.id ?: "" }
        if (model.isBlank()) {
            _ui.update {
                it.copy(
                    isStreaming = false,
                    messages = it.messages + ChatUiMessage(
                        role = "assistant",
                        content = "No LLM model is loaded yet. Open the **Models** tab to download Gemma 4.5 Turbo or Ava 4.5 in 1 click!"
                    )
                )
            }
            return
        }

        val replyPlaceholder = ChatUiMessage(role = "assistant", content = "", isStreaming = true)
        val historySnapshot = _ui.value.messages
        val convId = _ui.value.activeConversationId
        val isNewConv = convId == null
        val agentMode = _ui.value.agentModeEnabled

        _ui.update { it.copy(messages = it.messages + replyPlaceholder) }

        // Prefer live WebSocket (/ws/{sessionId}) for SQLite synced conversations + Agent Mode + HMB/MCP
        if (wsClient.isReady) {
            activeWsReplyId = replyPlaceholder.id
            activeWsBuffer.clear()
            val selectedMeta = _ui.value.models.firstOrNull { it.id == model }
            val effortToSend = if (selectedMeta != null && selectedMeta.efforts.isNotEmpty()) _ui.value.selectedEffort else null
            val sent = wsClient.sendChat(
                content = effectiveText,
                model = model,
                conversationId = convId,
                newConversation = isNewConv,
                agentMode = agentMode,
                imageBase64 = img,
                effort = effortToSend
            )
            if (sent) return
            activeWsReplyId = null
        }

        // Seamless fallback to OpenAI-compatible SSE (/v1/chat/completions)
        viewModelScope.launch {
            val sb = StringBuilder()
            api.streamChatCompletion(s, model, _ui.value.companion, historySnapshot) { delta ->
                sb.append(delta)
                replaceMessage(replyPlaceholder.id, sb.toString(), null, true)
            }.onSuccess { finalText ->
                replaceMessage(replyPlaceholder.id, finalText.ifBlank { "(empty reply)" }, null, false)
            }.onFailure { e ->
                if (e is HavenAuthExpiredException) {
                    handleApiError(e, "Chat")
                } else {
                    replaceMessage(replyPlaceholder.id, "⚠️ ${e.message ?: "Chat request failed"}", null, false)
                }
            }
            _ui.update { it.copy(isStreaming = false) }
        }
    }

    private fun replaceMessage(id: String, content: String, imageBase64: String?, streaming: Boolean) {
        _ui.update { cur ->
            cur.copy(
                messages = cur.messages.map { m ->
                    if (m.id == id) m.copy(content = content, imageBase64 = imageBase64 ?: m.imageBase64, isStreaming = streaming)
                    else m
                }
            )
        }
    }

    private fun appendToolCall(replyId: String, trace: AgentToolTrace) {
        _ui.update { cur ->
            cur.copy(
                messages = cur.messages.map { m ->
                    if (m.id == replyId) m.copy(toolTraces = m.toolTraces + trace)
                    else m
                }
            )
        }
    }

    private fun attachToolResult(replyId: String, tool: String, iteration: Int, result: String) {
        _ui.update { cur ->
            cur.copy(
                messages = cur.messages.map { m ->
                    if (m.id != replyId) return@map m
                    val idx = m.toolTraces.indexOfLast { it.tool == tool && it.iteration == iteration && it.result == null }
                    val updated = if (idx >= 0) {
                        m.toolTraces.mapIndexed { i, t -> if (i == idx) t.copy(result = result) else t }
                    } else {
                        m.toolTraces + AgentToolTrace(tool = tool, result = result, iteration = iteration)
                    }
                    m.copy(toolTraces = updated)
                }
            )
        }
    }

    // ── Diffusion Studio ──────────────────────────────────────────────────────

    fun refreshDiffusionLists() {
        val s = _ui.value.session
        if (s.serverUrl.isBlank()) return
        viewModelScope.launch {
            api.getDiffusionModels(s).onSuccess { list -> _ui.update { it.copy(diffusionModels = list) } }
            api.getDiffusionLoras(s).onSuccess { list -> _ui.update { it.copy(diffusionLoras = list) } }
            api.getDiffusionGallery(s)
                .onSuccess { list -> _ui.update { it.copy(diffusionGallery = list) } }
                .onFailure { e -> if (e is HavenAuthExpiredException) handleApiError(e, "Gallery") }
        }
    }

    fun selectDiffModel(name: String) = _ui.update { it.copy(selectedDiffModel = name) }
    fun selectDiffLora(name: String) = _ui.update { it.copy(selectedDiffLora = name) }

    fun generateStudioImage(prompt: String, neg: String, width: Int, height: Int, steps: Int, loraWeight: Float) {
        if (prompt.isBlank() || _ui.value.isGeneratingImage) return
        val s = _ui.value.session
        viewModelScope.launch {
            _ui.update { it.copy(isGeneratingImage = true) }
            api.generateImage(
                session = s,
                prompt = prompt,
                negativePrompt = neg,
                model = _ui.value.selectedDiffModel,
                lora = _ui.value.selectedDiffLora,
                loraWeight = loraWeight,
                width = width,
                height = height,
                steps = steps
            ).onSuccess { res ->
                _ui.update { it.copy(lastGeneratedImage = res, isGeneratingImage = false) }
                showBanner("Generated ${width}x${height} locally via Haven Diffusion!")
                refreshDiffusionLists()
            }.onFailure { e ->
                _ui.update { it.copy(isGeneratingImage = false) }
                handleApiError(e, "Generation failed")
            }
        }
    }

    fun saveBase64PngToGallery(base64Png: String) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = Base64.decode(base64Png, Base64.DEFAULT)
                    val ctx = getApplication<Application>()
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, "haven_${System.currentTimeMillis()}.png")
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/HavenAIStudio")
                    }
                    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Failed to create gallery entry")
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                }
            }
            saved.onSuccess { showBanner("Saved PNG to Pictures/HavenAIStudio!") }
                .onFailure { showBanner("Save failed: ${it.message}") }
        }
    }

    // ── 1-Click Sovereign Model Hub ───────────────────────────────────────────

    fun setHubFilter(cat: String) = _ui.update { it.copy(hubCategoryFilter = cat) }

    fun refreshModelHub() {
        val s = _ui.value.session
        if (s.serverUrl.isBlank()) return
        viewModelScope.launch {
            api.getModelHub(s).onSuccess { hub ->
                _ui.update { it.copy(hubOverview = hub) }
                val hasActive = hub.downloads.any { it.status in listOf("queued", "downloading", "loading") }
                if (hasActive) ensureHubPolling() else hubPollJob?.cancel()
            }
        }
    }

    private fun ensureHubPolling() {
        if (hubPollJob?.isActive == true) return
        hubPollJob = viewModelScope.launch {
            while (isActive) {
                delay(1500)
                val s = _ui.value.session
                if (s.serverUrl.isBlank()) break
                api.getModelHub(s).onSuccess { hub ->
                    val prevActive = _ui.value.hubOverview.downloads.any { it.status in listOf("queued", "downloading", "loading") }
                    val nowActive = hub.downloads.any { it.status in listOf("queued", "downloading", "loading") }
                    _ui.update { it.copy(hubOverview = hub) }
                    if (prevActive && !nowActive) {
                        showBanner("Model download complete! Ready to use.")
                        refreshModels()
                        refreshDiffusionLists()
                        refreshStackAndCompanion()
                        hubPollJob?.cancel()
                    }
                }
            }
        }
    }

    fun startStarterPack() {
        viewModelScope.launch {
            _ui.update { it.copy(hubBusy = true) }
            api.startHubDownload(_ui.value.session, starterPack = true)
                .onSuccess { msg -> showBanner(msg); refreshModelHub(); ensureHubPolling() }
                .onFailure { e -> handleApiError(e, "Starter Pack failed") }
            _ui.update { it.copy(hubBusy = false) }
        }
    }

    fun downloadCatalogModel(modelId: String) {
        viewModelScope.launch {
            api.startHubDownload(_ui.value.session, modelId = modelId)
                .onSuccess { msg -> showBanner(msg); refreshModelHub(); ensureHubPolling() }
                .onFailure { e -> handleApiError(e, "Download failed") }
        }
    }

    fun downloadCustomModel(url: String, category: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            api.startHubDownload(_ui.value.session, customUrl = url, category = category)
                .onSuccess { msg -> showBanner(msg); refreshModelHub(); ensureHubPolling() }
                .onFailure { e -> handleApiError(e, "Custom pull failed") }
        }
    }

    fun cancelDownload(jobId: String) {
        viewModelScope.launch {
            api.cancelHubDownload(_ui.value.session, jobId)
            refreshModelHub()
        }
    }

    fun activateModel(modelId: String) {
        viewModelScope.launch {
            showBanner("Hot-loading model into haven-cpp…")
            api.activateHubModel(_ui.value.session, modelId)
                .onSuccess { msg -> showBanner(msg); refreshModels(); refreshStackAndCompanion() }
                .onFailure { e -> handleApiError(e, "Load failed") }
        }
    }

    fun deleteModel(modelId: String) {
        viewModelScope.launch {
            api.deleteHubModel(_ui.value.session, modelId)
                .onSuccess { msg -> showBanner(msg); refreshModelHub(); refreshModels() }
                .onFailure { e -> handleApiError(e, "Delete failed") }
        }
    }

    // ── 64-Bit HMB Memory Vault ───────────────────────────────────────────────

    fun searchMemories(query: String) {
        _ui.update { it.copy(hmbQuery = query, hmbBusy = true) }
        viewModelScope.launch {
            api.searchHmb(_ui.value.session, query)
                .onSuccess { list -> _ui.update { it.copy(hmbResults = list, hmbBusy = false) } }
                .onFailure { e ->
                    _ui.update { it.copy(hmbBusy = false) }
                    handleApiError(e, "HMB vault")
                }
        }
    }

    fun saveMemory(concept: String, content: String, category: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            api.saveHmbMemory(_ui.value.session, concept, content, category)
                .onSuccess { msg ->
                    showBanner(msg)
                    searchMemories(_ui.value.hmbQuery)
                    refreshStackAndCompanion()
                }
                .onFailure { e -> handleApiError(e, "HMB save failed") }
        }
    }

    // ── Companion Personality Customizer ──────────────────────────────────────

    fun saveCompanion(profile: CompanionProfile) {
        viewModelScope.launch {
            api.updateCompanion(_ui.value.session, profile)
                .onSuccess { saved ->
                    _ui.update { it.copy(companion = saved) }
                    showBanner("Companion updated to ${saved.name}!")
                }
                .onFailure { e -> handleApiError(e, "Save failed") }
        }
    }

    // ── Voice TTS & STT ───────────────────────────────────────────────────────

    fun stopAudioPlayback() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _ui.update { it.copy(speakingMessageId = null) }
    }

    fun speakMessage(messageId: String, text: String) {
        if (_ui.value.speakingMessageId == messageId) {
            stopAudioPlayback()
            return
        }
        if (text.isBlank()) return
        stopAudioPlayback()
        _ui.update { it.copy(speakingMessageId = messageId) }
        viewModelScope.launch {
            api.synthesizeSpeechWav(_ui.value.session, text)
                .onSuccess { wavBytes ->
                    val cacheFile = File(getApplication<Application>().cacheDir, "haven_tts_playback.wav")
                    withContext(Dispatchers.IO) { cacheFile.writeBytes(wavBytes) }
                    runCatching {
                        val mp = MediaPlayer().apply {
                            setDataSource(cacheFile.absolutePath)
                            setOnCompletionListener {
                                stopAudioPlayback()
                            }
                            setOnErrorListener { _, _, _ ->
                                stopAudioPlayback()
                                true
                            }
                            prepare()
                            start()
                        }
                        mediaPlayer = mp
                    }.onFailure { err ->
                        stopAudioPlayback()
                        showBanner("Audio playback error: ${err.message}")
                    }
                }
                .onFailure { e ->
                    stopAudioPlayback()
                    handleApiError(e, "TTS")
                }
        }
    }

    fun transcribeVoiceBytes(bytes: ByteArray, mimeType: String = "audio/mp4", onResult: (String) -> Unit) {
        if (bytes.isEmpty()) return
        _ui.update { it.copy(isTranscribingVoice = true) }
        viewModelScope.launch {
            val b64 = withContext(Dispatchers.IO) { Base64.encodeToString(bytes, Base64.NO_WRAP) }
            api.transcribeAudioBase64(_ui.value.session, b64, mimeType)
                .onSuccess { text ->
                    _ui.update { it.copy(isTranscribingVoice = false) }
                    if (text.isNotBlank()) onResult(text)
                    else showBanner("No speech detected.")
                }
                .onFailure { e ->
                    _ui.update { it.copy(isTranscribingVoice = false) }
                    handleApiError(e, "Voice STT")
                }
        }
    }

    // ── Proactive Reminders ───────────────────────────────────────────────────

    fun refreshReminders() {
        val s = _ui.value.session
        if (s.serverUrl.isBlank()) return
        viewModelScope.launch {
            api.listReminders(s).onSuccess { list -> _ui.update { it.copy(reminders = list) } }
        }
    }

    fun createReminder(delayMinutes: Int, message: String) {
        if (message.isBlank()) return
        viewModelScope.launch {
            api.createReminder(_ui.value.session, delayMinutes, message)
                .onSuccess { msg ->
                    showBanner("⏰ $msg")
                    refreshReminders()
                }
                .onFailure { e -> handleApiError(e, "Reminder failed") }
        }
    }

    fun deleteReminder(id: Int) {
        viewModelScope.launch {
            api.deleteReminder(_ui.value.session, id)
                .onSuccess {
                    showBanner("Reminder deleted.")
                    refreshReminders()
                }
                .onFailure { e -> handleApiError(e, "Delete failed") }
        }
    }
}
