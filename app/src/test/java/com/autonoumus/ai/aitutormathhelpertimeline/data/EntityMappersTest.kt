package com.autonoumus.ai.aitutormathhelpertimeline.data

import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity.ConversationEntity
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.entity.MessageEntity
import com.autonoumus.ai.aitutormathhelpertimeline.data.local.db.toDomain
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Role
import org.junit.Assert.assertEquals
import org.junit.Test

class EntityMappersTest {
    @Test fun `conversation maps every field`() {
        val entity = ConversationEntity(7, "ai_tutor", "explain", "Title", 10, 20, isBookmarked = true)
        val c = entity.toDomain()
        assertEquals(listOf(7L, "ai_tutor", "explain", "Title", true, 10L, 20L),
            listOf(c.id, c.featureId, c.subtaskId, c.title, c.isBookmarked, c.createdAt, c.updatedAt))
    }

    @Test fun `message keeps photo, file and feedback`() {
        val m = MessageEntity(3, 7, "assistant", "Hi", 5, feedback = -1, imagePath = "/p.jpg", fileName = "a.pdf").toDomain()
        assertEquals(Role.ASSISTANT, m.role)
        assertEquals("Hi", m.text)
        assertEquals("/p.jpg", m.imagePath)
        assertEquals("a.pdf", m.fileName)
        assertEquals(-1, m.feedback)
    }
}
