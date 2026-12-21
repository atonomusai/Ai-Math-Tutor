package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book

import kotlin.math.ln
import kotlin.math.sqrt

/*
 * Big documents (whole books, up to [BookLimits.MAX_PAGES] pages) handled the way ChatGPT, ChatPDF and
 * NotebookLM do it, but on the phone:
 *  1. Read once, page by page, never holding the whole book in memory ([BookBuilder]).
 *  2. Cut into ~1,200-character pieces that keep their page number ([BookChunker]).
 *  3. Index every piece for keyword search (BM25) in a [ChunkStore] (SQLite file on the phone,
 *     or memory for tests and small files).
 *  4. Make a digest of the whole book once, when it is read: headings plus the most important
 *     sentences of every part ([BookEngine.digest]), like the "summary on upload" of ChatPDF.
 *  5. For each question send only the best pieces with page numbers ([BookEngine.search]); for a
 *     summary send the stored digest. A 20-page and a 20,000-page book cost about the same per question.
 * Pure Kotlin: unit-tested on the JVM.
 */

object BookLimits {
    /**
     * Pages read from one document. ChatPDF Plus stops at 2,000 pages and NotebookLM at 500,000 words
     * (about 1,500 pages); our index is on disk and read page by page, so 50,000+ page books work.
     */
    const val MAX_PAGES = 100_000
    /** Free storage needed before reading a big book (the index takes about 4 KB per page). */
    const val MIN_FREE_BYTES = 200L * 1024 * 1024
    const val BYTES_PER_PAGE = 4_096L
    /** Documents up to this size (about 12 pages) are sent whole: cheaper than searching. */
    const val SMALL_DOC = 24_000
    const val DIGEST_BUDGET = 24_000
    const val FALLBACK_DIGEST_BUDGET = 16_000
    /** About 4,000 tokens of the best passages per question. */
    const val SEARCH_BUDGET = 16_000
}

/** One piece of the document, about [BookChunker.TARGET] characters, never across a page. page 0 = no pages (Word, text). */
data class BookChunk(val index: Int, val page: Int, val text: String)

/** Where pieces are kept. [BookBuilder] writes, [BookEngine] reads. */
interface ChunkStore {
    val size: Int
    val pageCount: Int
    fun get(index: Int): BookChunk?
    fun range(from: Int, toExclusive: Int): List<BookChunk>
    /** Indexes of pieces containing [term], at most [limit]. */
    fun chunksWith(term: String, limit: Int): IntArray
    /** Number of pieces containing [term]. */
    fun docFreq(term: String): Int
    /** Times [term] appears in the whole book (0 when unknown). */
    fun bookCount(term: String): Int
    /** Number of terms in piece [index]. */
    fun termLength(index: Int): Int
    val averageTermLength: Double
    val headings: List<Pair<String, Int>>   // heading text, piece index
    fun meta(key: String): String?

    // Writing (used once, while the book is read)
    fun addChunk(chunk: BookChunk, distinctTerms: Collection<String>, termLength: Int)
    fun addHeading(text: String, chunkIndex: Int)
    fun putTermStats(stats: Map<String, IntArray>)   // term -> [pieces containing it, times in book]
    fun putMeta(key: String, value: String)
}

/** Reads a document page by page into a [ChunkStore]. Memory stays small whatever the book's size. */
class BookBuilder(private val store: ChunkStore) {
    private var next = store.size
    private val stats = HashMap<String, IntArray>()
    private var maxPage = 0

    /** [page] from 1 for PDFs, 0 for documents without pages. */
    fun addPage(page: Int, text: String) {
        if (page > maxPage) maxPage = page
        for (chunk in BookChunker.chunkPage(page, text, next)) {
            val terms = Terms.of(chunk.text)
            val counts = HashMap<String, Int>()
            for (t in terms) counts[t] = (counts[t] ?: 0) + 1
            for ((t, n) in counts) {
                val s = stats.getOrPut(t) { IntArray(2) }
                s[0] += 1; s[1] += n
            }
            store.addChunk(chunk, counts.keys, terms.size)
            BookChunker.headingsIn(chunk.text).forEach { store.addHeading(it, chunk.index) }
            next++
        }
        if (stats.size > MAX_VOCABULARY) prune()
    }

