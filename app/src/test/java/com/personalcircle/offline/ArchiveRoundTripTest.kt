package com.personalcircle.offline

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.personalcircle.offline.data.AppDatabase
import com.personalcircle.offline.data.ArchiveManager
import com.personalcircle.offline.data.ImportMode
import com.personalcircle.offline.data.LocalStore
import com.personalcircle.offline.data.SearchFilter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ArchiveRoundTripTest {
    @Test
    fun archiveRestoresPostMediaCommentLinkAndFlags() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.get(context)
        val store = LocalStore(context)
        val archive = ArchiveManager(context, db, store)
        val original = File(context.cacheDir, "sample.txt").apply {
            writeText("离线文档内容", Charsets.UTF_8)
        }

        val postId = store.createPost(
            text = "年度资料备份",
            uris = listOf(Uri.fromFile(original)),
            linkUrl = "https://music.example.com/song/42",
            linkTitle = "喜欢的歌",
            location = "杭州"
        )
        store.addComment(postId, "以后按文件名查找")
        store.toggleFavorite(store.allPosts().first().post)
        val archiveFile = File(context.cacheDir, "round-trip.pca")
        val exported = archive.export(Uri.fromFile(archiveFile))
        assertEquals(1, exported)
        ZipFile(archiveFile).use { zip ->
            assertTrue(zip.getEntry("manifest.json") != null)
            assertTrue(zip.entries().asSequence().any { it.name.startsWith("media/") })
        }

        store.deletePost(postId)
        assertTrue(store.allPosts().isEmpty())
        val imported = archive.import(Uri.fromFile(archiveFile), ImportMode.REPLACE)
        assertEquals(1, imported)
        val restored = store.allPosts().single()
        assertEquals("年度资料备份", restored.post.text)
        assertEquals("https://music.example.com/song/42", restored.post.linkUrl)
        assertEquals("杭州", restored.post.location)
        assertTrue(restored.post.favorite)
        assertEquals("以后按文件名查找", restored.comments.single().text)
        assertEquals("sample.txt", restored.media.single().originalName)
        assertEquals("离线文档内容", store.mediaFile(restored.media.single().fileName).readText(Charsets.UTF_8))

        assertEquals(1, store.search(SearchFilter(query = "文件名查找")).size)
        assertEquals(1, store.search(SearchFilter(query = "sample.txt")).size)
        assertEquals(1, store.search(SearchFilter(query = "music.example")).size)
        assertEquals(1, store.search(SearchFilter(kind = "FILE", favoritesOnly = true)).size)

        archive.import(Uri.fromFile(archiveFile), ImportMode.MERGE)
        assertEquals(2, store.allPosts().size)
    }
}
