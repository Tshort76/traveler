package dev.tlong.traveler.ui

import androidx.compose.runtime.Composable
import java.time.LocalDate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.navigation.NavDestination.Companion.hasRoute
import dev.tlong.traveler.ui.checklist.ChecklistScreen
import dev.tlong.traveler.ui.overview.NotesScreen
import dev.tlong.traveler.ui.checklist.TemplateScreen
import dev.tlong.traveler.ui.checklist.TemplatesScreen
import dev.tlong.traveler.ui.bookings.BookingsScreen
import dev.tlong.traveler.ui.common.LocalContainer
import dev.tlong.traveler.ui.day.DayScreen
import dev.tlong.traveler.ui.history.HistoryScreen
import dev.tlong.traveler.ui.importer.ImportScreen
import dev.tlong.traveler.ui.overview.OverviewScreen
import dev.tlong.traveler.ui.settings.SettingsScreen
import dev.tlong.traveler.ui.settings.AssistantGuideScreen
import dev.tlong.traveler.ui.stay.StayScreen
import dev.tlong.traveler.ui.trips.TripsScreen
import kotlinx.serialization.Serializable

@Serializable data object TripsRoute
@Serializable data class OverviewRoute(val tripId: String, val tab: Int = 0)
@Serializable data class StayRoute(val tripId: String, val stayId: String, val tab: Int = 0)
@Serializable data class PrepRoute(val tripId: String, val date: String)
@Serializable data class DayRoute(val tripId: String, val date: String, val fromTimeline: Boolean = false)
@Serializable data object ImportRoute
@Serializable data class HistoryRoute(val tripId: String)
@Serializable data class BookingsRoute(val tripId: String, val date: String? = null)
@Serializable data class EventsRoute(val tripId: String, val stayId: String? = null)
@Serializable data object SettingsRoute
@Serializable data class ChecklistRoute(val tripId: String, val tab: Int = 0)
@Serializable data class NotesRoute(val tripId: String)
@Serializable data object TemplatesRoute
@Serializable data object AssistantGuideRoute
@Serializable data class TemplateRoute(val id: String)

/** Navigation callbacks the screens share, so none of them holds the controller. */
class Navigator(private val nav: NavHostController) {
    fun back() {
        if (nav.previousBackStackEntry != null) nav.popBackStack() else trips()
    }
    /** Return directly to the trips list or expanded timeline. Other days lead up to their stay. */
    fun backFromDay(tripId: String, stayId: String?) {
        if (nav.currentBackStackEntry?.toRoute<DayRoute>()?.fromTimeline == true) return back()
        val under = nav.previousBackStackEntry
        if (stayId == null || under?.destination?.hasRoute<StayRoute>() == true && under.toRoute<StayRoute>().stayId == stayId) return back()
        if (under?.destination?.hasRoute<TripsRoute>() == true) return back()
        nav.navigate(OverviewRoute(tripId)) { popUpTo<TripsRoute>() }
        nav.navigate(StayRoute(tripId, stayId))
    }
    fun trips() = nav.navigate(TripsRoute) { popUpTo(nav.graph.id) { inclusive = true } }
    fun overview(tripId: String, replaceStack: Boolean = false) = nav.navigate(OverviewRoute(tripId)) {
        if (replaceStack) popUpTo(TripsRoute)
    }
    /** The trip page on its Calendar tab, in place of the trip page already on the stack. */
    fun tripCalendar(tripId: String) = nav.navigate(OverviewRoute(tripId, tab = 2)) {
        popUpTo<OverviewRoute> { inclusive = true }
    }
    fun stay(tripId: String, stayId: String, tab: Int = 0) = nav.navigate(StayRoute(tripId, stayId, tab))
    fun prep(tripId: String, date: LocalDate) = nav.navigate(PrepRoute(tripId, date.toString()))
    fun day(tripId: String, date: String, replace: Boolean = false, fromTimeline: Boolean = false) {
        val timeline = fromTimeline || (replace && nav.currentBackStackEntry?.toRoute<DayRoute>()?.fromTimeline == true)
        nav.navigate(DayRoute(tripId, date, timeline)) {
            if (replace) nav.currentBackStackEntry?.destination?.id?.let { popUpTo(it) { inclusive = true } }
        }
    }
    fun history(tripId: String) = nav.navigate(HistoryRoute(tripId))
    fun bookings(tripId: String, date: String) = nav.navigate(BookingsRoute(tripId, date))
    fun events(tripId: String, stayId: String? = null) = nav.navigate(EventsRoute(tripId, stayId))
    fun settings() = nav.navigate(SettingsRoute)
    fun checklist(tripId: String, tab: Int = 0) = nav.navigate(ChecklistRoute(tripId, tab))
    fun notes(tripId: String) = nav.navigate(NotesRoute(tripId))
    fun templates() = nav.navigate(TemplatesRoute)
    fun assistantGuide() = nav.navigate(AssistantGuideRoute)
    fun template(id: String) = nav.navigate(TemplateRoute(id))
}

@Composable
fun TravelerNav() {
    val container = LocalContainer.current
    val nav = rememberNavController()
    val navigator = Navigator(nav)
    val pending by container.pendingImport.collectAsStateWithLifecycle()

    // Whatever screen is showing, an opened or shared file brings up its preview.
    LaunchedEffect(pending != null) {
        if (pending != null && nav.currentBackStackEntry?.destination?.route?.contains("ImportRoute") != true) nav.navigate(ImportRoute)
    }

    NavHost(nav, startDestination = TripsRoute) {
        composable<TripsRoute> { TripsScreen(navigator) }
        composable<OverviewRoute> { val r = it.toRoute<OverviewRoute>(); OverviewScreen(r.tripId, navigator, r.tab) }
        composable<StayRoute> { val r = it.toRoute<StayRoute>(); StayScreen(r.tripId, r.stayId, r.tab, navigator) }
        composable<PrepRoute> {
            val r = it.toRoute<PrepRoute>()
            dev.tlong.traveler.ui.day.PrepScreen(r.tripId, LocalDate.parse(r.date), navigator)
        }
        composable<DayRoute> { val r = it.toRoute<DayRoute>(); DayScreen(r.tripId, r.date, navigator) }
        composable<ImportRoute> { ImportScreen(navigator) }
        composable<BookingsRoute> { val r = it.toRoute<BookingsRoute>(); BookingsScreen(r.tripId, r.date, navigator) }
        composable<EventsRoute> { val r = it.toRoute<EventsRoute>(); BookingsScreen(r.tripId, null, navigator, r.stayId, events = true) }
        composable<HistoryRoute> { HistoryScreen(it.toRoute<HistoryRoute>().tripId, navigator) }
        composable<SettingsRoute> { SettingsScreen(navigator) }
        composable<ChecklistRoute> { val r = it.toRoute<ChecklistRoute>(); ChecklistScreen(r.tripId, r.tab, navigator) }
        composable<NotesRoute> { NotesScreen(it.toRoute<NotesRoute>().tripId, navigator) }
        composable<TemplatesRoute> { TemplatesScreen(navigator) }
        composable<AssistantGuideRoute> { AssistantGuideScreen(navigator) }
        composable<TemplateRoute> { TemplateScreen(it.toRoute<TemplateRoute>().id, navigator) }
    }
}
