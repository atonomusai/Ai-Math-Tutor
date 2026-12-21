package com.autonoumus.ai.aitutormathhelpertimeline.ui

import androidx.lifecycle.SavedStateHandle
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.FeedbackMessage
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.SendResult
import com.autonoumus.ai.aitutormathhelpertimeline.testing.FakeAccount
import com.autonoumus.ai.aitutormathhelpertimeline.testing.FakeFeedback
import com.autonoumus.ai.aitutormathhelpertimeline.testing.FakePreferences
import com.autonoumus.ai.aitutormathhelpertimeline.testing.MainDispatcherRule
import com.autonoumus.ai.aitutormathhelpertimeline.ui.onboarding.OnboardingViewModel
import com.autonoumus.ai.aitutormathhelpertimeline.ui.settings.RequestFeatureViewModel
import com.autonoumus.ai.aitutormathhelpertimeline.ui.splash.SplashNext
import com.autonoumus.ai.aitutormathhelpertimeline.ui.splash.SplashViewModel
import com.autonoumus.ai.aitutormathhelpertimeline.ui.tools.ToolsViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SmallViewModelsTest {
    @get:Rule val main = MainDispatcherRule(StandardTestDispatcher())

    @Test fun `splash opens Get Started on first launch, Tools afterwards`() = runTest(main.dispatcher) {
        val prefs = FakePreferences()
        val first = SplashViewModel(prefs)
        assertNull(first.next.value)
        advanceUntilIdle()
        assertEquals(SplashNext.GET_STARTED, first.next.value)

        prefs.onboarding.value = true
        val again = SplashViewModel(prefs)
        advanceUntilIdle()
        assertEquals(SplashNext.TOOLS, again.next.value)
    }

    @Test fun `onboarding saves the flag before finishing`() = runTest(main.dispatcher) {
        val prefs = FakePreferences()
        val vm = OnboardingViewModel(prefs)
        vm.finish()
        vm.finished.first()
        assertTrue(prefs.onboarding.value)
    }

    @Test fun `tutor tip hides once closed`() = runTest(main.dispatcher) {
        val prefs = FakePreferences()
        val vm = ToolsViewModel(prefs, FakeAccount())
        vm.tutorTipVisible.launchIn(backgroundScope)
        advanceUntilIdle()
        assertTrue(vm.tutorTipVisible.value)
        vm.dismissTutorTip()
        advanceUntilIdle()
        assertFalse(vm.tutorTipVisible.value)
    }

    @Test fun `support message carries the contact, feature request does not`() = runTest(main.dispatcher) {
        val feedback = FakeFeedback()
        val support = RequestFeatureViewModel(SavedStateHandle(mapOf("mode" to "support")), feedback)
        support.submit("  help  ", "", "me@example.com")
        assertEquals(SendResult.SENT, support.results.first())
        assertEquals(FeedbackMessage(FeedbackMessage.Kind.SUPPORT, "help", null, "me@example.com"), feedback.sent.last())

        val feature = RequestFeatureViewModel(SavedStateHandle(), feedback)
        feature.submit("dark mode", "Idea", "me@example.com")
        feature.results.first()
        assertEquals(FeedbackMessage(FeedbackMessage.Kind.FEATURE, "dark mode", "Idea", null), feedback.sent.last())
    }

    @Test fun `blank message is not sent and rate limit is reported`() = runTest(main.dispatcher) {
        val feedback = FakeFeedback(SendResult.RATE_LIMITED)
        val vm = RequestFeatureViewModel(SavedStateHandle(), feedback)
        vm.submit("   ", "", "")
        advanceUntilIdle()
        assertTrue(feedback.sent.isEmpty())
        vm.submit("idea", "", "")
        assertEquals(SendResult.RATE_LIMITED, vm.results.first())
        assertFalse(vm.sending.value)
    }
}
