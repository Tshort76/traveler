package dev.tlong.traveler.ui.overview

import dev.tlong.traveler.ui.common.TicketText
import dev.tlong.traveler.ui.common.EarlierRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.width
import dev.tlong.traveler.domain.Bookable
import dev.tlong.traveler.domain.dueToBook
import dev.tlong.traveler.ui.bookings.BookingsList
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.tlong.traveler.domain.destinations
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import dev.tlong.traveler.domain.toDate
import java.time.temporal.ChronoUnit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tlong.traveler.data.TripSession
import dev.tlong.traveler.domain.Edits
import dev.tlong.traveler.domain.bookables
import dev.tlong.traveler.ui.bookings.glyph
import dev.tlong.traveler.domain.Export
import dev.tlong.traveler.domain.TripPhase
import dev.tlong.traveler.domain.tallyByStay
import dev.tlong.traveler.domain.arriveDate
import dev.tlong.traveler.domain.dateRangeLabel
import dev.tlong.traveler.domain.departDate
import dev.tlong.traveler.domain.end
import dev.tlong.traveler.domain.nights
import dev.tlong.traveler.domain.phase
import dev.tlong.traveler.domain.shortLabel
import dev.tlong.traveler.domain.start
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.domain.stayFor
import dev.tlong.traveler.model.Link
import dev.tlong.traveler.model.Stay
import dev.tlong.traveler.model.Transfer
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.ui.Navigator
import dev.tlong.traveler.ui.common.LocalContainer
import dev.tlong.traveler.ui.common.ClimateLabel
import dev.tlong.traveler.ui.common.SaveIndicator
import dev.tlong.traveler.ui.common.copyToClipboard
import dev.tlong.traveler.ui.common.modeEmoji
import dev.tlong.traveler.ui.common.modeLabel
import dev.tlong.traveler.ui.common.openUrl
import dev.tlong.traveler.ui.common.rememberCachedImage
import dev.tlong.traveler.ui.common.rememberSession
import dev.tlong.traveler.ui.common.shareTextFile
import dev.tlong.traveler.ui.common.writeToUri
import dev.tlong.traveler.ui.trips.RenameDialog
import dev.tlong.traveler.ui.trips.TRIP_MIME_TYPES
import java.time.LocalDate
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(tripId: String, navigator: Navigator, initialTab: Int = 0) {
    val session = rememberSession(tripId).value ?: return LoadingScaffold(navigator, back = false)
    Overview(session, navigator, initialTab)
}

