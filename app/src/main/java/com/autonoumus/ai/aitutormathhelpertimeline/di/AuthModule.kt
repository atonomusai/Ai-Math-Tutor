package com.autonoumus.ai.aitutormathhelpertimeline.di

import com.autonoumus.ai.aitutormathhelpertimeline.core.network.AuthTokenProvider
import com.autonoumus.ai.aitutormathhelpertimeline.core.network.NoAuthTokenProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Which sign-in token the backend calls use. Switches to Firebase when google-services.json is added. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AuthModule {
    @Binds
    abstract fun bindTokenProvider(impl: NoAuthTokenProvider): AuthTokenProvider
}
