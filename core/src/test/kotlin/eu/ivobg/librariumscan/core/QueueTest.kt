package eu.ivobg.librariumscan.core

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QueueTest {
    private val server = MockWebServer()
    private val seen = mutableListOf<String>()

    private fun env(b: String) = """{"data":$b}"""

    private fun processor(store: QueueStore = MemoryQueueStore()): QueueProcessor {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path!!
                seen += "${request.method} $p"
                return when {
                    p.endsWith("/series/s1/books") -> {
                        seen += "BODY " + request.body.readUtf8()
                        MockResponse().setResponseCode(204)
                    }
                    p.contains("/book-by-isbn/") -> MockResponse().setResponseCode(404).setBody("""{"error":"nf"}""")
                    p.startsWith("/api/v1/lookup/isbn/") ->
                        MockResponse().setBody(env("""[{"title":"Колелото на времето 3: Драконът прероден","authors":["Р. Джордан"],"language":"bg"}]"""))
                    p == "/api/v1/media-types" -> MockResponse().setBody(env("""[{"id":"m1","name":"book"}]"""))
                    request.method == "POST" && p.endsWith("/books") ->
                        MockResponse().setResponseCode(201).setBody(env("""{"id":"b9","title":"Колелото на времето 3: Драконът прероден"}"""))
                    p == "/api/v1/me/wishlist" -> MockResponse().setBody(env("""{"items":[]}"""))
                    p.endsWith("/series") -> MockResponse().setBody(env("""[{"id":"s1","name":"Колелото на времето"},{"id":"s2","name":"Фондация"}]"""))
                    p.endsWith("/series/s1/arcs") -> MockResponse().setBody(env("""[{"id":"a1","name":"Арка 1","vol_start":1,"vol_end":4},{"id":"a2","name":"Арка 2","vol_start":5,"vol_end":8}]"""))
                    else -> MockResponse().setResponseCode(500)
                }
            }
        }
        val api = LibrariumApi(server.url("/").toString(), "tok")
        return QueueProcessor(api, "lib1", store)
    }

    @AfterTest fun tearDown() = server.shutdown()

    @Test fun parsesPositions() {
        assertEquals(3.0, SeriesSuggester.positionFromTitle("Колелото на времето 3: Драконът"))
        assertEquals(5.0, SeriesSuggester.positionFromTitle("Нещо си, книга 5"))
        assertEquals(2.0, SeriesSuggester.positionFromTitle("Bleach #2"))
        assertNull(SeriesSuggester.positionFromTitle("Фондация и Империя"))
    }

    @Test fun picksMostSpecificSeries() {
        val s = listOf(SeriesInfo("1", "Фондация"), SeriesInfo("2", "Фондация и Империя"), SeriesInfo("3", "Друго"))
        assertEquals(listOf("2", "1"), SeriesSuggester.candidates("Фондация и Империя", s).map { it.id })
    }

    @Test fun queuedIsbnGetsAddedAndSuggestedWithArc() = runTest {
        val p = processor()
        p.enqueueIsbn("9780306406157")
        val retryLater = p.processAll()
        assertEquals(false, retryLater)
        val item = p.items().single()
        assertEquals(QueueStage.NEEDS_REVIEW, item.stage)
        assertEquals("b9", item.bookId)
        assertEquals("s1", item.suggestion?.seriesId)
        assertEquals(3.0, item.suggestion?.position)
        assertEquals("a1", item.suggestion?.arcId)
    }

    @Test fun offlineKeepsItemPending() = runTest {
        val p = processor()
        p.enqueueIsbn("9780306406157")
        server.shutdown() // connection refused = offline
        assertTrue(p.processAll())
        assertEquals(QueueStage.PENDING_ADD, p.items().single().stage)
    }

    @Test fun confirmWritesSeriesBookAndFinishes() = runTest {
        val p = processor()
        p.enqueueIsbn("9780306406157")
        p.processAll()
        val id = p.items().single().id
        p.confirm(id, "s1", 3.0, "a1")
        assertEquals(QueueStage.DONE, p.items().single().stage)
        val body = seen.first { it.startsWith("BODY") }
        assertTrue("\"book_id\":\"b9\"" in body && "\"position\":3.0" in body && "\"arc_id\":\"a1\"" in body, body)
    }

    @Test fun duplicateIsbnIsNotQueuedTwice() = runTest {
        val p = processor()
        p.enqueueIsbn("9780306406157")
        p.enqueueIsbn("978-0-306-40615-7")
        assertEquals(1, p.items().size)
    }

    @Test fun jsonFileStoreRoundTrips() {
        val f = java.io.File.createTempFile("queue", ".json")
        val store = JsonFileQueueStore(f)
        val item = QueueItem(isbn13 = "9780306406157", title = "T", suggestion = SeriesSuggestion("s", "S", 1.0))
        store.save(listOf(item))
        assertEquals(listOf(item), store.load())
    }
}
