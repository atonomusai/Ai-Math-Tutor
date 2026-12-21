package com.autonoumus.ai.aitutormathhelpertimeline.ui.chat

import com.autonoumus.ai.aitutormathhelpertimeline.ui.form.ToolFormViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Interactive Trivia answers become tappable cards; OCR junk from screenshots is spotted. */
class QuizParserTest {

    @Test
    fun readsTheBackendQuizFormat() {
        val quiz = QuizParser.parse(
            """
            Here is your quiz!

            Q1. What is evaporation?
            A) Water turning to vapour
            B) Rain falling
            C) Ice melting
            D) Clouds forming
            ✓ A — Heat turns liquid water into vapour.

            **2. Which process forms clouds?**
            A. Condensation
            B. Evaporation
            C. Precipitation
            D. Collection
            Answer: A - Vapour cools into droplets.
            """.trimIndent(),
        )!!
        assertEquals("Here is your quiz!", quiz.intro)
        assertEquals(2, quiz.questions.size)
        assertEquals('A', quiz.questions[0].answer)
        assertEquals(4, quiz.questions[1].options.size)
        assertEquals("Which process forms clouds?", quiz.questions[1].question)
        assertEquals("Vapour cools into droplets.", quiz.questions[1].reason)
    }

    @Test
    fun plainTextIsNotAQuiz() {
        assertNull(QuizParser.parse("Photosynthesis is how plants make food from light."))
    }

    @Test
    fun spotsAppScreenshotText() {
        assertTrue(ToolFormViewModel.looksLikeScreenshot("6:37 E\nEssay\nTopic: Write here\nGenerate"))
        assertFalse(ToolFormViewModel.looksLikeScreenshot("Explain how the water cycle works and why clouds form over the sea."))
    }
}
