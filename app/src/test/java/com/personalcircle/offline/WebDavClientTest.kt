package com.personalcircle.offline

import com.personalcircle.offline.sync.WebDavClient
import com.personalcircle.offline.sync.WebDavConfig
import com.personalcircle.offline.sync.WebDavException
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WebDavClientTest {
    @get:Rule val server = MockWebServer()
    @get:Rule val temporary = TemporaryFolder()

    private fun client() = WebDavClient(WebDavConfig(
        endpoint = server.url("/dav/").toString(),
        username = "test-user",
        password = "test-app-password"
    ))

    @Test
    fun probeUsesWebDavAndBasicAuthentication() {
        server.enqueue(MockResponse().setResponseCode(207))
        client().probe()
        val request = server.takeRequest()
        assertEquals("PROPFIND", request.method)
        assertEquals("0", request.getHeader("Depth"))
        assertTrue(request.getHeader("Authorization")?.startsWith("Basic ") == true)
        assertTrue(request.body.readUtf8().contains("propfind"))
    }

    @Test
    fun uploadAndDownloadUsePersonalCircleArchive() {
        server.enqueue(MockResponse().setResponseCode(201))
        server.enqueue(MockResponse().setResponseCode(201).addHeader("ETag", "\"archive-v1\""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("restored-pca").addHeader("ETag", "\"archive-v1\""))
        val source = temporary.newFile("source.pca").apply { writeText("local-pca") }
        val uploaded = client().upload(source)
        assertEquals("\"archive-v1\"", uploaded.signature)
        assertEquals("MKCOL", server.takeRequest().method)
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals("/dav/PersonalCircle/personal-circle.pca", put.path)
        assertEquals("local-pca", put.body.readUtf8())

        val destination = temporary.newFile("download.pca")
        client().download(destination)
        assertEquals("restored-pca", destination.readText())
        assertEquals("GET", server.takeRequest().method)
    }

    @Test
    fun missingArchiveReturnsNull() {
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(client().head())
        assertEquals("HEAD", server.takeRequest().method)
    }

    @Test
    fun missingParentCollectionAlsoMeansNoRemoteArchive() {
        server.enqueue(MockResponse().setResponseCode(409))
        assertNull(client().head())
        assertEquals("HEAD", server.takeRequest().method)
    }

    @Test
    fun authenticationErrorDoesNotExposePassword() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("server-secret-body"))
        val error = runCatching { client().probe() }.exceptionOrNull()
        assertTrue(error is WebDavException)
        assertEquals(401, (error as WebDavException).httpCode)
        assertTrue(error.message?.contains("应用密码") == true)
        assertTrue(error.message?.contains("test-app-password") == false)
        assertTrue(error.message?.contains("server-secret-body") == false)
    }
}
