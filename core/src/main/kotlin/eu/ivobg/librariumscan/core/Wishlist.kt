package eu.ivobg.librariumscan.core

sealed interface WishOutcome {
    data class Wished(val title: String) : WishOutcome
    data class AlreadyOwned(val book: LibraryBook) : WishOutcome
    data object AlreadyWished : WishOutcome
}

/** "Да купя": Librarium /me/wishlist with the ISBN kept in notes. */
class WishlistRepository(private val api: LibrariumApi, private val libraryId: String) {

    suspend fun items(): List<WishlistEntry> = api.wishlist()

    suspend fun add(rawIsbn: String): WishOutcome {
        val isbn = Isbn.toIsbn13(rawIsbn) ?: throw IllegalArgumentException("Invalid ISBN: $rawIsbn")
        api.findByIsbn(libraryId, isbn)?.let { return WishOutcome.AlreadyOwned(it) }
        if (api.wishlist().any { it.notes.contains(wishNote(isbn)) }) return WishOutcome.AlreadyWished

        val info = ScanRepository.merge(api.lookup(isbn))
        val title = info?.title?.ifBlank { null } ?: "ISBN $isbn"
        val result = api.addWish(NewWish(title, info?.authors?.firstOrNull().orEmpty(), wishNote(isbn)))
        return if (result == "exists") WishOutcome.AlreadyWished else WishOutcome.Wished(title)
    }

    suspend fun remove(entryId: String) = api.removeWish(entryId)
}
