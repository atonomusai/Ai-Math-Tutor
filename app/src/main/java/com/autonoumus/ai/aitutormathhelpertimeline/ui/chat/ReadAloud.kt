package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/**
 * Reads answers aloud with a real pause. Android's TextToSpeech can only stop, so the answer is
 * spoken sentence by sentence; the sentence and the word being spoken are tracked, and Resume
 * starts again from that word (from the sentence's start on Android 7, which has no word callbacks).
 * [onState] runs on the main thread: key of the answer being read (null = none) and whether it is paused.
 */
class ReadAloud(
    private val context: Context,
    private val onState: (key: String?, paused: Boolean) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var configure: ((TextToSpeech) -> Unit)? = null

    var key: String? = null
        private set
    var paused = false
        private set

    private var pieces: List<String> = emptyList()
    /** Sentence being spoken, and the character in it where the current word starts. */
    private var index = 0
    private var offset = 0
    /** Where the first sentence of the current run starts (after a resume it starts mid-sentence). */
    private var runStartIndex = 0
    private var runStartOffset = 0
    /** Callbacks from runs that were stopped or paused are ignored. */
    private var run = 0

    /** Starts reading [text] from the beginning. [configure] sets the voice before speaking. */
    fun play(key: String, text: String, configure: (TextToSpeech) -> Unit) {
        stopEngine()
        this.key = key
        this.configure = configure
        pieces = split(text)
        index = 0; offset = 0; paused = false
        onState(key, false)
        speakFromCurrent()
    }

    /** Pause button: pauses, or resumes where it stopped. */
    fun togglePause() {
        if (key == null) return
        if (paused) resume() else pause()
    }

    fun pause() {
        if (key == null || paused) return
        paused = true
        run++ // ignore the "stopped" callbacks of this run
        tts?.stop()
        onState(key, true)
    }

    fun resume() {
        if (key == null || !paused) return
        paused = false
        onState(key, false)
        speakFromCurrent()
    }

    /** Speaker button again, or another answer: stops completely. */
    fun stop() {
        stopEngine()
        key = null
        paused = false
        onState(null, false)
    }

    fun shutdown() {
        run++
        tts?.shutdown()
        tts = null
        ready = false
    }

    private fun stopEngine() {
        run++
        tts?.stop()
    }

    private fun speakFromCurrent() {
        val engine = tts
        if (engine == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                main.post {
                    if (status != TextToSpeech.SUCCESS) { stop(); return@post }
                    ready = true
                    tts?.setOnUtteranceProgressListener(listener)
                    if (key != null && !paused) speakFromCurrent()
                }
            }
            return
        }
        if (!ready) return // speaks when the engine is ready
        configure?.invoke(engine)
        val thisRun = ++run
        runStartIndex = index
        runStartOffset = offset.coerceIn(0, pieces.getOrNull(index)?.length ?: 0)
        if (index >= pieces.size) { stop(); return }
        for (i in index until pieces.size) {
            val text = if (i == index) pieces[i].substring(runStartOffset) else pieces[i]
            val mode = if (i == index) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(text, mode, null, "$thisRun|$i")
        }
    }

    private val listener = object : UtteranceProgressListener() {
        private fun parse(id: String?): Pair<Int, Int>? {
            val parts = id?.split('|') ?: return null
            return (parts.getOrNull(0)?.toIntOrNull() ?: return null) to (parts.getOrNull(1)?.toIntOrNull() ?: return null)
        }

        override fun onStart(utteranceId: String?) {
            val (r, i) = parse(utteranceId) ?: return
            main.post { if (r == run) { index = i; offset = if (i == runStartIndex) runStartOffset else 0 } }
        }

        // Android 8+: the word being spoken, so Resume continues from that word.
        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            val (r, i) = parse(utteranceId) ?: return
            main.post {
                if (r == run) {
                    index = i
                    offset = (if (i == runStartIndex) runStartOffset else 0) + start
                }
            }
        }

        override fun onDone(utteranceId: String?) {
            val (r, i) = parse(utteranceId) ?: return
            main.post {
                if (r != run) return@post
                if (i >= pieces.lastIndex) stop() else { index = i + 1; offset = 0 }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            val (r, _) = parse(utteranceId) ?: return
            main.post { if (r == run) stop() }
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) = Unit
    }

    private companion object {
        private val SENTENCE_END = Regex("(?<=[.!?。！？؟\n])\\s+")

        /** Sentences, joined up to about 300 characters, never longer than the engine accepts. */
        fun split(text: String): List<String> {
            val max = minOf(300, TextToSpeech.getMaxSpeechInputLength() - 1)
            val out = ArrayList<String>()
            val buf = StringBuilder()
            for (sentence in text.split(SENTENCE_END).map { it.trim() }.filter { it.isNotEmpty() }) {
                var rest = sentence
                while (rest.length > max) {
                    if (buf.isNotEmpty()) { out.add(buf.toString()); buf.setLength(0) }
                    val cut = rest.lastIndexOf(' ', max).takeIf { it > max / 2 } ?: max
                    out.add(rest.substring(0, cut).trim())
                    rest = rest.substring(cut).trim()
                }
                if (buf.isNotEmpty() && buf.length + rest.length + 1 > max) { out.add(buf.toString()); buf.setLength(0) }
                if (buf.isNotEmpty()) buf.append(' ')
                buf.append(rest)
            }
            if (buf.isNotEmpty()) out.add(buf.toString())
            return out
        }
    }
}
