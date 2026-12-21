package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.autonoumus.ai.aitutormathhelpertimeline.R

/** One multiple-choice question of an Interactive Trivia answer. */
data class QuizQuestion(
    val question: String,
    /** Letter (A–D) to option text. */
    val options: List<Pair<Char, String>>,
    val answer: Char,
    val reason: String,
)

/** The answer split into the text before the quiz and its questions. */
data class ParsedQuiz(val intro: String, val questions: List<QuizQuestion>)

/**
 * Reads the quiz format the backend asks for (backend/src/features.ts, trivia):
 *
 *     Q1. Question?
 *     A) …   B) …   C) …   D) …      (one per line)
 *     ✓ B — one-line reason
 *
 * Also accepts "1." / "**1.**" numbering, "A." / "(A)" options and "Answer: B" lines.
 */
object QuizParser {

    private val QUESTION = Regex("""^\s*\**\s*(?:Q(?:uestion)?\s*)?(\d{1,2})\s*[.):]\s*(.+?)\s*\**\s*$""", RegexOption.IGNORE_CASE)
    private val OPTION = Regex("""^\s*[-•]?\s*\**\s*\(?([A-Da-d])\s*[).:]\s*\**\s*(.+?)\s*\**\s*$""")
    private val ANSWER = Regex("""^\s*\**\s*(?:✓|✅|☑|Answer|Correct answer)\s*\**\s*[:：]?\s*\**\s*\(?([A-Da-d])\)?\s*\**\s*(?:[-–—:.)]\s*)?(.*)$""", RegexOption.IGNORE_CASE)

    fun parse(text: String): ParsedQuiz? {
        val lines = text.replace("\r", "").lines()
        val questions = mutableListOf<QuizQuestion>()
        val intro = StringBuilder()
        var q: String? = null
        val options = mutableListOf<Pair<Char, String>>()
        for (line in lines) {
            if (line.isBlank()) continue
            val answer = ANSWER.find(line)
            if (q != null && answer != null && options.size >= 2) {
                val letter = answer.groupValues[1].uppercase()[0]
                if (options.any { it.first == letter }) {
                    questions += QuizQuestion(q, options.toList(), letter, answer.groupValues[2].trim().trim('*').trim())
                }
                q = null
                options.clear()
                continue
            }
            val option = OPTION.find(line)
            if (q != null && option != null && options.size < 6) {
                options += option.groupValues[1].uppercase()[0] to option.groupValues[2].trim()
                continue
            }
            val question = QUESTION.find(line)
            if (question != null && OPTION.find(line) == null) {
                q = question.groupValues[2].trim().trim('*').trim()
                options.clear()
                continue
            }
            if (questions.isEmpty() && q == null) intro.appendLine(line)
        }
        return if (questions.isEmpty()) null else ParsedQuiz(intro.toString().trim(), questions)
    }
}

/**
 * Draws [quiz] into [container]: each question with tappable options. A tap shows right or wrong,
 * the correct option and the reason; when all are answered the score appears. [picks] holds the
 * student's choices (question index to letter) and survives re-binding; [onPick] stores a new one.
 */
object QuizView {

    fun bind(
        container: LinearLayout,
        quiz: ParsedQuiz,
        picks: Map<Int, Char>,
        onPick: (index: Int, letter: Char) -> Unit,
    ) {
        val ctx = container.context
        container.removeAllViews()
        quiz.questions.forEachIndexed { index, q ->
            val picked = picks[index]
            container.addView(text(ctx, "${index + 1}. ${MarkdownLite.mathOnly(q.question)}", 16f, bold = true, top = if (index == 0) 16 else 24))
            q.options.forEach { (letter, option) ->
                val row = text(ctx, "$letter)  ${MarkdownLite.mathOnly(option)}", 15f, top = 8)
                val (bg, color) = when {
                    picked == null -> R.drawable.bg_round_12 to R.color.text_title
                    letter == q.answer -> R.drawable.bg_chip_green to R.color.chip_green_text
                    letter == picked -> R.drawable.bg_chip_red to R.color.chip_red_text
                    else -> R.drawable.bg_round_12 to R.color.text_sub
                }
                row.setBackgroundResource(bg)
                row.setTextColor(ctx.getColor(color))
                row.minHeight = dp(ctx, 48)
                row.gravity = Gravity.CENTER_VERTICAL
                val pad = dp(ctx, 12)
                row.setPadding(pad, dp(ctx, 8), pad, dp(ctx, 8))
                if (picked == null) {
                    row.isClickable = true
                    row.isFocusable = true
                    row.foreground = ResourcesCompat.getDrawable(ctx.resources, ripple(ctx), ctx.theme)
                    row.setOnClickListener { onPick(index, letter) }
                }
                container.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 8) })
            }
            if (picked != null) {
                val verdict = if (picked == q.answer) ctx.getString(R.string.quiz_correct)
                else ctx.getString(R.string.quiz_wrong, q.answer.toString())
                val line = if (q.reason.isBlank()) verdict else "$verdict ${MarkdownLite.mathOnly(q.reason)}"
                container.addView(text(ctx, line, 14f, top = 8).apply {
                    setTextColor(ctx.getColor(if (picked == q.answer) R.color.chip_green_text else R.color.text_sub))
                })
            }
        }
        if (picks.size == quiz.questions.size) {
            val score = quiz.questions.indices.count { picks[it] == quiz.questions[it].answer }
            container.addView(text(ctx, ctx.getString(R.string.quiz_score, score, quiz.questions.size), 18f, bold = true, top = 24).apply {
                setTextColor(ctx.getColor(R.color.text_selected))
            })
        }
    }

    private fun text(ctx: Context, value: String, sizeSp: Float, bold: Boolean = false, top: Int = 0) = TextView(ctx).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(ctx.getColor(R.color.text_title))
        typeface = ResourcesCompat.getFont(ctx, if (bold) R.font.dm_sans_semibold else R.font.dm_sans) ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, top) }
    }

    private fun ripple(ctx: Context): Int {
        val out = TypedValue()
        ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)
        return out.resourceId
    }

    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
}
