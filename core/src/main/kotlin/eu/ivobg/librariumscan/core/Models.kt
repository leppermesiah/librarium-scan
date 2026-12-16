package eu.ivobg.librariumscan.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One provider's answer from GET /lookup/isbn/{isbn}. */
@Serializable
data class BookResult(
    val title: String = "",
    val subtitle: String = "",
    val authors: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    @SerialName("cover_url") val coverUrl: String = "",
    val description: String = "",
    @SerialName("isbn_10") val isbn10: String = "",
    @SerialName("isbn_13") val isbn13: String = "",
    val language: String = "",
    @SerialName("page_count") val pageCount: Int = 0,
    val provider: String = "",
    @SerialName("provider_display") val providerDisplay: String = "",
    @SerialName("publish_date") val publishDate: String = "",
    val publisher: String = "",
)

@Serializable
data class LibraryInfo(
    val id: String,
    val name: String = "",
    @SerialName("book_count") val bookCount: Int = 0,
)

@Serializable
data class MediaType(
    val id: String,
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
)

@Serializable
data class ContributorRef(val name: String = "", val role: String = "")

@Serializable
data class SeriesRef(
    @SerialName("series_id") val seriesId: String = "",
    @SerialName("series_name") val seriesName: String = "",
    val position: Double = 0.0,
)

/** A book that already exists in a Librarium library. */
@Serializable
data class LibraryBook(
    val id: String,
    val title: String = "",
    val subtitle: String = "",
    val contributors: List<ContributorRef> = emptyList(),
    val publisher: String = "",
    @SerialName("publish_year") val publishYear: Int = 0,
    @SerialName("cover_url") val coverUrl: String? = null,
    val series: List<SeriesRef> = emptyList(),
)

@Serializable
data class WishlistEntry(
    val id: String,
    @SerialName("book_id") val bookId: String? = null,
    val title: String = "",
    @SerialName("author_name") val authorName: String = "",
    val notes: String = "",
    val priority: Int = 0,
)

@Serializable
internal data class WishlistPage(val items: List<WishlistEntry> = emptyList())

@Serializable
internal data class ErrorBody(val error: String = "")

// ---- request bodies ----

@Serializable
internal data class NewContributor(val name: String, val role: String = "author", @SerialName("display_order") val displayOrder: Int)

@Serializable
internal data class NewEdition(
    val format: String = "paperback",
    val language: String = "",
    val publisher: String = "",
    @SerialName("publish_date") val publishDate: String = "",
    @SerialName("isbn_10") val isbn10: String = "",
    @SerialName("isbn_13") val isbn13: String = "",
    val description: String = "",
    @SerialName("page_count") val pageCount: Int? = null,
    @SerialName("is_primary") val isPrimary: Boolean = true,
)

@Serializable
internal data class NewBook(
    val title: String,
    val subtitle: String = "",
    @SerialName("media_type_id") val mediaTypeId: String,
    val description: String = "",
    val contributors: List<NewContributor> = emptyList(),
    val edition: NewEdition,
)

@Serializable
internal data class NewWish(
    val title: String,
    @SerialName("author_name") val authorName: String = "",
    val notes: String = "",
    @SerialName("book_id") val bookId: String? = null,
)

@Serializable
internal data class CoverUrl(val url: String)

@Serializable
data class SeriesInfo(
    val id: String,
    val name: String = "",
    @SerialName("book_count") val bookCount: Int = 0,
)

@Serializable
data class ArcInfo(
    val id: String,
    val name: String = "",
    val position: Double = 0.0,
    @SerialName("vol_start") val volStart: Double? = null,
    @SerialName("vol_end") val volEnd: Double? = null,
)

@Serializable
internal data class SeriesBookBody(
    @SerialName("book_id") val bookId: String,
    val position: Double,
    @SerialName("arc_id") val arcId: String? = null,
)
