package eu.ivobg.librariumscan

import android.content.Context
import androidx.core.content.edit
import eu.ivobg.librariumscan.core.CoverCache

/** Cover URLs by ISBN; not secret, so plain prefs. */
class PrefsCoverCache(context: Context) : CoverCache {
    private val prefs = context.getSharedPreferences("covers", Context.MODE_PRIVATE)
    override fun get(isbn13: String): String? = prefs.getString(isbn13, null)
    override fun put(isbn13: String, url: String) = prefs.edit { putString(isbn13, url) }
}
