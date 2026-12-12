package dev.tlong.traveler.ui.wallet

import android.graphics.Bitmap
import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.domain.bookables
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TicketStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun offlineCopiesFollowReservationAndSurviveItsRemoval() {
        val trip = Fixtures.trip("demo.trip.json")
        val booking = trip.bookables().single { it.ref == "HS-20931" }
        val store = TicketStore(temp.root, trip.id)
        val png = ByteArrayOutputStream().apply {
            Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, this)
        }.toByteArray()
        val ticket = store.save(booking.ticketKey, "Boarding_pass.png", false, png.inputStream())
        val second = store.save(booking.ticketKey, "Boarding_pass.png", false, png.inputStream())
        val copies = TicketStore(temp.root, trip.id).list()
        assertEquals(setOf(ticket, second), copies.toSet())
        assertEquals("Boarding_pass", ticket.name)
        assertEquals(48, render(ticket.file, ticket.pdf, 0).bitmap.width)
        val moved = booking.copy(date = "2027-10-24")
        val passes = walletPasses(listOf(moved), copies)
        assertEquals(moved, passes.single().booking)
        assertEquals(copies, passes.single().tickets)
        assertEquals(listOf(Pass(null, copies)), walletPasses(emptyList(), copies))

        val other = TicketStore(temp.root, "another trip")
        assertTrue(other.list().isEmpty())
        other.purge()
        assertTrue(ticket.file.exists())
        store.purge()
        assertTrue(store.list().isEmpty())
    }

    @Test fun interruptedImportCleansUpPartialCopy() {
        val store = TicketStore(temp.root, "demo")
        val failed = object : InputStream() {
            override fun read(): Int = throw IOException()
        }
        val error = runCatching { store.save("trip", "ticket.pdf", true, failed) }.exceptionOrNull()
        assertTrue(error is IOException)
        assertTrue(temp.root.walk().none { it.isFile })
    }
}
