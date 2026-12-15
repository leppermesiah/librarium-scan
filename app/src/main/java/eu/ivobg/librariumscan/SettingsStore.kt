package eu.ivobg.librariumscan

import android.content.Context
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class Settings(
    val baseUrl: String = "",
    val token: String = "",
    val libraryId: String = "",
) {
    val ready get() = baseUrl.isNotBlank() && token.isNotBlank() && libraryId.isNotBlank()
}

/** Server address, library and token. The token lives in Keystore-backed encrypted prefs. */
class SettingsStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "librarium_secure",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun load() = Settings(
        baseUrl = prefs.getString("url", "").orEmpty(),
        token = prefs.getString("token", "").orEmpty(),
        libraryId = prefs.getString("library", "").orEmpty(),
    )

    fun save(s: Settings) = prefs.edit {
        putString("url", s.baseUrl.trim())
        putString("token", s.token.trim())
        putString("library", s.libraryId)
    }
}
