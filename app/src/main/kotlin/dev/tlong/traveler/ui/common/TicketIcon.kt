package dev.tlong.traveler.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.tlong.traveler.R

@Composable
internal fun TicketIcon(booked: Boolean = false, modifier: Modifier = Modifier) {
    Box(modifier.size(20.dp)) {
        Image(painterResource(R.drawable.ticket), null, Modifier.matchParentSize())
        if (booked) Image(painterResource(R.drawable.ticket_check), null, Modifier.matchParentSize())
    }
}

// Keep the original glyph in plain-text labels, but draw the same vector in compact rows and chips.
private val ticketGlyph = Regex("🎟️?|🎫")

@Composable
internal fun TicketText(
    text: String,
    modifier: Modifier = Modifier,
    booked: Boolean = false,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val glyph = ticketGlyph.find(text)
    if (glyph == null) {
        Text(text, modifier, color = color, style = style, maxLines = maxLines, overflow = overflow)
        return
    }
    val label = buildAnnotatedString {
        append(text.substring(0, glyph.range.first))
        appendInlineContent("ticket", glyph.value)
        append(text.substring(glyph.range.last + 1))
    }
    val icon = InlineTextContent(Placeholder(1.35.em, 1.35.em, PlaceholderVerticalAlign.TextCenter)) {
        TicketIcon(booked)
    }
    Text(label, modifier, color = color, style = style, maxLines = maxLines, overflow = overflow,
        inlineContent = mapOf("ticket" to icon))
}
