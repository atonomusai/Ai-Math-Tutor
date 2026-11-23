package com.autonoumus.ai.aitutormathhelpertimeline.domain

import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.Role
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.YoutubeLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YoutubeLinkTest {
    @Test fun `finds a watch link inside text`() =
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", YoutubeLink.find("summarise www.youtube.com/watch?v=dQw4w9WgXcQ please"))

    @Test fun `upgrades http and keeps short links`() =
        assertEquals("https://youtu.be/dQw4w9WgXcQ", YoutubeLink.find("http://youtu.be/dQw4w9WgXcQ"))

    @Test fun `accepts shorts and live`() {
        assertEquals("https://youtube.com/shorts/abcdef12", YoutubeLink.find("youtube.com/shorts/abcdef12"))
        assertEquals("https://m.youtube.com/live/abcdef12", YoutubeLink.find("https://m.youtube.com/live/abcdef12"))
    }

    @Test fun `rejects other sites and plain text`() {
        assertNull(YoutubeLink.find("https://vimeo.com/123456"))
        assertNull(YoutubeLink.find("what is photosynthesis"))
    }

    @Test fun `role round trips the wire value`() {
        Role.entries.forEach { assertEquals(it, Role.fromWire(it.wire)) }
        assertEquals(Role.USER, Role.fromWire("anything else"))
    }
}