/** The empty frame shown for the moment a trip takes to open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoadingScaffold(navigator: Navigator, back: Boolean = true) {
    Scaffold(topBar = { TopAppBar(title = {}, navigationIcon = { if (back) BackButton(navigator) }) }) { Box(Modifier.padding(it)) }
}

@Composable
fun BackButton(navigator: Navigator) {
    IconButton(onClick = navigator::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Overview(session: TripSession, navigator: Navigator, initialTab: Int) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val trip by session.trip.collectAsStateWithLifecycle()
    val base by session.base.collectAsStateWithLifecycle()
    val saveState by session.saveState.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var exportMenu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val checklist by session.checklist.collectAsStateWithLifecycle()
    var editingLink by remember { mutableStateOf<LinkTarget?>(null) }
    var wallet by rememberSaveable { mutableStateOf(false) }
    var showLinks by remember { mutableStateOf(false) }
    var showPastStays by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    // A stay card's 🧳 tally opens the Bookings tab filtered to that stay.
    var focusStay by rememberSaveable { mutableStateOf<String?>(null) }
    val due = remember(trip) { trip.dueToBook().any { it.group == Bookable.Group.LOGISTICS } }
    val today = LocalDate.now()
    val changes = remember(trip, base) { session.localChangeCount() }

    val openRevision = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { container.openUri(uri) }
    }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = writeToUri(context, uri, Export.text(base, trip))
            if (ok) session.markExported()
            snackbar.showSnackbar(if (ok) "Trip file saved" else "Could not write the file")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Box(
                        Modifier.clickable(onClickLabel = "All trips", onClick = navigator::trips).heightIn(min = 48.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(if (tab == 0) "Traveler" else trip.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    SaveIndicator(saveState, session::retrySave)
                    IconButton(onClick = { navigator.prep(trip.id, today.plusDays(1).coerceIn(trip.start, trip.end)) }) {
                        Text("🌙", style = MaterialTheme.typography.titleLarge)
                    }
                    Box {
                        IconButton(onClick = { exportMenu = true }) { Icon(Icons.Default.Share, "Export trip") }
                        DropdownMenu(exportMenu, onDismissRequest = { exportMenu = false }) {
                            DropdownMenuItem(text = { Text("Share trip file") }, onClick = {
                                exportMenu = false
                                if (shareTextFile(context, Export.fileName(base, trip), Export.text(base, trip), "Send trip file")) {
                                    scope.launch { session.markExported() }
                                }
                            })
                            DropdownMenuItem(text = { Text("Save trip file…") }, onClick = { exportMenu = false; saveAs.launch(Export.fileName(base, trip)) })
                            DropdownMenuItem(text = { Text("Copy trip JSON") }, onClick = {
                                exportMenu = false
                                copyToClipboard(context, trip.title, Export.text(base, trip))
                                scope.launch { session.markExported(); snackbar.showSnackbar("Trip JSON copied — paste it into your planning chat") }
                            })
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            Text(
                                "Rev ${base.revision} · $changes " + if (changes == 1) "edit" else "edits",
                                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            DropdownMenuItem(text = { Text("Import a revision…") }, onClick = { menu = false; openRevision.launch(TRIP_MIME_TYPES) })
                            DropdownMenuItem(text = { Text("History and undo import") }, onClick = { menu = false; navigator.history(trip.id) })
                            DropdownMenuItem(text = { Text("Trip links (${trip.links.size})…") }, onClick = { menu = false; showLinks = true })
                            DropdownMenuItem(text = { Text("Reservation wallet") }, onClick = { menu = false; wallet = true })
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
        if (tab == 0) TripHeading(trip)
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(tab == 0, onClick = { tab = 0 }, text = { Text("Stays") })
            // Red while lodging or travel is due to book this week; events have their own page.
            Tab(tab == 1, onClick = { tab = 1; focusStay = null }, text = { Text("Planning", color = if (due) MaterialTheme.colorScheme.error else Color.Unspecified) })
            Tab(tab == 2, onClick = { tab = 2 }, text = { Text("Calendar") })
        }
        // Planning: the trip-wide pages a tap away, then lodging and travel to book.
        if (tab == 1) key(focusStay) {
            BookingsList(session, snackbar, group = Bookable.Group.LOGISTICS, focusStay = focusStay, header = {
                TripShortcuts(
                    trip, checklist,
                    onEvents = { navigator.events(trip.id) },
                    onChecklist = { navigator.checklist(trip.id, it) },
                    onNotes = { navigator.notes(trip.id) },
                    onWallet = { wallet = true },
                )
            })
        }
        else LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = if (tab == 2) PaddingValues(vertical = 12.dp) else PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
        ) {
          if (tab == 2) {
            item("calendar") { TripInfoCard(trip, today) { navigator.day(trip.id, it.toString()) } }
          } else {
            val numbers = trip.destinations.mapIndexed { i, stay -> stay.id to i + 1 }.toMap()
            val tallies = trip.bookables().tallyByStay()
            val current = if (trip.phase(today) == TripPhase.ACTIVE) trip.stays.indexOf(trip.stayFor(today)) else -1
            val finished = trip.stays.take(current.coerceAtLeast(0)).count { it.id in numbers }
            if (finished > 0) item("past-stays") { EarlierRow(finished, "stay", showPastStays) { showPastStays = !showPastStays } }
            val route = trip.stays.drop(if (showPastStays) 0 else current.coerceAtLeast(0))
            val legsByStop = trip.transfers.groupBy { it.from to it.to }
            var firstStop = true
            route.forEachIndexed { i, stay ->
                val next = route.getOrNull(i + 1)
                val legs = next?.let { legsByStop[stay.id to it.id] }.orEmpty()
                val number = numbers[stay.id]
                val first = firstStop
                if (number != null) item("stay-${stay.id}") {
                    StayRow(
                        stay, number, stay == trip.stays.getOrNull(current), tallies[stay.id].orEmpty(),
                        first = first,
                        last = legs.isEmpty() && next?.id !in numbers,
                        onBookings = { g ->
                            if (g == Bookable.Group.EVENTS) navigator.events(trip.id, stay.id)
                            else { focusStay = stay.id; tab = 1 }
                        },
                    ) { navigator.stay(trip.id, stay.id) }
                }
                if (number != null || legs.isNotEmpty()) firstStop = false
                if (next == null) return@forEachIndexed
                legs.forEachIndexed { j, leg ->
                    item("t-${leg.id}") {
                        TravelLeg(leg, next, first = first && number == null && j == 0, last = next.id !in numbers && j == legs.lastIndex)
                    }
                }
            }
          }
        }
        }
    }

    if (wallet) dev.tlong.traveler.ui.wallet.ReservationWallet(trip, null) { wallet = false }
    if (renaming) RenameDialog(trip.title, onDismiss = { renaming = false }) { name ->
        renaming = false
        session.edit("Rename trip") { Edits.rename(it, name) }
    }
    // Trip-wide documents (a planning sheet, a map, the planning chat); a place's link lives on its activity.
    if (showLinks) AlertDialog(
        onDismissRequest = { showLinks = false },
        title = { Text("Trip links") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (trip.links.isEmpty()) Text("No links yet", style = MaterialTheme.typography.bodyMedium)
                trip.links.forEach { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinkChip(l, Modifier.weight(1f, fill = false)) { if (!openUrl(context, l.url)) scope.launch { snackbar.showSnackbar("Cannot open ${l.url}") } }
                        IconButton(onClick = { editingLink = LinkTarget(l) }) { Icon(Icons.Default.Edit, "Edit ${l.label ?: "link"}") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showLinks = false }) { Text("Done") } },
        dismissButton = { TextButton(onClick = { editingLink = LinkTarget(null) }) { Text("+🔗") } },
    )
    editingLink?.let { target ->
        LinkDialog(target.link, onDismiss = { editingLink = null }) { link ->
            editingLink = null
            session.edit(when { target.link == null -> "Add link"; link == null -> "Delete link"; else -> "Edit link" }) { Edits.setLink(it, target.link, link) }
        }
    }
}

/** The link being edited on the overview; a null [link] means a new one. */
private class LinkTarget(val link: Link?)

