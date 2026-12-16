package eu.ivobg.librariumscan.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import eu.ivobg.librariumscan.AddState
import eu.ivobg.librariumscan.DetailsState
import eu.ivobg.librariumscan.MainViewModel
import eu.ivobg.librariumscan.R
import eu.ivobg.librariumscan.core.BookResult
import eu.ivobg.librariumscan.core.ScanDetails

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val state by vm.details.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Crossfade(state, label = "details") { s ->
                when (s) {
                    DetailsState.Loading ->
                        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                    is DetailsState.Error -> ErrorView(s.message, onRetry = vm::retry, onQueue = if (s.canQueue) vm::saveToQueue else null, vm = vm, onBack = onBack)
                    is DetailsState.Ready -> ReadyView(vm, s, onBack)
                }
            }
        }
    }
}

@Composable
private fun ErrorView(message: String, onRetry: () -> Unit, onQueue: (() -> Unit)?, vm: MainViewModel, onBack: () -> Unit) {
    val saved by vm.queueSaved.collectAsState()
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        OutlinedButton(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) {
            Text(stringResource(R.string.retry))
        }
        if (onQueue != null) {
            if (saved) {
                Text(stringResource(R.string.queue_saved), color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 12.dp), textAlign = TextAlign.Center)
                Button(onClick = { vm.ackQueueSaved(); onBack() }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.scan_next)) }
            } else {
                Button(onClick = onQueue, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.queue_save_offline)) }
            }
        }
    }
}

@Composable
private fun ReadyView(vm: MainViewModel, s: DetailsState.Ready, onScanNext: () -> Unit) {
    val d = s.details
    val owned = d.owned
    val info = d.info

    val title = owned?.title ?: info?.title ?: ""
    val subtitle = owned?.subtitle ?: info?.subtitle.orEmpty()
    val authors = owned?.contributors?.joinToString(", ") { it.name } ?: info?.authors?.joinToString(", ").orEmpty()
    val cover = owned?.coverUrl?.let(vm::coverUrl) ?: info?.coverUrl?.takeIf { it.isNotBlank() }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Cover(vm, cover)
            Spacer(Modifier.height(20.dp))
            if (title.isBlank()) {
                Text(stringResource(R.string.details_not_found), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(d.isbn13, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                if (authors.isNotBlank()) {
                    Text(authors, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(12.dp))
            Facts(d, info, owned?.publisher, owned?.publishYear)
            owned?.series?.forEach {
                Text(
                    stringResource(R.string.series_fmt, it.seriesName, it.position.toString().removeSuffix(".0")),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            info?.description?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
        BottomBar(vm, s, onScanNext)
    }
}

@Composable
private fun Cover(vm: MainViewModel, url: String?) {
    val ctx = LocalContext.current
    Surface(
        modifier = Modifier.width(180.dp).aspectRatio(2f / 3f).shadow(12.dp, MaterialTheme.shapes.medium),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        if (url != null) {
            val req = ImageRequest.Builder(ctx).data(url).crossfade(true)
                .apply { vm.authHeader(url)?.let { addHeader("Authorization", it) } }
                .build()
            AsyncImage(req, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium))
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Facts(d: ScanDetails, info: BookResult?, ownedPublisher: String?, ownedYear: Int?) {
    val publisher = ownedPublisher?.takeIf { it.isNotBlank() } ?: info?.publisher.orEmpty()
    val date = info?.publishDate?.takeIf { it.isNotBlank() } ?: ownedYear?.takeIf { it > 0 }?.toString().orEmpty()
    val pages = info?.pageCount?.takeIf { it > 0 }?.let { stringResource(R.string.pages_fmt, it) }.orEmpty()
    val chips = listOf(publisher, date, pages, info?.language.orEmpty().uppercase(), "ISBN ${d.isbn13}").filter { it.isNotBlank() }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        chips.forEach { AssistChip(onClick = {}, label = { Text(it) }) }
    }
}

@Composable
private fun BottomBar(vm: MainViewModel, s: DetailsState.Ready, onScanNext: () -> Unit) {
    val hasInfo = s.details.info != null
    Surface(tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().padding(16.dp)) {
            AnimatedContent(s.add to s.details.owned, label = "action") { (add, owned) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    when {
                        add is AddState.Done -> {
                            Row2 {
                                Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.tertiary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(if (add.removedFromWishlist > 0) R.string.added_wishlist_removed else R.string.added),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            Button(onClick = onScanNext, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                Text(stringResource(R.string.scan_next))
                            }
                        }
                        owned != null -> {
                            Row2 {
                                Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.tertiary)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.already_owned), style = MaterialTheme.typography.titleMedium)
                            }
                            OutlinedButton(onClick = onScanNext, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                Text(stringResource(R.string.scan_next))
                            }
                        }
                        else -> {
                            if (add is AddState.Failed) {
                                Text(add.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(8.dp))
                            }
                            Button(
                                onClick = vm::add,
                                enabled = hasInfo && add != AddState.Adding,
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                            ) {
                                if (add == AddState.Adding) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                    Spacer(Modifier.width(12.dp))
                                    Text(stringResource(R.string.adding))
                                } else {
                                    Text(stringResource(R.string.add_to_library))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Row2(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) =
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, content = content)

/** Small cover thumbnail; adds the bearer header for covers hosted on our own server. */
@Composable
fun CoverThumb(vm: MainViewModel, url: String?, modifier: Modifier = Modifier, width: androidx.compose.ui.unit.Dp = 48.dp) {
    val ctx = LocalContext.current
    Surface(
        modifier = modifier.width(width).aspectRatio(2f / 3f),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        if (url != null) {
            val req = ImageRequest.Builder(ctx).data(url).crossfade(true)
                .apply { vm.authHeader(url)?.let { addHeader("Authorization", it) } }
                .build()
            AsyncImage(req, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}
