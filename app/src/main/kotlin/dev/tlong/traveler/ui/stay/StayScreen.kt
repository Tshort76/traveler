package dev.tlong.traveler.ui.stay

import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import dev.tlong.traveler.R
import dev.tlong.traveler.ui.common.EarlierRow
import dev.tlong.traveler.ui.common.FilterList
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Checkbox
import dev.tlong.traveler.domain.Edits
import dev.tlong.traveler.model.USER_WONT_DO
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import dev.tlong.traveler.domain.TAGS
import dev.tlong.traveler.domain.categoryTag
import dev.tlong.traveler.domain.ActivityLength
import dev.tlong.traveler.domain.estimatedMinutes
import dev.tlong.traveler.model.Vocab
import dev.tlong.traveler.ui.common.weatherNeedLabel
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.Add
import dev.tlong.traveler.domain.nights
import dev.tlong.traveler.domain.DayPlanner
import dev.tlong.traveler.ui.day.DayTools
import dev.tlong.traveler.ui.common.DestinationHeader
import androidx.compose.foundation.layout.statusBarsPadding
import dev.tlong.traveler.ui.theme.PostcardInk
import dev.tlong.traveler.domain.arriveDate
import androidx.compose.material.icons.Icons
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import dev.tlong.traveler.ui.theme.LocalWorkColors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tlong.traveler.data.TripSession
import dev.tlong.traveler.domain.activity
import dev.tlong.traveler.domain.dates
import dev.tlong.traveler.domain.datesOf
import dev.tlong.traveler.domain.day
import dev.tlong.traveler.domain.departDate
import dev.tlong.traveler.domain.visitMinutes
import dev.tlong.traveler.domain.shortLabel
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.domain.toDate
import dev.tlong.traveler.domain.toTime
import dev.tlong.traveler.domain.weekdayShort
import dev.tlong.traveler.domain.zone
import dev.tlong.traveler.domain.weeks
import dev.tlong.traveler.domain.withNights
import dev.tlong.traveler.domain.workHoursOn
import dev.tlong.traveler.domain.WorkPlan
import dev.tlong.traveler.ui.common.modeEmoji
import dev.tlong.traveler.ui.common.modeLabel
import dev.tlong.traveler.model.Activity
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter
import dev.tlong.traveler.model.ItemStatus
import dev.tlong.traveler.model.modeIn
import androidx.compose.ui.graphics.Color
import dev.tlong.traveler.model.Slot
import dev.tlong.traveler.model.Stay
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.domain.isBooked
import dev.tlong.traveler.ui.Navigator
import dev.tlong.traveler.ui.activity.OverlayHost
import dev.tlong.traveler.ui.activity.Overlays
import dev.tlong.traveler.ui.activity.NewEntryRequest
import dev.tlong.traveler.ui.activity.PlaceRequest
import dev.tlong.traveler.ui.activity.ActivityTarget
import dev.tlong.traveler.ui.activity.rememberOverlays
import dev.tlong.traveler.ui.common.byRecommendation
import dev.tlong.traveler.ui.common.marked
import dev.tlong.traveler.ui.common.bookedColor
import dev.tlong.traveler.ui.common.SaveIndicator
import dev.tlong.traveler.ui.common.offerUndo
import dev.tlong.traveler.ui.common.SectionTitle
import dev.tlong.traveler.ui.common.factsLine
import dev.tlong.traveler.ui.common.rememberSession
import dev.tlong.traveler.ui.overview.BackButton
import dev.tlong.traveler.ui.overview.LoadingScaffold
import java.time.LocalDate
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StayScreen(tripId: String, stayId: String, initialTab: Int, navigator: Navigator) {
    val session = rememberSession(tripId).value ?: return LoadingScaffold(navigator)
    val trip by session.trip.collectAsStateWithLifecycle()
    val stay = trip.stay(stayId) ?: run { navigator.back(); return }
    StayContent(session, trip, stay, initialTab, navigator)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StayContent(session: TripSession, trip: Trip, stay: Stay, initialTab: Int, navigator: Navigator) {
    val saveState by session.saveState.collectAsStateWithLifecycle()
    val work by session.work.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val overlays = rememberOverlays()
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var tools by remember { mutableStateOf<Pair<LocalDate, String?>?>(null) }
    var editingNights by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pool = remember(trip, stay.id) { trip.activities.filter { it.stayId == stay.id } }
    // Select mode on the Activities tab: a long press starts it; leaving the tab or emptying the selection ends it.
    var picked by rememberSaveable { mutableStateOf(setOf<String>()) }
    var shown by remember { mutableStateOf(listOf<String>()) }
    val selection = picked.filterTo(mutableSetOf()) { id -> pool.any { it.id == id } }.takeIf { tab == 1 && it.isNotEmpty() }
    BackHandler(selection != null) { picked = emptySet() }
    fun bulk(label: String, message: String, f: (Trip, Set<String>) -> Trip) {
        val ids = selection ?: return
        picked = emptySet()
        if (session.edit(label) { f(it, ids) }) scope.launch { snackbar.offerUndo(session, message) }
    }

    Scaffold(
        topBar = {
            if (selection != null) TopAppBar(
                title = { Text("${selection.size} selected") },
                navigationIcon = { IconButton(onClick = { picked = emptySet() }) { Icon(Icons.Default.Close, "End selection") } },
                actions = {
                    TextButton(onClick = { picked = selection + shown }) { Text("All") }
                    val restore = pool.filter { it.id in selection }.all { it.isWontDo }
                    IconButton(onClick = {
                        if (restore) bulk("Restore ${selection.size}", "${selection.size} back in the running") { t, ids -> Edits.setUserStatus(t, ids, null) }
                        else bulk("Won't do ${selection.size}", "${selection.size} marked won't do") { t, ids -> Edits.setUserStatus(t, ids, USER_WONT_DO) }
                    }) { Text("👎", Modifier.semantics { contentDescription = if (restore) "Undo won't do" else "Won't do" }) }
                    IconButton(onClick = {
                        bulk("Delete ${selection.size}", "Deleted ${selection.size} ${if (selection.size == 1) "activity" else "activities"}") { t, ids -> Edits.deleteActivities(t, ids) }
                    }) { Icon(Icons.Default.Delete, "Delete") }
                },
            ) else if (tab == 0) Column(Modifier.statusBarsPadding()) {
                DestinationHeader(stay, stay.name.substringAfter(" · "), stay.name.substringBefore(" · ", ""),
                    navigator::back, label = "Itinerary") {
                    IconButton(onClick = {
                        val next = LocalDate.now(stay.zone).plusDays(1)
                        navigator.prep(trip.id, next.coerceIn(stay.arriveDate, stay.departDate))
                    }) { Text("🌙", style = MaterialTheme.typography.titleLarge) }
                    TextButton(onClick = { editingNights = true }) {
                        Text(nightsLabel(stay.nights), color = PostcardInk, maxLines = 1)
                    }
                }
                SaveIndicator(saveState, session::retrySave)
            } else TopAppBar(
                title = { Text(stay.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(navigator) },
                actions = { SaveIndicator(saveState, session::retrySave) },
            )
        },
        floatingActionButton = {
            if (tab == 1 && selection == null) FloatingActionButton(onClick = { overlays.newEntry = NewEntryRequest(stay.id, null, null) }) {
                Icon(Icons.Default.Add, "New entry")
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(tab == 0, onClick = { tab = 0 }, text = { Text("Itinerary") })
                Tab(tab == 1, onClick = { tab = 1 }, text = { Text("Activities (${pool.size})") })
            }
            when (tab) {
                0 -> ItineraryTab(trip, stay, work, onTools = { d, id -> tools = d to id }, onDay = { navigator.day(trip.id, it) }, onActivity = { overlays.detail = it })
                else -> PoolTab(trip, pool, overlays, selection, onShown = { shown = it }) { id -> picked = (selection ?: emptySet()).let { if (id in it) it - id else it + id } }
            }
        }
    }
    tools?.let { (date, id) -> DayTools(session, trip, date, id) { tools = null } }
    OverlayHost(session, trip, overlays, snackbar, onGoToDay = { navigator.day(trip.id, it) })
    if (editingNights) NightsDialog(trip, stay, onDismiss = { editingNights = false }) { nights, from ->
        editingNights = false
        if (session.edit("Change nights") { it.withNights(stay.id, nights, from)?.trip ?: it }) {
            scope.launch { snackbar.offerUndo(session, "${stay.name}: ${nightsLabel(nights)}") }
        }
    }
}

@Composable
private fun ItineraryTab(trip: Trip, stay: Stay, work: WorkPlan, onTools: (LocalDate, String?) -> Unit, onDay: (String) -> Unit, onActivity: (ActivityTarget) -> Unit) {
    // The stay's days, then the day it is left, which belongs to the next stay.
    val own = remember(trip, stay.id) { trip.datesOf(stay) }
    val leaving = stay.departDate.takeIf { it !in own && it in trip.dates() }
    val dates = own + listOfNotNull(leaving)
    val today = LocalDate.now(stay.zone)
    val weather = rememberStayWeather(stay, dates, today)
    // While the stay is under way its past days fold into one row, so the list opens at today.
    val past = if (today in dates) dates.filter { it < today } else emptyList()
    var showPast by rememberSaveable(stay.id) { mutableStateOf(false) }
    val groups = weeks(dates)
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        if (past.isNotEmpty()) item("past") {
            Box(Modifier.padding(horizontal = 16.dp)) {
                EarlierRow(past.size, "day", showPast) { showPast = !showPast }
            }
        }
        groups.forEachIndexed { w, week ->
            val shown = if (showPast) week else week.filter { it !in past }
            if (shown.isEmpty()) return@forEachIndexed
            if (groups.size > 1) item("w$w") {
                SectionTitle("Week ${w + 1} · ${week.first().shortLabel()} – ${week.last().shortLabel()}", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            items(shown, key = { it.toString() }) { d -> ItineraryDay(trip, stay, work, weather, d, d == today, leaving = d == leaving, onClick = { onDay(d.toString()) }, onActivity = onActivity, onTools = { onTools(d, it) }) }
        }
    }
}

@Composable
internal fun ItineraryDay(trip: Trip, stay: Stay, workPlan: WorkPlan, weather: StayWeather, date: LocalDate, isToday: Boolean, leaving: Boolean, onClick: () -> Unit, onActivity: (ActivityTarget) -> Unit, onTools: ((String?) -> Unit)? = null) {
    val rows = remember(trip, stay, date, leaving, workPlan) {
        val blocks = if (leaving) emptyList() else workPlan.blocksOn(date.toString(), workHoursOn(stay, date))
        workTimeline(itineraryRows(trip, stay, date, leaving), blocks)
    }
    val colors = MaterialTheme.colorScheme
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 66.dp)
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(date.dayOfMonth.toString(), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = colors.primary)
            Column(Modifier.weight(1f)) {
                Text(
                    if (isToday) "Today" else date.format(DateTimeFormatter.ofPattern("EEEE")),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                )
                Text(date.format(DateTimeFormatter.ofPattern("MMMM")), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            DayWeather(weather, date, stay.climate)
            Text("›", style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant)
        }
        val planner = remember(trip, date, workPlan) { lazy { DayPlanner(trip, date, workPlan) } }
        rows.forEachIndexed { i, row ->
            val suggestion = if (row.conflict && row.visitId != null && onTools != null) {
                remember(planner, row.visitId) { planner.value.moveTime(row.visitId) }
            } else null
            TimelineRow(row, i == 0, i == rows.lastIndex, suggestion, { onTools?.invoke(row.visitId) }) {
                if (row.activityId == null) onClick() else onActivity(ActivityTarget(row.activityId, row.visitId))
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
    }
}

internal enum class Ticket { NEEDED, BOOKED }

// An open visit takes precedence over a confirmed visit to the same activity.
internal fun Trip.activityTickets(): Map<String, Ticket> {
    val visits = days.flatMap { it.plan }.groupBy { it.activityId }
    val linked = commitments.associateBy { it.visitId }
    return buildMap {
        for (a in activities) {
            val plans = visits[a.id].orEmpty()
            if (plans.isEmpty()) {
                a.ticket(false, false, false)?.let { put(a.id, it) }
            }
            for (visit in plans) {
                val reservation = linked[visit.id]
                val ticket = a.ticket(reservation?.isBooked == true, reservation?.kind == "booking",
                    ItemStatus.of(visit.status) != ItemStatus.PROPOSED) ?: continue
                put(a.id, ticket)
                if (ticket == Ticket.NEEDED) break
            }
        }
    }
}

internal fun Activity.ticket(booked: Boolean, hasReservation: Boolean, inactive: Boolean): Ticket? = when {
    booking?.isOnSite == true || (booking == null && !hasReservation) -> null
    booked -> Ticket.BOOKED
    isWontDo || inactive -> null
    else -> Ticket.NEEDED
}

@Composable
private fun TicketBadge(ticket: Ticket) {
    Box(Modifier.padding(start = 4.dp).size(20.dp)) {
        Image(painterResource(R.drawable.ticket), null, Modifier.matchParentSize())
        if (ticket == Ticket.BOOKED) {
            Image(painterResource(R.drawable.ticket_check), null, Modifier.matchParentSize())
        }
    }
}

internal data class ItineraryRow(
    val time: String?,
    val glyph: String,
    val title: String,
    val flexibleLabel: String = "—",
    val activityId: String? = null,
    val end: String? = null,
    val minutes: Int? = null,
    val isWork: Boolean = false,
    val slot: Slot? = null,
    val band: WorkBand = WorkBand.NONE,
    val conflict: Boolean = false,
    val status: String? = null,
    val minute: Int = minuteOf(time) ?: 0,
    val visitId: String? = null,
    val ticket: Ticket? = null,
)

/** Order fixed events by local time. Flexible items keep their slot and never display a guessed time. */
internal fun itineraryRows(trip: Trip, stay: Stay, date: LocalDate, leaving: Boolean): List<ItineraryRow> {
    val key = date.toString()
    val plan = trip.day(key)?.plan.orEmpty().filter { !leaving || trip.activity(it.activityId)?.stayId == stay.id }
    val planned = plan.map { it.id }.toSet()
    val commitments = trip.commitments.filter { it.date == key }
    val linked = commitments.filter { it.visitId in planned }.associateBy { it.visitId }
    val rows = mutableListOf<ItineraryRow>()
    // A flight that departed the previous night belongs on the arrival day too.
    val arrivals = if (date == trip.datesOf(stay).firstOrNull()) trip.transfers.filter { it.to == stay.id && it.date < key } else emptyList()
    arrivals.forEach { t ->
        rows += ItineraryRow(t.arrive, modeEmoji(t.shownMode), "${modeLabel(t.shownMode)} from ${trip.stay(t.from)?.name ?: t.from}", "Travel")
    }
    val arrival = arrivals.mapNotNull { minuteOf(it.arrive) }.maxOrNull() ?: 0
    commitments.filter { it !in linked.values && (!leaving || it.stayId == stay.id) }.forEach { c ->
        val mode = if (c.kind == "booking") modeIn(c.title) else null
        val ticket = when {
            c.kind != "booking" || mode != null -> null
            c.isBooked -> Ticket.BOOKED
            else -> Ticket.NEEDED
        }
        val glyph = when (c.kind) {
            "work" -> "💻"
            "booking" -> mode?.let(::modeEmoji) ?: "📅"
            else -> "📅"
        }
        val title = marked(c.title, null, ticket = false, booked = c.isBooked && ticket == null)
        rows += ItineraryRow(c.start, glyph, title, ticket = ticket, end = c.end, isWork = c.kind == "work", minute = minuteOf(c.start) ?: arrival)
    }
    plan.forEach { item ->
        val a = trip.activity(item.activityId) ?: return@forEach
        val status = when (ItemStatus.of(item.status)) {
            ItemStatus.DONE -> "✓"
            ItemStatus.SKIPPED -> "×"
            else -> null
        }
        val slot = Slot.of(item.slot)
        val time = linked[item.id]?.start ?: item.time
        val reservation = linked[item.id]
        val booked = reservation?.isBooked == true
        val ticket = a.ticket(booked, reservation?.kind == "booking", item.status == ItemStatus.SKIPPED.key)
        val title = marked(a.name, null, ticket = false, booked = booked && ticket == null)
        rows += ItineraryRow(
            time, a.categoryTag ?: "•", title, slot.label, a.id, ticket = ticket, status = status, slot = slot,
            minute = minuteOf(time) ?: maxOf(arrival, slot.minute), visitId = item.id,
            minutes = item.visitMinutes(a, linked[item.id]), isWork = linked[item.id]?.kind == "work",
        )
    }
    trip.transfers.filter { it.date == key && (!leaving || it.from == stay.id) }.forEach { t ->
        rows += ItineraryRow(t.depart, modeEmoji(t.shownMode), "${modeLabel(t.shownMode)} to ${trip.stay(t.to)?.name ?: t.to}", "Travel")
    }
    return rows.sortedBy { it.minute }
}

@Composable
private fun TimelineRow(
    row: ItineraryRow, first: Boolean, last: Boolean, suggestion: String?, onMove: () -> Unit, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val work = LocalWorkColors.current
    val start = row.band == WorkBand.START
    val end = row.band == WorkBand.END
    val boundary = start || end
    val shaded = row.band != WorkBand.NONE
    val fixed = row.time != null && !boundary
    val accent = if (row.conflict) work.conflict else colors.primary
    Row(
        Modifier.fillMaxWidth()
            .then(if (boundary) Modifier.heightIn(min = 27.dp) else Modifier.clickable(onClick = onClick).heightIn(min = 48.dp))
            .drawBehind {
                val x = 94.dp.toPx()
                val at = Offset(x, center.y)
                if (shaded) {
                    drawLine(work.band, Offset(x, if (start) center.y else 0f), Offset(x, if (end) center.y else size.height), 18.dp.toPx())
                    if (boundary) drawCircle(work.band, 9.dp.toPx(), at)
                }
                drawLine(
                    if (shaded) colors.outline else colors.outlineVariant,
                    Offset(x, if (first) center.y else 0f), Offset(x, if (last) center.y else size.height), 1.5.dp.toPx(),
                )
                if (boundary) {
                    drawLine(colors.onSurfaceVariant, Offset(x - 4.dp.toPx(), center.y), Offset(x + 4.dp.toPx(), center.y), 1.5.dp.toPx())
                } else {
                    drawCircle(colors.surface, 5.5.dp.toPx(), at)
                    if (fixed) drawCircle(accent, 3.6.dp.toPx(), at)
                    else drawCircle(accent, 3.3.dp.toPx(), at, style = Stroke(1.5.dp.toPx()))
                }
            }.padding(horizontal = 4.dp).padding(end = 15.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.time ?: row.flexibleLabel, Modifier.width(72.dp), textAlign = TextAlign.End,
            style = if (fixed) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
            color = if (fixed) accent else colors.onSurfaceVariant,
        )
        Spacer(Modifier.width(36.dp))
        if (boundary) {
            if (start) Text("Work hours", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        } else {
            Text(row.glyph, Modifier.width(27.dp), fontSize = 15.sp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.title, Modifier.weight(1f, fill = false), fontSize = 15.sp, lineHeight = 19.sp)
                    row.ticket?.let { TicketBadge(it) }
                }
                if (suggestion != null) TextButton(onClick = onMove) { Text("Move to $suggestion →") }
            }
            row.end?.let { Text("until $it", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant) }
            row.status?.let { Text(it, Modifier.padding(start = 6.dp), color = colors.primary, fontWeight = FontWeight.Bold) }
        }
    }
}

internal fun minuteOf(time: String?) = time?.toTime()?.let { it.hour * 60 + it.minute }

private val Slot.minute get() = when (this) { Slot.MORNING -> 9 * 60; Slot.AFTERNOON -> 13 * 60; Slot.EVENING -> 18 * 60; Slot.ALLDAY -> 12 * 60 }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PoolTab(trip: Trip, pool: List<Activity>, overlays: Overlays, selection: Set<String>?, onShown: (List<String>) -> Unit, onPick: (String) -> Unit) {
    var standouts by rememberSaveable { mutableStateOf(false) }
    var toDo by rememberSaveable { mutableStateOf(false) }
    var outdoor by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var planned by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var tags by rememberSaveable { mutableStateOf(setOf<String>()) }
    var weather by rememberSaveable { mutableStateOf(setOf<String>()) }
    var length by rememberSaveable { mutableStateOf(ActivityLength.ANY) }
    var dayTrips by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(PoolOrder.TYPE) }
    val scheduled = remember(trip) { trip.days.flatMap { d -> d.plan.map { it.activityId to d.date } }.groupBy({ it.first }, { it.second }) }
    val tickets = remember(trip) { trip.activityTickets() }
    val done = remember(trip) { Edits.doneIds(trip) }
    val tagOptions = remember(pool) {
        pool.map { it.categoryTag.orEmpty() }.distinct().map { it to categoryLabel(it) }.sortedBy { it.second.substringAfter(" ") }
    }

    val list = pool.filter { a ->
        (!standouts || a.stars == 3) && (!toDo || a.id !in done) &&
            (outdoor == null || a.outdoor == outdoor) && (planned == null || (a.id in scheduled) == planned) &&
            (tags.isEmpty() || a.categoryTag.orEmpty() in tags) && length.matches(a) &&
            (!dayTrips || a.dayTrip) && a.weatherNeeds.containsAll(weather)
    }.sortedWith(compareBy<Activity> { it.isWontDo }.then(order.comparator).then(byRecommendation))
    // "All" in select mode takes what the filters show.
    SideEffect { onShown(list.map { it.id }) }
    val groups = if (order == PoolOrder.TYPE) {
        list.groupBy { it.categoryTag }.toList().sortedBy { it.first == null }
            .map { (tag, members) -> categoryLabel(tag.orEmpty()) to members }
    } else {
        listOf(null to list)
    }
    val active = tags.size + weather.size + listOf(
        standouts, toDo, outdoor != null, planned != null, length != ActivityLength.ANY, dayTrips,
    ).count { it }

    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            OrderMenu(order) { order = it }
            Spacer(Modifier.weight(1f))
            Text("${list.size}/${pool.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = { showFilters = true }, modifier = Modifier.semantics {
                contentDescription = if (active == 0) "Filters" else "Filters, $active active"
            }) {
                BadgedBox(badge = { if (active > 0) Badge { Text("$active") } }) {
                    Icon(FilterList, null)
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp)) {
            if (list.isEmpty()) item("empty") {
                Text(if (pool.isEmpty()) "No activities" else "Nothing matches", style = MaterialTheme.typography.bodyMedium)
            }
            groups.forEach { (title, members) ->
                title?.let { item("h-$it") { SectionTitle(it, Modifier.padding(top = 12.dp)) } }
                items(members, key = { it.id }) { a ->
                    val add = { overlays.place = PlaceRequest(a.id, null, null, null) }
                    PoolRow(a, scheduled[a.id].orEmpty(), trip.isBooked(a), a.id in done, tickets[a.id], showTag = title == null, picked = selection?.let { a.id in it },
                        onOpen = { if (selection != null) onPick(a.id) else overlays.detail = ActivityTarget(a.id) }, onPick = { onPick(a.id) }, onAdd = add)
                }
            }
        }
    }
    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Filters", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(enabled = active > 0, onClick = {
                    tags = emptySet()
                    weather = emptySet()
                    length = ActivityLength.ANY
                    dayTrips = false
                    standouts = false
                    toDo = false
                    outdoor = null
                    planned = null
                }) { Text("Clear") }
                TextButton(onClick = { showFilters = false }) { Text("Show ${list.size}") }
            }
            LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text("Duration", style = MaterialTheme.typography.labelMedium)
                    FilterChoices {
                        ActivityLength.entries.drop(1).forEach { option ->
                            FilterChip(length == option, onClick = {
                                length = if (length == option) ActivityLength.ANY else option
                            }, label = { Text(option.label) })
                        }
                        FilterChip(dayTrips, onClick = { dayTrips = !dayTrips }, label = { Text("Day trips") })
                    }
                }
                item {
                    FilterGroup("Weather needs", Vocab.weatherNeeds.map { it to weatherNeedLabel(it) }, weather) { weather = it }
                }
                if (tagOptions.isNotEmpty()) item {
                    FilterGroup("Type", tagOptions, tags) { tags = it }
                }
                item {
                    Text("Plans", style = MaterialTheme.typography.labelMedium)
                    FilterChoices {
                        FilterChip(standouts, onClick = { standouts = !standouts }, label = { Text("Standouts") })
                        FilterChip(toDo, onClick = { toDo = !toDo }, label = { Text("To do") })
                        FilterChip(planned == true, onClick = { planned = if (planned == true) null else true }, label = { Text("Planned") })
                        FilterChip(planned == false, onClick = { planned = if (planned == false) null else false }, label = { Text("Unplanned") })
                    }
                }
                item {
                    Text("Setting", style = MaterialTheme.typography.labelMedium)
                    FilterChoices {
                        FilterChip(outdoor == true, onClick = { outdoor = if (outdoor == true) null else true }, label = { Text("Outdoors") })
                        FilterChip(outdoor == false, onClick = { outdoor = if (outdoor == false) null else false }, label = { Text("Indoors") })
                    }
                }
            }
        }
    }
}

