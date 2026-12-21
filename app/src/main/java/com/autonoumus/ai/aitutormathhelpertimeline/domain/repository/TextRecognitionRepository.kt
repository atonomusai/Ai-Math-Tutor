package com.autonoumus.ai.aitutormathhelpertimeline.domain.repository

/** Reads the text in a photo saved on the phone. */
interface TextRecognitionRepository {
    /** On the phone (fast, Latin script only). Null when the photo could not be read at all. */
    suspend fun readOnPhone(photoPath: String): String?

    /**
     * On the phone first; when that finds almost nothing (Urdu, Arabic, Chinese, handwriting...)
     * the backend reads it. Empty when no text was found.
     * Throws [com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AdultContentException]
     * when the backend refuses the photo as adult content.
     */
    suspend fun readAnywhere(photoPath: String): String
}
