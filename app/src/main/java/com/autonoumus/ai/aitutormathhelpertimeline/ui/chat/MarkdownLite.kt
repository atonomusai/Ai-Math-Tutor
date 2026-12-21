package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan

/**
 * Markdown renderer for answers: headings, **bold**, *italic*, `code`, bullet lists, and math.
 * Math written in LaTeX ($...$, $$...$$, \(...\), \[...\]) and plain markers like H_2O or x^2
 * are shown as readable text: fractions as a/b, powers and indices as ² and ₂, roots as √,
 * Greek letters and operators as symbols. Stray Markdown (an orphan "*", "---") is dropped.
 */
object MarkdownLite {

    fun render(markdown: String): CharSequence {
        val out = SpannableStringBuilder()
        var inCode = false
        var first = true
        val lines = Math.normalize(markdown.replace("\r", "")).lines()
        for (raw in lines) {
            if (raw.trimStart().startsWith("```")) {
                inCode = !inCode
                continue
            }
            if (!inCode && ORPHAN.matches(raw)) continue // lone "*", "**", "---", "***"
            if (!first) out.append('\n')
            first = false
            if (inCode) {
                val start = out.length
                out.append(raw)
                out.setSpan(TypefaceSpan("monospace"), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                continue
            }
            var line = Math.toText(raw)
            val heading = Regex("^(#{1,6})\\s+(.*)").find(line)
            if (heading != null) {
                val start = out.length
                inline(out, heading.groupValues[2])
                out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(RelativeSizeSpan(if (heading.groupValues[1].length <= 2) 1.2f else 1.1f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                continue
            }
            line = line.replace(Regex("^(\\s*)[-*]\\s+"), "$1•  ")
            inline(out, line)
        }
        // Blank lines left at the ends by removed separators and $$ blocks.
        while (out.isNotEmpty() && out[out.length - 1] == '\n') out.delete(out.length - 1, out.length)
        while (out.isNotEmpty() && out[0] == '\n') out.delete(0, 1)
        return out
    }

    /** Plain text for copy, share, export and read aloud (same math conversion, no styling). */
    fun plain(markdown: String): String = render(markdown).toString()

    /** The student's own text and suggestion chips: math shown readably, nothing else changed. */
    fun mathOnly(text: String): String = Math.normalize(text).lines().joinToString("\n") { Math.toText(it) }.trim()

    /** **bold**, *italic*, `code`; an unmatched "*" or "**" is removed. */
    private fun inline(out: SpannableStringBuilder, text: String) {
        val pattern = Regex("""\*\*(.+?)\*\*|(?<![*\w])\*(?!\s)(.+?)\*|`([^`]+)`""")
        var last = 0
        for (m in pattern.findAll(text)) {
            out.append(stray(text.substring(last, m.range.first)))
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
        out.append(stray(text.substring(last)))
    }

    /** Leftover emphasis markers next to words or at the end of a line ("text*", "**"). */
    private fun stray(text: String): String =
        text.replace(Regex("""(?<=\S)\*{1,3}(?=\s|$)|(?<=\s|^)\*{1,3}(?=\S)"""), "")

    private val ORPHAN = Regex("""^\s*(\*{1,3}|-{3,}|_{3,}|\*\s\*\s\*)\s*$""")

    /** LaTeX and plain math markers to readable Unicode text. */
    internal object Math {

        /** Display math blocks: "$$" lines and \[ \] become their own lines without delimiters. */
        fun normalize(text: String): String =
            text.replace(Regex("""\\\[|\\]"""), "\n").replace("$$", "\n")

        /** Converts math in one line; text inside `code` is left as it is. */
        fun toText(line: String): String {
            if ('`' !in line) return convertLine(line)
            return line.split('`').mapIndexed { i, part -> if (i % 2 == 0) convertLine(part) else part }.joinToString("`")
        }

        private fun convertLine(line: String): String {
            var s = line
            // Inline delimiters: \( ... \) and $...$ ("$5 and $10" prices are left alone: no space inside the delimiters).
            s = Regex("""\\\((.+?)\\\)""").replace(s) { latex(it.groupValues[1]) }
            s = Regex("""(?<![\\\w])\$(?!\s)([^$\n]+?)(?<!\s)\$""").replace(s) { latex(it.groupValues[1]) }
            // LaTeX written without delimiters (\frac, \sqrt, \times...).
            if (BARE_LATEX.containsMatchIn(s)) s = latex(s)
            // Plain markers outside LaTeX: H_2O, CO_2, x^2, 10^{-3}.
            else if (PLAIN_MARK.containsMatchIn(s)) s = scripts(s, latex = false)
            // Markdown escapes: speed\_of\_light, 2 \* 3
            return s.replace("\\_", "_").replace("\\*", "*")
        }

        private val PLAIN_MARK = Regex("""[A-Za-z0-9)\]]\^[{\d(+−-]|[A-Za-z)]_[{\d]""")
        private val BARE_LATEX = Regex("""\\(?:d?frac|sqrt|times|div|cdot|pm|leq|geq|neq|approx|pi|theta|alpha|beta|infty|text|left|right)(?![A-Za-z])""")

        fun latex(src: String): String {
            var s = src
            s = s.replace(Regex("""\\(?:text|mathrm|textbf|mathbf|operatorname|mathit)\{([^{}]*)\}"""), "$1")
            s = s.replace(Regex("""\\(?:left|right|big|Big|bigg|Bigg)\s*"""), "")
            s = s.replace("\\,", " ").replace("\\;", " ").replace("\\:", " ").replace("\\!", "").replace("\\quad", "  ").replace("\\qquad", "    ")
            s = s.replace("\\{", "{").replace("\\}", "}").replace("\\%", "%").replace("\\$", "$").replace("\\&", "&")
            // Roots and fractions, innermost first: \frac{-b \pm \sqrt{b^2-4ac}}{2a} needs the root done first.
            val frac = Regex("""\\[dt]?frac\s*\{([^{}]*)\}\s*\{([^{}]*)\}""")
            val rootN = Regex("""\\sqrt\s*\[([^\]]+)]\s*\{([^{}]*)\}""")
            val root = Regex("""\\sqrt\s*\{([^{}]*)\}""")
            val braces = Regex("""\^\{([^{}]*)\}|_\{([^{}]*)\}""")
            repeat(6) {
                s = braces.replace(s) { m -> if (m.groupValues[1].isNotEmpty() || m.value.startsWith("^")) sup(m.groupValues[1]) else sub(m.groupValues[2]) }
                s = rootN.replace(s) { "${sup(it.groupValues[1])}√${group(it.groupValues[2])}" }
                s = root.replace(s) { "√${group(it.groupValues[1])}" }
                s = frac.replace(s) { fraction(it.groupValues[1], it.groupValues[2]) }
            }
            s = Regex("""\\[dt]?frac\s*(\d)(\d)""").replace(s) { fraction(it.groupValues[1], it.groupValues[2]) }
            s = Regex("""\\sqrt\s*(\w)""").replace(s) { "√${it.groupValues[1]}" }
            s = Regex("""\\(?:overline|bar)\{([^{}]*)\}""").replace(s) { it.groupValues[1].map { c -> "$c\u0305" }.joinToString("") }
            s = Regex("""\\(?:vec)\{([^{}]*)\}""").replace(s) { "${it.groupValues[1]}\u20D7" }
            s = Regex("""\\(?:hat)\{([^{}]*)\}""").replace(s) { "${it.groupValues[1]}\u0302" }
            s = Regex("""\\(?:boxed)\{([^{}]*)\}""").replace(s) { "[ ${it.groupValues[1]} ]" }
            SYMBOLS.forEach { (k, v) -> s = s.replace(Regex("""\\$k(?![A-Za-z])"""), Regex.escapeReplacement(v)) }
            s = s.replace(Regex("""\^\s*\{?\s*°\s*\}?"""), "°")
            s = scripts(s, latex = true)
            s = s.replace("\\\\", " ").replace(Regex("""\\(?=[A-Za-z])"""), "")
            s = s.replace("{", "").replace("}", "")
            return s.replace(Regex(" {2,}"), " ").trim()
        }

        private fun fraction(top: String, bottom: String): String {
            val t = top.trim()
            val b = bottom.trim()
            VULGAR["$t/$b"]?.let { return it }
            return "${group(t)}/${group(b)}"
        }

        /** Keeps "(a + b)" readable when it becomes part of a/b or √. */
        private fun group(x: String): String {
            val t = x.trim()
            return if (t.length <= 1 || SIMPLE.matches(t)) t else "($t)"
        }

        private val SIMPLE = Regex("""[\w.√⁰¹²³⁴⁵⁶⁷⁸⁹₀₁₂₃₄₅₆₇₈₉πθαβ]+""")

        /** ^{...} / ^x and _{...} / _x to superscript and subscript characters where they exist. */
        fun scripts(text: String, latex: Boolean): String {
            var s = text
            s = Regex("""\^\{([^{}]*)\}""").replace(s) { sup(it.groupValues[1]) }
            s = Regex("""\^\((-?[\w+−]{1,6})\)""").replace(s) { sup(it.groupValues[1]) }
            s = Regex(if (latex) """\^(-?\d+|[\w+−])""" else """\^(-?\d+)""").replace(s) { sup(it.groupValues[1]) }
            s = Regex("""_\{([^{}]*)\}""").replace(s) { sub(it.groupValues[1]) }
            // Outside LaTeX only digits after a letter (H_2O, CO_2), so snake_case words stay as they are.
            s = Regex(if (latex) """(?<=[A-Za-z)\]])_(\d+|\w)""" else """(?<=[A-Za-z)\]])_(\d+)(?!\w*_)""").replace(s) { sub(it.groupValues[1]) }
            return s
        }

        private fun sup(x: String): String = convert(x, SUP, "^")
        private fun sub(x: String): String = convert(x, SUB, "_")

        /** All characters have a small form: use them; otherwise keep a readable ^(…) / _(…). */
        private fun convert(x: String, table: Map<Char, Char>, marker: String): String {
            val t = x.trim()
            if (t.isNotEmpty() && t.all { it in table }) return t.map { table.getValue(it) }.joinToString("")
            return if (t.length == 1) "$marker$t" else "$marker($t)"
        }

        private val SUP = mapOf(
            '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴', '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
            '+' to '⁺', '-' to '⁻', '−' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾', 'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ', 'y' to 'ʸ',
            'a' to 'ᵃ', 'b' to 'ᵇ', 'c' to 'ᶜ', 'd' to 'ᵈ', 'e' to 'ᵉ', 'k' to 'ᵏ', 'm' to 'ᵐ', 't' to 'ᵗ', 'T' to 'ᵀ', '°' to '°',
        )
        private val SUB = mapOf(
            '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄', '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
            '+' to '₊', '-' to '₋', '−' to '₋', '=' to '₌', '(' to '₍', ')' to '₎', 'a' to 'ₐ', 'e' to 'ₑ', 'o' to 'ₒ', 'x' to 'ₓ',
            'i' to 'ᵢ', 'n' to 'ₙ', 'm' to 'ₘ', 'k' to 'ₖ', 't' to 'ₜ', 'r' to 'ᵣ', 'j' to 'ⱼ',
        )
        private val VULGAR = mapOf(
            "1/2" to "½", "1/3" to "⅓", "2/3" to "⅔", "1/4" to "¼", "3/4" to "¾", "1/5" to "⅕", "1/8" to "⅛",
        )

        /** Longest names first so \leq is not read as \le + q. */
        private val SYMBOLS: List<Pair<String, String>> = listOf(
            "times" to "×", "div" to "÷", "cdot" to "·", "pm" to "±", "mp" to "∓", "neq" to "≠", "ne" to "≠",
            "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥", "approx" to "≈", "equiv" to "≡", "sim" to "∼",
            "infty" to "∞", "propto" to "∝", "degree" to "°", "circ" to "°", "angle" to "∠", "triangle" to "△",
            "perp" to "⊥", "parallel" to "∥", "therefore" to "∴", "because" to "∵",
            "rightarrow" to "→", "to" to "→", "leftarrow" to "←", "Rightarrow" to "⇒", "implies" to "⇒",
            "Leftrightarrow" to "⇔", "iff" to "⇔", "leftrightarrow" to "↔", "mapsto" to "↦",
            "sum" to "∑", "prod" to "∏", "int" to "∫", "oint" to "∮", "partial" to "∂", "nabla" to "∇",
            "in" to "∈", "notin" to "∉", "subseteq" to "⊆", "subset" to "⊂", "cup" to "∪", "cap" to "∩",
            "emptyset" to "∅", "forall" to "∀", "exists" to "∃", "neg" to "¬", "land" to "∧", "lor" to "∨",
            "ldots" to "…", "cdots" to "⋯", "dots" to "…", "prime" to "′",
            "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ε",
            "zeta" to "ζ", "eta" to "η", "theta" to "θ", "vartheta" to "θ", "iota" to "ι", "kappa" to "κ",
            "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ", "pi" to "π", "rho" to "ρ", "sigma" to "σ",
            "tau" to "τ", "upsilon" to "υ", "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
            "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π",
            "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
            "sin" to "sin", "cos" to "cos", "tan" to "tan", "log" to "log", "ln" to "ln", "lim" to "lim",
        ).sortedByDescending { it.first.length }
    }
}