    /** Saves the word statistics and the digest. Call once after the last page. */
    fun finish(): BookEngine {
        store.putTermStats(stats)
        store.putMeta(META_PAGES, maxPage.toString())
        val engine = BookEngine(store)
        store.putMeta(META_DIGEST, engine.digest())
        stats.clear()
        return engine
    }

    /** Very big books: forget words seen only once so memory stays bounded (they matter least for the digest). */
    private fun prune() {
        stats.entries.removeIf { it.value[1] <= 1 }
    }

    companion object {
        const val META_PAGES = "pages"
        const val META_DIGEST = "digest"
        const val META_NAME = "name"
        private const val MAX_VOCABULARY = 200_000
    }
}

/**
 * Pages found for a question. [strong] = the book uses the question's words and the best page has most
 * of them; when false, the caller can ask the AI for the words a book would use ("how do plants eat" ->
 * photosynthesis, chlorophyll) and search again with them (query rewriting, as ChatGPT and Perplexity do).
 */
data class SearchResult(val text: String?, val strong: Boolean)

/** Search and digest over a [ChunkStore]. */
class BookEngine(private val store: ChunkStore) {

    /**
     * What to send to the AI with [question]. Blank question or "summarize…" gets the digest.
     * [extraKeywords]: more words to search with (from query rewriting).
     */
    fun forQuestion(question: String, extraKeywords: List<String> = emptyList()): String {
        if (isSummary(question)) return summary()
        return find(question, extraKeywords).text ?: digest(BookLimits.FALLBACK_DIGEST_BUDGET)
    }

    fun isSummary(question: String) = question.isBlank() || wantsSummary(question)

    fun summary(): String = store.meta(BookBuilder.META_DIGEST) ?: digest()

    /** Keyword search with an answer on how good the match is (see [SearchResult]). */
    fun find(question: String, extraKeywords: List<String> = emptyList(), budget: Int = BookLimits.SEARCH_BUDGET): SearchResult {
        val (hits, strong) = bestChunks(question, budget, extraKeywords)
        return SearchResult(format(hits), strong)
    }

    /** The best pages for [question] in reading order, with page numbers; null when nothing matches. */
    fun search(question: String, budget: Int = BookLimits.SEARCH_BUDGET): String? = format(bestChunks(question, budget).first)

    private fun format(hits: List<BookChunk>): String? {
        if (hits.isEmpty()) return null
        val out = StringBuilder()
        out.append("Passages from a ").append(sizeLabel())
            .append(": the pages that best match the question, found on the phone by keyword search (the rest was not sent).")
            .append(" If the answer is not in them, say so and suggest asking with words from the book.\n")
        headingList(HEADINGS_IN_SEARCH)?.let { out.append("\nContents found in the document:\n").append(it).append('\n') }
        var last = -2
        for (c in hits) {
            if (c.index != last + 1) out.append('\n').append(pageLabel(c)).append('\n') else out.append(' ')
            out.append(c.text)
            last = c.index
        }
        return out.toString().trim()
    }

