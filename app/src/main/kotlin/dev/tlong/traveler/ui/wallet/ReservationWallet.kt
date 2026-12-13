package dev.tlong.traveler.ui.wallet

import dev.tlong.traveler.ui.common.TicketText
import dev.tlong.traveler.ui.common.TicketIcon
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.tlong.traveler.domain.bookables
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.ui.activity.dayName
import dev.tlong.traveler.ui.bookings.glyph
import dev.tlong.traveler.ui.common.copyToClipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOOSE_TICKET = "trip"

private fun TicketStore.attach(context: Context, uri: Uri, owner: String): Ticket {
    val resolver = context.contentResolver
    val field = OpenableColumns.DISPLAY_NAME
    val label = resolver.query(uri, arrayOf(field), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(field)) else null
    } ?: "Ticket"
    val pdf = resolver.getType(uri) == "application/pdf" || label.endsWith(".pdf", ignoreCase = true)
    return checkNotNull(resolver.openInputStream(uri)).use { save(owner, label, pdf, it) }
}

/** Trip-wide tickets are available with or without a structured reservation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReservationWallet(trip: Trip, initialDate: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember(trip.id) { TicketStore(context.noBackupFilesDir, trip.id) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val bookings = remember(trip) { trip.bookables() }
    var tickets by remember(trip.id) { mutableStateOf<List<Ticket>?>(null) }
    var target by rememberSaveable(trip.id) { mutableStateOf(LOOSE_TICKET) }
    var viewing by rememberSaveable(trip.id) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(store) { tickets = withContext(Dispatchers.IO) { store.list() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { store.attach(context, uri, target) } }
            busy = false
            result.onSuccess {
                tickets = tickets.orEmpty() + it
                viewing = it.file.name
            }.onFailure {
                snackbar.showSnackbar(if (it is TicketTooLarge) "Choose a file under 24 MB" else "Couldn’t save this file. Try an image or unlocked PDF.")
            }
        }
    }
    fun pick(key: String) {
        target = key
        picker.launch(arrayOf("image/*", "application/pdf"))
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Reservation wallet") },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") } },
                    actions = {
                        IconButton(onClick = { pick(LOOSE_TICKET) }, enabled = tickets != null && !busy) {
                            Icon(Icons.Default.Add, "Attach trip ticket")
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (busy || tickets == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                val files = tickets ?: return@Column
                val passes = remember(bookings, files) { walletPasses(bookings, files) }
                val start = passes.indexOfFirst { initialDate != null && it.booking?.date == initialDate }.coerceAtLeast(0)
                val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
                    if (passes.isEmpty()) item { Text("No saved tickets or confirmations.") }
                    items(passes, key = { it.booking?.ticketKey ?: LOOSE_TICKET }) { pass ->
                        val b = pass.booking
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                if (b != null) {
                                    Text(listOfNotNull(b.date?.let(::dayName), b.time).joinToString(" · "),
                                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                                TicketText(if (b == null) "Other tickets" else "${b.glyph()} ${b.title}", booked = b?.booked == true, style = MaterialTheme.typography.titleMedium)
                            }
                            if (b != null) IconButton(onClick = { pick(b.ticketKey) }, enabled = !busy) {
                                Icon(Icons.Default.Add, "Attach to ${b.title}")
                            }
                        }
                        b?.ref?.takeIf { it.isNotBlank() }?.let { ref ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(ref, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                TextButton(onClick = {
                                    copyToClipboard(context, "Confirmation", ref)
                                    if (android.os.Build.VERSION.SDK_INT < 33) scope.launch { snackbar.showSnackbar("Confirmation copied") }
                                }) { Text("Copy") }
                            }
                        }
                        b?.record?.notes?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        for (ticket in pass.tickets) {
                            Row(
                                Modifier.fillMaxWidth().clickable { viewing = ticket.file.name }.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (ticket.pdf) Text("📄") else TicketIcon()
                                Text(ticket.name, modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.primary)
                                Text("›", style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    }
                }
            }
        }
    }
    tickets?.find { it.file.name == viewing }?.let { ticket ->
        TicketViewer(ticket, onDismiss = { viewing = null }) {
            scope.launch {
                if (withContext(Dispatchers.IO) { ticket.file.delete() }) tickets = tickets.orEmpty() - ticket
                else snackbar.showSnackbar("Couldn’t remove the copy")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TicketViewer(ticket: Ticket, onDismiss: () -> Unit, onRemove: () -> Unit) {
    var page by rememberSaveable(ticket) { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(topBar = {
            TopAppBar(
                title = { Text(ticket.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close ticket") } },
                actions = { IconButton(onClick = { confirm = true }) { Icon(Icons.Default.Delete, "Remove ticket") } },
            )
        }) { padding ->
            key(page, ticket) {
                val result by produceState<Result<TicketPage>?>(null) {
                    value = withContext(Dispatchers.IO) { runCatching { render(ticket.file, ticket.pdf, page) } }
                }
                Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                    val current = result?.getOrNull()
                    if (result == null) CircularProgressIndicator()
                    else if (current == null) Text("Couldn’t open this ticket.")
                    else {
                        var zoom by remember { mutableFloatStateOf(1f) }
                        var pan by remember { mutableStateOf(Offset.Zero) }
                        Box(Modifier.fillMaxWidth().weight(1f).graphicsLayer { clip = true }
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { zoom = if (zoom > 1f) 1f else 2f; pan = Offset.Zero })
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, delta, factor, _ ->
                                    zoom = (zoom * factor).coerceIn(1f, 6f)
                                    val dx = size.width * (zoom - 1f) / 2
                                    val dy = size.height * (zoom - 1f) / 2
                                    pan = Offset((pan.x + delta.x).coerceIn(-dx, dx), (pan.y + delta.y).coerceIn(-dy, dy))
                                }
                            }) {
                            Image(current.bitmap.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            })
                        }
                        if (current.count > 1) Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { page-- }, enabled = page > 0) { Text("Previous") }
                            Text("${page + 1} / ${current.count}")
                            TextButton(onClick = { page++ }, enabled = page + 1 < current.count) { Text("Next") }
                        }
                    }
                }
            }
        }
        if (confirm) AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Remove this copy?") },
            text = { Text("The original file stays where it is.") },
            confirmButton = { TextButton(onClick = { onDismiss(); onRemove() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
