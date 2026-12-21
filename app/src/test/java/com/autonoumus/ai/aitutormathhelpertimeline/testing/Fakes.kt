package com.autonoumus.ai.aitutormathhelpertimeline.testing

import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AttachedDocument
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ChatMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Conversation
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.ConversationSummary
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.DailyUsage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeedbackMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Role
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.SendResult
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.AccountRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.ConversationRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.FeedbackRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakePreferences : UserPreferencesRepository {
    val onboarding = MutableStateFlow(false)
    val language = MutableStateFlow<String?>(null)
    val voice = MutableStateFlow<String?>(null)
    val tipDismissed = MutableStateFlow(false)
    val review = MutableStateFlow(false)
    val asked = MutableStateFlow<Set<String>>(emptySet())

    override val onboardingDone: Flow<Boolean> = onboarding
    override val appLanguage: Flow<String?> = language
    override val defaultVoice: Flow<String?> = voice
    override val tutorTipDismissed: Flow<Boolean> = tipDismissed
    override val reviewAsked: Flow<Boolean> = review
    override val askedPermissions: Flow<Set<String>> = asked

    override suspend fun setOnboardingDone(done: Boolean) { onboarding.value = done }
    override suspend fun setAppLanguage(code: String) { language.value = code }
    override suspend fun setDefaultVoice(voice: String) { this.voice.value = voice }
    override suspend fun setTutorTipDismissed() { tipDismissed.value = true }
    override suspend fun setReviewAsked() { review.value = true }
    override suspend fun markPermissionAsked(permission: String) { asked.value = asked.value + permission }
}

class FakeFeedback(var result: SendResult = SendResult.SENT) : FeedbackRepository {
    val sent = mutableListOf<FeedbackMessage>()
    override suspend fun send(message: FeedbackMessage): SendResult {
        sent += message
        return result
    }
}

/** In-memory history. */
class FakeConversations : ConversationRepository {
    private val conversations = MutableStateFlow<List<Conversation>>(emptyList())
    private val messages = mutableListOf<ChatMessage>()
    private val documents = mutableMapOf<Long, AttachedDocument>()
    private var nextId = 1L

    override fun observeSummaries(bookmarkedOnly: Boolean): Flow<List<ConversationSummary>> =
        conversations.map { list ->
            list.filter { !bookmarkedOnly || it.isBookmarked }
                .sortedByDescending { it.updatedAt }
                .map { c -> ConversationSummary(c, messages.lastOrNull { it.conversationId == c.id }?.text.orEmpty()) }
        }

    override suspend fun getConversation(id: Long) = conversations.value.firstOrNull { it.id == id }

    override suspend fun getMessages(conversationId: Long, limit: Int) =
        messages.filter { it.conversationId == conversationId }.take(limit)

    override suspend fun createConversation(featureId: String, subtaskId: String?, title: String): Long {
        val id = nextId++
        conversations.value = conversations.value + Conversation(id, featureId, subtaskId, title, false, id, id)
        return id
    }

    override suspend fun addMessage(conversationId: Long, role: Role, text: String, photoPath: String?, fileName: String?): ChatMessage {
        val message = ChatMessage(nextId++, conversationId, role, text, photoPath, fileName)
        messages += message
        return message
    }

    override suspend fun deleteMessage(messageId: Long) { messages.removeAll { it.id == messageId } }

    override suspend fun setFeedback(messageId: Long, value: Int) {
        val i = messages.indexOfFirst { it.id == messageId }
        if (i >= 0) messages[i] = messages[i].copy(feedback = value)
    }

    override suspend fun setBookmarked(conversationId: Long, bookmarked: Boolean) {
        conversations.value = conversations.value.map { if (it.id == conversationId) it.copy(isBookmarked = bookmarked) else it }
    }

    override suspend fun delete(conversationId: Long) {
        conversations.value = conversations.value.filterNot { it.id == conversationId }
        messages.removeAll { it.conversationId == conversationId }
        documents.remove(conversationId)
    }

    override suspend fun deleteEverything() {
        conversations.value = emptyList()
        messages.clear()
        documents.clear()
    }

    override suspend fun saveDocument(conversationId: Long, document: AttachedDocument) { documents[conversationId] = document }

    override suspend fun loadDocument(conversationId: Long) = documents[conversationId]
}

/** Backend account: free user with questions left unless told otherwise. */
class FakeAccount(
    var usage: DailyUsage = DailyUsage(pro = false, limit = 10, used = 0, resetAt = "2026-01-02T00:00:00Z"),
) : AccountRepository {
    override suspend fun isPro(): Boolean = usage.pro
    override suspend fun todayUsage(): DailyUsage = usage
}
