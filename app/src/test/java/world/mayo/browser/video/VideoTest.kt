package world.mayo.browser.video

import org.junit.Assert.*
import org.junit.Test

class VideoTest {
    @Test fun playable() {
        assertTrue(isPlayable("https://a.com/v.mp4?t=1"))
        assertTrue(isPlayable("http://a.com/stream", "video/webm"))
        for (u in listOf("blob:https://a.com/x", "data:video/mp4;base64,A", "file:///sdcard/v.mp4", "https://a.com/i.m3u8", "https://a.com/m.mpd?x"))
            assertFalse(u, isPlayable(u))
        assertFalse(isPlayable("https://a.com/play", "application/x-mpegURL"))
    }
}
