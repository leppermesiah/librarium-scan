package eu.ivobg.librariumscan.core

sealed interface WishOutcome {
    data class Wished(val title: String, val coverUrl: String?) : WishOutcome
    data class AlreadyOwned(val book: LibraryBook) : WishOutcome
    data class AlreadyWished(val title: String, val coverUrl: String?) : WishOutcome
}

/** A wishlist entry plus the ISBN and cover we know for it. */
data class WishItem(val entry: WishlistEntry, val isbn13: String?, val coverUrl: String?)

/** Remembers cover URLs per ISBN, because wishlist entries have no cover field. */
interface CoverCache {
    fun get(isbn13: String): String?
    fun put(isbn13: String, url: String)
}

class MemoryCoverCache : CoverCache {
    private val map = HashMap<String, String>()
    override fun get(isbn13: String) = map[isbn13]
    override fun put(isbn13: String, url: String) { map[isbn13] = url }
}

private val ISBN_NOTE = Regex("ISBN:(\\d{13})")
fun isbnFromNote(notes: String): String? = ISBN_NOTE.find(notes)?.groupValues?.get(1)

/** Wishlist: Librarium /me/wishlist with the ISBN kept in notes. */
class WishlistRepository(
    private val api: LibrariumApi,
    private val libraryId: String,
    private val covers: CoverCache = MemoryCoverCache(),
) {
    /** Fast: only what the cache already knows. */
    suspend fun items(): List<WishItem> = api.wishlist().map {
        val isbn = isbnFromNote(it.notes)
        WishItem(it, isbn, isbn?.let(covers::get))
    }

    /** Slow path for an item without a cached cover: ask the providers once. */
    suspend fun coverFor(isbn13: String): String? {
        covers.get(isbn13)?.let { return it }
        val url = ScanRepository.merge(api.lookup(isbn13))?.coverUrl?.takeIf { it.isNotBlank() } ?: return null
        covers.put(isbn13, url)
        return url
    }

    suspend fun add(rawIsbn: String): WishOutcome {
        val isbn = Isbn.toIsbn13(rawIsbn) ?: throw IllegalArgumentException("Invalid ISBN: $rawIsbn")
        api.findByIsbn(libraryId, isbn)?.let { return WishOutcome.AlreadyOwned(it) }
        api.wishlist().firstOrNull { it.notes.contains(wishNote(isbn)) }?.let {
            return WishOutcome.AlreadyWished(it.title, covers.get(isbn) ?: runCatching { coverFor(isbn) }.getOrNull())
        }

        val info = ScanRepository.merge(api.lookup(isbn))
        val title = info?.title?.ifBlank { null } ?: "ISBN $isbn"
        val cover = info?.coverUrl?.takeIf { it.isNotBlank() }
        cover?.let { covers.put(isbn, it) }
        val result = api.addWish(NewWish(title, info?.authors?.firstOrNull().orEmpty(), wishNote(isbn)))
        return if (result == "exists") WishOutcome.AlreadyWished(title, cover) else WishOutcome.Wished(title, cover)
    }

    suspend fun remove(entryId: String) = api.removeWish(entryId)
}
