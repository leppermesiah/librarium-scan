package eu.ivobg.librariumscan.core

/** What the details screen shows for a scanned ISBN. */
data class ScanDetails(
    val isbn13: String,
    /** Merged provider data; null when no provider knows this ISBN. */
    val info: BookResult?,
    /** Set when the library already has this ISBN. */
    val owned: LibraryBook?,
)

sealed interface AddOutcome {
    data class Added(val book: LibraryBook, val removedFromWishlist: Int) : AddOutcome
    data class AlreadyOwned(val book: LibraryBook) : AddOutcome
}

/** Marker used in wishlist notes so a later add can find the entry by ISBN. */
fun wishNote(isbn13: String) = "ISBN:$isbn13"

class ScanRepository(private val api: LibrariumApi, private val libraryId: String) {

    suspend fun details(rawIsbn: String): ScanDetails {
        val isbn = Isbn.toIsbn13(rawIsbn) ?: throw IllegalArgumentException("Invalid ISBN: $rawIsbn")
        val owned = api.findByIsbn(libraryId, isbn)
        val info = if (owned == null) merge(api.lookup(isbn)) else null
        return ScanDetails(isbn, info, owned)
    }

    /** 3 steps: duplicate check, lookup, create (+ best-effort cover and wishlist cleanup). */
    suspend fun add(rawIsbn: String): AddOutcome {
        val isbn = Isbn.toIsbn13(rawIsbn) ?: throw IllegalArgumentException("Invalid ISBN: $rawIsbn")
        api.findByIsbn(libraryId, isbn)?.let { return AddOutcome.AlreadyOwned(it) }

        val info = merge(api.lookup(isbn)) ?: throw ApiException(404, "No provider knows ISBN $isbn")
        val mediaType = pickMediaType(api.mediaTypes())
        val created = api.createBook(
            libraryId,
            NewBook(
                title = info.title,
                subtitle = info.subtitle,
                mediaTypeId = mediaType.id,
                description = info.description,
                contributors = info.authors.mapIndexed { i, a -> NewContributor(a, "author", i) },
                edition = NewEdition(
                    language = normalizeLanguage(info.language),
                    publisher = info.publisher,
                    publishDate = info.publishDate,
                    isbn10 = info.isbn10,
                    isbn13 = isbn,
                    description = info.description,
                    pageCount = info.pageCount.takeIf { it > 0 },
                ),
            ),
        )
        if (info.coverUrl.isNotBlank()) runCatching { api.fetchCover(libraryId, created.id, info.coverUrl) }
        val removed = runCatching { cleanWishlist(isbn, created.id) }.getOrDefault(0)
        return AddOutcome.Added(created, removed)
    }

    /** Removes wishlist entries for this ISBN (by note marker or book id). */
    suspend fun cleanWishlist(isbn13: String, bookId: String? = null): Int {
        val marker = wishNote(isbn13)
        val hits = api.wishlist().filter { it.notes.contains(marker) || (bookId != null && it.bookId == bookId) }
        hits.forEach { api.removeWish(it.id) }
        return hits.size
    }

    companion object {
        /** Providers answer separately; take the first usable record and fill gaps from the rest. */
        fun merge(results: List<BookResult>): BookResult? {
            val usable = results.filter { it.title.isNotBlank() }
            val first = usable.firstOrNull() ?: return null
            fun pick(f: (BookResult) -> String) = usable.map(f).firstOrNull { it.isNotBlank() }.orEmpty()
            return first.copy(
                subtitle = pick { it.subtitle },
                authors = usable.firstOrNull { it.authors.isNotEmpty() }?.authors.orEmpty(),
                coverUrl = pick { it.coverUrl },
                description = usable.map { it.description }.maxByOrNull { it.length }.orEmpty(),
                isbn10 = pick { it.isbn10 },
                language = pick { it.language },
                pageCount = usable.map { it.pageCount }.firstOrNull { it > 0 } ?: 0,
                publishDate = pick { it.publishDate },
                publisher = pick { it.publisher },
            )
        }

        fun pickMediaType(types: List<MediaType>): MediaType =
            types.firstOrNull { it.name.equals("book", true) || it.displayName.equals("book", true) }
                ?: types.firstOrNull()
                ?: throw ApiException(500, "Library has no media types")

        /** Librarium's schema wants two-letter codes (a known bug with three-letter ones). */
        fun normalizeLanguage(code: String): String = when (code.trim().lowercase()) {
            "bul", "bg" -> "bg"
            "eng", "en" -> "en"
            "" -> ""
            else -> code.trim().lowercase().take(2)
        }
    }
}
