package dev.tlong.traveler.ui.day

import android.Manifest
import android.annotation.SuppressLint
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tlong.traveler.data.TripSession
import dev.tlong.traveler.domain.*
import dev.tlong.traveler.model.Activity
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.ui.common.offerUndo
import dev.tlong.traveler.ui.common.openUrl
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private enum class Tool(val label: String) { PLAN("Plan"), NEARBY("Nearby"), ROUTE("Route") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayTools(
    session: TripSession, trip: Trip, date: LocalDate, initialVisitId: String? = null, onDismiss: () -> Unit,
) {
    val work by session.work.collectAsStateWithLifecycle()
    var tool by remember { mutableStateOf(Tool.PLAN) }
    val planner = remember(trip, work, date) { DayPlanner(trip, date, work) }
    val stay = planner.stay
    val bases = remember(planner) {
        listOfNotNull(
            stay?.lodging?.place.point(stay?.lodging?.name ?: "Lodging"),
            stay?.place.point(stay?.name ?: "Stay"),
        )
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val edit: EditPlan = { label, transform ->
        if (session.edit(label) { if (it == trip && session.work.value == work) transform(it) else it }) {
            scope.launch { snackbar.offerUndo(session, label) }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Text(date.longLabel(), style = MaterialTheme.typography.titleLarge)
            PrimaryTabRow(selectedTabIndex = tool.ordinal) {
                Tool.entries.forEach { t -> Tab(tool == t, onClick = { tool = t }, text = { Text(t.label) }) }
            }
            SnackbarHost(snackbar)
            key(tool) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    when (tool) {
                        Tool.PLAN -> Ideas(planner, initialVisitId, edit)
                        Tool.NEARBY -> Nearby(planner, bases + planner.visits.mapNotNull { it.point })
                        Tool.ROUTE -> Route(planner, bases.firstOrNull(), edit)
                    }
                }
            }
        }
    }
}

private typealias EditPlan = (String, (Trip) -> Trip) -> Unit

