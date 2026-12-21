package com.autonoumus.ai.aitutormathhelpertimeline.di

import com.autonoumus.ai.aitutormathhelpertimeline.data.local.prefs.AppPreferences
import com.autonoumus.ai.aitutormathhelpertimeline.data.repository.AccountRepositoryImpl
import com.autonoumus.ai.aitutormathhelpertimeline.data.repository.ChatRepositoryImpl
import com.autonoumus.ai.aitutormathhelpertimeline.data.repository.ConversationRepositoryImpl
import com.autonoumus.ai.aitutormathhelpertimeline.data.repository.FeedbackRepositoryImpl
import com.autonoumus.ai.aitutormathhelpertimeline.data.repository.TextRecognitionRepositoryImpl
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.AccountRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.ChatRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.ConversationRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.FeedbackRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.TextRecognitionRepository
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.UserPreferencesRepository
import com.autonoumus.ai.aitutormathhelpertimeline.data.repository.DocumentContextRepositoryImpl
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.DocumentContextRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Domain interface -> data implementation. ViewModels only see the interfaces (easy to fake in tests). */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun bindChatRepository(impl: ChatRepositoryImpl): ChatRepository
    @Binds abstract fun bindConversationRepository(impl: ConversationRepositoryImpl): ConversationRepository
    @Binds abstract fun bindUserPreferences(impl: AppPreferences): UserPreferencesRepository
    @Binds abstract fun bindFeedbackRepository(impl: FeedbackRepositoryImpl): FeedbackRepository
    @Binds abstract fun bindTextRecognitionRepository(impl: TextRecognitionRepositoryImpl): TextRecognitionRepository
    @Binds abstract fun bindAccountRepository(impl: AccountRepositoryImpl): AccountRepository
    @Binds abstract fun bindDocumentContextRepository(impl: DocumentContextRepositoryImpl): DocumentContextRepository
}
