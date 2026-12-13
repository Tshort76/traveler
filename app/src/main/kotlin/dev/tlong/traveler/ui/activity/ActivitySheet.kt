package dev.tlong.traveler.ui.activity

import dev.tlong.traveler.ui.common.TicketIcon
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import dev.tlong.traveler.model.Commitment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import dev.tlong.traveler.ui.theme.LocalBookedColor
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.tlong.traveler.data.TripSession
import dev.tlong.traveler.domain.Edits
import dev.tlong.traveler.domain.MapsLinks
import dev.tlong.traveler.domain.MapsLocation
import dev.tlong.traveler.domain.activity
import dev.tlong.traveler.domain.isBooked
import dev.tlong.traveler.domain.label
import dev.tlong.traveler.domain.rateLabel
import dev.tlong.traveler.domain.placementsOf
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.model.Activity
import dev.tlong.traveler.model.Place
import dev.tlong.traveler.model.ItemStatus
import dev.tlong.traveler.model.Slot
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.domain.Placement
import dev.tlong.traveler.domain.calendarEntry
import dev.tlong.traveler.domain.reservation
import dev.tlong.traveler.domain.visitMinutes
import dev.tlong.traveler.ui.common.addToCalendar
import dev.tlong.traveler.model.Duration
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.heightIn
import dev.tlong.traveler.model.USER_WONT_DO
import dev.tlong.traveler.ui.common.starLabel
import dev.tlong.traveler.ui.overview.UrlDialog
import dev.tlong.traveler.ui.common.LabeledText
import dev.tlong.traveler.ui.common.Pill
import dev.tlong.traveler.domain.categoryTag
import dev.tlong.traveler.ui.common.weatherNeedLabel
import dev.tlong.traveler.ui.common.durationLabel
import dev.tlong.traveler.ui.common.openUrl
import dev.tlong.traveler.ui.common.rememberOnline
import dev.tlong.traveler.ui.common.resolveMapsLink
import dev.tlong.traveler.ui.common.rich