    /** Digest of the whole document within [budget] characters: every part covered, in order. */
    fun digest(budget: Int = BookLimits.DIGEST_BUDGET): String {
        val out = StringBuilder()
        out.append("Digest of a ").append(sizeLabel())
            .append(", made on the phone: the headings found and the most important sentences from every part, in order.")
            .append(" Use it to summarize the whole document.\n")
        headingList(HEADINGS_IN_DIGEST)?.let { out.append("\nContents found in the document:\n").append(it).append('\n') }
        val total = store.size
        if (total == 0) return out.toString().trim()
        val left = (budget - out.length).coerceAtLeast(budget / 2)
        val sections = minOf(MAX_SECTIONS, total)
        val perSection = left / sections
        for (s in 0 until sections) {
            val from = (s.toLong() * total / sections).toInt()
            val to = maxOf(from + 1, ((s + 1).toLong() * total / sections).toInt())
            // A huge section (20,000-page book): read an even sample of its pieces, not all of them.
            val step = maxOf(1, (to - from) / MAX_PIECES_PER_SECTION)
            val part = if (step == 1) store.range(from, to) else (from until to step step).mapNotNull { store.get(it) }
            if (part.isEmpty()) continue
            val picked = bestSentences(part, perSection)
            if (picked.isEmpty()) continue
            out.append('\n').append(rangeLabel(part.first(), store.get(to - 1) ?: part.last())).append('\n')
            out.append(picked.joinToString(" ")).append('\n')
        }
        return out.toString().trim()
    }

    private fun idf(term: String): Double {
        val df = store.docFreq(term)
        return ln(1 + (store.size - df + 0.5) / (df + 0.5))
    }

    /**
     * Finds the pages to send for [question], the way a person would: look up the question's keywords
     * in the book's index, then send the whole pages where they appear most.
     *  1. Keywords: the question's words without filler words ("what", "the", "explain"), rarest first,
     *     because rare words ("photosynthesis", "Kestrin") point to the right pages best.
     *  2. Score each matching piece with BM25, plus a bonus when question words appear side by side
     *     ("copper mine") and when a piece has more of the different keywords.
     *  3. Score pages (best piece + a share of the others on that page) and send whole pages, best first,
     *     until [budget] characters, in reading order. Documents without pages send pieces with their neighbours.
     */
    internal fun bestChunks(question: String, budget: Int, extraKeywords: List<String> = emptyList()): Pair<List<BookChunk>, Boolean> {
        val queryTerms = Terms.of(question)
        val asked = queryTerms.distinct()
        val extra = Terms.of(extraKeywords.joinToString(" ")).distinct().filter { it !in asked }
        val terms = asked + extra
        if (terms.isEmpty() || store.size == 0) return emptyList<BookChunk>() to false
        val dfs = terms.associateWith { store.docFreq(it) }
        val withDf = terms.map { it to dfs.getValue(it) }.filter { it.second > 0 }.sortedBy { it.second }
        if (withDf.isEmpty()) return emptyList<BookChunk>() to false
        val candidates = LinkedHashSet<Int>()
        for ((t, df) in withDf) {
            if (candidates.size >= MAX_CANDIDATES) break
            // Words found on a big part of the book ("river" in a river book) don't locate anything:
            // once rarer keywords found pages, they only help the scoring below.
            if (candidates.isNotEmpty() && df > store.size / COMMON_SHARE) break
            store.chunksWith(t, MAX_CANDIDATES - candidates.size).forEach { candidates.add(it) }
        }
        val idfs = withDf.associate { (t, _) -> t to idf(t) }
        val pairs = queryTerms.zipWithNext().filter { (a, b) -> a in idfs && b in idfs && a != b }.toSet()
        val avg = store.averageTermLength
        val scored = candidates.mapNotNull { idx ->
            val c = store.get(idx) ?: return@mapNotNull null
            val chunkTerms = Terms.of(c.text)
            val counts = HashMap<String, Int>()
            for (t in chunkTerms) if (t in idfs) counts[t] = (counts[t] ?: 0) + 1
            if (counts.isEmpty()) return@mapNotNull null
            val len = store.termLength(idx).toDouble()
            var score = 0.0
            for ((t, f) in counts) {
                // Words from query rewriting count a bit less than the student's own words.
                val weight = if (t in extra) EXTRA_WEIGHT else 1.0
                score += weight * idfs.getValue(t) * (f * (K1 + 1)) / (f + K1 * (1 - B + B * len / avg))
            }
            score *= 1.0 + 0.15 * (counts.size - 1)
            if (pairs.isNotEmpty()) {
                val adjacent = chunkTerms.zipWithNext().count { it in pairs }
                if (adjacent > 0) score *= 1.0 + 0.3 * minOf(adjacent, 3)
            }
            c to score
        }
        if (scored.isEmpty()) return emptyList<BookChunk>() to false

        // Strong match: every word of the question is in the book and the best piece has most of them.
        val askedInBook = asked.filter { dfs.getValue(it) > 0 }
        val best = scored.maxByOrNull { it.second }!!.first
        val bestTerms = Terms.of(best.text).toSet()
        val covered = askedInBook.count { it in bestTerms }
        val strong = askedInBook.size == asked.size && covered >= maxOf(1, (askedInBook.size * 0.6).toInt())

        val chosen = sortedMapOf<Int, BookChunk>()
        var used = 0
        fun take(c: BookChunk): Boolean {
            if (c.index in chosen) return true
            if (used + c.text.length > budget) return false
            chosen[c.index] = c; used += c.text.length
            return true
        }

        if (scored.first().first.page > 0) {
            // Rank pages, then send each chosen page whole.
            val byPage = scored.groupBy { it.first.page }
            val pageScores = byPage.mapValues { (_, list) ->
                val s = list.map { it.second }.sortedDescending()
                s.first() + 0.25 * s.drop(1).sum()
            }
            for (page in pageScores.entries.sortedByDescending { it.value }.map { it.key }) {
                val pieces = piecesOfPage(byPage.getValue(page).maxByOrNull { it.second }!!.first)
                val pageLength = pieces.sumOf { it.text.length }
                if (used + pageLength <= budget) {
                    pieces.forEach { take(it) }
                } else if (used == 0 || chosen.size < 2) {
                    // A very long page: keep its best pieces and their neighbours.
                    byPage.getValue(page).sortedByDescending { it.second }.forEach { (c, _) ->
                        take(c); store.get(c.index + 1)?.takeIf { it.page == page }?.let { take(it) }
                    }
                }
                if (used >= budget * 0.9) break
            }
        } else {
            for ((c, _) in scored.sortedByDescending { it.second }) {
                take(c)
                store.get(c.index + 1)?.let { take(it) }
                if (used >= budget * 0.9) break
            }
        }
        return chosen.values.toList() to strong
    }

