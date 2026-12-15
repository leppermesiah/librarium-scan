package eu.ivobg.librariumscan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.ivobg.librariumscan.core.AddOutcome
import eu.ivobg.librariumscan.core.ApiException
import eu.ivobg.librariumscan.core.Isbn
import eu.ivobg.librariumscan.core.LibraryInfo
import eu.ivobg.librariumscan.core.LibrariumApi
import eu.ivobg.librariumscan.core.ScanDetails
import eu.ivobg.librariumscan.core.ScanRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

sealed interface DetailsState {
    data object Loading : DetailsState
    data class Error(val message: String) : DetailsState
    data class Ready(val details: ScanDetails, val add: AddState = AddState.Idle) : DetailsState
}

sealed interface AddState {
    data object Idle : AddState
    data object Adding : AddState
    data class Done(val removedFromWishlist: Int) : AddState
    data class Failed(val message: String) : AddState
}

sealed interface ConnectionState {
    data object Idle : ConnectionState
    data object Testing : ConnectionState
    data class Ok(val libraries: List<LibraryInfo>) : ConnectionState
    data class Failed(val message: String) : ConnectionState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)

    private val _settings = MutableStateFlow(store.load())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _details = MutableStateFlow<DetailsState>(DetailsState.Loading)
    val details: StateFlow<DetailsState> = _details.asStateFlow()

    private val _connection = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connection: StateFlow<ConnectionState> = _connection.asStateFlow()

    private var api: LibrariumApi? = null
    private var currentIsbn: String? = null

    fun save(input: Settings) {
        val url = input.baseUrl.trim().trimEnd('/')
            .let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }
        val s = input.copy(baseUrl = url, token = input.token.trim())
        store.save(s)
        _settings.value = s
        api = null
    }

    /** Absolute cover URL plus the bearer header when the image lives on our own server. */
    fun coverUrl(path: String): String? = api()?.absolute(path)
    fun authHeader(url: String): String? =
        _settings.value.takeIf { it.baseUrl.isNotBlank() && url.startsWith(it.baseUrl.trim().trimEnd('/')) }
            ?.let { "Bearer ${it.token}" }

    private fun api(): LibrariumApi? {
        val s = _settings.value
        if (!s.ready) return null
        return api ?: LibrariumApi(s.baseUrl, s.token).also { api = it }
    }

    private fun repo(): ScanRepository? =
        api()?.let { ScanRepository(it, _settings.value.libraryId) }

    fun testConnection(baseUrl: String, token: String) {
        _connection.value = ConnectionState.Testing
        viewModelScope.launch {
            _connection.value = try {
                ConnectionState.Ok(LibrariumApi(baseUrl, token).libraries())
            } catch (e: Exception) {
                ConnectionState.Failed(message(e))
            }
        }
    }

    /** @return false when the input isn't a valid ISBN. */
    fun open(rawIsbn: String): Boolean {
        val isbn = Isbn.toIsbn13(rawIsbn) ?: return false
        currentIsbn = isbn
        load(isbn)
        return true
    }

    fun retry() { currentIsbn?.let(::load) }

    private fun load(isbn: String) {
        _details.value = DetailsState.Loading
        val repo = repo()
        if (repo == null) {
            _details.value = DetailsState.Error(str(R.string.err_not_configured))
            return
        }
        viewModelScope.launch {
            _details.value = try {
                DetailsState.Ready(repo.details(isbn))
            } catch (e: Exception) {
                DetailsState.Error(message(e))
            }
        }
    }

    fun add() {
        val state = _details.value as? DetailsState.Ready ?: return
        val repo = repo() ?: return
        _details.value = state.copy(add = AddState.Adding)
        viewModelScope.launch {
            _details.value = try {
                when (val out = repo.add(state.details.isbn13)) {
                    is AddOutcome.Added ->
                        state.copy(add = AddState.Done(out.removedFromWishlist))
                    is AddOutcome.AlreadyOwned ->
                        DetailsState.Ready(state.details.copy(owned = out.book), AddState.Idle)
                }
            } catch (e: Exception) {
                state.copy(add = AddState.Failed(message(e)))
            }
        }
    }

    fun reset() {
        currentIsbn = null
        _details.value = DetailsState.Loading
    }

    private fun str(id: Int, vararg args: Any) = getApplication<Application>().getString(id, *args)

    private fun message(e: Exception): String = when {
        e is ApiException && (e.code == 401 || e.code == 403) -> str(R.string.err_auth)
        e is ApiException && e.code == 404 -> str(R.string.details_not_found)
        e is ApiException -> str(R.string.err_generic, e.message.orEmpty())
        e is IOException -> str(R.string.err_network)
        e is IllegalArgumentException -> str(R.string.err_generic, e.message.orEmpty())
        else -> str(R.string.err_generic, e.message.orEmpty())
    }
}
