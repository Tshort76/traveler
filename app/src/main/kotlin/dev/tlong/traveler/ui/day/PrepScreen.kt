package dev.tlong.traveler.ui.day

import dev.tlong.traveler.domain.categoryTag
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tlong.traveler.data.TripSession
import dev.tlong.traveler.domain.*
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.model.ItemStatus
import dev.tlong.traveler.ui.Navigator
import dev.tlong.traveler.ui.common.*
import dev.tlong.traveler.ui.overview.LoadingScaffold
import dev.tlong.traveler.ui.stay.DayWeather
import dev.tlong.traveler.ui.stay.rememberStayWeather
import dev.tlong.traveler.ui.wallet.ReservationWallet
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@Composable
fun PrepScreen(tripId: String, initialDate: LocalDate, navigator: Navigator) {
    val session = rememberSession(tripId).value ?: return LoadingScaffold(navigator)
    val trip by session.trip.collectAsStateWithLifecycle()
    var selected by rememberSaveable(initialDate) { mutableStateOf(initialDate.toEpochDay()) }
    val date = LocalDate.ofEpochDay(selected).coerceIn(trip.start, trip.end)
    key(date) {
        PrepDay(session, trip, date, navigator) { selected = date.plusDays(it).toEpochDay() }
    }
}

@Composable
internal fun PrepDay(session: TripSession, trip: Trip, date: LocalDate, navigator: Navigator, step: (Long) -> Unit) {
    val stay = trip.day(date.toString())?.let(trip::stayOf) ?: trip.stayFor(date)
    val today = LocalDate.now(stay?.zone ?: ZoneId.systemDefault())
    val events = remember(trip, date) { trip.departures(date) }
    val bookings = remember(trip, date) { trip.bookablesOn(date.toString()).filterNot { it.omittedFromPlan } }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val event = events.find { it.key == selected } ?: events.firstOrNull()
    val weather = stay?.let { rememberStayWeather(it, listOf(date), today) }
    val forecast = weather?.days?.get(date)
    val tasks = trip.prepTasks(date, rain = forecast?.let { (it.rain ?: 0) >= 40 || it.code >= 51 }
        ?: stay?.climate?.flags.orEmpty().any { it in setOf("rainy", "stormy") },
        hot = (forecast?.high ?: stay?.climate?.highC ?: 0.0) >= 28,
        cold = (forecast?.low ?: stay?.climate?.lowC ?: 20.0) < 10)
    var wallet by rememberSaveable { mutableStateOf(false) }
    var tools by remember { mutableStateOf(false) }
    val state by session.saveState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember(trip.id) { context.getSharedPreferences("planning-${trip.id}", Context.MODE_PRIVATE) }
    val palette = MaterialTheme.colorScheme
    val heading = when (date) {
        today.plusDays(1) -> "Tomorrow"
        today -> "Today"
        else -> "Day preview"
    }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            DestinationHeader(stay, event?.title ?: stay?.name ?: trip.title,
                listOfNotNull(date.label(), stay?.name?.takeIf { event != null }).joinToString(" · "),
                navigator::back, label = heading) {
                IconButton({ step(-1) }, enabled = date > trip.start) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day")
                }
                IconButton({ step(1) }, enabled = date < trip.end) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day")
                }
            }
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                SaveIndicator(state, session::retrySave)
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PrepAction("🗓️") { navigator.day(trip.id, date.toString()) }
                        PrepAction("🧭") { tools = true }
                        PrepAction("👛") { wallet = true }
                        PrepAction("🎒") { navigator.checklist(trip.id, 1) }
                    }
                    if (weather != null) DayWeather(weather, date, stay.climate)
                }
                if (event != null) {
                    if (events.size > 1) {
                        var choosing by remember { mutableStateOf(false) }
                        Box {
                            TextButton({ choosing = true }) { Text("${event.start.toLocalTime().hhmm()} ▾") }
                            DropdownMenu(choosing, { choosing = false }) {
                                events.forEach { option ->
                                    DropdownMenuItem(text = { Text("${option.start.toLocalTime().hhmm()}  ${option.title}") },
                                        onClick = { selected = option.key; choosing = false })
                                }
                            }
                        }
                    }
                    key(event.key) { DeparturePlan(event, prefs) }
                } else {
                    Text("No fixed departure.", Modifier.padding(vertical = 12.dp))
                }
                val day = trip.day(date.toString())
                val flexible = day?.plan.orEmpty().filter { item ->
                    item.time == null && trip.reservation(item.id)?.start == null &&
                        ItemStatus.of(item.status) == ItemStatus.PROPOSED
                }
                if (flexible.isNotEmpty()) {
                    SectionTitle("Flexible plans", Modifier.padding(top = 12.dp))
                    flexible.forEach { item ->
                        trip.activity(item.activityId)?.let { a ->
                            Text(listOfNotNull(a.categoryTag, a.name).joinToString("  "),
                                Modifier.fillMaxWidth().clickable { navigator.day(trip.id, date.toString()) }
                                    .heightIn(min = 48.dp).wrapContentHeight(), color = palette.primary)
                        }
                    }
                }
                day?.ownNote?.let { Text(it, Modifier.padding(vertical = 10.dp)) }
                if (bookings.isNotEmpty()) {
                    SectionTitle("Reservations", Modifier.padding(top = 12.dp))
                    bookings.forEach { booking ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable {
                            if (booking.booked) wallet = true else navigator.bookings(trip.id, date.toString())
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(booking.title, color = palette.primary)
                                Text(booking.ref ?: if (booking.booked) "Confirmed" else if (booking.resolved) "Resolved" else "Review booking",
                                    style = MaterialTheme.typography.labelLarge, color = palette.primary)
                            }
                            booking.ref?.let { ref ->
                                TextButton({ copyToClipboard(context, booking.title, ref) }) { Text("Copy") }
                            }
                            Text("›", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
                if (tasks.isNotEmpty()) SectionTitle("Before bed", Modifier.padding(top = 14.dp))
                tasks.forEach { task ->
                    val id = "prep_${date}_task_$task"
                    var done by remember(id) { mutableStateOf(prefs.getBoolean(id, false)) }
                    Row(Modifier.fillMaxWidth().clickable { done = !done; prefs.edit().putBoolean(id, done).apply() }
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(done, null)
                        Text(task, Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp))
                    }
                }
            }
        }
    }
    if (tools) DayTools(session, trip, date) { tools = false }
    if (wallet) ReservationWallet(trip, date.toString()) { wallet = false }
}