    /** All pieces of the page [c] is on (pieces of a page are stored next to each other). */
    private fun piecesOfPage(c: BookChunk): List<BookChunk> {
        val out = ArrayDeque<BookChunk>()
        out.add(c)
        var i = c.index - 1
        while (i >= 0 && out.size < MAX_PIECES_PER_PAGE) {
            val p = store.get(i) ?: break
            if (p.page != c.page) break
            out.addFirst(p); i--
        }
        i = c.index + 1
        while (out.size < MAX_PIECES_PER_PAGE) {
            val p = store.get(i) ?: break
            if (p.page != c.page) break
            out.addLast(p); i++
        }
        return out.toList()
    }

    /** Sentences that use words frequent in the whole book but not found everywhere, in original order. */
    private fun bestSentences(part: List<BookChunk>, budget: Int): List<String> {
        val candidates = part.flatMap { BookChunker.sentences(it.text) }.filter { it.length in 40..400 }
        if (candidates.isEmpty()) return part.first().text.take(budget).let { listOf(it) }
        val idfCache = HashMap<String, Double>()
        val scored = candidates.mapIndexed { i, s ->
            val terms = Terms.of(s)
            val w = terms.sumOf { t -> ln(1.0 + store.bookCount(t)) * idfCache.getOrPut(t) { idf(t) } }
            val lead = if (i == 0) 1.15 else 1.0
            Triple(i, s, if (terms.isEmpty()) 0.0 else lead * w / sqrt(terms.size.toDouble()))
        }
        val keep = sortedSetOf<Int>()
        var used = 0
        for ((i, s, _) in scored.sortedByDescending { it.third }) {
            if (used + s.length + 1 > budget) continue
            keep.add(i); used += s.length + 1
        }
        return keep.map { candidates[it] }
    }

