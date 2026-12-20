package dev.tlong.traveler.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.tlong.traveler.domain.TAGS
import dev.tlong.traveler.domain.categoryTag
import dev.tlong.traveler.model.Vocab
import dev.tlong.traveler.ui.common.weatherNeedLabel
import dev.tlong.traveler.domain.day
import dev.tlong.traveler.domain.Edits
import dev.tlong.traveler.domain.WorkPlan
import dev.tlong.traveler.domain.visit
import dev.tlong.traveler.domain.followingVisits
import dev.tlong.traveler.domain.slotForTime
import dev.tlong.traveler.domain.workHoursOn
import dev.tlong.traveler.ui.common.durationLabel
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import dev.tlong.traveler.domain.PlacementIssue
import dev.tlong.traveler.domain.checkPlacement
import dev.tlong.traveler.domain.label
import dev.tlong.traveler.domain.placeableDays
import dev.tlong.traveler.domain.stayOf
import dev.tlong.traveler.domain.toDate
import dev.tlong.traveler.domain.toTime
import dev.tlong.traveler.model.Activity
import dev.tlong.traveler.model.DayKind
import dev.tlong.traveler.model.Duration
import dev.tlong.traveler.model.Place
import dev.tlong.traveler.model.Slot
import dev.tlong.traveler.model.Trip

private val timeRe = Regex("^([01]?\\d|2[0-3])[:.h ]?([0-5]\\d)$")

/** Accepts 14:30, 1430, 9:05, 905 or 14.30 — a phone's number pad has no colon. Returns HH:MM or null. */
fun normalizeTime(s: String): String? = timeRe.matchEntire(s.trim())?.let { m ->
    "${m.groupValues[1].toInt().toString().padStart(2, '0')}:${m.groupValues[2]}"
}

