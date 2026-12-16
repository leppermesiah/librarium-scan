package eu.ivobg.librariumscan.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.UUID

enum class QueueStage {
    /** Scanned (maybe offline); not in the library yet. */
    PENDING_ADD,
    /** In the library; waiting for you to confirm or skip a series suggestion. */
    NEEDS_REVIEW,
    DONE,
    FAILED,
}

@Serializable
data class SeriesSuggestion(
    val seriesId: String,
    val seriesName: String,
    val position: Double? = null,
    val arcId: String? = null,
    val arcName: String? = null,
)

@Serializable
data class QueueItem(
    val id: String = UUID.randomUUID().toString(),
    val isbn13: String,
    val title: String = "",
    val bookId: String? = null,
    val coverUrl: String? = null,
    val stage: QueueStage = QueueStage.PENDING_ADD,
    val error: String? = null,
    val suggestion: SeriesSuggestion? = null,
)

interface QueueStore {
    fun load(): List<QueueItem>
    fun save(items: List<QueueItem>)
}

class MemoryQueueStore : QueueStore {
    private var items = emptyList<QueueItem>()
    override fun load() = items
    override fun save(items: List<QueueItem>) { this.items = items }
}

class JsonFileQueueStore(private val file: File) : QueueStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val ser = ListSerializer(QueueItem.serializer())
    override fun load(): List<QueueItem> =
        runCatching { json.decodeFromString(ser, file.readText()) }.getOrDefault(emptyList())

    override fun save(items: List<QueueItem>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(ser, items))
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
    }
}

/** Finds a likely series (and arc) for a book title. Proposals only; you confirm. */
object SeriesSuggester {
    private val numberPatterns = listOf(
        // "том 3", "книга 5", "#2", "№ 4", "vol. 7"
        Regex("""(?:№|#|том|книга|част|vol\.?|book)\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE),
        // "Series 3: Subtitle", "Series 3 - Subtitle"
        Regex("""(?<![\d.])(\d{1,3}(?:\.\d+)?)\s*[:.)\-–]"""),
        // "Series 3"
        Regex("""(?<![\d.])(\d{1,3}(?:\.\d+)?)\s*$"""),
    )

    fun positionFromTitle(title: String): Double? =
        numberPatterns.firstNotNullOfOrNull { it.find(title)?.groupValues?.get(1)?.toDoubleOrNull() }

    /** Series whose name appears in the title; longest (most specific) name first. */
    fun candidates(title: String, series: List<SeriesInfo>): List<SeriesInfo> {
        val t = title.lowercase()
        return series.filter { it.name.isNotBlank() && t.contains(it.name.trim().lowercase()) }
            .sortedByDescending { it.name.length }
    }

    fun arcFor(position: Double?, arcs: List<ArcInfo>): ArcInfo? =
        if (position == null) null
        else arcs.firstOrNull { a -> a.volStart != null && a.volEnd != null && position >= a.volStart && position <= a.volEnd }
}

/**
 * The background workflow: queued ISBNs get added, then each new book gets a series suggestion.
 * Network errors leave items untouched so a later run (WorkManager) retries.
 */
class QueueProcessor(
    private val api: LibrariumApi,
    private val libraryId: String,
    private val store: QueueStore,
    private val scan: ScanRepository = ScanRepository(api, libraryId),
) {
    fun items(): List<QueueItem> = store.load()

    private suspend fun <T> locked(block: () -> T): T = lock.withLock { block() }

    private fun update(id: String, f: (QueueItem) -> QueueItem) =
        store.save(store.load().map { if (it.id == id) f(it) else it })

    /** Offline-friendly: remember the ISBN, add it to the library later. */
    suspend fun enqueueIsbn(rawIsbn: String): QueueItem {
        val isbn = Isbn.toIsbn13(rawIsbn) ?: throw IllegalArgumentException("Invalid ISBN: $rawIsbn")
        return locked {
            val all = store.load()
            all.firstOrNull { it.isbn13 == isbn && it.stage != QueueStage.DONE && it.stage != QueueStage.FAILED }
                ?: QueueItem(isbn13 = isbn).also { store.save(all + it) }
        }
    }

    /** A book that was just added online: queue it for a series suggestion. */
    suspend fun enqueueAdded(book: LibraryBook, isbn13: String, coverUrl: String?): QueueItem {
        val item = QueueItem(isbn13 = isbn13, title = book.title, bookId = book.id, coverUrl = coverUrl, stage = QueueStage.NEEDS_REVIEW)
        locked { store.save(store.load() + item) }
        return suggest(item)
    }

    /** Runs everything that can run. @return true when a network error means "try again later". */
    suspend fun processAll(): Boolean {
        for (item in items().filter { it.stage == QueueStage.PENDING_ADD }) {
            try {
                val out = scan.add(item.isbn13)
                val (book, cover) = when (out) {
                    is AddOutcome.Added -> out.book to null
                    is AddOutcome.AlreadyOwned -> out.book to null
                }
                locked {
                    update(item.id) {
                        it.copy(title = book.title, bookId = book.id, coverUrl = cover ?: book.coverUrl?.let(api::absolute), stage = QueueStage.NEEDS_REVIEW, error = null)
                    }
                }
                if (out is AddOutcome.AlreadyOwned && out.book.series.isNotEmpty()) {
                    locked { update(item.id) { it.copy(stage = QueueStage.DONE) } }
                }
            } catch (e: ApiException) {
                if (e.code == 401 || e.code == 403) return true // bad token: retrying won't help, but don't mark books failed
                locked { update(item.id) { it.copy(stage = QueueStage.FAILED, error = e.message) } }
            } catch (e: IOException) {
                return true
            }
        }
        for (item in items().filter { it.stage == QueueStage.NEEDS_REVIEW && it.suggestion == null && it.bookId != null }) {
            try { suggest(item) } catch (e: IOException) { return true } catch (e: ApiException) { /* keep without suggestion */ }
        }
        return false
    }

    private suspend fun suggest(item: QueueItem): QueueItem {
        val found = runCatching {
            val best = SeriesSuggester.candidates(item.title, api.series(libraryId)).firstOrNull()
            best?.let {
                val pos = SeriesSuggester.positionFromTitle(item.title)
                val arc = SeriesSuggester.arcFor(pos, api.arcs(libraryId, it.id))
                SeriesSuggestion(it.id, it.name, pos, arc?.id, arc?.name)
            }
        }.getOrNull()
        val updated = item.copy(suggestion = found)
        locked { update(item.id) { updated } }
        return updated
    }

    /** You confirmed (possibly edited) the suggestion. */
    suspend fun confirm(itemId: String, seriesId: String, position: Double, arcId: String?) {
        val item = items().first { it.id == itemId }
        api.addToSeries(libraryId, seriesId, item.bookId ?: error("book not in library yet"), position, arcId)
        locked { update(itemId) { it.copy(stage = QueueStage.DONE) } }
    }

    suspend fun skip(itemId: String) = locked { update(itemId) { it.copy(stage = QueueStage.DONE) } }

    suspend fun remove(itemId: String) = locked { store.save(store.load().filterNot { it.id == itemId }) }

    suspend fun retry(itemId: String) = locked { update(itemId) { it.copy(stage = QueueStage.PENDING_ADD, error = null) } }

    companion object {
        /** Shared by the UI and the background worker so they never write the file at once. */
        private val lock = Mutex()
    }
}
