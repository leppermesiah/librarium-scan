package eu.ivobg.librariumscan.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import eu.ivobg.librariumscan.MainViewModel
import eu.ivobg.librariumscan.R
import eu.ivobg.librariumscan.core.ArcInfo
import eu.ivobg.librariumscan.core.QueueItem
import eu.ivobg.librariumscan.core.QueueStage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(vm: MainViewModel, onBack: () -> Unit) {
    val queue by vm.queue.collectAsState()
    LaunchedEffect(Unit) { vm.processQueueNow(); vm.loadSeries() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.queue_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (queue.isEmpty()) {
                Box(Modifier.fillMaxSize(), Alignment.Center) { Text(stringResource(R.string.queue_empty)) }
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(queue, key = { it.id }) { QueueCard(vm, it) }
                }
            }
        }
    }
}

@Composable
private fun QueueCard(vm: MainViewModel, item: QueueItem) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                CoverThumb(vm, item.coverUrl)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(item.title.ifBlank { "ISBN ${item.isbn13}" }, style = MaterialTheme.typography.titleMedium)
                    if (item.title.isNotBlank()) Text(item.isbn13, style = MaterialTheme.typography.bodySmall)
                }
            }
            when (item.stage) {
                QueueStage.PENDING_ADD -> {
                    Text(stringResource(R.string.queue_waiting), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { vm.removeItem(item.id) }) { Text(stringResource(R.string.wish_remove)) }
                }
                QueueStage.FAILED -> {
                    Text(item.error.orEmpty(), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error)
                    Row {
                        TextButton(onClick = { vm.retryItem(item.id) }) { Text(stringResource(R.string.retry)) }
                        TextButton(onClick = { vm.removeItem(item.id) }) { Text(stringResource(R.string.wish_remove)) }
                    }
                }
                QueueStage.NEEDS_REVIEW -> Review(vm, item)
                QueueStage.DONE -> {}
            }
        }
    }
}

@Composable
private fun Review(vm: MainViewModel, item: QueueItem) {
    val suggestion = item.suggestion
    var seriesId by remember(item.id, suggestion) { mutableStateOf(suggestion?.seriesId) }
    var seriesName by remember(item.id, suggestion) { mutableStateOf(suggestion?.seriesName) }
    var pos by remember(item.id, suggestion) { mutableStateOf(suggestion?.position?.let { it.toString().removeSuffix(".0") }.orEmpty()) }
    var arcId by remember(item.id, suggestion) { mutableStateOf(suggestion?.arcId) }
    var arcs by remember { mutableStateOf<List<ArcInfo>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }

    LaunchedEffect(seriesId) { arcs = seriesId?.let { vm.arcsFor(it) }.orEmpty() }

    Column(Modifier.padding(top = 8.dp)) {
        Text(
            if (seriesName != null) stringResource(R.string.queue_suggestion_fmt, seriesName.orEmpty()) else stringResource(R.string.queue_no_suggestion),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        if (seriesId != null) {
            OutlinedTextField(
                value = pos,
                onValueChange = { pos = it },
                label = { Text(stringResource(R.string.queue_position)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
            )
            if (arcs.isNotEmpty()) {
                Text(stringResource(R.string.queue_arc), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    arcs.forEach { a ->
                        FilterChip(selected = arcId == a.id, onClick = { arcId = if (arcId == a.id) null else a.id }, label = { Text(a.name) })
                    }
                }
            }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { vm.confirm(item.id, seriesId!!, pos.replace(',', '.').toDouble(), arcId) },
                enabled = seriesId != null && pos.replace(',', '.').toDoubleOrNull() != null,
            ) { Text(stringResource(R.string.queue_confirm)) }
            OutlinedButton(onClick = { picking = true }) { Text(stringResource(R.string.queue_change_series)) }
        }
        TextButton(onClick = { vm.skipItem(item.id) }) { Text(stringResource(R.string.queue_skip)) }
    }

    if (picking) {
        SeriesPicker(vm, onPick = { id, name -> seriesId = id; seriesName = name; arcId = null; picking = false }, onDismiss = { picking = false })
    }
}

@Composable
private fun SeriesPicker(vm: MainViewModel, onPick: (String, String) -> Unit, onDismiss: () -> Unit) {
    val all by vm.series.collectAsState()
    var q by remember { mutableStateOf("") }
    val shown = all.filter { it.name.contains(q.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.queue_change_series)) },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, label = { Text(stringResource(R.string.series_search)) })
                LazyColumn(Modifier.padding(top = 8.dp)) {
                    items(shown, key = { it.id }) { s ->
                        Text(
                            s.name,
                            Modifier.fillMaxWidth().clickable { onPick(s.id, s.name) }.padding(vertical = 12.dp),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
    )
}
