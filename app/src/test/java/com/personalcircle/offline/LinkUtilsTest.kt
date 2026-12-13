package com.personalcircle.offline

import com.personalcircle.offline.util.LinkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkUtilsTest {
    @Test
    fun extractsHttpsMusicLink() {
        val text = "今晚循环这首歌 https://music.example.com/song/123。"
        assertEquals("https://music.example.com/song/123", LinkUtils.extractFirstUrl(text))
    }

    @Test
    fun extractsCustomAppScheme() {
        assertEquals("orpheus://song/42", LinkUtils.extractFirstUrl("打开 orpheus://song/42 收听"))
    }

    @Test
    fun upgradesBareWww() {
        assertEquals("https://www.example.com/a", LinkUtils.extractFirstUrl("www.example.com/a"))
    }

    @Test
    fun returnsNullForPlainText() {
        assertNull(LinkUtils.extractFirstUrl("只是普通日记"))
    }

    @Test
    fun escapesSqlLikeWildcards() {
        assertEquals("100\\% \\_ \\\\", LinkUtils.escapeLike("100% _ \\"))
    }

    @Test
    fun rejectsArchiveTraversal() {
        assertFalse(LinkUtils.isSafeArchiveEntry("../private.txt"))
        assertFalse(LinkUtils.isSafeArchiveEntry("media/../../private.txt"))
        assertFalse(LinkUtils.isSafeArchiveEntry("/absolute/path"))
        assertTrue(LinkUtils.isSafeArchiveEntry("manifest.json"))
        assertTrue(LinkUtils.isSafeArchiveEntry("media/1/photo.jpg"))
    }

    @Test
    fun limitsUnsafeExtensions() {
        assertEquals("jpg", LinkUtils.safeExtension(" holiday.JPG "))
        assertEquals("bin", LinkUtils.safeExtension("no-extension"))
        assertEquals("bin", LinkUtils.safeExtension("bad.extension-is-too-long"))
    }
}
