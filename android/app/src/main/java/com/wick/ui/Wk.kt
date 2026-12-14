package com.wick.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.wick.R

/** Every colour in the app. One dark ground, flat frames, blue for what you press, green and coral for up and down. */
object Wk {
    // Grounds
    val Bg = Color(0xFF07070D)
    val Surface = Color(0xFF111119)
    val Raised = Color(0xFF1A1A25)
    val Raised2 = Color(0xFF262633)
    val Sheet = Color(0xFF0B0B12)
    val Field = Color(0xFF13131C)
    val Line = Color(0xFF22222E)
    val Hair = Color(0xFF1C1C28)
    val Edge = Color(0xFF2B2B39)

    // Type
    val Text = Color(0xFFF3F3F7)
    val Dim = Color(0xFF9B9BAD)
    val Faint = Color(0xFF5F5F72)
    val Soft = Color(0xFFB4B4C6)
    val Ink = Color(0xFF07070D)

    // Accents
    val Accent = Color(0xFF5468FF)
    val AccentText = Color(0xFF8F9BFF)
    val Up = Color(0xFF2ECC6A)
    val UpInk = Color(0xFF04130A)
    val Dn = Color(0xFFF2552C)
    val Red = Dn
    val Gold = Color(0xFFE9C46A)

    /** The Solana brand gradient: only the mark, the network badge and the account disc carry it. */
    val Sol: Brush = Brush.linearGradient(listOf(Color(0xFF9945FF), Color(0xFF5497D5), Color(0xFF19FB9B)))

    fun tone(v: Double): Color = if (v > 0) Up else if (v < 0) Dn else Text
}

val Sans = FontFamily(
    Font(R.font.figtree_regular, FontWeight.W400), Font(R.font.figtree_medium, FontWeight.W500),
    Font(R.font.figtree_semibold, FontWeight.W600), Font(R.font.figtree_bold, FontWeight.W700),
)
val Mono = FontFamily.Monospace

fun textStyle(size: Int, weight: Int = 400, color: Color = Wk.Text, track: Float = 0f, line: Int? = null, align: TextAlign? = null, mono: Boolean = false) = TextStyle(
    fontFamily = if (mono) Mono else Sans,
    fontSize = size.sp,
    fontWeight = FontWeight(weight),
    letterSpacing = track.em,
    lineHeight = (line ?: (size * 1.28f).toInt()).sp,
    textAlign = align ?: TextAlign.Unspecified,
    fontFeatureSettings = "tnum",
    color = color,
)

/** One text call for the whole app: size and line height in sp, tracking in em. Digits are always tabular. */
@Composable
fun T(
    text: String,
    size: Int,
    modifier: Modifier = Modifier,
    weight: Int = 400,
    color: Color = Wk.Text,
    track: Float = 0f,
    line: Int? = null,
    align: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    mono: Boolean = false,
) {
    BasicText(text, modifier, textStyle(size, weight, color, track, line, align, mono), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Dollars with the cents dimmed: $1,284 in white, .62 in grey. */
@Composable
fun Money(value: Double?, size: Int, modifier: Modifier = Modifier, color: Color = Wk.Text) {
    val text = if (value == null) "$0.00" else "$" + String.format("%,.2f", value)
    val dot = text.lastIndexOf('.')
    val styled = buildAnnotatedString {
        withStyle(SpanStyle(color = if (value == null) Wk.Faint else color)) { append(text.substring(0, dot)) }
        withStyle(SpanStyle(color = Wk.Faint)) { append(text.substring(dot)) }
    }
    BasicText(styled, modifier, textStyle(size, 700, track = -0.02f, line = (size * 1.14f).toInt()), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Two tones in one line or block: the first part bright, the rest quiet. */
@Composable
fun Duo(first: String, second: String, size: Int, modifier: Modifier = Modifier, weight: Int = 700, firstColor: Color = Wk.Text, secondColor: Color = Wk.Dim, track: Float = 0f, line: Int? = null, maxLines: Int = Int.MAX_VALUE) {
    val styled = buildAnnotatedString {
        withStyle(SpanStyle(color = firstColor)) { append(first) }
        withStyle(SpanStyle(color = secondColor)) { append(second) }
    }
    BasicText(styled, modifier, textStyle(size, weight, track = track, line = line), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
