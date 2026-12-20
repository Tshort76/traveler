package dev.tlong.traveler.ui.activity

import dev.tlong.traveler.domain.visit
import dev.tlong.traveler.domain.reservation
import dev.tlong.traveler.domain.Span
import dev.tlong.traveler.domain.dates
import dev.tlong.traveler.domain.datesOf
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.tlong.traveler.data.TripSession
import dev.tlong.traveler.domain.isBooked
import dev.tlong.traveler.domain.Edits
import dev.tlong.traveler.domain.activity
import dev.tlong.traveler.domain.label
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.domain.toDate
import dev.tlong.traveler.model.Slot
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.ui.common.offerUndo
import kotlinx.coroutines.launch

data class PlaceRequest(val activityId: String, val move: Edits.ItemRef?, val initialDate: String?, val initialSlot: Slot?, val initialTime: String? = null)

data class ActivityTarget(val activityId: String, val visitId: String? = null, val drawn: Span? = null)

data class BookingRequest(val activityId: String, val visitId: String?)

data class NewEntryRequest(val stayId: String, val date: String?, val slot: Slot?)

/** Which sheet or dialog is open over a stay or day screen. */
@Stable
class Overlays {
    var detail by mutableStateOf<ActivityTarget?>(null)
    var place by mutableStateOf<PlaceRequest?>(null)
    var editing by mutableStateOf<String?>(null)
    var newEntry by mutableStateOf<NewEntryRequest?>(null)
    var booking by mutableStateOf<BookingRequest?>(null)
}

@Composable
fun rememberOverlays() = remember { Overlays() }

fun dayName(date: String) = date.toDate()?.label() ?: date

@Composable
fun OverlayHost(
    session: TripSession,
    trip: Trip,
    overlays: Overlays,
    snackbar: SnackbarHostState,
    onGoToDay: ((String) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    fun undoable(message: String) = scope.launch { snackbar.offerUndo(session, message) }

    fun unschedule(ref: Edits.ItemRef) {
        overlays.detail = null
        if (session.edit("Unschedule") { Edits.remove(it, ref) }) undoable("Activity unscheduled")
    }

    overlays.detail?.let { target ->
        ActivitySheet(
            session, trip, target,
            onDismiss = { overlays.detail = null },
            onGoToDay = onGoToDay?.let { go -> { date -> overlays.detail = null; go(date) } },
            onUnschedule = ::unschedule,
            onPlace = { a, visit ->
                overlays.place = PlaceRequest(a.id, visit?.let { Edits.ItemRef(it.date, it.item.id) }, visit?.date,
                    visit?.let { Slot.of(it.item.slot) }, visit?.item?.time)
            },
            onEdit = { a -> overlays.editing = a.id },
            onDeleted = { a ->
                overlays.detail = null
                if (session.edit("Delete ${a.name}") { Edits.deleteActivity(it, a.id) }) undoable("Deleted “${a.name}”")
            },
            onMessage = { m -> scope.launch { snackbar.showSnackbar(m) } },
            onBook = { a, visit -> overlays.booking = BookingRequest(a.id, visit?.item?.id) },
        )
    }

    overlays.booking?.let { req ->
        val a = trip.activity(req.activityId) ?: return@let
        val visit = req.visitId?.let(trip::visit)
        val existing = req.visitId?.let(trip::reservation)
        val dates = (trip.stay(a.stayId)?.let { trip.datesOf(it) } ?: trip.dates()).map { it.toString() }
        val initial = visit?.date ?: dates.firstOrNull() ?: trip.startDate
        BookingDialog(
            (dates + initial).distinct().sorted(), initial, existing, visit = visit?.item, suggestions = trip.activities.filter { it.stayId == a.stayId }, initialLinked = a, travelers = trip.travelers ?: 1,
            onDismiss = { overlays.booking = null },
            onDelete = existing?.let { c -> {
                overlays.booking = null
                overlays.detail = null
                if (session.edit("Delete booking") { Edits.deleteBooking(it, c.id) }) undoable("Deleted “${c.title}”")
            } },
        ) { b ->
            overlays.booking = null
            overlays.detail = null
            if (saveBooking(session, existing, b)) undoable("Booked “${b.title}” on ${dayName(b.date)}")
        }
    }

    overlays.place?.let { req ->
        val a = trip.activity(req.activityId) ?: return@let
        PlaceSheet(
            trip, a, req, session.work.value,
            onDismiss = { overlays.place = null },
            onRemove = {
                overlays.place = null
                req.move?.let(::unschedule)
            },
        ) { dates, slot, time, duration, following ->
            overlays.place = null
            overlays.detail = null
            val changed = session.edit("Schedule ${a.name}") {
                Edits.schedule(it, a.id, dates, slot, time, duration, req.move, following)
            }
            if (changed) undoable("Scheduled “${a.name}”" + if (dates.size == 1) " on ${dayName(dates.first())}" else " on ${dates.size} days")
        }
    }

    overlays.editing?.let { id ->
        val a = trip.activity(id) ?: return@let
        EditActivityDialog(a, trip.isBooked(a), onDismiss = { overlays.editing = null }) { updated, reserve ->
            overlays.editing = null
            if (session.edit("Edit ${a.name}") { t ->
                    val edited = Edits.updateActivity(t, id) { updated }
                    if (reserve == null) edited else Edits.setNeedsReservation(edited, id, reserve)
                }) undoable("Saved your changes to “${updated.name}”")
        }
    }

    overlays.newEntry?.let { req ->
        val where = listOfNotNull(trip.stay(req.stayId)?.name, req.date?.let { dayName(it) }, req.slot?.label?.lowercase()).joinToString(" · ")
        NewEntryDialog(where, onDismiss = { overlays.newEntry = null }) { name, note, place, tag ->
            overlays.newEntry = null
            val changed = session.edit("Add $name") { t ->
                val (withEntry, id) = Edits.addCustom(t, req.stayId, name, note, place, tag)
                if (req.date != null) Edits.place(withEntry, id, req.date, req.slot ?: Slot.ALLDAY) else withEntry
            }
            if (changed) undoable("Added “$name”" + (req.date?.let { " to ${dayName(it)}" } ?: " to the activities"))
        }
    }
}