    /** Name and headings of the document, to help query rewriting guess the subject and language. */
    fun outline(max: Int = 20): String =
        listOfNotNull(store.meta(BookBuilder.META_NAME), headingList(max)).joinToString("\n").take(2_000)

    private fun headingList(max: Int): String? {
        val found = store.headings
        if (found.isEmpty()) return null
        val step = maxOf(1, found.size / max)
        return found.filterIndexed { i, _ -> i % step == 0 }.take(max).joinToString("\n") { (h, idx) ->
            val page = store.get(idx)?.page ?: 0
            if (page > 0) "- $h (p. $page)" else "- $h"
        }
    }

    private fun sizeLabel(): String =
        if (store.pageCount > 0) "${"%,d".format(store.pageCount)}-page document" else "document in ${"%,d".format(store.size)} parts"

    private fun pageLabel(c: BookChunk) = if (c.page > 0) "[Page ${c.page}]" else "[Part ${c.index + 1}]"
    private fun rangeLabel(a: BookChunk, b: BookChunk) = when {
        a.page > 0 && a.page == b.page -> "[Page ${a.page}]"
        a.page > 0 -> "[Pages ${a.page}–${b.page}]"
        else -> "[Parts ${a.index + 1}–${b.index + 1}]"
    }

    companion object {
        private const val K1 = 1.2
        private const val B = 0.75
        private const val MAX_SECTIONS = 40
        private const val MAX_PIECES_PER_SECTION = 400
        private const val MAX_CANDIDATES = 3_000
        private const val MAX_PIECES_PER_PAGE = 12
        /** A word in more than 1/10 of the pieces is "common" in this book. */
        private const val COMMON_SHARE = 10
        private const val EXTRA_WEIGHT = 0.7
        private const val HEADINGS_IN_DIGEST = 60
        private const val HEADINGS_IN_SEARCH = 15

        private val SUMMARY_WORDS = Regex(
            "summar|overview|key points|main (idea|point|theme)s?|what is (this|the) (book|document|file|pdf) about|" +
                "\\btl;?dr\\b|outline of|خلاصہ|خلاصة|ملخص|resum|zusammenfass|riassun|резюм|кратк|要約|まとめ|概要|总结|摘要",
            RegexOption.IGNORE_CASE,
        )

        fun wantsSummary(question: String): Boolean = SUMMARY_WORDS.containsMatchIn(question)
    }
}

/** A document already in memory (tests, and files that are read whole). */
class BookContext(rawText: String) {
    private val plainText: String? =
        if (rawText.length <= BookLimits.SMALL_DOC) rawText.replace(PAGE_BREAK, '\n').trim() else null
    val store = MemoryChunkStore()
    private val engine: BookEngine = BookBuilder(store).run {
        if (plainText == null) {
            val pages = rawText.split(PAGE_BREAK)
            pages.forEachIndexed { i, p -> addPage(if (pages.size > 1) i + 1 else 0, p) }
        }
        finish()
    }

    val isSmall: Boolean get() = plainText != null
    val pageCount: Int get() = store.pageCount

    fun forQuestion(question: String, extraKeywords: List<String> = emptyList()): String =
        plainText ?: engine.forQuestion(question, extraKeywords)
    fun find(question: String, extraKeywords: List<String> = emptyList()): SearchResult =
        plainText?.let { SearchResult(it, true) } ?: engine.find(question, extraKeywords)
    val engineOrNull: BookEngine? get() = if (plainText == null) engine else null
    fun digest(budget: Int = BookLimits.DIGEST_BUDGET) = engine.digest(budget)

    companion object {
        /** Page break the document reader puts between PDF pages. */
        const val PAGE_BREAK = '\u000C'
    }
}

