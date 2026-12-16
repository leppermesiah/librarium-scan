package eu.ivobg.librariumscan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.ivobg.librariumscan.MainViewModel
import eu.ivobg.librariumscan.R
import eu.ivobg.librariumscan.WishlistState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WishlistScreen(vm: MainViewModel, onBack: () -> Unit) {
    val state by vm.wishlist.collectAsState()
    LaunchedEffect(Unit) { vm.loadWishlist() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.wish_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (val s = state) {
                WishlistState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                is WishlistState.Error -> Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(s.message, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = vm::loadWishlist, modifier = Modifier.padding(top = 12.dp)) {
                        Text(stringResource(R.string.retry))
                    }
                }
                is WishlistState.Ready ->
                    if (s.items.isEmpty()) {
                        Box(Modifier.fillMaxSize(), Alignment.Center) { Text(stringResource(R.string.wish_empty)) }
                    } else {
                        LazyColumn(
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(s.items, key = { it.entry.id }) { item ->
                                val e = item.entry
                                ElevatedCard(Modifier.fillMaxWidth()) {
                                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                                        CoverThumb(vm, item.coverUrl, width = 88.dp)
                                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                            Text(e.title, style = MaterialTheme.typography.titleMedium)
                                            if (e.authorName.isNotBlank()) {
                                                Text(e.authorName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                            }
                                            val m = item.meta
                                            val line = listOfNotNull(
                                                m?.publisher, m?.year,
                                                m?.pageCount?.takeIf { it > 0 }?.let { stringResource(R.string.pages_fmt, it) },
                                            ).filter { it.isNotBlank() }.joinToString(" · ")
                                            if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                                            item.isbn13?.let { Text("ISBN $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline) }
                                        }
                                        IconButton(onClick = { vm.removeWish(e.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.wish_remove))
                                        }
                                    }
                                }
                            }
                        }
                    }
            }
        }
    }
}
