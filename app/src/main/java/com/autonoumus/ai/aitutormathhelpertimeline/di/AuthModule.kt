package com.autonoumus.ai.aitutormathhelpertimeline.di

import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.AuthTokenProvider
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.FirebaseTokenProvider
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