/** [ChunkStore] in memory. */
class MemoryChunkStore : ChunkStore {
    private val chunks = ArrayList<BookChunk>()
    private val lengths = ArrayList<Int>()
    private val postings = HashMap<String, MutableList<Int>>()
    private var stats: Map<String, IntArray> = emptyMap()
    private val metaMap = HashMap<String, String>()
    private val headingList = ArrayList<Pair<String, Int>>()
    private var totalTerms = 0L

    override val size get() = chunks.size
    override val pageCount get() = metaMap[BookBuilder.META_PAGES]?.toIntOrNull() ?: chunks.maxOfOrNull { it.page } ?: 0
    override fun get(index: Int) = chunks.getOrNull(index)
    override fun range(from: Int, toExclusive: Int) = chunks.subList(from.coerceAtLeast(0), toExclusive.coerceAtMost(chunks.size)).toList()
    override fun chunksWith(term: String, limit: Int) = postings[term]?.take(limit)?.toIntArray() ?: IntArray(0)
    override fun docFreq(term: String) = postings[term]?.size ?: 0
    override fun bookCount(term: String) = stats[term]?.get(1) ?: 0
    override fun termLength(index: Int) = lengths.getOrElse(index) { 0 }
    override val averageTermLength get() = if (chunks.isEmpty()) 1.0 else maxOf(1.0, totalTerms.toDouble() / chunks.size)
    override val headings: List<Pair<String, Int>> get() = headingList
    override fun meta(key: String) = metaMap[key]

    override fun addChunk(chunk: BookChunk, distinctTerms: Collection<String>, termLength: Int) {
        chunks.add(chunk); lengths.add(termLength); totalTerms += termLength
        for (t in distinctTerms) postings.getOrPut(t) { ArrayList() }.add(chunk.index)
    }
    override fun addHeading(text: String, chunkIndex: Int) { headingList.add(text to chunkIndex) }
    override fun putTermStats(stats: Map<String, IntArray>) { this.stats = HashMap(stats) }
    override fun putMeta(key: String, value: String) { metaMap[key] = value }
}

object BookChunker {
    const val TARGET = 1_200
    private val SENTENCE_END = Regex("(?<=[.!?。！？؟])\\s+")
    private val PARAGRAPH = Regex("\\n\\s*\\n|\\n(?=\\s*[A-Z0-9•\\-])")
    private val SPACES = Regex("\\s+")
    private val HEADING = Regex(
        "^(chapter|part|section|book|unit|lesson|appendix|prologue|epilogue|introduction|conclusion|" +
            "chapitre|capítulo|capitolo|kapitel|глава|часть|باب|فصل|第.{1,6}[章节部])\\b.{0,60}$",
        RegexOption.IGNORE_CASE,
    )

    /** All pieces of a text whose pages are separated by [BookContext.PAGE_BREAK]. */
    fun chunk(text: String): List<BookChunk> {
        val pages = text.split(BookContext.PAGE_BREAK)
        val out = ArrayList<BookChunk>()
        pages.forEachIndexed { i, p -> out.addAll(chunkPage(if (pages.size > 1) i + 1 else 0, p, out.size)) }
        return out
    }

    /** Pieces of one page, numbered from [firstIndex]. */
    fun chunkPage(page: Int, pageText: String, firstIndex: Int): List<BookChunk> {
        val out = ArrayList<BookChunk>()
        val buf = StringBuilder()
        fun flush() {
            val t = buf.toString().trim()
            if (t.isNotEmpty()) out.add(BookChunk(firstIndex + out.size, page, t))
            buf.setLength(0)
        }
        for (para in pageText.split(PARAGRAPH).map { it.replace(SPACES, " ").trim() }) {
            if (para.isEmpty()) continue
            val pieces = if (para.length <= TARGET * 3 / 2) listOf(para) else split(para)
            for (piece in pieces) {
                if (buf.isNotEmpty() && buf.length + piece.length > TARGET) flush()
                if (buf.isNotEmpty()) buf.append('\n')
                buf.append(piece)
            }
        }
        flush()
        return out
    }

