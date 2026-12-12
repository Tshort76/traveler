package dev.tlong.traveler.domain

import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.model.LodgingOption
import dev.tlong.traveler.model.Price
import dev.tlong.traveler.model.UNIT_NIGHT
import dev.tlong.traveler.model.UNIT_PERSON
import org.junit.Assert.*
import org.junit.Test

class TripBudgetTest {
    private val trip = Fixtures.trip("demo.trip.json")

    @Test fun departureChangesToDayCountOnTrip() {
        assertEquals("2 days to go", trip.countdown(trip.start.minusDays(2)))
        assertEquals("Tomorrow", trip.countdown(trip.start.minusDays(1)))
        assertEquals("Leaves today", trip.countdown(trip.start))
        assertEquals("Day 2", trip.countdown(trip.start.plusDays(1)))
        assertEquals("Trip ended", trip.countdown(trip.end.plusDays(1)))
    }

    @Test fun wholeStayFeesAreAddedOnlyOnceToBothEndsOfAnEstimate() {
        val quote = LodgingOption("Loft", price = Price(80.0, 90.0, "USD", unit = UNIT_NIGHT))
        assertEquals(Price(260.0, 290.0, "USD"), quote.stayTotal(3, 2, 20.0))
        val shared = quote.copy(price = Price(120.0, unit = UNIT_PERSON))
        assertEquals(Price(260.0), shared.stayTotal(3, 2, 20.0))
        val flat = quote.copy(price = Price(250.0))
        assertEquals(Price(270.0), flat.stayTotal(3, 2, 20.0))
        assertNull(quote.copy(price = null).stayTotal(3, 2, 20.0))
    }

    @Test fun aBookingIsNotAPaymentAndDepositsKeepTheirCurrency() {
        val expenses = listOf(
            Expense("a", "Hotel", null, Price(90.0, 110.0), true),
            Expense("b", "Flight", null, Price(210.0, currency = "USD"), false),
            Expense("c", "Taxi", null, null, true),
        )
        assertEquals(0.0, expenses.spending(emptyMap()).single().paid, 0.0)
        val totals = expenses.spending(mapOf("a" to Price(20.0), "c" to Price(70.0, currency = "EUR")))
        assertEquals(Spending("USD", Price(300.0, 320.0, "USD"), Price(90.0, 110.0, "USD"), 20.0), totals.single { it.currency == "USD" })
        assertEquals(70.0, totals.single { it.currency == "EUR" }.paid, 0.0)
        val canceled = emptyList<Expense>().spending(mapOf("old" to Price(20.0))).single()
        assertEquals(20.0, canceled.paid, 0.0)
        assertEquals(0.0, canceled.committed.amount, 0.0)
    }

    @Test fun bookedVisitsCountOnceAndDoorPricesAlsoContribute() {
        val demo = Fixtures.iguazu.normalized()
        val tripWithDoor = Edits.setNeedsReservation(demo, "garganta-del-diablo", needed = false)
        val costs = tripWithDoor.expenses(tripWithDoor.bookables().filterNot { it.unplanned })
        assertNotNull(costs.single { it.key == "visit:v-garganta-del-diablo" }.price)
        assertTrue(costs.single { it.key == "visit:v-gran-aventura" }.committed)
        assertEquals(costs.size, costs.map { it.key }.distinct().size)
    }
}
