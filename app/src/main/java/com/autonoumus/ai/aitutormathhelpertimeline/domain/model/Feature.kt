package com.autonoumus.ai.aitutormathhelpertimeline.domain.model

/**
 * The 15 features. [id] is the key shared with the backend's feature settings
 * (model, backup model, daily limit, on/off).
 */
enum class Feature(val number: Int, val id: String, val title: String, val group: FeatureGroup) {
    SCAN_MATH(1, "scan_math", "Math", FeatureGroup.SCAN),
    SCAN_GENERAL(2, "scan_general", "General", FeatureGroup.SCAN),
    SCAN_TRANSLATE(3, "scan_translate", "Translate", FeatureGroup.SCAN),
    BROWSING(4, "browsing_chat", "Browsing Chat", FeatureGroup.ELITE),
    LISTEN_TEXT(5, "listen_text", "Listen Your Text", FeatureGroup.ELITE),
    YOUTUBE(6, "youtube_summary", "YouTube Summary", FeatureGroup.ELITE),
    SANTA(7, "santa_ai", "Santa AI", FeatureGroup.ELITE),
    FILE_UPLOAD(8, "file_upload", "File Upload", FeatureGroup.ELITE),
    LEARNING(9, "learning_assistant", "Learning Assistant", FeatureGroup.AI_TOOLS),
    CONTENT(10, "content_generator", "Content Generator", FeatureGroup.AI_TOOLS),
    LANGUAGE(11, "language", "Language", FeatureGroup.AI_TOOLS),
    ESSAY(12, "essay_helper", "Essay Helper", FeatureGroup.AI_TOOLS),
    SUMMARIZER(13, "summarizer", "Summarizer", FeatureGroup.AI_TOOLS),
    CODE(14, "code_enhancer", "Code Enhancer", FeatureGroup.AI_TOOLS),
    AI_TUTOR(15, "ai_tutor", "AI Tutor", FeatureGroup.CHAT);

    companion object {
        fun fromId(id: String): Feature? = entries.firstOrNull { it.id == id }
    }
}

enum class FeatureGroup { SCAN, ELITE, AI_TOOLS, CHAT }