    /** A very long paragraph: by sentence, and hard cuts for text without sentence ends. */
    private fun split(para: String): List<String> {
        val out = ArrayList<String>()
        val buf = StringBuilder()
        for (s in para.split(SENTENCE_END)) {
            var rest = s
            while (rest.length > TARGET) {
                if (buf.isNotEmpty()) { out.add(buf.toString()); buf.setLength(0) }
                val cut = rest.lastIndexOf(' ', TARGET).takeIf { it > TARGET / 2 } ?: TARGET
                out.add(rest.substring(0, cut).trim())
                rest = rest.substring(cut).trim()
            }
            if (buf.isNotEmpty() && buf.length + rest.length + 1 > TARGET) { out.add(buf.toString()); buf.setLength(0) }
            if (buf.isNotEmpty()) buf.append(' ')
            buf.append(rest)
        }
        if (buf.isNotEmpty()) out.add(buf.toString())
        return out
    }

    fun sentences(text: String): List<String> =
        text.split(SENTENCE_END).flatMap { it.split('\n') }.map { it.trim() }.filter { it.isNotEmpty() }

    /** Lines at the start of a piece that look like chapter headings ("Chapter 3: Cells"). */
    fun headingsIn(text: String): List<String> =
        text.lineSequence().take(3).map { it.trim() }.filter { it.length in 3..70 && HEADING.matches(it) }.toList()
}

/** Words for matching: lowercase letters and digits; Chinese/Japanese as pairs of characters. */
object Terms {
    private val STOP = setOf(
        "the", "and", "for", "are", "but", "not", "you", "all", "any", "can", "had", "her", "was", "one", "our", "out",
        "has", "his", "how", "its", "may", "who", "did", "get", "him", "she", "use", "that", "with", "have", "this",
        "will", "your", "from", "they", "been", "were", "what", "when", "where", "which", "their", "there", "would",
        "about", "into", "than", "then", "them", "these", "those", "also", "some", "such", "only", "other", "more",
        "most", "very", "just", "does", "doing", "being", "each", "both", "after", "before", "over", "under", "between",
        "why", "tell", "explain", "please", "book", "chapter", "page", "is", "in", "of", "to", "a", "an", "on", "it",
        "as", "at", "by", "be", "or", "if", "so", "do", "we", "he", "me", "my", "no", "up",
    )

    fun of(text: String): List<String> {
        val out = ArrayList<String>()
        val word = StringBuilder()
        var prevCjk: Char? = null
        fun endWord() {
            if (word.length >= 2 || (word.isNotEmpty() && word[0].isDigit())) {
                val w = stem(word.toString())
                if (w !in STOP) out.add(w)
            }
            word.setLength(0)
        }
        for (ch in text) {
            when {
                isCjk(ch) -> {
                    endWord()
                    prevCjk?.let { out.add("$it$ch") }
                    prevCjk = ch
                }
                ch.isLetterOrDigit() -> { prevCjk = null; word.append(ch.lowercaseChar()) }
                else -> { prevCjk = null; endWord() }
            }
        }
        endWord()
        return out
    }

    /** Light English stemming so "cells" finds "cell" and "dividing" finds "divide". */
    private fun stem(w: String): String = when {
        w.length > 5 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 5 && w.endsWith("ing") -> w.dropLast(3)
        w.length > 4 && w.endsWith("ed") && !w.endsWith("eed") -> w.dropLast(2)
        w.length > 3 && (w.endsWith("sses") || w.endsWith("shes") || w.endsWith("ches") || w.endsWith("xes")) -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is") -> w.dropLast(1)
        else -> w
    }

    private fun isCjk(ch: Char): Boolean {
        val b = Character.UnicodeBlock.of(ch)
        return b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS || b == Character.UnicodeBlock.HIRAGANA ||
            b == Character.UnicodeBlock.KATAKANA || b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
    }
}
