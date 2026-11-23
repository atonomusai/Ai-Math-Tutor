package com.autonoumus.ai.aitutormathhelpertimeline.data.repository

import android.util.Log
import com.autonoumus.ai.aitutormathhelpertimeline.BuildConfig
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.BackendApi
import com.autonoumus.ai.aitutormathhelpertimeline.data.remote.FeedbackRequest
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeedbackMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.SendResult
import com.autonoumus.ai.aitutormathhelpertimeline.domain.repository.FeedbackRepository
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import javax.inject.Inject
import javax.inject.Singleton

/** Sends Settings messages to the backend's /v1/feedback. */
@Singleton
class FeedbackRepositoryImpl @Inject constructor(
    private val api: BackendApi,
) : FeedbackRepository {

    override suspend fun send(message: FeedbackMessage): SendResult = try {
        api.feedback(
            FeedbackRequest(
                kind = message.kind.wire,
                text = message.text,
                title = message.title,
                contact = message.contact,
                appVersion = BuildConfig.VERSION_NAME,
            ),
        )
        SendResult.SENT
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        if (e.code() == HTTP_TOO_MANY) SendResult.RATE_LIMITED else SendResult.FAILED.also { Log.w(TAG, "feedback", e) }
    } catch (e: Exception) {
        Log.w(TAG, "feedback not sent", e)
        SendResult.FAILED
    }

    private companion object {
        const val TAG = "Feedback"
        const val HTTP_TOO_MANY = 429
    }
}
