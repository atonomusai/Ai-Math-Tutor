package com.autonoumus.ai.aitutormathhelpertimeline.di

import com.autonoumus.ai.aitutormathhelpertimeline.core.network.AuthTokenProvider
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.FirebaseTokenProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Backend calls carry the Firebase anonymous sign-in token. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AuthModule {
    @Binds
    abstract fun bindTokenProvider(impl: FirebaseTokenProvider): AuthTokenProvider
}
