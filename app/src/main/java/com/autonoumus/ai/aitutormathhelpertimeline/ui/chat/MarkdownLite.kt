package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan

/**
 * Small Markdown renderer for answers: headings, **bold**, *italic*, `code`, bullet lists,
 * and LaTeX delimiters shown as plain text. Full Markdown + LaTeX (Markwon + KaTeX) replaces
 * this in the answer-formatting step of the roadmap.
 */
object MarkdownLite {

    fun render(markdown: String): CharSequence {
        val out = SpannableStringBuilder()
        var inCode = false
        markdown.replace("\r", "").lines().forEachIndexed { index, raw ->
            if (index > 0) out.append('\n')
            if (raw.trimStart().startsWith("```")) {
                inCode = !inCode
                return@forEachIndexed
            }
            if (inCode) {
                val start = out.length
                out.append(raw)
                out.setSpan(TypefaceSpan("monospace"), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                return@forEachIndexed
            }
            var line = raw.replace("$$", "").replace(Regex("""(?<!\\)\$"""), "")
            val heading = Regex("^(#{1,6})\\s+(.*)").find(line)
            if (heading != null) {
                val start = out.length
                inline(out, heading.groupValues[2])
                out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(RelativeSizeSpan(if (heading.groupValues[1].length <= 2) 1.2f else 1.1f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                return@forEachIndexed
            }
            line = line.replace(Regex("^(\\s*)[-*]\\s+"), "$1•  ")
            inline(out, line)
        }
        return out
    }

    /** **bold**, *italic*, `code` */
    private fun inline(out: SpannableStringBuilder, text: String) {
        val pattern = Regex("""\*\*(.+?)\*\*|(?<![*\w])\*(?!\s)(.+?)\*|`([^`]+)`""")
        var last = 0
        for (m in pattern.findAll(text)) {
            out.append(text, last, m.range.first)
            val start = out.length
            when {
                m.groupValues[1].isNotEmpty() -> {
                    out.append(m.groupValues[1])
                    out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                m.groupValues[2].isNotEmpty() -> {
                    out.append(m.groupValues[2])
                    out.setSpan(StyleSpan(Typeface.ITALIC), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                else -> {
                    out.append(m.groupValues[3])
                    out.setSpan(TypefaceSpan("monospace"), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            last = m.range.last + 1
        }
        out.append(text, last, text.length)
    }
}