/**
 * The tap path for every drag action: pick a day and a slot (and optionally a time). Conflicts
 * with bookings, work hours and opening days are explained here, before anything changes; the
 * button then reads "anyway" so the choice is deliberate rather than blocked.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaceSheet(
    trip: Trip, activity: Activity, request: PlaceRequest, work: WorkPlan,
    onDismiss: () -> Unit, onRemove: () -> Unit,
    onConfirm: (dates: List<String>, slot: Slot, time: String?, duration: Int?, following: Boolean) -> Unit,
) {
    val visit = request.move?.let { trip.visit(it.visitId) }
    val days = remember(trip, request) { trip.placeableDays(activity.stayId, java.time.LocalDate.now(), request.initialDate) }
    var date by remember { mutableStateOf(request.initialDate ?: days.first().date) }
    var slot by remember { mutableStateOf(request.initialSlot ?: activity.bestTime.firstOrNull()?.let { Slot.of(it) } ?: Slot.AFTERNOON) }
    var timeText by remember { mutableStateOf(request.initialTime.orEmpty()) }
    val time = normalizeTime(timeText)
    val timeInvalid = timeText.isNotBlank() && time == null
    val initialMinutes = visit?.item?.durationMinutes ?: activity.duration?.minutes
    var length by remember { mutableStateOf(initialMinutes?.toString().orEmpty()) }
    val minutes = length.toIntOrNull()?.takeIf { it in 1..1440 }
    val lengthInvalid = length.isNotBlank() && minutes == null
    var custom by remember { mutableStateOf(initialMinutes != null && initialMinutes !in listOf(30, 60, 90, 120)) }
    var choosing by remember { mutableStateOf(false) }
    var repeat by remember(date) { mutableStateOf(false) }
    var weekdays by remember(date) { mutableStateOf(java.time.DayOfWeek.entries.toSet()) }
    val later = remember(trip, visit) { visit?.let(trip::followingVisits).orEmpty() }
    val remaining = days.filter { it.date >= date && trip.stayOf(it)?.id == activity.stayId }
    val dates = when {
        !repeat -> listOf(date)
        visit != null -> listOf(date) + later.map { it.date }
        else -> remaining.filter { it.date.toDate()?.dayOfWeek in weekdays }.map { it.date }
    }
    val issues = remember(dates, slot, time, minutes, trip, work) {
        dates.flatMap { key ->
            val d = key.toDate() ?: return@flatMap emptyList()
            val hours = trip.day(key)?.let(trip::stayOf)?.let { workHoursOn(it, d) }
            val ref = if (key == date) request.move else later.find { it.date == key }?.let { Edits.ItemRef(key, it.item.id) }
            checkPlacement(trip, activity, d, slot, time?.toTime(), ref, work.blocksOn(key, hours), minutes)
                .filterNot { repeat && it.kind == PlacementIssue.Kind.ALREADY_PLANNED }
                .map { if (dates.size == 1) it else it.copy(message = dayName(key) + " · " + it.message) }
        }
    }
    val blocking = issues.any { it.blocking }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Schedule", style = MaterialTheme.typography.titleLarge)
            Text(activity.name, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { choosing = !choosing }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(dayName(date) + "   ▾")
            }
            if (choosing) {
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = days.indexOfFirst { it.date == date }.coerceAtLeast(0))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp), state = listState) {
                    days.forEach { d ->
                        item(d.date) {
                            Row(
                                Modifier.fillMaxWidth().selectable(d.date == date, role = Role.RadioButton) {
                                    date = d.date
                                    choosing = false
                                }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(d.date == date, onClick = null)
                                Text(dayName(d.date), Modifier.weight(1f))
                                Text("${d.plan.size} planned", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Slot.entries.forEach { s ->
                    FilterChip(slot == s, onClick = {
                        slot = s
                        if (time != null && slotForTime(time.toTime()!!) != s) timeText = ""
                    }, label = { Text(s.label) })
                }
            }
            OutlinedTextField(
                timeText, {
                    timeText = it
                    normalizeTime(it)?.toTime()?.let { t -> slot = slotForTime(t) }
                }, label = { Text("Time") }, placeholder = { Text("Anytime") }, singleLine = true,
                trailingIcon = { if (timeText.isNotBlank()) IconButton(onClick = { timeText = "" }) { Icon(Icons.Default.Close, "Anytime") } },
                isError = timeInvalid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = if (timeInvalid) { { Text("Use a 24-hour time like 1430") } } else null, modifier = Modifier.fillMaxWidth(),
            )
            Text("Duration", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(30, 60, 90, 120).forEach { n ->
                    FilterChip(!custom && minutes == n, onClick = { custom = false; length = n.toString() },
                        label = { Text(when (n) { 30 -> "30m"; 90 -> "1h 30"; else -> "${n / 60}h" }) })
                }
                FilterChip(custom, onClick = { custom = true }, label = { Text("Other") })
            }
            if (custom) OutlinedTextField(length, { length = it }, label = { Text("Minutes") }, singleLine = true,
                isError = lengthInvalid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = if (lengthInvalid) { { Text("Enter 1–1440 minutes") } } else null)
            if (if (visit == null) remaining.size > 1 else date == visit.date && later.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().clickable { repeat = !repeat }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(repeat, onCheckedChange = null)
                    Text(if (visit == null) "Repeat during stay" else "Apply to ${later.size} later visits", Modifier.padding(start = 12.dp))
                }
            }
            if (repeat && visit == null) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    java.time.DayOfWeek.entries.forEach { day ->
                        FilterChip(day in weekdays, onClick = { weekdays = if (day in weekdays) weekdays - day else weekdays + day },
                            label = { Text(day.name.take(2).lowercase().replaceFirstChar { it.uppercase() }) })
                    }
                }
                if (dates.isNotEmpty()) Text("${dates.size} visits · ${dayName(dates.first())} – ${dayName(dates.last())}", style = MaterialTheme.typography.bodyMedium)
                else Text("Select a weekday that falls during this stay.")
            }
            issues.forEach { IssueLine(it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (visit != null) TextButton(onClick = onRemove) { Text("Unschedule", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(onClick = {
                    val override = if (minutes == initialMinutes) visit?.item?.durationMinutes else minutes
                    onConfirm(dates, slot, time, override, repeat && visit != null)
                }, enabled = dates.isNotEmpty() && !timeInvalid && !lengthInvalid) { Text(if (blocking) "Save anyway" else "Save") }
            }
        }
    }
}

@Composable
fun IssueLine(issue: PlacementIssue) {
    val (icon, color) = if (issue.blocking) "⚠" to MaterialTheme.colorScheme.error else "ℹ" to MaterialTheme.colorScheme.onSurfaceVariant
    Text("$icon ${issue.message}", style = MaterialTheme.typography.bodyMedium, color = color)
}

/** Shown when a drag lands somewhere with a real conflict; the booking itself is never moved. */
@Composable
fun ConflictDialog(title: String, issues: List<PlacementIssue>, onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                issues.forEach { IssueLine(it) }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Keep the move") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Undo the move") } },
    )
}

