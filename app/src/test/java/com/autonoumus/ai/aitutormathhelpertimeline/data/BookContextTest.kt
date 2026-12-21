package com.autonoumus.ai.aitutormathhelpertimeline.data

import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookContext
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookChunker
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookBuilder
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.BookLimits
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book.MemoryChunkStore
import org.junit.Assert.assertTrue
import org.junit.Test

/** Big documents: digest for summaries, whole matching pages for questions, query rewriting, up to 20,000 pages here. */
class BookContextTest {

    private fun check(name: String, ok: Boolean, info: String = "") = assertTrue("$name $info", ok)

    private val filler = listOf(
    "The river carried sediment from the mountains toward the wide delta in the south.",
    "Farmers in the valley planted wheat and rice in alternating seasons each year.",
    "Merchants traded salt, cloth and copper along the old caravan roads.",
    "The council met every spring to settle disputes about water rights and grazing land.",
    "Children learned arithmetic and poetry in small schools attached to the temples.",
    "Storms in late summer often flooded the lower fields and damaged the granaries.",
)

/** A fake book: [pages] pages, a chapter every 25 pages, special facts on chosen pages. */
    private fun book(pages: Int, facts: Map<Int, String>): String {
    val sb = StringBuilder()
    for (p in 1..pages) {
        if (p > 1) sb.append('\u000C')
        if (p % 25 == 1) sb.append("Chapter ${p / 25 + 1}: The ${listOf("River", "Valley", "Market", "Council")[(p / 25) % 4]} Years\n\n")
        repeat(4) { para ->
            repeat(6) { s -> sb.append(filler[(p + para + s) % filler.size]).append(' ') }
            sb.append("\n\n")
        }
        facts[p]?.let { sb.append(it).append("\n\n") }
    }
    return sb.toString()
}

/** One page of the fake book (same text as book()). */
    private fun pageText(p: Int, facts: Map<Int, String>): String {
    val sb = StringBuilder()
    if (p % 25 == 1) sb.append("Chapter ${p / 25 + 1}: The ${listOf("River", "Valley", "Market", "Council")[(p / 25) % 4]} Years\n\n")
    repeat(4) { para ->
        repeat(6) { s -> sb.append(filler[(p + para + s) % filler.size]).append(' ') }
        sb.append("\n\n")
    }
    facts[p]?.let { sb.append(it).append("\n\n") }
    return sb.toString()
}


