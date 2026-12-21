package com.autonoumus.ai.aitutormathhelpertimeline.data.repository

import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.BackendApi
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.DailyUsage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.AccountRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val api: BackendApi,
) : AccountRepository {
    // Retrofit suspend functions are main-safe (OkHttp runs the call on its own threads).
    override suspend fun isPro(): Boolean = api.config().pro

    override suspend fun todayUsage(): DailyUsage =
        api.config().let { DailyUsage(pro = it.pro, limit = it.dailyLimit, used = it.usedToday, resetAt = it.resetAt) }
}
