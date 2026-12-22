package com.gridtype.keyboard

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/** Something that temporarily covers the 3x3 input field. */
enum class KeyboardPanel { LANGUAGES, CLIPBOARD }

data class LanguageRow(val layoutName: String, val hue: Float, val isCurrent: Boolean)

/** Languages in the order set in settings, which never changes with use. */
fun loadLanguageRows(context: Context): List<LanguageRow> {
    val prefs = context.getSharedPreferences("gridtype_settings", Context.MODE_PRIVATE)
    val active = prefs.getString("active_layout", "English") ?: "English"
    return getLayoutsList(context).mapIndexed { index, name ->
        LanguageRow(name, readHue(context, name) ?: defaultHue(index), name == active)
    }
}

/** A layout may set its own "hue" (0-359). */
private fun readHue(context: Context, layoutName: String): Float? = try {
    val json = JSONObject(File(context.filesDir, "layouts/$layoutName.json").readText())
    if (json.has("hue")) json.getDouble("hue").toFloat() else null
} catch (e: Exception) {
    null
}

/** The mockup's green, blue and red first, then hues spread around the wheel. */
internal fun defaultHue(index: Int): Float =
    listOf(145f, 235f, 15f).getOrElse(index) { (145f + it * 137.5f) % 360f }

/**
 * The picker row under a finger, or null outside the 3x3 input field.
 * [x] and [y] are fractions of the whole 4x4 grid.
 */
internal fun pickerRowAt(x: Float, y: Float, rowCount: Int): Int? {
    if (rowCount == 0 || x < 0.25f || x >= 1f || y < 0f || y >= 0.75f) return null
    return (y / 0.75f * rowCount).toInt().coerceAtMost(rowCount - 1)
}

/** A color by perceived lightness (0-1), colorfulness and hue in degrees, as in the design mockup. */
private fun oklch(lightness: Float, chroma: Float, hue: Float): Color {
    val radians = Math.toRadians(hue.toDouble())
    return Color(
        red = lightness,
        green = chroma * cos(radians).toFloat(),
        blue = chroma * sin(radians).toFloat(),
        alpha = 1f,
        colorSpace = ColorSpaces.Oklab
    )
}

/** One row per language, each in that language's own colors. */
@Composable
fun LanguagePicker(
    rows: List<LanguageRow>,
    hoveredRow: Int?,
    onPick: (LanguageRow) -> Unit,
    modifier: Modifier = Modifier
) {
    // No gaps between the touch targets, so rows sit exactly where pickerRowAt expects them
    Column(modifier = modifier.background(Color(0xFF16161D))) {
        rows.forEachIndexed { index, row ->
            val accent = oklch(0.84f, 0.21f, row.hue)
            val isHighlighted = hoveredRow == index || (hoveredRow == null && row.isCurrent)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable { onPick(row) }
                    .padding(3.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isHighlighted) oklch(0.31f, 0.06f, row.hue) else oklch(0.26f, 0.025f, row.hue))
                    .border(2.dp, if (isHighlighted) accent else oklch(0.38f, 0.03f, row.hue), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = row.layoutName,
                    color = accent,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Recently copied texts; tap one to type it. */
@Composable
fun ClipboardPanel(
    clips: List<Clip>,
    isPrivateField: Boolean,
    onPick: (Clip) -> Unit,
    modifier: Modifier = Modifier
) {
    val message = when {
        isPrivateField -> "Clipboard history is hidden in private fields"
        clips.isEmpty() -> "Nothing copied yet"
        else -> null
    }
    if (message != null) {
        Box(modifier = modifier.background(Color(0xFF16161D)), contentAlignment = Alignment.Center) {
            Text(
                text = message,
                color = Color(0xFF9E9EAF),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(16.dp)
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier
            .background(Color(0xFF16161D))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(clips) { clip ->
            Text(
                text = if (clip.isSensitive) "••••••••" else clip.text.take(200).trim(),
                color = Color.White,
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF2E2F3E))
                    .clickable { onPick(clip) }
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            )
        }
    }
}
