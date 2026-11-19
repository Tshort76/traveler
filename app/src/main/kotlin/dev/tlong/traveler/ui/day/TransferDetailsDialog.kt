package dev.tlong.traveler.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.tlong.traveler.domain.label
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.domain.total
import dev.tlong.traveler.model.Transfer
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.ui.activity.dayName
import dev.tlong.traveler.ui.common.OpenInNew
import dev.tlong.traveler.ui.common.marked
import dev.tlong.traveler.ui.common.modeEmoji
import dev.tlong.traveler.ui.common.modeLabel

@Composable
internal fun TransferDetailsDialog(trip: Trip, leg: Transfer, onDismiss: () -> Unit, onLink: (String) -> Unit) {
    val from = leg.fromPlace?.let { it.name ?: it.query ?: it.address } ?: trip.stay(leg.from)?.name ?: leg.from
    val to = leg.toPlace?.let { it.name ?: it.query ?: it.address } ?: trip.stay(leg.to)?.name ?: leg.to
    val booking = leg.booking
    val planning = trip.planning.firstOrNull { it.id == "transfer:${leg.id}" }
    val notes = listOfNotNull(leg.details, booking?.how, planning?.notes, planning?.nextAction)
        .filter { it.isNotBlank() }.distinct()
    val status = when {
        booking?.isBooked == true -> null
        booking?.isOnSite == true -> "Pay on site"
        planning?.status == "resolved" -> "Resolved"
        booking?.status == "tentative" -> "Tentative"
        booking != null || leg.shownMode == "flight" || leg.shownMode == "train" -> "Booking needed"
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val name = "${modeEmoji(leg.shownMode)} ${modeLabel(leg.shownMode)}"
            Text(marked(name, null, false, booking?.isBooked == true))
        },
        text = {
            val style = MaterialTheme.typography.bodyMedium
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransferDetail("Departure", listOfNotNull(dayName(leg.date), leg.depart, from).joinToString(" · "))
                    TransferDetail("Arrival", listOfNotNull(leg.arrive, to).joinToString(" · "))
                    status?.let { Text(it, style = style) }
                    booking?.ref?.takeIf { it.isNotBlank() }?.let { TransferDetail("Confirmation", it) }
                    booking?.price?.let {
                        TransferDetail("Price", listOfNotNull(it.total(travelers = trip.travelers ?: 1).label(), it.note).joinToString(" · "))
                    }
                    planning?.fields?.forEach { (label, value) ->
                        if (value.isNotBlank()) TransferDetail(label, value)
                    }
                    notes.forEach { Text(it, style = style) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Done") } },
        dismissButton = booking?.url?.takeIf { it.isNotBlank() }?.let { url ->
            {
                TextButton(onClick = { onLink(url) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Booking link")
                        Icon(OpenInNew, null, Modifier.size(18.dp))
                    }
                }
            }
        },
    )
}

@Composable
private fun TransferDetail(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
