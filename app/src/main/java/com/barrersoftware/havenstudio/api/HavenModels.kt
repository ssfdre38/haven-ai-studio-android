package com.barrersoftware.havenstudio.api

class HavenAuthExpiredException(message: String = "Session expired — please sign in or scan QR to reconnect.") :
    Exception(message)

enum class WsConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING
}

data class AuthConfig(
    val requireAuth: Boolean = true,
    val allowRegistration: Boolean = true,
    val hasUsers: Boolean = true,
    val version: String = ""
)

data class UserSession(
    val serverUrl: String = "",
    val token: String = "",
    val username: String = "",
    val isAdmin: Boolean = false
)

data class QrPairingPayload(
    val ips: List<String>,
    val port: Int,
    val code: String,
    val username: String = "",
    val meshProvider: String = "",
    val meshFqdn: String = ""
)

data class ConversationSummary(
    val id: String,
    val title: String,
    val updatedAt: String = ""
)

data class AgentToolTrace(
    val tool: String,
    val args: String = "",
    val result: String? = null,
    val iteration: Int = 0
)

data class CompanionProfile(
    val name: String = "Haven",
    val avatar: String = "✦",
    val tagline: String = "Your local sovereign AI companion — running 100% on your hardware.",
    val personality: String = "",
    val traits: List<String> = emptyList(),
    val systemPrompt: String = ""
)

data class StackStatus(
    val controlPlaneVersion: String = "2.0.5",
    val llmOnline: Boolean = false,
    val llmEngine: String = "haven-cpp",
    val llmUrl: String = "",
    val llmModelCount: Int = 0,
    val diffusionOnline: Boolean = false,
    val diffusionEngine: String = "haven-diffusion",
    val diffusionUrl: String = "",
    val diffusionModelCount: Int = 0,
    val diffusionLoraCount: Int = 0,
    val hmbOnline: Boolean = false,
    val hmbTotalMemories: Int = 0,
    val hmbBinaryBytes: Long = 0L,
    val agyDetected: Boolean = false,
    val agyActive: Boolean = false,
    val agyPermissionMode: String = "sandbox",
    val agyModelCount: Int = 0,
    val agyRawModelCount: Int = 0,
    val agyActiveWorkers: Int = 0,
    val agySyncIntervalMin: Int = 30
)

data class LlmModelItem(
    val id: String,
    val name: String,
    val backendName: String = "",
    val efforts: List<String> = emptyList(),
    val backendType: String = ""
)

data class ChatUiMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val role: String, // "user" | "assistant" | "system"
    val content: String,
    val imageBase64: String? = null,
    val toolTraces: List<AgentToolTrace> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false
)

data class HubHardwareInfo(
    val ramGb: Double = 0.0,
    val cpuCores: Int = 0,
    val hasCuda: Boolean = false,
    val freeSpaceGb: Double? = null,
    val recommendedLlmId: String = "gemma4.5-e4b-vision",
    val recommendedDiffusionId: String = "dreamshaper8-lcm-safetensors"
)

data class HubModelItem(
    val id: String,
    val name: String,
    val family: String,
    val category: String, // "llm" | "diffusion" | "lora"
    val repo: String,
    val filename: String,
    val sizeLabel: String,
    val minRamGb: Int,
    val hasVision: Boolean,
    val recommended: Boolean,
    val badge: String,
    val description: String,
    val fitsHardware: Boolean,
    val hardwareNote: String,
    val installed: Boolean,
    val canDelete: Boolean,
    val activeJobId: String? = null,
    val activeStatus: String? = null,
    val activePercent: Double = 0.0
)

data class HubDownloadJob(
    val id: String,
    val modelId: String,
    val name: String,
    val filename: String,
    val category: String,
    val status: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val percent: Double,
    val speedMbps: Double,
    val etaSeconds: Double,
    val error: String? = null,
    val loadResult: String? = null
)

data class HubOverview(
    val hardware: HubHardwareInfo = HubHardwareInfo(),
    val installedCount: Int = 0,
    val models: List<HubModelItem> = emptyList(),
    val downloads: List<HubDownloadJob> = emptyList()
)

data class HmbMemoryEntry(
    val concept: String,
    val content: String,
    val category: String,
    val salience: Double = 0.9
)

data class GeneratedImageResult(
    val prompt: String,
    val base64Png: String,
    val galleryUrl: String = ""
)

data class VoiceStatus(
    val ttsAvailable: Boolean = false,
    val ttsEngine: String = "none",
    val sttAvailable: Boolean = false,
    val sttEngine: String = "none"
)

data class MeshSummary(
    val active: Boolean = false,
    val provider: String = "none",
    val displayName: String = "None",
    val ip: String = "",
    val fqdn: String = "",
    val peersCount: Int = 0,
    val meshOnly: Boolean = false
)

data class GridSummary(
    val onlineCount: Int = 0,
    val registeredCount: Int = 0,
    val totalCpuCores: Int = 0,
    val totalRamGb: Double = 0.0,
    val gpuNodes: Int = 0,
    val totalVramGb: Double = 0.0,
    val totalModels: Int = 0,
    val activeJobs: Int = 0
)

data class ReminderItem(
    val id: Int,
    val message: String,
    val dueAtUtc: String,
    val intervalSeconds: Int = 0,
    val status: String = "pending"
)
