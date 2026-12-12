package dev.tlong.traveler.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tlong.traveler.R
import dev.tlong.traveler.model.Stay
import dev.tlong.traveler.ui.theme.PostcardInk
import dev.tlong.traveler.ui.theme.PostcardShade

private fun illustration(stay: Stay?, title: String, dark: Boolean): Int {
    val place = listOfNotNull(stay?.name, stay?.region, title).joinToString(" ").lowercase()
    return when {
        "whale" in place || "ballena" in place -> if (dark) R.drawable.postcard_whale_night else R.drawable.postcard_whale
        listOf("beach", "coast", "madryn", "island", "puerto", "bay", "playa").any { it in place } ->
            if (dark) R.drawable.postcard_coast_night else R.drawable.postcard_coast
        listOf("mountain", "park", "patagonia", "lake", "valley", "andes", "glacier", "iguaz").any { it in place } ->
            if (dark) R.drawable.postcard_mountain_night else R.drawable.postcard_mountain
        else -> R.drawable.postcard_city
    }
}

@Composable
fun DestinationHeader(
    stay: Stay?, title: String, subtitle: String, onBack: () -> Unit,
    label: String = "", actions: @Composable RowScope.() -> Unit = {},
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    Box(Modifier.fillMaxWidth()) {
        Image(painterResource(illustration(stay, title, dark)), null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(0f, .35f))
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(PostcardShade)))
        CompositionLocalProvider(LocalContentColor provides PostcardInk) {
            Column(Modifier.fillMaxWidth().heightIn(min = 166.dp).padding(bottom = 54.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text(label.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    actions()
                }
                Text(title, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
