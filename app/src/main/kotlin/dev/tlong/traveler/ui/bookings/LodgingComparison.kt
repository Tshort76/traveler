package dev.tlong.traveler.ui.bookings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.tlong.traveler.domain.*
import dev.tlong.traveler.model.*
import dev.tlong.traveler.ui.common.DestinationHeader
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class LodgingChoice(val option: LodgingOption, val total: Price?, val cancellation: String?)

@Serializable
private data class Terms(val fees: Double = 0.0, val cancelBy: String = "", val policy: String = "") {
    val cancellation: String? get() = listOfNotNull(
        cancelBy.takeIf { it.isNotBlank() }?.let { "Cancel by $it" }, policy.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifEmpty { null }
}

@Composable
internal fun LodgingComparison(
    trip: Trip, stay: Stay, close: () -> Unit, onLink: (String) -> Unit, onBooked: (LodgingChoice) -> Unit,
) {
    val lodging = stay.lodging ?: return
    val prefs = planningPrefs(trip.id)
    val favoritesKey = "favorites_${stay.id}"
    var favorites by remember(favoritesKey) { mutableStateOf(prefs.getStringSet(favoritesKey, null).orEmpty()) }
    var onlySaved by rememberSaveable { mutableStateOf(false) }
    var totals by rememberSaveable { mutableStateOf(true) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val places = remember(trip, stay) {
        trip.days.flatMap { day -> day.plan.filter { it.status != ItemStatus.SKIPPED.key }.mapNotNull { trip.activity(it.activityId) } }
            .filter { it.stayId == stay.id && it.place != null }.distinctBy { it.id }
    }
    PlanningPage(null, close) {
        DestinationHeader(stay, stay.name, "${stay.arriveDate.shortLabel()} – ${stay.departDate.shortLabel()} · ${stay.nights} night${if (stay.nights == 1) "" else "s"}", close, label = "Compare stays")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(totals, onClick = { totals = true }, label = { Text("${stay.nights}-night total") })
            FilterChip(!totals, onClick = { totals = false }, label = { Text("Per night") })
            FilterChip(onlySaved, onClick = { onlySaved = !onlySaved }, label = { Text("★ Saved") })
        }
        val shown = lodging.options.filter { !onlySaved || it.identity() in favorites }
        LazyColumn(contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 32.dp)) {
            item {
                Text(listOfNotNull("Estimates include entered fees", lodging.searched?.toDate()?.shortLabel()).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = muted)
            }
            if (shown.isEmpty()) item { Text("No saved stays.", modifier = Modifier.padding(vertical = 16.dp)) }
            items(shown) { option ->
                val id = option.identity()
                // Dates and quote currency scope researched fees. Never silently reapply them to a new stay.
                val key = "quote_${stay.id}_${stay.arrive}_${stay.depart}_${option.price?.currency}_$id"
                var terms by remember(key) {
                    mutableStateOf(runCatching { Json.decodeFromString<Terms>(prefs.getString(key, null) ?: "{}") }.getOrDefault(Terms()))
                }
                val total = option.stayTotal(stay.nights, trip.travelers ?: 1, terms.fees)
                val price = if (totals || stay.nights < 1) total else total?.copy(
                    amount = total.amount / stay.nights, max = total.max?.div(stay.nights),
                )
                val saved = id in favorites
                val expanded = open == id
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { open = if (expanded) null else id }.heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(option.name, style = MaterialTheme.typography.titleMedium)
                            option.area?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
                        }
                        Text(price?.label() ?: "—", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = {
                            favorites = if (saved) favorites - id else favorites + id
                            prefs.edit().putStringSet(favoritesKey, favorites).apply()
                        }) { Text(if (saved) "★" else "☆", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary) }
                    }
                    val features = listOfNotNull(option.pro, option.con).joinToString(" · ")
                    if (features.isNotBlank()) Text(features, style = MaterialTheme.typography.bodyMedium)
                    option.rating?.let { Text(it.label(expanded), color = muted, style = MaterialTheme.typography.bodySmall) }
                    terms.cancellation?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                    if (expanded) {
                        var edit by remember { mutableStateOf(false) }
                        val description = listOfNotNull(option.type?.replaceFirstChar { it.uppercase() }, option.room,
                            option.price?.rateLabel() ?: option.price?.label(), option.price?.note,
                            terms.fees.takeIf { it > 0 }?.let { "Fees ${money(it, option.price?.currency)}" })
                        if (description.isNotEmpty()) Text(description.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted)
                        TextButton(onClick = { edit = true }) { Text("Fees & cancellation") }
                        val origin = MapsLinks.query(null, option.name, listOfNotNull(option.area, stay.name).joinToString(", "))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            option.url?.let { url -> OutlinedButton(onClick = { onLink(url) }) { Text("Open ↗") } }
                            OutlinedButton(onClick = { onLink(MapsLinks.open(null, origin, null)) }) { Text("Map ↗") }
                            Button(onClick = { onBooked(LodgingChoice(option, total, terms.cancellation)) }) { Text("Booked") }
                        }
                        if (places.isNotEmpty()) {
                            Text("Routes from here", style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.padding(top = 10.dp))
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                places.forEach { a ->
                                    TextButton(onClick = {
                                        val destination = MapsLinks.stop(a.place, a.name, stay.name)
                                        MapsLinks.route(origin, listOf(destination))?.let(onLink)
                                    }) { Text("${a.name} ↗") }
                                }
                            }
                        }
                        if (edit) TermsDialog(option, terms, onDismiss = { edit = false }) {
                            prefs.edit().putString(key, Json.encodeToString(it)).apply()
                            terms = it
                            edit = false
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

private fun LodgingOption.identity() = Json.encodeToString(listOf(name, room, area, url))

private fun Rating.label(full: Boolean): String {
    val score = "%.1f".format(score) + (outOf?.let { "/" + "%.0f".format(it) } ?: "")
    val count = reviews?.takeIf { full }?.let { " (" + "%,d".format(it) + ")" } ?: ""
    return "$score  $source$count"
}

@Composable
private fun TermsDialog(option: LodgingOption, initial: Terms, onDismiss: () -> Unit, save: (Terms) -> Unit) {
    var fees by remember { mutableStateOf(initial.fees.takeIf { it > 0 }?.toString().orEmpty()) }
    var date by remember { mutableStateOf(initial.cancelBy) }
    var notes by remember { mutableStateOf(initial.policy) }
    val amount = fees.trim().replace(',', '.').ifBlank { "0" }.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    val invalidDate = date.isNotBlank() && date.trim().toDate() == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(option.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                option.price?.let { price ->
                    OutlinedTextField(fees, { fees = it }, label = { Text("Extra fees · ${price.currency ?: "USD"}") },
                        placeholder = { Text("Entire stay") }, isError = amount == null, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                OutlinedTextField(date, { date = it }, label = { Text("Cancel by") }, singleLine = true,
                    placeholder = { Text("YYYY-MM-DD") }, isError = invalidDate)
                OutlinedTextField(notes, { notes = it }, label = { Text("Cancellation terms") }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(enabled = amount != null && !invalidDate, onClick = { save(Terms(amount ?: 0.0, date.trim(), notes.trim())) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