@Composable
private fun DeparturePlan(event: Departure, prefs: android.content.SharedPreferences) {
    val key = "prep_event_${event.key}"
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf(false) }
    var plan by remember(event) {
        mutableStateOf(prefs.getString(key, null)?.split(",")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }
            ?.let { LeavePlan(it[0], it[1], it[2]) } ?: event.travel?.let { LeavePlan(it, event.early ?: 0, 20) })
    }
    val current = plan
    val leave = current?.leave(event)
    HorizontalDivider()
    if (editing) TimingEditor(current, event.early, { editing = false }) {
        prefs.edit().putString(key, "${it.travel},${it.early},${it.buffer}").apply()
        plan = it
        editing = false
    } else if (current != null && leave != null) {
        Row(Modifier.fillMaxWidth().clickable { editing = true }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Leave by" + if (leave.toLocalDate() != event.start.toLocalDate()) " · ${leave.toLocalDate().label()}" else "",
                    style = MaterialTheme.typography.labelLarge, color = colors.primary)
                Text(leave.toLocalTime().hhmm(), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text("Edit  ›", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                Text("${current.travel} min travel\n${current.buffer} min buffer", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (current.early > 0) TimeRow(current.arrive(event), "Check in")
    }
    TimeRow(event.start, event.title)
    event.guidance?.let { Text(it, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (leave == null && !editing) {
            OutlinedButton({ editing = true }, Modifier.heightIn(min = 48.dp)) { Text("🕒  Leave by") }
        }
        if (leave != null && leave.isAfter(ZonedDateTime.now()) && !editing) {
            val clock = leave.withZoneSameInstant(ZoneId.systemDefault())
            val canSetAlarm = isNextAlarm(clock, ZonedDateTime.now())
            Button({
                val title = "Leave for ${event.title}"
                if (canSetAlarm && isNextAlarm(clock, ZonedDateTime.now())) {
                    val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, clock.hour)
                        .putExtra(AlarmClock.EXTRA_MINUTES, clock.minute)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, title)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    try {
                        context.startActivity(intent)
                    } catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(context, "No alarm clock app available", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    addToCalendar(context, calendarEntry(title, leave.toLocalDate(),
                        leave.toLocalTime(), leave.plusMinutes(10).toLocalTime(), leave.zone))
                }
            }, modifier = Modifier.weight(1f)) {
                Text(if (canSetAlarm) "⏰  ${clock.toLocalTime().hhmm()}" else "📅  Calendar")
            }
        }
        event.destination?.let { place ->
            PrepAction("🗺️") { openUrl(context, MapsLinks.open(place, event.title, null)) }
        }
    }

}

@Composable
private fun PrepAction(glyph: String, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.size(48.dp), contentPadding = PaddingValues(0.dp)) {
        Text(glyph, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun TimeRow(time: ZonedDateTime, title: String) {
    Row(Modifier.padding(vertical = 6.dp)) {
        Text(time.toLocalTime().hhmm(), Modifier.width(68.dp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(title, Modifier.weight(1f))
    }
}

@Composable
private fun TimingEditor(plan: LeavePlan?, early: Int?, cancel: () -> Unit, save: (LeavePlan) -> Unit) {
    var travel by remember { mutableStateOf(plan?.travel?.toString().orEmpty()) }
    var check by remember { mutableStateOf((plan?.early ?: early ?: 0).toString()) }
    var buffer by remember { mutableStateOf((plan?.buffer ?: 20).toString()) }
    val valid = listOf(travel, check, buffer).all { (it.toIntOrNull() ?: -1) in 0..1440 }
    Text("Departure estimate", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
    MinuteField("Travel minutes", travel) { travel = it }
    MinuteField("Check-in minutes before", check) { check = it }
    MinuteField("Extra minutes", buffer) { buffer = it }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(cancel) { Text("Cancel") }
        TextButton({ save(LeavePlan(travel.toInt(), check.toInt(), buffer.toInt())) }, enabled = valid) { Text("Apply") }
    }
}

@Composable
private fun MinuteField(name: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth(), label = { Text(name) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isError = value.isNotEmpty() && (value.toIntOrNull() ?: -1) !in 0..1440)
}
