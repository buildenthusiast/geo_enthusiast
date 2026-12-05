package bg.geo.enthusiast.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import bg.geo.enthusiast.data.Prefs
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Същият стил като другите приложения на Build Enthusiast: графитен фон и златисти акценти.
 * В светлата тема (за слънце) цветовете са с висок контраст.
 */
private val light get() = Prefs.light
val Ink: Color get() = if (light) Color(0xFFFFFFFF) else Color(0xFF0E0F12)
val CardBg: Color get() = if (light) Color(0xFFF1F1F1) else Color(0xFF17191E)
val CardHi: Color get() = if (light) Color(0xFFE4E4E4) else Color(0xFF1F2228)
val Line: Color get() = if (light) Color(0xFFB0B0B0) else Color(0xFF2C2F36)
val Muted: Color get() = if (light) Color(0xFF333333) else Color(0xFFA3A6AD)
val Text0: Color get() = if (light) Color(0xFF000000) else Color(0xFFF2F2F3)
val Gold: Color get() = if (light) Color(0xFF7A4F00) else Color(0xFFF5B323)
val OnGold: Color get() = if (light) Color(0xFFFFFFFF) else Color(0xFF1A1300)
val GoldBg: Color get() = if (light) Color(0xFFFFF1CC) else Color(0xFF1F1A0E)
val GoldLine: Color get() = if (light) Color(0xFFB8860B) else Color(0xFF5C4612)
val Red: Color get() = if (light) Color(0xFFB00020) else Color(0xFFFF6B6B)
val RedBg: Color get() = if (light) Color(0xFFFDE4E8) else Color(0xFF2A1416)
val RedLine: Color get() = if (light) Color(0xFFD9798A) else Color(0xFF6B2A2E)
val Green: Color get() = if (light) Color(0xFF0B6E2E) else Color(0xFF5BD68A)

private fun scheme() = if (light) {
    lightColorScheme(
        primary = Gold, onPrimary = OnGold, primaryContainer = GoldBg, onPrimaryContainer = Color(0xFF2B1B00),
        secondary = Gold, onSecondary = OnGold, secondaryContainer = CardHi, onSecondaryContainer = Text0,
        background = Ink, onBackground = Text0, surface = Ink, onSurface = Text0,
        surfaceVariant = CardBg, onSurfaceVariant = Muted,
        surfaceContainerLowest = Ink, surfaceContainerLow = CardBg, surfaceContainer = CardBg,
        surfaceContainerHigh = CardBg, surfaceContainerHighest = CardHi,
        outline = Line, outlineVariant = Line, error = Red,
    )
} else {
    darkColorScheme(
        primary = Gold, onPrimary = OnGold, primaryContainer = GoldBg, onPrimaryContainer = Color(0xFFFFE3A3),
        secondary = Gold, onSecondary = OnGold, secondaryContainer = CardHi, onSecondaryContainer = Text0,
        background = Ink, onBackground = Text0, surface = Ink, onSurface = Text0,
        surfaceVariant = CardBg, onSurfaceVariant = Muted,
        surfaceContainerLowest = Ink, surfaceContainerLow = CardBg, surfaceContainer = CardBg,
        surfaceContainerHigh = CardBg, surfaceContainerHighest = CardHi,
        outline = Line, outlineVariant = Line, error = Red,
    )
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun GeoTheme(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * Prefs.fontScale)) {
        MaterialTheme(colorScheme = scheme(), shapes = shapes, content = content)
    }
}

fun copy(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(ClipboardManager::class.java)
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, "Копирано: $label", Toast.LENGTH_SHORT).show()
}

/** Карта с малко заглавие. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    trailing: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (highlight) GoldBg else CardBg),
        border = if (highlight) BorderStroke(1.dp, GoldLine) else null,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title.uppercase(), color = if (highlight) Gold else Muted, fontSize = 12.sp, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
                trailing()
            }
            content()
        }
    }
}

/** Ред „етикет — стойност“; докосване копира стойността. */
@Composable
fun ValueRow(label: String, value: String, big: Boolean = false, copyText: String = value, color: Color = Color.Unspecified) {
    val ctx = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { copy(ctx, label, copyText) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Muted, fontSize = if (big) 15.sp else 13.sp, modifier = Modifier.weight(0.38f))
        Text(
            value,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (big) FontWeight.Bold else FontWeight.Normal,
            fontSize = if (big) 22.sp else 15.sp,
            color = color,
            modifier = Modifier.weight(0.62f),
        )
    }
}

@Composable
fun Hint(text: String, color: Color = Muted, size: TextUnit = 12.sp) {
    Text(text, color = color, fontSize = size, lineHeight = (size.value + 4).sp)
}

@Composable
fun Banner(text: String, warning: Boolean = true) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (warning) RedBg else GoldBg),
        border = BorderStroke(1.dp, if (warning) RedLine else GoldLine),
    ) {
        Text(text, Modifier.padding(12.dp), fontSize = 13.sp)
    }
}

@Composable
fun SmallLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), color = Muted, fontSize = 12.sp, letterSpacing = 1.5.sp, modifier = modifier.padding(top = 4.dp))
}