/** Guesses a link's kind from its address, for the icon. */
fun linkKind(url: String): String = when {
    "docs.google.com/spreadsheets" in url || "sheets.google" in url -> "spreadsheet"
    "google.com/maps" in url || "maps.app.goo.gl" in url || "goo.gl/maps" in url -> "map"
    "docs.google.com/document" in url -> "doc"
    "chatgpt.com" in url || "chat.openai.com" in url || "claude.ai" in url -> "chat"
    else -> "other"
}

@Composable
private fun LinkDialog(current: Link?, onDismiss: () -> Unit, onSave: (Link?) -> Unit) {
    var label by remember { mutableStateOf(current?.label.orEmpty()) }
    var url by remember { mutableStateOf(current?.url.orEmpty()) }
    val clean = url.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (current == null) "Add link" else "Edit link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(url, { url = it }, singleLine = true, label = { Text("Link") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(label, { label = it }, singleLine = true, label = { Text("Name (optional)") },
                    placeholder = { Text("Planning sheet") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = clean.isNotEmpty(), onClick = {
                val kind = if (current != null && current.url == clean) current.kind else linkKind(clean)
                onSave(Link(label.trim().ifEmpty { null }, clean, kind))
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSave(null) }) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun TripInfoCard(trip: Trip, today: LocalDate, onDay: (LocalDate) -> Unit) {
    val image by rememberCachedImage(trip.tripMap?.imageUrl)
    val tint = rememberStayTints(trip)
    Card {
        Column {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StayCalendar(trip, tint, today, onDay = onDay)
                Box(Modifier.padding(horizontal = 12.dp)) { StayKey(trip, tint) }
                image?.let { bmp ->
                    Image(bmp, "Supplied overview image of the trip", Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                    trip.tripMap?.attribution?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

private fun Int.nightCount() = "$this " + if (this == 1) "night" else "nights"

private fun dateSpan(start: LocalDate, end: LocalDate): String = when {
    start == end -> start.shortLabel()
    start.year != end.year -> dateRangeLabel(start, end)
    start.month == end.month -> "${start.dayOfMonth}–${end.shortLabel()}"
    else -> "${start.shortLabel()} – ${end.shortLabel()}"
}

@Composable
private fun TripHeading(trip: Trip) {
    val nights = ChronoUnit.DAYS.between(trip.start, trip.end).toInt()
    val count = trip.destinations.size
    val dates = dateSpan(trip.start, trip.end) + if (trip.start.year == trip.end.year) " ${trip.end.year}" else ""
    val demo = trip.title.startsWith("Demo: ")
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(trip.title.removePrefix("Demo: "), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$dates   ·   ${nights.nightCount()}   ·   $count " + if (count == 1) "stay" else "stays",
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (demo) Text("DEMO", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun RouteRow(first: Boolean, last: Boolean, marker: @Composable () -> Unit, content: @Composable () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier.fillMaxWidth().drawBehind {
            val x = 16.dp.toPx()
            drawLine(line, Offset(x, if (first) center.y else 0f), Offset(x, if (last) center.y else size.height), 2.dp.toPx())
        },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(32.dp).background(MaterialTheme.colorScheme.surface).padding(vertical = 4.dp), contentAlignment = Alignment.Center) { marker() }
        content()
    }
}

private val airportCode = Regex("""\(([A-Z]{3})\)""")

@Composable
private fun TravelLeg(leg: Transfer, next: Stay, first: Boolean, last: Boolean) {
    val date = leg.date.toDate()
    val from = airportCode.find(leg.fromPlace?.name.orEmpty())?.groupValues?.get(1)
    val to = airportCode.find(leg.toPlace?.name.orEmpty())?.groupValues?.get(1)
    val route = if (leg.shownMode == "flight" && from != null && to != null) "$from → $to" else modeLabel(leg.shownMode)
    val overnight = date?.plusDays(1) == next.arriveDate
    val times = when {
        leg.depart != null && leg.arrive != null -> "${leg.depart} → ${leg.arrive}" + if (overnight) " ⁺¹" else ""
        leg.depart != null -> "Dep ${leg.depart}"
        leg.arrive != null -> "Arr ${leg.arrive}"
        else -> null
    }
    RouteRow(first, last, { Text(modeEmoji(leg.shownMode)) }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            Text("${date?.shortLabel() ?: leg.date}  ·  $route", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = color)
            times?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = color) }
        }
    }
}

@Composable
private fun StayRow(
    stay: Stay, number: Int, current: Boolean, tally: Map<Bookable.Group, Pair<Int, Int>>,
    first: Boolean, last: Boolean, onBookings: (Bookable.Group) -> Unit, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val area = stay.name.substringBeforeLast(" · ", "").ifBlank { stay.region.orEmpty() }
    RouteRow(first, last, {
        Box(Modifier.sizeIn(minWidth = 24.dp, minHeight = 24.dp).background(colors.primary, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelMedium, color = colors.onPrimary)
        }
    }) {
        Column(
            Modifier.fillMaxWidth().background(if (current) colors.primaryContainer else colors.surface, RoundedCornerShape(10.dp))
                .clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stay.name.substringAfterLast(" · "), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (area.isNotBlank()) Text(area, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                Bookable.Group.entries.forEach { g -> tally[g]?.let { (booked, planned) -> BookingTally(g, booked, planned) { onBookings(g) } } }
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${dateSpan(stay.arriveDate, stay.departDate)}  ·  ${stay.nights.nightCount()}",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                )
                stay.climate?.let { ClimateLabel(it) }
            }
        }
    }
}

@Composable
private fun BookingTally(group: Bookable.Group, booked: Int, planned: Int, onClick: () -> Unit) {
    val done = booked == planned
    Row(
        Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).sizeIn(minWidth = 48.dp, minHeight = 48.dp).padding(horizontal = 5.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${group.label}: $booked of $planned booked" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
    ) {
        TicketText(group.glyph(), style = MaterialTheme.typography.labelMedium)
        Text(
            if (done) "✓" else "$booked/$planned", style = MaterialTheme.typography.labelMedium,
            color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LinkChip(link: Link, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val icon = when (link.kind ?: linkKind(link.url)) { "spreadsheet" -> "📊"; "chat" -> "💬"; "map" -> "🗺️"; "doc" -> "📄"; "booking" -> "🎫"; else -> "🔗" }
    AssistChip(onClick = onClick, modifier = modifier, label = { TicketText("$icon ${link.label ?: link.url}", maxLines = 1, overflow = TextOverflow.Ellipsis) })
}

@Composable
fun UrlDialog(title: String, hint: String, current: String?, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var url by remember { mutableStateOf(current.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(url, { url = it }, singleLine = true, label = { Text("Link") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(url.trim().ifEmpty { null }) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