    @Test
    fun bigDocuments() {
    // Small document: sent whole.
    val small = "Photosynthesis makes sugar from light.\n\nPlants need water."
    val sc = BookContext(small)
    check("small document is sent whole", sc.isSmall && sc.forQuestion("what do plants need?").contains("Plants need water."))

    // 500-page book
    val facts = mapOf(
        437 to "The lighthouse keeper Tomasz Vrell discovered the copper mine near Kestrin Bay in the year 1532.",
        12 to "The first school in Ardenvale was founded by a weaver named Ilsa Mor.",
    )
    val text500 = book(500, facts)
    var t0 = System.nanoTime()
    val b500 = BookContext(text500)
    val digest = b500.forQuestion("")
    val ms500 = (System.nanoTime() - t0) / 1_000_000
    // println("500 pages: ${"%,d".format(text500.length)} chars, ${b500.store.size} chunks, index+digest ${ms500} ms")
    check("500-page book is not small", !b500.isSmall)
    check("page count detected", b500.pageCount == 500, "${b500.pageCount}")
    check("digest within budget", digest.length <= BookLimits.DIGEST_BUDGET + 500, "${digest.length}")
    check("digest covers the start and the end", digest.contains("[Page 1") || digest.contains("[Pages 1–"), digest.take(400))
    check("digest reaches the last pages", Regex("\\[Pages? (4[89]\\d|500)").containsMatchIn(digest))
    check("digest lists chapters with pages", digest.contains("Chapter 1: The River Years (p. 1)") && digest.contains("(p. "))
    check("'summarize this book' gives the digest", b500.forQuestion("Can you summarize this book?").startsWith("Digest of a 500-page"))
    check("Urdu 'خلاصہ' gives the digest", b500.forQuestion("اس کتاب کا خلاصہ").startsWith("Digest"))

    t0 = System.nanoTime()
    val ans = b500.forQuestion("Who discovered the copper mine near Kestrin Bay?")
    val qms = (System.nanoTime() - t0) / 1_000_000
    // println("question search: ${qms} ms, ${ans.length} chars sent")
    check("question finds the fact on page 437", ans.contains("Tomasz Vrell") && ans.contains("[Page 437]"), ans.take(600))
    check("the whole matching page is sent", ans.contains("[Page 437]") && Regex("\\[Page 437\\]\\n[^\\[]*Tomasz Vrell").containsMatchIn(ans) && ans.substringAfter("[Page 437]").substringBefore("[Page").length > 1_500, ans.substringAfter("[Page 437]").take(200))
    val phrase = b500.forQuestion("copper mine Kestrin")
    check("words side by side rank first", phrase.substringAfter("Contents found").contains("[Page 437]"))
    check("question context within budget", ans.length <= BookLimits.SEARCH_BUDGET + 2_000, "${ans.length}")
    check("plural and different form still match", b500.forQuestion("which weavers founded schools in Ardenvale").contains("Ilsa Mor"))
    check("no match -> shorter digest", b500.forQuestion("zzqx flurble").let { it.startsWith("Digest") && it.length <= BookLimits.FALLBACK_DIGEST_BUDGET + 500 })

    // 2,000-page book (the reader's limit): speed and size
    val text2000 = book(2000, mapOf(1888 to "The treaty of Morwen ended the salt war after nineteen winters."))
    t0 = System.nanoTime()
    val b2000 = BookContext(text2000)
    val d2 = b2000.digest()
    val a2 = b2000.forQuestion("How did the salt war end?")
    val ms2000 = (System.nanoTime() - t0) / 1_000_000
    // println("2,000 pages: ${"%,d".format(text2000.length)} chars, ${b2000.store.size} chunks, index+digest+search ${ms2000} ms")
    check("2,000-page digest within budget", d2.length <= BookLimits.DIGEST_BUDGET + 500, "${d2.length}")
    check("2,000-page question finds page 1888", a2.contains("treaty of Morwen") && a2.contains("[Page 1888]"))
    check("2,000 pages handled in reasonable time on a PC (<20 s)", ms2000 < 20_000, "$ms2000 ms")

    // 20,000-page book, read page by page (never one big string), like the phone does
    val facts20k = mapOf(
        17_342 to "The archivist Bela Quorn hid the river charter inside the bell tower of Saint Odran.",
        2 to "This book records the history of the river valley kingdoms.",
    )
    t0 = System.nanoTime()
    val store = MemoryChunkStore()
    val builder = BookBuilder(store)
    for (p in 1..20_000) builder.addPage(p, pageText(p, facts20k))
    val engine = builder.finish()
    val build20k = (System.nanoTime() - t0) / 1_000_000
    t0 = System.nanoTime()
    val a20k = engine.forQuestion("Where did the archivist hide the river charter?")
    val q20k = (System.nanoTime() - t0) / 1_000_000
    val d20k = engine.forQuestion("summarize the book")
    // println("20,000 pages: ${store.size} chunks, read+index+digest ${build20k} ms, one question ${q20k} ms, ${a20k.length} chars sent")
    check("20,000 pages: page count", store.pageCount == 20_000, "${store.pageCount}")
    check("20,000 pages: question finds page 17,342", a20k.contains("Bela Quorn") && a20k.contains("[Page 17342]"), a20k.take(300))
    check("20,000 pages: question within budget", a20k.length <= BookLimits.SEARCH_BUDGET + 2_000, "${a20k.length}")
    check("20,000 pages: digest stored at upload and within budget", d20k == store.meta(BookBuilder.META_DIGEST) && d20k.length <= BookLimits.DIGEST_BUDGET + 500, "${d20k.length}")
    check("20,000 pages: digest says 20,000-page", d20k.startsWith("Digest of a 20,000-page document"))
    check("20,000 pages: digest reaches the end", Regex("\\[Pages? (19[5-9]\\d\\d|20000)").containsMatchIn(d20k))
    check("20,000 pages: weak question gets rewritten words", engine.find("where is the hidden document kept", listOf("charter", "archivist", "bell", "tower")).text.orEmpty().contains("[Page 17342]"))
    check("20,000 pages: question is fast (<5 s)", q20k < 5_000, "$q20k ms")

    // Query rewriting: the student's words are not the book's words
    val bio = mapOf(222 to "Photosynthesis takes place in the chlorophyll of green leaves, where sunlight turns water and carbon dioxide into glucose.")
    val bioBook = BookContext(book(400, bio))
    val weak = bioBook.find("how do plants make their food")
    check("different words -> weak match", !weak.strong, weak.text?.take(200).orEmpty())
    val rewritten = bioBook.find("how do plants make their food", listOf("photosynthesis", "chlorophyll", "glucose", "sunlight"))
    check("rewritten keywords find the right page", rewritten.text.orEmpty().contains("[Page 222]") && rewritten.text.orEmpty().contains("chlorophyll"), rewritten.text?.take(300).orEmpty())
    val direct = b500.find("Who discovered the copper mine near Kestrin Bay?")
    check("book's own words -> strong match (no extra call)", direct.strong)

    // Text without pages (Word file) and Chinese
    val docx = (1..400).joinToString("\n\n") { "Paragraph $it. " + filler[it % filler.size].repeat(3) } + "\n\nThe secret ingredient is cardamom."
    val dc = BookContext(docx)
    check("Word file without pages uses parts", dc.forQuestion("what is the secret ingredient").let { it.contains("cardamom") && it.contains("[Part ") })
    val zh = (1..300).joinToString("\n\n") { "第${it}段。河流把泥沙带到下游，农民在山谷里种植小麦和水稻。" } + "\n\n光合作用把阳光变成糖。"
    check("Chinese text is searchable", BookContext(zh).forQuestion("光合作用是什么").contains("光合作用把阳光变成糖"))
    check("very long paragraph is split", BookChunker.chunk("word ".repeat(5000)).all { it.text.length <= BookChunker.TARGET + 10 })

    }
}
