package dev.tlong.traveler.domain

import dev.tlong.traveler.model.ItemStatus
import dev.tlong.traveler.model.LodgingOption
import dev.tlong.traveler.model.Price
import dev.tlong.traveler.model.Trip
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal data class Expense(val key: String, val title: String, val date: String?, val price: Price?, val committed: Boolean)

internal data class Spending(val currency: String, val estimated: Price, val committed: Price, val paid: Double)

/** A linked visit and its reservation represent a single expense. Include door prices even though
 * they don't need booking. Skipping a visit doesn't release a confirmed reservation. */
internal fun Trip.expenses(bookings: List<Bookable>): List<Expense> {
    val result = bookings.filterNot { it.omittedFromPlan }.map {
        Expense(it.key, it.title, it.date, it.price, it.booked)
    }.toMutableList()
    val included = result.mapTo(mutableSetOf()) { it.key }
    for (day in days) for (visit in day.plan) {
        val key = "visit:${visit.id}"
        if (key in included || visit.status == ItemStatus.SKIPPED.key) continue
        val activity = activity(visit.activityId) ?: continue
        val cost = activity.booking?.price ?: continue
        result += Expense(key, activity.name, day.date, cost.total(travelers = travelers ?: 1), false)
    }
    for (leg in transfers) {
        val key = "transfer:${leg.id}"
        val price = leg.booking?.price ?: continue
        if (key !in included) result += Expense(key, "${stay(leg.from)?.name ?: leg.from} → ${stay(leg.to)?.name ?: leg.to}",
            leg.date, price.total(travelers = travelers ?: 1), false)
    }
    return result.sortedBy { it.date ?: "9999" }
}

internal val Bookable.omittedFromPlan get() = !booked && visit?.status == ItemStatus.SKIPPED.key

/** Payments are explicitly recorded. A confirmation alone says nothing about payment. */
internal fun List<Expense>.spending(payments: Map<String, Price>): List<Spending> {
    val prices = mapNotNull { it.price }
    val committed = filter { it.committed }.mapNotNull { it.price }
    // Removing a visit from the itinerary does not refund its deposit.
    val paid = payments.values.toList()
    fun Price.code() = currency ?: "USD"
    return (prices + paid).map { it.code() }.distinct().sorted().map { code ->
        fun sum(values: List<Price>): Price {
            val matching = values.filter { it.code() == code }
            return Price(matching.sumOf { it.amount }, matching.sumOf { it.max ?: it.amount }, code)
        }
        Spending(code, sum(prices), sum(committed), sum(paid).amount)
    }
}

internal fun Trip.countdown(today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, start)
    return when {
        days > 1 -> "$days days to go"
        days == 1L -> "Tomorrow"
        days == 0L -> "Leaves today"
        today <= end -> "Day ${1 - days}"
        else -> "Trip ended"
    }
}

/** Fees entered here are for the entire stay and in the same currency as the quote. */
internal fun LodgingOption.stayTotal(nights: Int, travelers: Int, fees: Double): Price? {
    val base = price?.total(nights, travelers) ?: return null
    return base.copy(amount = base.amount + fees, max = base.max?.plus(fees))
}
