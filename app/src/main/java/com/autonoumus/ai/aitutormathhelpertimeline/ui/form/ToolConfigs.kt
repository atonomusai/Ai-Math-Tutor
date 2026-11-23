package com.autonoumus.ai.aitutormathhelpertimeline.ui.form

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature

/** One Advance Parameters row. Its value is sent to the backend as options[key]. */
data class FormParam(
    val key: String,
    val label: String,
    val options: List<String>,
    /** Adds "Other" (type your own). */
    val allowOther: Boolean = true,
    /** Shows a search box (languages). */
    val searchable: Boolean = false,
)

/** One sub-task chip and what the form shows for it. */
data class FormChip(
    /** Backend sub-task id (backend/src/features.ts). */
    val subtask: String,
    val label: String,
    @DrawableRes val icon: Int,
    @StringRes val inputLabel: Int,
    @StringRes val hint: Int,
    val params: List<FormParam>,
    /** Shows "Add file" under the text box (Explain Concept, Figma 2161:5573). */
    val allowFile: Boolean = false,
)

data class ToolConfig(val feature: Feature, val chips: List<FormChip>, val maxChars: Int = 1500)

/** Chips, labels and parameter lists exactly as in the Figma tool sections. */
object ToolConfigs {

    val LANGUAGES = listOf(
        "English", "Spanish", "German", "French", "Italian", "Russian", "Portuguese",
        "Arabic", "Urdu", "Hindi", "Bengali", "Chinese", "Japanese", "Korean", "Turkish",
        "Indonesian", "Persian", "Dutch", "Polish", "Swedish", "Vietnamese", "Thai",
    )

    private val language = FormParam("language", "Language", LANGUAGES, allowOther = false, searchable = true)
    private val targetLanguage = language.copy(key = "target_language")
    private val difficulty = FormParam("difficulty", "Difficulty", listOf("Beginner", "Intermediate", "Advance"))
    private val essayType = FormParam("essay_type", "Essay Type", listOf("Analytical", "Informative", "Argumentative", "Descriptive", "Narrative"))
    private val tone = FormParam("tone", "Tone", listOf("Friendly", "Humorous", "Inspirational", "Educational", "Professional"))
    private val audiencePoem = FormParam("target_audience", "Target Audience", listOf("Business", "General reader", "Students", "Young adults", "Tec enthusiasts"))
    private val audienceBlog = FormParam("target_audience", "Target Audience", listOf("Business", "Academic", "General audience", "Technologists", "Students"))
    private val level = FormParam("language_level", "Language Level", listOf("Basic", "Intermediate", "Advance"))
    private val style = FormParam("style", "Style", listOf("Expository", "Creative", "Persuasive", "Narrative", "Descriptive"))
    private val essayTone = FormParam("tone", "Tone", listOf("Academic", "Friendly", "Professional", "Casual", "Curious"))
    private val audience = FormParam("audience", "Audience", listOf("Children", "Teen", "Young adults", "Professional"))

    private val q = R.string.form_question
    private val topic = R.string.form_topic
    private val text = R.string.form_text
    private val write = R.string.form_hint_write

    val ALL: Map<Feature, ToolConfig> = listOf(
        ToolConfig(
            Feature.LEARNING,
            listOf(
                FormChip("ask", "Ask Anything", R.drawable.ic_chip_la_ask, q, R.string.form_hint_ask, listOf(language)),
                FormChip("explain", "Explain Concept", R.drawable.ic_chip_la_explain, q, R.string.form_hint_explain, listOf(language), allowFile = true),
                FormChip("trivia", "Interactive Trivia", R.drawable.ic_chip_la_trivia, q, write, listOf(difficulty, language)),
            ),
        ),
        ToolConfig(
            Feature.CONTENT,
            listOf(
                FormChip("essay", "Essay", R.drawable.ic_chip_cg_essay, topic, write, listOf(essayType, language)),
                FormChip("poem", "Poem", R.drawable.ic_chip_cg_poem, topic, write, listOf(tone, audiencePoem, language, level)),
                FormChip("blog", "Blog", R.drawable.ic_chip_cg_blog, topic, write, listOf(audienceBlog, language, level)),
                FormChip("script", "Script", R.drawable.ic_chip_cg_script, topic, write, listOf(tone, audiencePoem, language, level)),
            ),
        ),
        ToolConfig(
            Feature.LANGUAGE,
            listOf(
                FormChip("grammar", "Grammar Checker", R.drawable.ic_chip_lg_grammar, text, write, listOf(language)),
                FormChip("translate", "Translate", R.drawable.ic_chip_lg_translate, text, write, listOf(targetLanguage)),
            ),
        ),
        ToolConfig(
            Feature.ESSAY,
            listOf(
                FormChip("enhance", "Enhance", R.drawable.ic_chip_eh_enhance, text, write, listOf(style, essayTone, audience, language)),
                FormChip("paraphrase", "Paraphrase", R.drawable.ic_chip_eh_paraphrase, text, write, listOf(language)),
                FormChip("simplify", "Simplify", R.drawable.ic_chip_eh_simplify, text, write, listOf(language)),
                FormChip("continue", "Continue writing", R.drawable.ic_chip_eh_continue, text, write, listOf(language)),
                FormChip("shorten", "Shorten", R.drawable.ic_chip_eh_shorten, text, write, listOf(language)),
                FormChip("expand", "Expand", R.drawable.ic_chip_eh_expand, text, write, listOf(language)),
            ),
        ),
        ToolConfig(
            Feature.SUMMARIZER,
            listOf(
                FormChip("text", "Text Summarizer", R.drawable.ic_chip_sm_text, text, write, listOf(language)),
                FormChip("book", "Book Summarizer", R.drawable.ic_chip_sm_book, text, write, listOf(language)),
                FormChip("keywords", "Keyword Extractor", R.drawable.ic_chip_sm_keywords, text, write, listOf(language)),
            ),
            maxChars = 5000,
        ),
        ToolConfig(
            Feature.CODE,
            listOf(
                FormChip("analyze", "Analyze", R.drawable.ic_chip_ce_analyze, text, write, emptyList()),
                FormChip("check", "Check", R.drawable.ic_chip_ce_check, text, write, emptyList()),
                FormChip("optimize", "Optimize", R.drawable.ic_chip_ce_optimize, text, write, emptyList()),
            ),
            maxChars = 5000,
        ),
    ).associateBy { it.feature }
}
