package dev.tlong.traveler.ui.wallet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import dev.tlong.traveler.domain.Bookable
import java.io.File
import java.io.InputStream
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// A reservation retains its tickets when it moves, even if the itinerary is revised.
internal val Bookable.ticketKey get() = record?.let { "commitment:${it.id}" } ?: key

private fun hash(id: String) = MessageDigest.getInstance("SHA-256")
    .digest(id.toByteArray()).joinToString("") { "%02x".format(it) }

internal data class Ticket(val file: File) {
    val owner get() = file.name.substringBefore('_')
    val name get() = file.name.substringAfter('_').substringAfter('_')
    val pdf get() = file.extension == "pdf"
}

internal class TicketTooLarge : Exception()

/**
 * Durable private copies. The picker grant and original file are not needed after import.
 * The filename carries the link and label so a partial write cannot orphan an index entry.
 */
internal class TicketStore(root: File, tripId: String) {
    private val dir = File(File(root, "wallet"), hash(tripId))

    fun list() = dir.listFiles().orEmpty().filter { it.isFile && !it.isHidden }
        .sortedBy { it.lastModified() }.map(::Ticket)

    fun purge() {
        dir.deleteRecursively()
    }

    fun save(owner: String, label: String, pdf: Boolean, input: InputStream): Ticket {
        dir.mkdirs()
        val id = UUID.randomUUID()
        val temp = File(dir, ".$id")
        val base = label.substringAfterLast('/').substringBeforeLast('.').trim().take(36).ifBlank { "Ticket" }
        val name = if (pdf) "$base.pdf" else base.removeSuffix(".pdf")
        val ticket = Ticket(File(dir, "${hash(owner)}_${id}_$name"))
        try {
            temp.outputStream().use { out ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var bytes = 0
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    bytes += n
                    if (bytes > MAX_BYTES) throw TicketTooLarge()
                    out.write(buffer, 0, n)
                }
            }
            // Reject damaged, unsupported and password-protected documents before publishing.
            render(temp, pdf, 0, 128).bitmap.recycle()
            check(temp.renameTo(ticket.file))
            return ticket
        } finally {
            temp.delete()
        }
    }

    companion object {
        const val MAX_BYTES = 24 * 1024 * 1024
    }
}

internal data class Pass(val booking: Bookable?, val tickets: List<Ticket>)

/** Unmatched tickets stay accessible even after their booking disappears in a revision. */
internal fun walletPasses(bookings: List<Bookable>, tickets: List<Ticket>): List<Pass> {
    val groups = tickets.groupBy { it.owner }.toMutableMap()
    return buildList {
        for (booking in bookings) {
            if (!booking.booked && booking.ref.isNullOrBlank()) continue
            add(Pass(booking, groups.remove(hash(booking.ticketKey)).orEmpty()))
        }
        if (groups.isNotEmpty()) add(Pass(null, groups.values.flatten()))
    }
}

internal suspend fun purgeWallet(context: Context, tripId: String) {
    withContext(Dispatchers.IO) { runCatching { TicketStore(context.noBackupFilesDir, tripId).purge() } }
}

internal data class TicketPage(val bitmap: Bitmap, val count: Int)

/** Keep memory bounded by decoding just one page at a time. */
internal fun render(file: File, pdf: Boolean, index: Int, edge: Int = 2400): TicketPage {
    if (!pdf) {
        require(file.length() in 1..TicketStore.MAX_BYTES.toLong())
        val bytes = file.inputStream().channel.use { it.map(FileChannel.MapMode.READ_ONLY, 0, it.size()) }
        val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(bytes)) { decoder, info, _ ->
            val size = info.size
            val scale = edge.toDouble() / maxOf(size.width, size.height)
            if (scale < 1) decoder.setTargetSize((size.width * scale).toInt().coerceAtLeast(1), (size.height * scale).toInt().coerceAtLeast(1))
        }
        return TicketPage(image, 1)
    }
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { document ->
            document.openPage(index).use { page ->
                val scale = edge.toDouble() / maxOf(page.width, page.height)
                val bitmap = Bitmap.createBitmap(
                    (page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888,
                )
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return TicketPage(bitmap, document.pageCount)
            }
        }
    }
}
