package info.plateaukao.einkbro.unit

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Test

class WebAppDetectorTest {

    @Test
    fun parseProbeHandlesWebViewQuotedJsonString() {
        val raw = "\"{\\\"metaCapable\\\":true,\\\"manifestUrl\\\":\\\"https://example.com/manifest.json\\\"}\""
        val result = WebAppDetector.parseProbe(raw)
        assertTrue(result.metaCapable)
        assertEquals("https://example.com/manifest.json", result.manifestUrl)
    }

    @Test
    fun parseProbeHandlesNullManifestAndInvalidInput() {
        val noManifest = WebAppDetector.parseProbe("\"{\\\"metaCapable\\\":false,\\\"manifestUrl\\\":null}\"")
        assertFalse(noManifest.metaCapable)
        assertNull(noManifest.manifestUrl)

        assertEquals(WebAppDetector.ProbeResult(), WebAppDetector.parseProbe(null))
        assertEquals(WebAppDetector.ProbeResult(), WebAppDetector.parseProbe("null"))
        assertEquals(WebAppDetector.ProbeResult(), WebAppDetector.parseProbe("not-json"))
    }

    @Test
    fun detectsStandaloneModesAndFallsBackOnInvalidManifests() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val page = server.url("/").toString()
            val probe = WebAppDetector.ProbeResult(manifestUrl = server.url("/manifest.json").toString())
            for (mode in listOf("standalone", "Fullscreen", "minimal-ui")) {
                server.enqueue(MockResponse().setBody("""{"display":"$mode"}"""))
                assertNotNull(WebAppDetector.detect(probe, page))
            }
            for (body in listOf("""{"display":"browser"}""", """{"name":"Blog"}""", "not json")) {
                server.enqueue(MockResponse().setBody(body))
                assertNull(WebAppDetector.detect(probe, page))
            }
            server.enqueue(MockResponse().setResponseCode(404))
            assertNull(WebAppDetector.detect(probe, page))
            server.enqueue(MockResponse().setChunkedBody("""{"display":"standalone"}""" + " ".repeat(131072), 4096))
            assertNull(WebAppDetector.detect(probe, page))
            assertNotNull(WebAppDetector.detect(WebAppDetector.ProbeResult(metaCapable = true), page))
        }
    }

    @Test
    fun mobileMetaTagDoesNotSkipAppLaunchUrlOrLauncherIcon() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val probe = WebAppDetector.ProbeResult(true, server.url("/app/manifest.json").toString())
            server.enqueue(MockResponse().setBody("""
                {"name":"PassMedicine App","short_name":"PassMedicine","display":"standalone",
                 "start_url":"offline.html?source=app#home","icons":[
                    {"src":"small.ico","sizes":"48x48"},
                    {"src":"logo.svg","sizes":"any"},
                    {"src":"https://cdn.example/icon.png","sizes":"192x192"},
                    {"src":"large.png","sizes":"512x512"}]}
            """.trimIndent()))
            val app = WebAppDetector.detect(probe, server.url("/app_login.html").toString())!!
            assertEquals("PassMedicine", app.name)
            assertEquals(server.url("/app/offline.html?source=app#home").toString(), app.startUrl)
            assertEquals("https://cdn.example/icon.png", app.icons.first())
            assertEquals(server.url("/app/large.png").toString(), app.icons[1])
        }
    }

    @Test
    fun rejectsForeignLaunchUrlsAndUnsafeIcons() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val probe = WebAppDetector.ProbeResult(manifestUrl = server.url("/manifest.json").toString())
            for (start in listOf("https://other.example/", "//localhost:1/", "javascript:alert(1)")) {
                server.enqueue(MockResponse().setBody("""
                    {"display":"standalone","start_url":"$start","icons":[{"src":"file:///private"}]}
                """.trimIndent()))
                val app = WebAppDetector.detect(probe, server.url("/").toString())!!
                assertNull(app.startUrl)
                assertTrue(app.icons.isEmpty())
            }
        }
    }
}
