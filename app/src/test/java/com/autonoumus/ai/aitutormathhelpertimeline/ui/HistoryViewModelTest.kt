package com.autonoumus.ai.aitutormathhelpertimeline.ui

import androidx.lifecycle.SavedStateHandle
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Feature
import com.autonoumus.ai.aitutormathhelpertimeline.testing.FakeConversations
import com.autonoumus.ai.aitutormathhelpertimeline.testing.MainDispatcherRule
import com.autonoumus.ai.aitutormathhelpertimeline.ui.history.HistoryFilter
import com.autonoumus.ai.aitutormathhelpertimeline.ui.history.HistoryViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HistoryViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test fun `filters by category and bookmarks`() = runTest(main.dispatcher) {
        val repo = FakeConversations()
        val tutor = repo.createConversation(Feature.AI_TUTOR.id, null, "Tutor")
        repo.createConversation(Feature.SCAN_MATH.id, null, "Scan")
        val vm = HistoryViewModel(SavedStateHandle(), repo)
        val job = vm.items.launchIn(backgroundScope)

        assertEquals(2, vm.items.value.size)
        vm.filter.value = HistoryFilter.SCAN
        assertEquals(listOf("Scan"), vm.items.value.map { it.conversation.title })

        vm.filter.value = HistoryFilter.ALL
        vm.toggleBookmark(vm.items.value.first { it.conversation.id == tutor })
        val bookmarks = HistoryViewModel(SavedStateHandle(mapOf("bookmarks" to true)), repo)
        bookmarks.items.launchIn(backgroundScope)
        assertEquals(listOf("Tutor"), bookmarks.items.value.map { it.conversation.title })
        job.cancel()
    }

    @Test fun `delete removes the chat`() = runTest(main.dispatcher) {
        val repo = FakeConversations()
        repo.createConversation(Feature.AI_TUTOR.id, null, "Tutor")
        val vm = HistoryViewModel(SavedStateHandle(), repo)
        vm.items.launchIn(backgroundScope)
        vm.delete(vm.items.value.single())
        assertEquals(0, vm.items.value.size)
    }
}
