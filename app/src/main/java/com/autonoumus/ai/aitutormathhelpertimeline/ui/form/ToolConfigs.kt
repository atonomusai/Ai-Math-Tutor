package com.autonoumus.ai.aitutormathhelpertimeline.ui.form

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature

/** One Advanced Options row. Its value is sent to the backend as options[key]. */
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
    /**
     * Shows "Add file" under the text box (Figma 2161:5573). On for every AI tool: a PDF, Word or text
     * file of any size is attached (not pasted into the box) and read like File Upload.
     */
    val allowFile: Boolean = true,
    /** One line under the chips saying what this mode does (Code Enhancer's Analyze / Check / Optimize). */
    @StringRes val helper: Int = 0,
)

/**
 * [freeChars] / [proChars]: how much can be typed in the box. Free users get 1500 characters in
 * every tool, PRO users 5000 (the paywall's "Higher Word Limit"); longer texts go in as a file.
 * [code]: the box is for code (monospace, no auto-correct, only code or text files).
 */
data class ToolConfig(
    val feature: Feature,
    val chips: List<FormChip>,
    val freeChars: Int = FREE_CHARS,
    val proChars: Int = PRO_CHARS,
    val code: Boolean = false,
) {
    companion object {
        const val FREE_CHARS = 1500
        const val PRO_CHARS = 5000
    }
}

/** Chips, labels and parameter lists of the Figma tool sections, with the review's options added. */
object ToolConfigs {

    val LANGUAGES = listOf(
        "English", "Spanish", "German", "French", "Italian", "Russian", "Portuguese",
        "Arabic", "Urdu", "Hindi", "Bengali", "Chinese", "Japanese", "Korean", "Turkish",
        "Indonesian", "Persian", "Dutch", "Polish", "Swedish", "Vietnamese", "Thai",
    )

    /** The language the answer is written in. */
    private val language = FormParam("language", "Output language", LANGUAGES, allowOther = false, searchable = true)
    /** Grammar Checker: the language the text is written in (it is never translated). */
    private val textLanguage = language.copy(key = "text_language", label = "Text language")
    private val targetLanguage = language.copy(key = "target_language", label = "Translate to")
    /** One level scale in every tool. */
    private val levels = listOf("Beginner", "Intermediate", "Advanced")
    private val difficulty = FormParam("difficulty", "Difficulty", levels, allowOther = false)
    private val explainLevel = FormParam("level", "Level", levels, allowOther = false)
    private val level = FormParam("language_level", "Level", levels, allowOther = false)
    private val essayType = FormParam("essay_type", "Essay Type", listOf("Analytical", "Informative", "Argumentative", "Descriptive", "Narrative"))
    private val tone = FormParam("tone", "Tone", listOf("Friendly", "Humorous", "Inspirational", "Educational", "Professional"))
    /** Creative writing defaults to a general audience (not "Business"). */
    private val audiencePoem = FormParam("target_audience", "Target Audience", listOf("General reader", "Students", "Young adults", "Business", "Tech enthusiasts"))
    private val audienceBlog = FormParam("target_audience", "Target Audience", listOf("General audience", "Students", "Academic", "Business", "Technologists"))
    private val poemForm = FormParam("form", "Form", listOf("Rhyming", "Free verse", "Haiku", "Sonnet", "Limerick"))
    private val length = FormParam("length", "Length", listOf("Short", "Medium", "Long"), allowOther = false)
    private val scriptDuration = FormParam("duration", "Duration", listOf("30 seconds", "1 minute", "3 minutes", "5 minutes"))
    private val scriptFormat = FormParam("format", "Format", listOf("YouTube video", "Short video", "Play", "Speech", "Presentation"))
    private val blogKeywords = FormParam("seo_keywords", "Keywords", listOf("None", "Add SEO keywords"), allowOther = true)
    private val style = FormParam("style", "Style", listOf("Expository", "Creative", "Persuasive", "Narrative", "Descriptive"))
    private val essayTone = FormParam("tone", "Tone", listOf("Academic", "Friendly", "Professional", "Casual", "Curious"))
    /** "General" first so Academic tone isn't paired with Children by default. */
    private val audience = FormParam("audience", "Audience", listOf("General", "Children", "Teen", "Young adults", "Professional"))
    private val paraphraseMode = FormParam("mode", "Mode", listOf("Standard", "Formal", "Simple", "Creative"), allowOther = false)
    private val readingLevel = FormParam("reading_level", "Reading level", listOf("Plain English", "Kids", "Teen"), allowOther = false)
    private val continueLength = FormParam("length", "Length", listOf("One paragraph", "A few paragraphs", "One page"), allowOther = false)
    private val summaryLength = FormParam("length", "Length", listOf("Short", "Medium", "Detailed"), allowOther = false)
    private val summaryFormat = FormParam("format", "Format", listOf("Bullet points", "Paragraph"), allowOther = false)
    private val bookFormat = FormParam("format", "Format", listOf("Whole book", "Chapter by chapter"), allowOther = false)
    private val keywordCount = FormParam("count", "Count", listOf("10", "5", "20"), allowOther = false)
    private val keywordFormat = FormParam("format", "Format", listOf("List with meanings", "Tags only"), allowOther = false)
    private val codeLanguage = FormParam(
        "programming_language", "Programming language",
        listOf("Auto-detect", "Kotlin", "Java", "Python", "JavaScript", "TypeScript", "C++", "C#", "Swift", "Dart", "PHP", "Go"),
    )
    private val optimizeGoal = FormParam("goal", "Goal", listOf("Readability", "Speed", "Memory use"), allowOther = false)

