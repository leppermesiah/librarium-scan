package eu.ivobg.librariumscan.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : IOException(message)

/**
 * Thin client for the Librarium REST API (/api/v1, Bearer token).
 * Schemas follow librarium-api's swagger.json.
 */
class LibrariumApi(
    baseUrl: String,
    private val token: String,
    private val client: OkHttpClient = defaultClient(),
) {
    private val base = baseUrl.trim().trimEnd('/').let {
        if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
    }
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
    private val jsonType = "application/json".toMediaType()

    /** Turns a server-relative path (e.g. a book's cover_url) into an absolute URL. */
    fun absolute(pathOrUrl: String): String =
        if (pathOrUrl.startsWith("http")) pathOrUrl else base + pathOrUrl

    private fun url(path: String) = "$base/api/v1$path".toHttpUrl()

    private suspend fun call(method: String, path: String, body: String? = null): String? =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(url(path))
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .method(method, body?.toRequestBody(jsonType) ?: if (method == "POST") "".toRequestBody(jsonType) else null)
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { json.decodeFromString<ErrorBody>(text).error }.getOrNull()
                    throw ApiException(resp.code, msg?.takeIf { it.isNotBlank() } ?: "HTTP ${resp.code}")
                }
                unwrap(text)
            }
        }

    /** Librarium wraps every success body as {"data": ...}; hand back just the payload. */
    private fun unwrap(text: String): String? {
        if (text.isBlank()) return null
        val el = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return text
        return if (el is JsonObject && "data" in el) el["data"].toString() else text
    }

    /** Cheap auth/connection check, also used to pick a library. */
    suspend fun libraries(): List<LibraryInfo> =
        json.decodeFromString(ListSerializer(LibraryInfo.serializer()), call("GET", "/libraries") ?: "[]")

    suspend fun mediaTypes(): List<MediaType> =
        json.decodeFromString(ListSerializer(MediaType.serializer()), call("GET", "/media-types") ?: "[]")

    /** All provider answers for an ISBN (may be empty). */
    suspend fun lookup(isbn: String): List<BookResult> =
        json.decodeFromString(ListSerializer(BookResult.serializer()), call("GET", "/lookup/isbn/$isbn") ?: "[]")

    /** The library's copy of this ISBN, or null when it isn't there. */
    suspend fun findByIsbn(libraryId: String, isbn: String): LibraryBook? = try {
        call("GET", "/libraries/$libraryId/book-by-isbn/$isbn")?.let { json.decodeFromString<LibraryBook>(it) }
    } catch (e: ApiException) {
        if (e.code == 404) null else throw e
    }

    internal suspend fun createBook(libraryId: String, book: NewBook): LibraryBook =
        json.decodeFromString(call("POST", "/libraries/$libraryId/books", json.encodeToString(book))!!)

    suspend fun fetchCover(libraryId: String, bookId: String, coverUrl: String) {
        call("POST", "/libraries/$libraryId/books/$bookId/cover/fetch", json.encodeToString(CoverUrl(coverUrl)))
    }

    suspend fun series(libraryId: String): List<SeriesInfo> =
        json.decodeFromString(ListSerializer(SeriesInfo.serializer()), call("GET", "/libraries/$libraryId/series") ?: "[]")

    suspend fun arcs(libraryId: String, seriesId: String): List<ArcInfo> =
        json.decodeFromString(ListSerializer(ArcInfo.serializer()), call("GET", "/libraries/$libraryId/series/$seriesId/arcs") ?: "[]")

    /** Adds the book to a series at a position, optionally inside an arc (upsert). */
    suspend fun addToSeries(libraryId: String, seriesId: String, bookId: String, position: Double, arcId: String?) {
        call("POST", "/libraries/$libraryId/series/$seriesId/books", json.encodeToString(SeriesBookBody(bookId, position, arcId)))
    }

    suspend fun wishlist(): List<WishlistEntry> =
        json.decodeFromString<WishlistPage>(call("GET", "/me/wishlist") ?: "{}").items

    internal suspend fun addWish(wish: NewWish): String? = try {
        call("POST", "/me/wishlist", json.encodeToString(wish))
        null
    } catch (e: ApiException) {
        if (e.code == 409) "exists" else throw e
    }

    suspend fun removeWish(entryId: String) {
        try {
            call("DELETE", "/me/wishlist/$entryId")
        } catch (e: ApiException) {
            if (e.code != 404) throw e
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS) // lookups ask several providers
            .build()
    }
}
