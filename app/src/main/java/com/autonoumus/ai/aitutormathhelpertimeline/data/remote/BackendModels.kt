package com.autonoumus.ai.aitutormathhelpertimeline.data.remote

import kotlinx.serialization.Serializable

/** Body of POST /v1/chat (see backend/README.md). Only [feature] and [messages] are always needed. */
@Serializable
data class ChatRequest(
    val feature: String,
    val messages: List<ChatMessageDto>,
    val subtask: String? = null,
    val image: ImageDto? = null,
    val fileText: String? = null,
    val youtubeUrl: String? = null,
    val targetLanguage: String? = null,
    val appLanguage: String? = null,
    val options: Map<String, String>? = null,
)

@Serializable
data class ChatMessageDto(
    /** "user" or "assistant" */
    val role: String,
    val text: String,
)

@Serializable
data class ImageDto(
    /** "image/jpeg", "image/png" or "image/webp" */
    val mimeType: String,
    /** Base64 without a data: prefix (keep photos around 200 KB). */
    val data: String,
)

@Serializable
data class SourceDto(val title: String = "", val url: String = "")

/** One "data:" line of the answer stream. */
@Serializable
internal data class StreamEventDto(
    val type: String,
    val provider: String? = null,
    val model: String? = null,
    val used: Int? = null,
    val limit: Int? = null,
    val items: List<SourceDto>? = null,
    val text: String? = null,
    val finish: String? = null,
    val code: String? = null,
    val message: String? = null,
)

/** Error body for 400/401/429 before streaming starts. */
@Serializable
internal data class ErrorDto(
    val error: String = "server",
    val message: String? = null,
    val resetAt: String? = null,
    val dailyLimit: Int? = null,
)

@Serializable
data class FeatureConfigDto(
    val id: String,
    val title: String,
    val onDevice: Boolean = false,
    val subtasks: List<String> = emptyList(),
    val needsImage: Boolean = false,
    val needsYoutube: Boolean = false,
    val needsFileText: Boolean = false,
)

/** GET /v1/config */
@Serializable
data class ConfigResponse(
    val pro: Boolean = false,
    val dailyLimit: Int = 0,
    val usedToday: Int = 0,
    val limitReached: Boolean = false,
    val resetAt: String = "",
    val features: List<FeatureConfigDto> = emptyList(),
)

/** POST /v1/transcribe */
@Serializable
data class TranscribeResponse(val text: String = "")

/** Body of POST /v1/purchase */
@Serializable
data class PurchaseRequest(val purchaseToken: String)

/** POST /v1/purchase. error: "expired", "invalid", "not_configured", "busy". */
@Serializable
data class PurchaseResponse(
    val pro: Boolean = false,
    val expiresAt: String? = null,
    val productId: String? = null,
    val error: String? = null,
)

/** Body of POST /v1/feedback (Request Feature, E-mail Support). */
@Serializable
data class FeedbackRequest(
    /** "feature" or "support" */
    val kind: String,
    val text: String,
    val title: String? = null,
    val contact: String? = null,
    val appVersion: String? = null,
)

@Serializable
data class OkResponse(val ok: Boolean = false)

/** Body of POST /v1/ocr: a photo whose text the phone could not read. */
@Serializable
data class OcrRequest(val image: ImageDto)

@Serializable
data class OcrResponse(val text: String = "")

/** Body of POST /v1/keywords. [context]: document name and headings found on the phone. */
@Serializable
data class KeywordsRequest(val question: String, val context: String? = null)

@Serializable
data class KeywordsResponse(val keywords: List<String> = emptyList())
