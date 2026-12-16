package eu.ivobg.librariumscan.core

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepositoryTest {
    private val server = MockWebServer()
    private val seen = mutableListOf<String>()
    private var owned = false
    private var wishlist = """{"items":[]}"""

    private val lookupJson = """[
      {"provider":"a","title":"Фондация","authors":["Айзък Азимов"],"publisher":"","isbn_13":"9780306406157","language":"bul","page_count":0,"description":"short"},
      {"provider":"b","title":"Foundation","authors":[],"publisher":"Изток-Запад","cover_url":"https://img/x.jpg","language":"bul","page_count":256,"description":"a much longer description"}
    ]"""

    private fun api(): LibrariumApi {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += "${request.method} ${request.path}"
                assertEquals("Bearer tok", request.getHeader("Authorization"))
                val p = request.path!!
                return when {
                    p.contains("/book-by-isbn/") ->
                        if (owned) MockResponse().setBody(env("""{"id":"b1","title":"Have It"}"""))
                        else MockResponse().setResponseCode(404).setBody("""{"error":"not found"}""")
                    p.startsWith("/api/v1/lookup/isbn/") -> MockResponse().setBody(env(lookupJson))
                    p == "/api/v1/media-types" -> MockResponse().setBody(env("""[{"id":"m0","name":"manga"},{"id":"m1","name":"book","display_name":"Book"}]"""))
                    request.method == "POST" && p.endsWith("/books") -> {
                        seen += "BODY " + request.body.readUtf8()
                        MockResponse().setResponseCode(201).setBody(env("""{"id":"new1","title":"Фондация"}"""))
                    }
                    p.endsWith("/cover/fetch") -> MockResponse().setResponseCode(204)
                    p == "/api/v1/me/wishlist" && request.method == "GET" -> MockResponse().setBody(env(wishlist))
                    p.startsWith("/api/v1/me/wishlist/") && request.method == "DELETE" -> MockResponse().setResponseCode(204)
                    p == "/api/v1/me/wishlist" && request.method == "POST" -> MockResponse().setResponseCode(201).setBody(env("{}"))
                    else -> MockResponse().setResponseCode(500)
                }
            }
        }
        return LibrariumApi(server.url("/").toString(), "tok")
    }

    private fun env(body: String) = """{"data":$body}"""

    @AfterTest fun tearDown() = server.shutdown()

    @Test fun mergesProviders() {
        val m = assertNotNull(ScanRepository.merge(Json.decode(lookupJson)))
        assertEquals("Фондация", m.title)
        assertEquals("Изток-Запад", m.publisher)
        assertEquals(256, m.pageCount)
        assertEquals("a much longer description", m.description)
        assertEquals("https://img/x.jpg", m.coverUrl)
    }

    @Test fun mergeEmptyIsNull() = assertNull(ScanRepository.merge(emptyList()))

    @Test fun addCreatesBookAndCleansWishlist() = runTest {
        wishlist = """{"items":[{"id":"w1","title":"x","notes":"ISBN:9780306406157"},{"id":"w2","title":"other","notes":""}]}"""
        val out = ScanRepository(api(), "lib1").add("0-306-40615-2")
        val added = assertIs<AddOutcome.Added>(out)
        assertEquals("new1", added.book.id)
        assertEquals(1, added.removedFromWishlist)
        assertTrue("DELETE /api/v1/me/wishlist/w1" in seen)
        assertTrue("DELETE /api/v1/me/wishlist/w2" !in seen)
        assertTrue("POST /api/v1/libraries/lib1/books/new1/cover/fetch" in seen)
        val body = seen.first { it.startsWith("BODY") }
        assertTrue(""""media_type_id":"m1"""" in body, body)
        assertTrue(""""language":"bg"""" in body, body)
        assertTrue(""""isbn_13":"9780306406157"""" in body, body)
    }

    @Test fun addSkipsDuplicate() = runTest {
        owned = true
        val out = ScanRepository(api(), "lib1").add("9780306406157")
        assertIs<AddOutcome.AlreadyOwned>(out)
        assertTrue(seen.none { it.startsWith("POST") })
    }

    @Test fun detailsForOwnedSkipsLookup() = runTest {
        owned = true
        val d = ScanRepository(api(), "lib1").details("9780306406157")
        assertNotNull(d.owned)
        assertTrue(seen.none { it.contains("/lookup/") })
    }

    @Test fun wishlistAddsWithIsbnNote() = runTest {
        val out = WishlistRepository(api(), "lib1").add("9780306406157")
        assertEquals(WishOutcome.Wished("Фондация", WishMeta("https://img/x.jpg", "Изток-Запад", "", 256, "bul")), out)
    }

    @Test fun wishlistRefusesOwned() = runTest {
        owned = true
        assertIs<WishOutcome.AlreadyOwned>(WishlistRepository(api(), "lib1").add("9780306406157"))
    }

    @Test fun wishlistDetectsDuplicate() = runTest {
        wishlist = """{"items":[{"id":"w1","title":"x","notes":"ISBN:9780306406157"}]}"""
        assertIs<WishOutcome.AlreadyWished>(WishlistRepository(api(), "lib1").add("9780306406157"))
        assertTrue(seen.none { it.startsWith("POST") })
    }

    @Test fun wishlistItemsCarryIsbnAndCachedCover() = runTest {
        wishlist = """{"items":[{"id":"w1","title":"x","notes":"ISBN:9780306406157"},{"id":"w2","title":"y","notes":"free text"}]}"""
        val cache = MemoryMetaCache().apply { put("9780306406157", WishMeta(coverUrl = "https://img/c.jpg")) }
        val items = WishlistRepository(api(), "lib1", cache).items()
        assertEquals("9780306406157", items[0].isbn13)
        assertEquals("https://img/c.jpg", items[0].coverUrl)
        assertNull(items[1].isbn13)
    }

    @Test fun coverForLooksUpOnceThenCaches() = runTest {
        val repo = WishlistRepository(api(), "lib1")
        assertEquals("https://img/x.jpg", repo.metaFor("9780306406157")?.coverUrl)
        seen.clear()
        assertEquals("Изток-Запад", repo.metaFor("9780306406157")?.publisher)
        assertTrue(seen.isEmpty())
    }

    @Test fun errorBodyBecomesMessage() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setResponseCode(401).setBody("""{"error":"invalid token"}""")
        }
        val e = runCatching { LibrariumApi(server.url("/").toString(), "x").libraries() }.exceptionOrNull()
        assertIs<ApiException>(e)
        assertEquals(401, e.code)
        assertEquals("invalid token", e.message)
    }
}

private object Json {
    fun decode(s: String): List<BookResult> = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        .decodeFromString(kotlinx.serialization.builtins.ListSerializer(BookResult.serializer()), s)
}