    private val q = R.string.form_question
    private val topic = R.string.form_topic
    private val text = R.string.form_text
    private val concept = R.string.form_concept
    private val codeLabel = R.string.form_code

    val ALL: Map<Feature, ToolConfig> = listOf(
        ToolConfig(
            Feature.LEARNING,
            listOf(
                FormChip("ask", "Ask Anything", R.drawable.ic_chip_la_ask, q, R.string.form_hint_ask, listOf(language)),
                FormChip("explain", "Explain Concept", R.drawable.ic_chip_la_explain, concept, R.string.form_hint_concept, listOf(explainLevel, language)),
                FormChip("trivia", "Interactive Trivia", R.drawable.ic_chip_la_trivia, topic, R.string.form_hint_trivia, listOf(difficulty, language)),
            ),
        ),
        ToolConfig(
            Feature.CONTENT,
            listOf(
                FormChip("essay", "Essay", R.drawable.ic_chip_cg_essay, topic, R.string.form_hint_topic, listOf(essayType, length, language)),
                FormChip("poem", "Poem", R.drawable.ic_chip_cg_poem, topic, R.string.form_hint_poem, listOf(poemForm, tone, audiencePoem, length, language, level)),
                FormChip("blog", "Blog", R.drawable.ic_chip_cg_blog, topic, R.string.form_hint_blog, listOf(audienceBlog, length, blogKeywords, language, level)),
                FormChip("script", "Script", R.drawable.ic_chip_cg_script, topic, R.string.form_hint_script, listOf(scriptFormat, scriptDuration, tone, audiencePoem, language, level)),
            ),
        ),
        ToolConfig(
            Feature.LANGUAGE,
            listOf(
                FormChip("grammar", "Grammar Checker", R.drawable.ic_chip_lg_grammar, text, R.string.form_hint_grammar, listOf(textLanguage)),
                FormChip("translate", "Translate", R.drawable.ic_chip_lg_translate, text, R.string.form_hint_translate, listOf(targetLanguage)),
            ),
        ),
        ToolConfig(
            Feature.ESSAY,
            listOf(
                FormChip("enhance", "Enhance", R.drawable.ic_chip_eh_enhance, text, R.string.form_hint_enhance, listOf(style, essayTone, audience, language)),
                FormChip("paraphrase", "Paraphrase", R.drawable.ic_chip_eh_paraphrase, text, R.string.form_hint_paraphrase, listOf(paraphraseMode, language)),
                FormChip("simplify", "Simplify", R.drawable.ic_chip_eh_simplify, text, R.string.form_hint_simplify, listOf(readingLevel, language)),
                FormChip("continue", "Continue writing", R.drawable.ic_chip_eh_continue, text, R.string.form_hint_continue, listOf(continueLength, language)),
                FormChip("shorten", "Shorten", R.drawable.ic_chip_eh_shorten, text, R.string.form_hint_paste, listOf(language)),
                FormChip("expand", "Expand", R.drawable.ic_chip_eh_expand, text, R.string.form_hint_paste, listOf(language)),
            ),
        ),
        ToolConfig(
            Feature.SUMMARIZER,
            listOf(
                FormChip("text", "Text Summarizer", R.drawable.ic_chip_sm_text, text, R.string.form_hint_summary, listOf(summaryLength, summaryFormat, language)),
                // A book is too long to paste: the file is the main way in (the box takes a title).
                FormChip("book", "Book Summarizer", R.drawable.ic_chip_sm_book, R.string.form_book, R.string.form_hint_book, listOf(summaryLength, bookFormat, language), helper = R.string.form_helper_book),
                FormChip("keywords", "Keyword Extractor", R.drawable.ic_chip_sm_keywords, text, R.string.form_hint_keywords, listOf(keywordCount, keywordFormat, language)),
            ),
        ),
        ToolConfig(
            Feature.CODE,
            listOf(
                FormChip("analyze", "Analyze", R.drawable.ic_chip_ce_analyze, codeLabel, R.string.form_hint_code, listOf(codeLanguage), helper = R.string.form_helper_analyze),
                FormChip("check", "Check", R.drawable.ic_chip_ce_check, codeLabel, R.string.form_hint_code, listOf(codeLanguage), helper = R.string.form_helper_check),
                FormChip("optimize", "Optimize", R.drawable.ic_chip_ce_optimize, codeLabel, R.string.form_hint_code, listOf(codeLanguage, optimizeGoal), helper = R.string.form_helper_optimize),
            ),
            code = true,
        ),
    ).associateBy { it.feature }

    /** File types Code Enhancer accepts (a CV or a PDF is not code). */
    val CODE_EXTENSIONS = setOf(
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "c", "h", "cpp", "cc", "hpp", "cs", "swift", "dart",
        "php", "go", "rb", "rs", "scala", "sql", "html", "htm", "css", "scss", "xml", "json", "yaml", "yml",
        "sh", "bat", "ps1", "gradle", "m", "r", "lua", "pl", "vb", "txt", "md",
    )
}
