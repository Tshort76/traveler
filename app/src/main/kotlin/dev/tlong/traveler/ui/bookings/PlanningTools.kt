package dev.tlong.traveler.ui.bookings

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.tlong.traveler.domain.*
import dev.tlong.traveler.model.Price
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.ui.activity.dayName
import dev.tlong.traveler.ui.common.PriceField
import dev.tlong.traveler.ui.common.rememberPriceInput
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Composable
internal fun planningPrefs(tripId: String) = LocalContext.current.getSharedPreferences(dev.tlong.traveler.data.planningFile(tripId), Context.MODE_PRIVATE)

@Composable
internal fun PlanningPage(title: String?, close: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                if (title != null) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text(title, style = MaterialTheme.typography.titleLarge)
                }
                content()
            }
        }
    }
}

private enum class Report { OPEN, BUDGET }

@Composable
internal fun PlanningTools(
    trip: Trip, bookings: List<Bookable>, today: LocalDate,
    onDetails: (Bookable, LodgingChoice?) -> Unit, onLink: (String) -> Unit,
) {
    var report by rememberSaveable(trip.id) { mutableStateOf<Report?>(null) }
    val pending = remember(bookings) {
        bookings.filterNot { it.settled || it.omittedFromPlan }.sortedBy { it.bookBy ?: LocalDate.MAX }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { report = Report.OPEN }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text("${trip.countdown(today)} · ${pending.size} to book", modifier = Modifier.weight(1f))
        }
        TextButton(onClick = { report = Report.BUDGET }) { Text("Budget ›") }
    }
    when (report) {
        Report.OPEN -> PlanningPage("Still to book", { report = null }) {
            var expanded by rememberSaveable { mutableStateOf<String?>(null) }
            LazyColumn(contentPadding = PaddingValues(16.dp)) {
                if (pending.isEmpty()) item { Text("All bookings settled.") }
                items(pending, key = { it.key }) { b ->
                    BookableRow(
                        trip, b, today, expanded == b.key,
                        onToggle = { expanded = if (expanded == b.key) null else b.key },
                        onDetails = { choice -> report = null; onDetails(b, choice) },
                        onLink = onLink,
                    )
                    HorizontalDivider()
                }
            }
        }
        Report.BUDGET -> PlanningPage("Trip budget", { report = null }) {
            Budget(trip, bookings)
        }
        null -> Unit
    }
}

@Serializable
private data class Payment(val title: String, val price: Price)

@Composable
private fun Budget(trip: Trip, bookings: List<Bookable>) {
    val prefs = planningPrefs(trip.id)
    val expenses = remember(trip, bookings) { trip.expenses(bookings) }
    var payments by remember(trip.id) {
        mutableStateOf(runCatching {
            Json.decodeFromString<Map<String, Payment>>(prefs.getString("payments", null) ?: "{}")
        }.getOrDefault(emptyMap()))
    }
    val totals = remember(expenses, payments) { expenses.spending(payments.mapValues { it.value.price }) }
    val previous = remember(expenses, payments) {
        (payments - expenses.map { it.key }).map { (key, payment) ->
            Expense(key, payment.title, null, null, false)
        }
    }
    var editing by remember { mutableStateOf<Expense?>(null) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(contentPadding = PaddingValues(20.dp, 4.dp, 20.dp, 32.dp)) {
        items(totals) { t ->
            Text(t.currency, style = MaterialTheme.typography.labelLarge, color = muted, modifier = Modifier.padding(top = 12.dp))
            listOf("Estimated" to t.estimated, "Committed" to t.committed, "Paid" to Price(t.paid, currency = t.currency)).forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(label, Modifier.weight(1f))
                    Text(value.label(), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
        item {
            val missing = expenses.count { it.price == null }
            Text(
                if (expenses.isEmpty() && previous.isEmpty()) "No planned costs yet." else if (missing > 0) "$missing without a price · excluded from estimates" else "Payments",
                style = MaterialTheme.typography.labelLarge, color = muted, modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        items(expenses + previous, key = { it.key }) { expense ->
            Row(Modifier.fillMaxWidth().clickable { editing = expense }.heightIn(min = 60.dp).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(expense.title, style = MaterialTheme.typography.bodyLarge)
                    val detail = if (expense in previous) "Removed from plan" else listOfNotNull(
                        expense.date?.let(::dayName), expense.price?.label(), if (expense.committed) "Booked" else null,
                    ).joinToString(" · ")
                    if (detail.isNotBlank()) Text(detail,
                        style = MaterialTheme.typography.bodySmall, color = muted)
                }
                Text(payments[expense.key]?.price?.let { "${it.label()} paid" } ?: "Record ›",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            HorizontalDivider()
        }
    }
    editing?.let { expense ->
        PaymentDialog(expense, payments[expense.key]?.price, onDismiss = { editing = null }) { paid ->
            payments = if (paid == null) payments - expense.key else payments + (expense.key to Payment(expense.title, paid))
            prefs.edit().putString("payments", Json.encodeToString(payments)).apply()
            editing = null
        }
    }
}

@Composable
private fun PaymentDialog(expense: Expense, previous: Price?, onDismiss: () -> Unit, save: (Price?) -> Unit) {
    val field = rememberPriceInput(previous)
    LaunchedEffect(Unit) { if (previous == null) field.currency = expense.price?.currency ?: "USD" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(expense.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PriceField(field, "Paid to date")
                expense.price?.takeIf { it.max == null || it.max == it.amount }?.let { price ->
                    TextButton(onClick = { field.amount = price.amount.toString(); field.currency = price.currency ?: "USD" }) {
                        Text("Full amount · ${price.label()}")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { save(field.value) }, enabled = field.value?.amount?.isFinite() == true) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (previous != null) TextButton(onClick = { save(null) }) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