@Composable
private fun Heading(title: String) {
    Text(title, Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Choice(title: String, detail: String, button: String? = null, action: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (button != null) TextButton(onClick = action) { Text(button) }
    }
    HorizontalDivider()
}

@Composable
private fun Ideas(planner: DayPlanner, initialVisitId: String?, edit: EditPlan) {
    val key = planner.date.toString()
    val conflicts = remember(planner, initialVisitId) {
        planner.visits.filter(planner::conflict).sortedByDescending { it.item.id == initialVisitId }.map {
            it to planner.moveTime(it.item.id)
        }
    }
    if (conflicts.isNotEmpty()) Heading("Conflicts")
    conflicts.forEach { (v, time) ->
        val reason = when {
            v.locked -> "Fixed visit"
            time == null -> "No free time found"
            else -> "Move to $time"
        }
        Choice(v.activity.name, "${clockTime(v.start!!)} · $reason", time?.let { "Move" }) {
            if (time != null) edit("Moved to $time") { Edits.setTime(it, Edits.ItemRef(key, v.item.id), time) }
        }
    }
    val swaps = remember(planner) { planner.visits.mapNotNull { v -> planner.rainSwap(v)?.let { v to it } } }
    if (swaps.isNotEmpty()) Heading("If it rains")
    swaps.forEach { (v, idea) ->
        Choice("${v.activity.name} → ${idea.activity.name}", "${idea.time} · ${idea.lengthLabel()}", "Swap") {
            edit("Swapped for ${idea.activity.name}") { trip ->
                val removed = Edits.remove(trip, Edits.ItemRef(key, v.item.id))
                if (removed == trip) trip else idea.addTo(removed, key)
            }
        }
    }
    Heading("Fill a gap")
    var pace by remember { mutableStateOf(DayPace.BALANCED) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DayPace.entries.forEach { p -> FilterChip(pace == p, { pace = p }, label = { Text(p.label) }) }
    }
    Hint("${clockTime(pace.hours.start)}–${clockTime(pace.hours.end)} · ${pace.buffer} min around fixed plans")
    val ideas = remember(planner, pace) { planner.ideas(pace) }
    val last = planner.lastChance
    if (ideas.isEmpty() && last.isEmpty()) Hint("No unplanned ideas fit this day.")
    if (last.isNotEmpty()) Heading("Last chance")
    val context = LocalContext.current
    last.forEach { activity ->
        val suggestion = ideas.find { it.activity == activity }
        if (suggestion != null) AddIdea(suggestion, key, edit)
        else Choice(activity.name, "No gap at this pace", "Map ↗") {
            openUrl(context, MapsLinks.open(activity.place, activity.name, planner.stay?.name))
        }
    }
    val other = ideas.filterNot { it.activity in last }
    if (last.isNotEmpty() && other.isNotEmpty()) Heading("More ideas")
    other.forEach { AddIdea(it, key, edit) }
}

private fun DayIdea.lengthLabel() = if (activity.duration?.minutes == null) "≈ 60 min" else "$minutes min"
private fun DayIdea.addTo(trip: Trip, key: String) =
    Edits.place(trip, activity.id, key, slotForTime(LocalTime.parse(time)), time)

@Composable
private fun AddIdea(idea: DayIdea, key: String, edit: EditPlan) {
    val booking = if (idea.activity.booking?.isOnSite == false) " · Needs booking" else ""
    Choice(idea.activity.name, "${idea.time} · ${idea.lengthLabel()}$booking", "+") {
        edit("Added ${idea.activity.name}") { idea.addTo(it, key) }
    }
}

private fun Double.distance() = if (this < 1) "${(this * 1000).roundToInt()} m" else "%.1f km".format(this)
private fun Double.leg() = "${distance()} · ~${travelMinutes(this, true)} min walk · ~${travelMinutes(this, false)} min drive"

@Composable
private fun Route(planner: DayPlanner, base: RoutePoint?, edit: EditPlan) {
    val preview = remember(planner, base) { planner.optimizedRoute(base) }
    val context = LocalContext.current
    var proposed by remember(preview) { mutableStateOf(false) }
    val order = if (proposed && preview != null) preview.order else planner.visits
    if (preview != null) {
        Heading("About ${preview.savedKm.distance()} shorter")
        Row {
            FilterChip(proposed, { proposed = !proposed }, label = { Text(if (proposed) "Proposed" else "Preview") })
            if (proposed) TextButton(onClick = {
                edit("Reordered flexible stops") { Edits.setPlan(it, planner.date.toString(), preview.plan) }
            }) { Text("Apply order") }
        }
    }
    Heading("Stops")
    if (order.isEmpty()) Hint("No visits on this day.")
    else Hint("Straight-line distances · rough travel times, no traffic")
    if (base != null) Hint("From ${base.name}")
    order.forEachIndexed { index, visit ->
        val previous = if (index == 0) base else order[index - 1].point
        val km = visit.point?.let { previous?.km(it) }
        val detail = when {
            visit.point == null -> "Missing coordinates"
            km == null -> if (index == 0) "First stop" else "Previous location unknown"
            else -> km.leg()
        }
        Choice("${index + 1}  ${visit.activity.name}", detail)
    }
    if (order.isNotEmpty()) {
        val stops = order.map { MapsLinks.stop(it.activity.place, it.activity.name, planner.stay?.name) }
        val origin = base?.let { "${it.lat},${it.lon}" }
        val label = if (stops.size > MapsLinks.MAX_STOPS) "First ${MapsLinks.MAX_STOPS} stops ↗" else "Directions ↗"
        TextButton(onClick = { MapsLinks.route(origin, stops)?.let { openUrl(context, it) } }) { Text(label) }
    }
}

/** One foreground request. No location is retained when this tab closes. */
@SuppressLint("MissingPermission")
@Composable
private fun Nearby(planner: DayPlanner, bases: List<RoutePoint>) {
    val context = LocalContext.current
    var selected by remember(bases) { mutableStateOf(bases.firstOrNull()) }
    var locating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        locating = allowed
        if (!allowed) error = "Location permission declined."
    }
    if (locating) DisposableEffect(context) {
        val signal = CancellationSignal()
        fun finish(point: RoutePoint?) {
            if (point == null) error = "Location unavailable." else selected = point
            locating = false
        }
        try {
            val manager = context.getSystemService(LocationManager::class.java)
            if (manager == null || !manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) finish(null)
            else LocationManagerCompat.getCurrentLocation(manager, LocationManager.NETWORK_PROVIDER, signal, context.mainExecutor) { fix ->
                if (!signal.isCanceled) finish(fix?.let { RoutePoint("Current location", it.latitude, it.longitude) })
            }
        } catch (_: SecurityException) { finish(null) }
        catch (_: IllegalArgumentException) { finish(null) }
        onDispose { signal.cancel() }
    }
    Heading("Near")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected != null && selected !in bases, {
            error = null
            request.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }, enabled = !locating, label = { Text(if (locating) "Locating…" else "My location") })
        bases.distinct().forEach { base ->
            FilterChip(selected == base, { selected = base; error = null }, enabled = !locating, label = { Text(base.name) })
        }
    }
    error?.let { Hint(it) }
    val origin = selected ?: return
    val now = LocalTime.now(planner.stay?.zone ?: ZoneId.systemDefault())
    val options = planner.candidates.mapNotNull { a ->
        a.place.point(a.name)?.let { a to origin.km(it) }
    }.filter { it.second <= 3.0 }.sortedBy { it.second }
    Hint("Within 3 km · approximate distance from ${origin.name}")
    if (options.isEmpty()) Hint("No nearby unplanned ideas with coordinates.")
    options.forEach { (a, km) ->
        val info = listOf(km.distance(), "~${travelMinutes(km, true)} min walk", a.hoursAt(now, planner)).joinToString(" · ")
        Choice(a.name, info, "Map ↗") {
            openUrl(context, MapsLinks.open(a.place, a.name, planner.stay?.name))
        }
    }
}

private fun Activity.hoursAt(time: LocalTime, planner: DayPlanner): String {
    if (availability.isEmpty()) return "Hours unknown"
    val today = LocalDate.now(planner.stay?.zone ?: ZoneId.systemDefault())
    return if (availability.any {
        (it.days.isEmpty() || today.weekdayKey() in it.days) &&
            time >= (it.start?.toTime() ?: LocalTime.MIN) && time < (it.end?.toTime() ?: LocalTime.MAX)
    }) "Within listed hours" else "Outside listed hours"
}
