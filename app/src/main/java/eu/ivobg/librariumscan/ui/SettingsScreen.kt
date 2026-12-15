package eu.ivobg.librariumscan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import eu.ivobg.librariumscan.ConnectionState
import eu.ivobg.librariumscan.MainViewModel
import eu.ivobg.librariumscan.R
import eu.ivobg.librariumscan.Settings

@Composable
fun SettingsScreen(vm: MainViewModel, onDone: () -> Unit) {
    val saved by vm.settings.collectAsState()
    val conn by vm.connection.collectAsState()
    var url by remember { mutableStateOf(saved.baseUrl) }
    var token by remember { mutableStateOf(saved.token) }
    var library by remember { mutableStateOf(saved.libraryId) }

    // Auto-pick the only library after a successful test.
    LaunchedEffect(conn) {
        (conn as? ConnectionState.Ok)?.libraries?.let { libs ->
            if (libs.none { it.id == library }) library = libs.firstOrNull()?.id.orEmpty()
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            url, { url = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.server_url)) },
            placeholder = { Text(stringResource(R.string.server_url_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            token, { token = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.api_token)) },
            supportingText = { Text(stringResource(R.string.token_hint)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        OutlinedButton(
            onClick = { vm.testConnection(url, token) },
            enabled = url.isNotBlank() && token.isNotBlank() && conn != ConnectionState.Testing,
        ) {
            Text(stringResource(if (conn == ConnectionState.Testing) R.string.testing else R.string.test_connection))
        }

        when (val c = conn) {
            is ConnectionState.Failed -> Text(c.message, color = MaterialTheme.colorScheme.error)
            is ConnectionState.Ok -> {
                Text(stringResource(R.string.connected_fmt, c.libraries.size), color = MaterialTheme.colorScheme.tertiary)
                Text(stringResource(R.string.library), style = MaterialTheme.typography.titleMedium)
                c.libraries.forEach { lib ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = lib.id == library, role = Role.RadioButton) { library = lib.id },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = lib.id == library, onClick = null)
                        Text(lib.name, Modifier.padding(start = 12.dp))
                    }
                }
            }
            else -> {}
        }

        Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
        val currentLang = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-')
        listOf("" to stringResource(R.string.lang_system), "bg" to "Български", "en" to "English").forEach { (tag, label) ->
            Row(
                Modifier.fillMaxWidth().selectable(selected = currentLang == tag, role = Role.RadioButton) {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = currentLang == tag, onClick = null)
                Text(label, Modifier.padding(start = 12.dp))
            }
        }

        Button(
            onClick = {
                vm.save(Settings(url, token, library))
                onDone()
            },
            enabled = url.isNotBlank() && token.isNotBlank() && library.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.save)) }
    }
}
