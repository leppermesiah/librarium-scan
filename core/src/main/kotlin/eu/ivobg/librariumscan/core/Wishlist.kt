package eu.ivobg.librariumscan.core

import kotlinx.serialization.Serializable

/** What we remember about a wished book; wishlist entries only hold a title, author and notes. */
@Serializable
data class WishMeta(
    val coverUrl: String = "",
    val publisher: String = "",
    val publishDate: String = "",
    val pageCount: Int = 0,
    val language: String = "",
) {
    val year: String get() = Regex("""\d{4}""").find(publishDate)?.value.orEmpty()
}

sealed interface WishOutcome {
    data class Wished(val title: String, val meta: WishMeta?) : WishOutcome
    data class AlreadyOwned(val book: LibraryBook) : WishOutcome
    data class AlreadyWished(val title: String, val meta: WishMeta?) : WishOutcome
}

/** A wishlist entry plus the ISBN and details we know for it. */
data class WishItem(val entry: WishlistEntry, val isbn13: String?, val meta: WishMeta?) {
    val coverUrl: String? get() = meta?.coverUrl?.takeIf { it.isNotBlank() }
}

/** Remembers book details per ISBN. */
interface MetaCache {
    fun get(isbn13: String): WishMeta?
    fun put(isbn13: String, meta: WishMeta)
}

class MemoryMetaCache : MetaCache {
    private val map = HashMap<String, WishMeta>()
    override fun get(isbn13: String) = map[isbn13]
    override fun put(isbn13: String, meta: WishMeta) { map[isbn13] = meta }
}

internal fun BookResult.toMeta() = WishMeta(coverUrl, publisher, publishDate, pageCount, language)

private val ISBN_NOTE = Regex("ISBN:(\\d{13})")
fun isbnFromNote(notes: String): String? = ISBN_NOTE.find(notes)?.groupValues?.get(1)

/** Wishlist: Librarium /me/wishlist with the ISBN kept in notes. */
class WishlistRepository(
    private val api: LibrariumApi,
    private val libraryId: String,
    private val cache: MetaCache = MemoryMetaCache(),
) {
    /** Fast: only what the cache already knows. */
    suspend fun items(): List<WishItem> = api.wishlist().map {
        val isbn = isbnFromNote(it.notes)
        WishItem(it, isbn, isbn?.let(cache::get))
    }

    /** Slow path for an item without cached details: ask the providers once. */
    suspend fun metaFor(isbn13: String): WishMeta? {
        cache.get(isbn13)?.let { return it }
        val meta = ScanRepository.merge(api.lookup(isbn13))?.toMeta() ?: return null
        cache.put(isbn13, meta)
        return meta
    }

    suspend fun add(rawIsbn: String): WishOutcome {
        val isbn = Isbn.toIsbn13(rawIsbn) ?: throw IllegalArgumentException("Invalid ISBN: $rawIsbn")
        api.findByIsbn(libraryId, isbn)?.let { return WishOutcome.AlreadyOwned(it) }
        api.wishlist().firstOrNull { it.notes.contains(wishNote(isbn)) }?.let {
            return WishOutcome.AlreadyWished(it.title, cache.get(isbn) ?: runCatching { metaFor(isbn) }.getOrNull())
        }

        val info = ScanRepository.merge(api.lookup(isbn))
        val title = info?.title?.ifBlank { null } ?: "ISBN $isbn"
        val meta = info?.toMeta()
        meta?.let { cache.put(isbn, it) }
        val result = api.addWish(NewWish(title, info?.authors?.firstOrNull().orEmpty(), wishNote(isbn)))
        return if (result == "exists") WishOutcome.AlreadyWished(title, meta) else WishOutcome.Wished(title, meta)
    }

    suspend fun remove(entryId: String) = api.removeWish(entryId)
}
