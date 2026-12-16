package eu.ivobg.librariumscan

import android.content.Context
import androidx.core.content.edit
import eu.ivobg.librariumscan.core.MetaCache
import eu.ivobg.librariumscan.core.WishMeta
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Book details by ISBN; not secret, so plain prefs. */
class PrefsMetaCache(context: Context) : MetaCache {
    private val prefs = context.getSharedPreferences("wish_meta", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    override fun get(isbn13: String): WishMeta? =
        prefs.getString(isbn13, null)?.let { runCatching { json.decodeFromString<WishMeta>(it) }.getOrNull() }
    override fun put(isbn13: String, meta: WishMeta) = prefs.edit { putString(isbn13, json.encodeToString(meta)) }
}
