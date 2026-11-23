package com.autonoumus.ai.aitutormathhelpertimeline.data.repository

import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.PhotoStore
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.AiChatClient
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.ChatMessageDto
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.ChatRequest
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.ImageDto
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AnswerEvent
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ChatQuestion
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.ChatRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/** Sends questions to the backend's streamed /v1/chat, with the photo (if any) encoded on a background thread. */
@Singleton
class ChatRepositoryImpl @Inject constructor(
    private val client: AiChatClient,
    private val photos: PhotoStore,
) : ChatRepository {

    override fun streamAnswer(question: ChatQuestion): Flow<AnswerEvent> = flow {
        val image = question.imagePath?.let { path -> photos.base64(path)?.let { ImageDto(JPEG, it) } }
        emitAll(client.chat(question.toRequest(image)))
    }

    private companion object {
        const val JPEG = "image/jpeg"
    }
}

/** App question -> backend request body. */
internal fun ChatQuestion.toRequest(image: ImageDto?) = ChatRequest(
    feature = featureId,
    messages = history.map { ChatMessageDto(it.role.wire, it.text) },
    subtask = subtask,
    image = image,
    fileText = fileText,
    youtubeUrl = youtubeUrl,
    targetLanguage = targetLanguage,
    appLanguage = appLanguage,
    options = options,
)
