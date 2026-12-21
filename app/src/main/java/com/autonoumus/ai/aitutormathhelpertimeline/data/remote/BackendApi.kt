package com.autonoumus.ai.aitutormathhelpertimeline.data.remote

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

/** Plain (non-streamed) backend calls. Streaming chat is in [AiChatClient]. */
interface BackendApi {

    @GET("v1/config")
    suspend fun config(): ConfigResponse

    /** Voice to text. [file] = MultipartBody.Part.createFormData("file", "voice.m4a", body). */
    @Multipart
    @POST("v1/transcribe")
    suspend fun transcribe(
        @Part file: MultipartBody.Part,
        @Part("language") language: RequestBody? = null,
    ): TranscribeResponse

    /** Text in a photo, any language or handwriting (Gemini). */
    @POST("v1/ocr")
    suspend fun ocr(@Body body: OcrRequest): OcrResponse

    /** Search words for a File Upload question (query rewriting); the book itself is not sent. */
    @POST("v1/keywords")
    suspend fun keywords(@Body body: KeywordsRequest): KeywordsResponse

    /** Feature request or support message from Settings. */
    @POST("v1/feedback")
    suspend fun feedback(@Body body: FeedbackRequest): OkResponse

    /** Google Play subscription token -> PRO on the backend (checked with Google Play). */
    @POST("v1/purchase")
    suspend fun purchase(@Body body: PurchaseRequest): PurchaseResponse
}