private fun categoryLabel(tag: String) = if (tag.isEmpty()) "Other" else TAGS[tag]?.let { "$tag $it" } ?: tag

private enum class PoolOrder(val label: String, val comparator: Comparator<Activity> = byRecommendation) {
    TYPE("By type"),
    BEST("Best first"),
    SHORTEST("Shortest", compareBy { it.estimatedMinutes ?: Int.MAX_VALUE }),
    LONGEST("Longest", compareByDescending { it.estimatedMinutes ?: Int.MIN_VALUE }),
}

/** The order as a menu, like the Bookings list's. */
@Composable
private fun OrderMenu(order: PoolOrder, onChange: (PoolOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, contentPadding = PaddingValues(start = 0.dp, end = 4.dp)) {
            Text(order.label)
            Icon(Icons.Default.ArrowDropDown, contentDescription = "Change order")
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            PoolOrder.entries.forEach { o ->
                DropdownMenuItem(
                    text = { Text(o.label) }, onClick = { onChange(o); open = false },
                    leadingIcon = { if (order == o) Icon(Icons.Default.Check, contentDescription = null) },
                )
            }
        }
    }
}


@Composable
private fun FilterGroup(title: String, options: List<Pair<String, String>>, selected: Set<String>, onChange: (Set<String>) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelMedium)
    FilterChoices {
        options.forEach { (key, label) ->
            FilterChip(key in selected, onClick = { onChange(if (key in selected) selected - key else selected + key) }, label = { Text(label) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterChoices(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PoolRow(a: Activity, plannedOn: List<String>, booked: Boolean, done: Boolean, ticket: Ticket?, showTag: Boolean, picked: Boolean?, onOpen: () -> Unit, onPick: () -> Unit, onAdd: () -> Unit) {
    // A list row, not a card: the details line says where it is planned, then the facts. One you won't do is dimmed.
    val planned = plannedOn.mapNotNull { it.toDate()?.let { d -> "${d.weekdayShort()} ${d.dayOfMonth}" } }
    val details = listOfNotNull(planned.takeIf { it.isNotEmpty() }?.let { "🗓️ " + it.joinToString(", ") }, a.factsLine().ifEmpty { null }, "Day trip".takeIf { a.dayTrip }, "Yours".takeIf { a.isCustom })
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).combinedClickable(onClick = onOpen, onLongClick = onPick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                val name = marked(a.name, a.stars, ticket = false, booked = booked && ticket == null, wontDo = a.isWontDo, done = done)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(listOfNotNull(a.categoryTag.takeIf { showTag }, name).joinToString("  "),
                        Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall,
                        color = if (a.isWontDo) muted else bookedColor(done || (booked && ticket == null)))
                    ticket?.let { TicketBadge(it) }
                }
                a.short?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (a.isWontDo) muted else Color.Unspecified) }
                if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // In select mode the add button gives way to the row's checkbox.
            if (picked != null) Checkbox(picked, onCheckedChange = { onPick() })
            else if (plannedOn.isEmpty()) IconButton(onClick = onAdd, modifier = Modifier.semantics { contentDescription = "Add ${a.name} to a day" }) {
                Icon(Icons.Default.Add, null)
            }
        }
        HorizontalDivider()
    }
}