/** A personal entry: a title is enough; everything else is optional. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewEntryDialog(where: String, onDismiss: () -> Unit, onCreate: (name: String, note: String?, place: String?, tag: String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var place by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New entry") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(where, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(name, { name = it }, label = { Text("What") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(place, { place = it }, label = { Text("Place for Google Maps (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ChoiceChips(TAGS.keys.map { it to it }, tag) { tag = it }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name, note.ifBlank { null }, place.ifBlank { null }, tag) }, enabled = name.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Edits an activity in place. The traveler's wording is stored exactly as typed; on a suggestion
 * the changed fields are recorded as theirs so a revision will not overwrite them.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditActivityDialog(activity: Activity, booked: Boolean, onDismiss: () -> Unit, onSave: (Activity, Boolean?) -> Unit) {
    var name by remember { mutableStateOf(activity.name) }
    var short by remember { mutableStateOf(activity.short.orEmpty()) }
    var detail by remember { mutableStateOf(activity.detail.joinToString("\n\n")) }
    var why by remember { mutableStateOf(activity.why.orEmpty()) }
    val originalPlace = activity.place
    fun locationText(p: Place?): String = when {
        p?.hasCoordinates == true -> "${p.lat}, ${p.lng}"
        else -> p?.query ?: p?.mapsUrl ?: p?.name ?: p?.address.orEmpty()
    }
    var location by remember { mutableStateOf(originalPlace) }
    var place by remember { mutableStateOf(locationText(originalPlace)) }
    var pinning by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf(activity.url.orEmpty()) }
    val required = activity.booking?.isOnSite == false
    var reserve by remember { mutableStateOf(required) }
    var minutes by remember { mutableStateOf(activity.duration?.minutes?.toString().orEmpty()) }
    var tag by remember { mutableStateOf(activity.categoryTag) }
    var tagChanged by remember { mutableStateOf(false) }
    var weatherNeeds by remember { mutableStateOf(activity.weatherNeeds) }
    var dayTrip by remember { mutableStateOf(activity.dayTrip) }
    var outdoor by remember { mutableStateOf(activity.outdoor) }

    fun build(): Activity {
        val newPlace = when {
            place == locationText(location) -> location
            place.isBlank() -> null
            else -> Place(query = place.trim())
        }
        val mins = minutes.toIntOrNull()
        val duration = if (mins == activity.duration?.minutes) activity.duration else mins?.let { (activity.duration ?: Duration()).copy(minutes = it) }
        return activity.copy(
            name = name, short = short.ifEmpty { null }, why = why.ifEmpty { null },
            detail = if (detail == activity.detail.joinToString("\n\n")) activity.detail else detail.split(Regex("\\n\\s*\\n")).filter { it.isNotBlank() },
            place = newPlace, url = url.trim().ifBlank { null }, duration = duration, tag = if (tagChanged) tag else activity.tag, outdoor = outdoor,
            weatherNeeds = weatherNeeds, dayTrip = dayTrip,
        )
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text("Edit") },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Cancel editing") } },
                    actions = { TextButton(onClick = { onSave(build(), reserve.takeIf { !booked && it != required }) }, enabled = name.isNotBlank()) { Text("Save") } },
                )
            }) { padding ->
                Column(
                    Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                    if (!booked) FilterChip(reserve, onClick = { reserve = !reserve }, label = { Text("Needs a reservation") })
                    OutlinedTextField(url, { url = it }, label = { Text("Link") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(place, { place = it }, label = { Text("Location") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { pinning = true }) { Text("Set from Maps link or coordinates") }
                    if (pinning) LocationDialog(name, onDismiss = { pinning = false }) { at, link ->
                        location = Place(lat = at.lat, lng = at.lng, mapsUrl = link)
                        place = locationText(location)
                        pinning = false
                    }
                    OutlinedTextField(short, { short = it }, label = { Text("In a few words") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(detail, { detail = it }, label = { Text("What you do (blank line between paragraphs)") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(why, { why = it }, label = { Text("Why") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        minutes, { minutes = it.filter(Char::isDigit) }, label = { Text("Minutes it takes (estimate)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Setting", style = MaterialTheme.typography.labelLarge)
                    ChoiceChips(listOf("true" to "🌳 Outdoors", "false" to "🏠 Indoors"), outdoor?.toString()) { outdoor = it?.toBoolean() }
                    Text("Category", style = MaterialTheme.typography.labelLarge)
                    ChoiceChips(TAGS.map { (key, label) -> key to "$key $label" }, tag) {
                        tag = it
                        tagChanged = true
                    }
                    Text("Weather needs", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Vocab.weatherNeeds.forEach { key ->
                            FilterChip(key in weatherNeeds, onClick = {
                                weatherNeeds = if (key in weatherNeeds) weatherNeeds - key else weatherNeeds + key
                            }, label = { Text(weatherNeedLabel(key)) })
                        }
                    }
                    FilterChip(dayTrip, onClick = { dayTrip = !dayTrip }, label = { Text("Day trip") })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoiceChips(options: List<Pair<String, String>>, selected: String?, onPick: (String?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (key, label) ->
            FilterChip(selected = selected == key, onClick = { onPick(if (selected == key) null else key) }, label = { Text(label) })
        }
    }
}