/** Everything about one activity, in a sheet over the current screen. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActivitySheet(
    session: TripSession,
    trip: Trip,
    target: ActivityTarget,
    onDismiss: () -> Unit,
    onGoToDay: (String) -> Unit,
    onPlace: (Activity, Placement?) -> Unit,
    onEdit: (Activity) -> Unit,
    onDeleted: (Activity) -> Unit,
    onMessage: (String) -> Unit,
    onBook: (Activity, Placement?) -> Unit,
) {
    val activityId = target.activityId
    val a = trip.activity(activityId) ?: return onDismiss()
    val visits = trip.placementsOf(activityId)
    var selected by remember(target) { mutableStateOf(target.visitId) }
    val visit = visits.find { it.item.id == selected }
        ?: visits.firstOrNull { ItemStatus.of(it.item.status) == ItemStatus.PROPOSED } ?: visits.lastOrNull()
    val record = visit?.let { trip.reservation(it.item.id) }
    val booked = record?.isBooked == true
    val context = LocalContext.current
    val online by rememberOnline()
    val stay = trip.stay(a.stayId)
    var note by remember(activityId) { mutableStateOf(a.userNote.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editingLink by remember { mutableStateOf(false) }
    var editingPlace by remember { mutableStateOf(false) }
    val currentNote by rememberUpdatedState(note)
    // The note is saved when the sheet closes, as one undoable edit rather than one per keystroke.
    DisposableEffect(activityId) {
        onDispose {
            if (currentNote != (session.trip.value.activity(activityId)?.userNote.orEmpty())) {
                session.edit("Edit note") { Edits.setUserNote(it, activityId, currentNote) }
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            var more by remember { mutableStateOf(false) }
            // Secondary actions live behind ⋮ so the sheet reads as the activity, not a form.
            Row(verticalAlignment = Alignment.Top) {
                Text(listOfNotNull(a.categoryTag, a.name).joinToString("  "), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                Box {
                    IconButton(onClick = { more = true }) { Icon(Icons.Default.MoreVert, "More for ${a.name}") }
                    DropdownMenu(more, onDismissRequest = { more = false }) {
                        DropdownMenuItem(text = { Text("Edit") }, onClick = { more = false; onEdit(a) })
                        if (visit != null) {
                            DropdownMenuItem(text = { Text("Open day") }, onClick = { more = false; onGoToDay(visit.date) })
                            DropdownMenuItem(text = { Text("Add another visit") }, onClick = { more = false; onPlace(a, null) })
                            val drawn = target.drawn.takeIf { visit.item.id == target.visitId }
                            trip.calendarEntry(visit.date, visit.item, drawn)?.let { entry ->
                                DropdownMenuItem(text = { Text("Add to calendar") }, onClick = { more = false; addToCalendar(context, entry) })
                            }
                        }
                        if (!booked && (a.booking == null || a.booking.isOnSite) && record == null) {
                            DropdownMenuItem(text = { Text("Record reservation") }, onClick = { more = false; onBook(a, visit) })
                        }
                        listOf(USER_WONT_DO to "Won't do").forEach { (status, label) ->
                            val on = a.userStatus == status
                            DropdownMenuItem(text = { Text(if (on) "Not “${label.lowercase()}”" else "Mark “${label.lowercase()}”") }, onClick = {
                                more = false
                                session.edit(if (on) "Clear $label" else label) { Edits.setUserStatus(it, a.id, status.takeUnless { on }) }
                            })
                        }
                        if (!trip.isBooked(a)) {
                            val reserve = a.booking == null || a.booking.isOnSite
                            DropdownMenuItem(text = { Text(if (reserve) "Needs a reservation" else "No reservation needed") }, onClick = {
                                more = false
                                session.edit(if (reserve) "Needs a reservation" else "No reservation needed") { Edits.setNeedsReservation(it, a.id, reserve) }
                            })
                        }
                        DropdownMenuItem(text = { Text(if (a.place?.hasCoordinates == true) "Fix location" else "Set location") }, onClick = { more = false; editingPlace = true })
                        DropdownMenuItem(text = { Text(if (a.url == null) "Add link" else "Edit link") }, onClick = { more = false; editingLink = true })
                        DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, onClick = { more = false; confirmDelete = true })
                    }
                }
            }
            a.short?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            if (visits.size > 1) {
                var picking by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { picking = true }) {
                        Text("Visit ${visits.indexOf(visit) + 1} of ${visits.size}  ▾")
                    }
                    DropdownMenu(picking, onDismissRequest = { picking = false }) {
                        visits.forEach { v ->
                            val c = trip.reservation(v.item.id)
                            val status = ItemStatus.of(v.item.status)
                            DropdownMenuItem(text = {
                                Text(listOfNotNull(dayName(v.date), c?.start ?: v.item.time ?: Slot.of(v.item.slot).label,
                                    status.takeIf { it != ItemStatus.PROPOSED }?.label, c?.ref).joinToString(" · "))
                            }, onClick = { selected = v.item.id; picking = false })
                        }
                    }
                }
            }
            val duration = if (visit == null) a.duration else visit.item.visitMinutes(a, record)?.let { Duration(it) }
            val whenLabel = if (visit == null) "＋ Schedule" else listOfNotNull(
                dayName(visit.date), record?.start ?: visit.item.time ?: Slot.of(visit.item.slot).label,
            ).joinToString("  ·  ")
            FilledTonalButton(
                onClick = { if (booked) onBook(a, visit) else onPlace(a, visit) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.medium,
            ) {
                if (booked) TicketIcon(booked = true, modifier = Modifier.padding(end = 6.dp))
                val glyph = if (!booked && visit != null) "🗓️ " else ""
                Text(glyph + listOfNotNull(whenLabel, durationLabel(duration)).joinToString("  ·  "), Modifier.weight(1f))
                Text("›", style = MaterialTheme.typography.titleLarge)
            }
            if (booked) {
                val facts = listOfNotNull(record.ref, record.price?.label()).joinToString(" · ")
                if (facts.isNotBlank()) Text(facts, style = MaterialTheme.typography.bodyMedium)
            }
            val hasPlace = a.place != null || !a.isCustom
            val needsReservation = !booked && (record != null || a.booking?.isOnSite == false)
            if (hasPlace || needsReservation || visit != null) Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val action = Modifier.weight(1f).heightIn(min = 48.dp)
                if (hasPlace) OutlinedButton(onClick = {
                    if (!openUrl(context, MapsLinks.open(a.place, a.name, stay?.name))) onMessage("No app can open Google Maps links")
                }, modifier = action) { Text("🗺️", style = MaterialTheme.typography.titleLarge) }
                if (needsReservation) OutlinedButton(onClick = { onBook(a, visit) }, modifier = action) {
                    TicketIcon()
                }
                if (visit != null) {
                    val status = ItemStatus.of(visit.item.status)
                    val reset = status != ItemStatus.PROPOSED
                    val label = when (status) { ItemStatus.DONE -> "Undo done"; ItemStatus.SKIPPED -> "Back to planned"; else -> "✓  Mark done" }
                    val done = status == ItemStatus.DONE
                    OutlinedButton(onClick = {
                        session.edit(label) {
                            Edits.setStatus(it, Edits.ItemRef(visit.date, visit.item.id), if (reset) ItemStatus.PROPOSED else ItemStatus.DONE)
                        }
                    }, modifier = action) {
                        if (status == ItemStatus.SKIPPED) Text("↶", style = MaterialTheme.typography.titleLarge)
                        else CompletionMark(done)
                    }
                }
            }
            HorizontalDivider()
            visit?.item?.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (hasPlace) {
                if (!online) Text(
                    "Offline: Maps shows only areas you downloaded.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (editingPlace) LocationDialog(a.name, onDismiss = { editingPlace = false }) { at, link ->
                editingPlace = false
                session.edit("Set location") {
                    Edits.updateActivity(it, activityId) { x -> x.copy(place = (x.place ?: Place()).copy(
                        lat = at.lat, lng = at.lng, placeId = null, query = null,
                        mapsUrl = link ?: "https://www.google.com/maps/search/?api=1&query=${at.lat},${at.lng}",
                    )) }
                }
            }

            a.detail.forEach { Text(rich(it), style = MaterialTheme.typography.bodyLarge) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (a.isCustom) Pill("Your entry")
                if (a.isWontDo) Pill("👎 Won't do") else starLabel(a.stars)?.let { Pill(it) }
                if (a.dayTrip) Pill("Day trip")
                a.outdoor?.let { Pill(if (it) "🌳 Outdoors" else "🏠 Indoors") }
                if (a.booking?.isOnSite == true && !booked) Pill("Pay at the door")
            }
            a.why?.let { LabeledText("Why this one", it) }

            val facts = listOfNotNull(
                a.booking?.price?.takeUnless { booked }?.let { "Price" to (it.rateLabel() ?: it.label()) },
                a.hours?.let { "Hours" to it },
                a.availability.takeIf { it.isNotEmpty() }?.let { w ->
                    "Open" to w.joinToString("; ") { listOfNotNull(it.days.joinToString(" ").ifEmpty { null }, listOfNotNull(it.start, it.end).joinToString("–").ifEmpty { null }, it.note).joinToString(" · ") }
                },
                a.practical?.transport?.let { "Getting there" to it },
                a.practical?.booking?.let { "Booking" to it },
                a.practical?.cost?.let { "Cost" to it },
                listOfNotNull(
                    a.weatherNeeds.takeIf { it.isNotEmpty() }?.joinToString(", ", transform = ::weatherNeedLabel),
                    a.practical?.weather,
                ).takeIf { it.isNotEmpty() }?.let { "Weather" to it.joinToString(" · ") },
                a.practical?.access?.let { "Access" to it },
                a.practical?.tips?.let { "Tips" to it },
                a.place?.address?.let { "Address" to it },
            )
            if (facts.isNotEmpty()) {
                HorizontalDivider()
                facts.forEach { (k, v) -> LabeledText(k, v) }
            }
            a.url?.let { url -> IconButton(onClick = { openUrl(context, url) }) { Text("🔗", style = MaterialTheme.typography.titleLarge) } }
            if (editingLink) UrlDialog("Link for ${a.name}", "The venue, tour or booking page.", a.url, onDismiss = { editingLink = false }) { url ->
                editingLink = false
                session.edit("Edit link") { Edits.updateActivity(it, activityId) { x -> x.copy(url = url) } }
            }

            HorizontalDivider()
            OutlinedTextField(
                note, { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth(), minLines = 2,
            )
        }
    }

    if (confirmDelete) {
        val count = trip.placementsOf(a.id).size
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete “${a.name}”?") },
            text = {
                Text(
                    (if (count > 0) "It is planned on $count day${if (count == 1) "" else "s"}; those placements go too. " else "") +
                        "To take it off a day but keep it, tap its schedule and choose Unschedule. You can undo this.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDeleted(a) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CompletionMark(done: Boolean) {
    val color = if (done) LocalBookedColor.current else MaterialTheme.colorScheme.onSurfaceVariant
    val check = remember {
        Path().apply {
            moveTo(2f, 12f)
            lineTo(5f, 9f)
            lineTo(9f, 13f)
            lineTo(19f, 3f)
            lineTo(22f, 6f)
            lineTo(9f, 19f)
            close()
        }
    }
    Canvas(Modifier.size(24.dp)) {
        scale(size.minDimension / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            if (done) drawPath(check, color)
            drawPath(check, color, style = Stroke(1.5f, join = StrokeJoin.Round))
        }
    }
}

/** Takes what Google Maps lets you copy (a shared link or a pin's coordinates) and finds the coordinates in it. */
@Composable
private fun LocationDialog(name: String, onDismiss: () -> Unit, onSave: (MapsLocation.LatLng, String?) -> Unit) {
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Location of $name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "In Google Maps, open the place and tap Share, then Copy link. Or press and hold a spot and copy the coordinates at the top. Paste either here.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(text, { text = it; error = null }, label = { Text("Link or coordinates") }, modifier = Modifier.fillMaxWidth())
                if (busy) Text("Looking up the link…", style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && text.isNotBlank(), onClick = {
                val link = MapsLocation.firstUrl(text)
                MapsLocation.coordinates(text)?.let { return@TextButton onSave(it, link) }
                if (link == null) { error = "No coordinates or link in that. Paste a Google Maps link, or coordinates like -34.6037, -58.3816."; return@TextButton }
                busy = true
                scope.launch {
                    val at = resolveMapsLink(link)
                    busy = false
                    if (at != null) onSave(at, link)
                    else error = "Couldn't find coordinates in that link (or you're offline). In Google Maps, press and hold the spot and copy its coordinates instead."
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
