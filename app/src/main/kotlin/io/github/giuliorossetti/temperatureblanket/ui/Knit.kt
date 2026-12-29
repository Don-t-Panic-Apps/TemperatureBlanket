package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

private val shade = Color(0xFF1E0A28)
private val bamboo = Color(0xFFDDB47C)
private val bambooShade = Color(0xFFA97B45)

/** Trama a maglia rasata: solco scuro e filo in luce, da stendere su qualsiasi colore. */
private class KnitPattern(area: Size, stitchWidth: Float, private val stitchHeight: Float) {
    private val columns = max(1, (area.width / stitchWidth).roundToInt())
    private val width = area.width / columns
    private val groove = path(area, 0f)
    private val highlight = path(area, width * 0.16f)

    private fun path(area: Size, inset: Float) = Path().apply {
        for (row in -1..ceil(area.height / stitchHeight).toInt()) for (column in 0 until columns) {
            val x = column * width
            val top = row * stitchHeight
            val bottom = top + stitchHeight * 0.95f - inset * 0.2f
            moveTo(x + inset, top)
            lineTo(x + width / 2, bottom)
            lineTo(x + width - inset, top)
        }
    }

    fun draw(scope: DrawScope, strength: Float) = with(scope) {
        val stroke = Stroke(width * 0.1f, cap = StrokeCap.Round)
        drawPath(groove, shade.copy(alpha = 0.30f * strength), style = stroke)
        drawPath(highlight, Color.White.copy(alpha = 0.30f * strength), style = stroke)
    }
}

fun DrawScope.knitTexture(area: Size, stitchWidth: Float, stitchHeight: Float, strength: Float) =
    KnitPattern(area, stitchWidth, stitchHeight).draw(this, strength)

/** Dà a uno sfondo l'aspetto di un campione a maglia. */
fun Modifier.knitted(stitch: Dp, strength: Float = 1f): Modifier = drawWithCache {
    val pattern = KnitPattern(size, stitch.toPx(), stitch.toPx() * 0.85f)
    onDrawBehind { clipRect { pattern.draw(this, strength) } }
}

/** Come [knitted], ma sopra il contenuto: per trame stese su più strisce di colore. */
fun Modifier.drawKnitOver(): Modifier = drawWithCache {
    val pattern = KnitPattern(size, 14.dp.toPx(), 12.dp.toPx())
    onDrawWithContent {
        drawContent()
        clipRect { pattern.draw(this, 0.6f) }
    }
}

private class Stripe(val from: Int, val count: Int, val color: Color)

/** Unisce i giorni consecutivi dello stesso colore: meno rettangoli e nessuna fessura fra loro. */
private fun stripes(colors: List<Color?>): List<Stripe> = buildList {
    var start = 0
    while (start < colors.size) {
        var end = start + 1
        while (end < colors.size && colors[end] == colors[start]) end++
        colors[start]?.let { add(Stripe(start, end - start, it)) }
        start = end
    }
}

/**
 * La coperta sui ferri: il primo giorno in basso, il ferro sull'ultima riga colorata.
 *
 * @param done un colore per giorno dell'intero periodo, null se non ancora colorato
 * @param imagined colori ipotetici dei giorni mancanti, disegnati tenui
 */
@Composable
fun BlanketOnNeedles(done: List<Int?>, imagined: List<Int?>, ratio: Float, description: String, modifier: Modifier = Modifier) {
    val wool = MaterialTheme.colorScheme.surfaceVariant
    val knob = MaterialTheme.colorScheme.primary
    Box(
        modifier.fillMaxWidth().aspectRatio(ratio).semantics { contentDescription = description }.drawWithCache {
            val margin = 26.dp.toPx()
            val area = Rect(margin, 12.dp.toPx(), size.width - margin, size.height)
            val row = area.height / done.size
            val worked = done.indexOfLast { it != null } + 1
            val top = area.bottom - worked * row
            val corner = CornerRadius(8.dp.toPx())
            val outline = Path().apply { addRoundRect(RoundRect(area, corner)) }
            val pattern = KnitPattern(area.size, 10.dp.toPx(), 8.dp.toPx())
            val real = stripes(done.map { it?.let(::Color) })
            val dream = stripes(imagined.map { it?.let(::Color) })
            val loops = max(8, (area.width / 10.dp.toPx()).roundToInt())
            val loop = area.width / loops
            val lastColor = done.getOrNull(worked - 1)?.let(::Color) ?: bamboo

            onDrawBehind {
                fun stripe(stripe: Stripe, alpha: Float) = drawRect(
                    stripe.color, Offset(area.left, area.bottom - (stripe.from + stripe.count) * row),
                    Size(area.width, stripe.count * row + 0.6f), alpha = alpha,
                )
                clipPath(outline) {
                    drawRect(wool, area.topLeft, area.size)
                    dream.forEach { stripe(it, 0.42f) }
                    real.forEach { stripe(it, 1f) }
                    translate(area.left, area.top) {
                        clipRect(0f, 0f, area.width, top - area.top) { pattern.draw(this, 0.45f) }
                        clipRect(0f, top - area.top, area.width, area.height) { pattern.draw(this, 1f) }
                    }
                }
                if (worked < done.size) {
                    val y = top - 1.dp.toPx()
                    val start = Offset(6.dp.toPx(), y)
                    val end = Offset(area.right + 14.dp.toPx(), y)
                    drawLine(bambooShade, start, end, 7.dp.toPx(), StrokeCap.Round)
                    drawLine(bamboo, start.copy(y = y - 1.dp.toPx()), end.copy(y = y - 1.dp.toPx()), 4.5.dp.toPx(), StrokeCap.Round)
                    drawCircle(knob, 7.dp.toPx(), Offset(area.right + 18.dp.toPx(), y))
                    for (i in 0 until loops) {
                        drawLine(
                            lastColor,
                            Offset(area.left + (i + 0.3f) * loop, y + 6.dp.toPx()),
                            Offset(area.left + (i + 0.6f) * loop, y - 5.dp.toPx()),
                            loop * 0.42f, StrokeCap.Round,
                        )
                    }
                }
            }
        },
    )
}

/** La coperta stesa di lato, con le frange: il primo giorno a sinistra. */
@Composable
fun FoldedBlanket(done: List<Int?>, modifier: Modifier = Modifier) {
    val wool = MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier.drawWithCache {
            val fringe = 16.dp.toPx()
            val cloth = Size(size.width, size.height - fringe)
            val outline = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, cloth), CornerRadius(8.dp.toPx()))) }
            val pattern = KnitPattern(cloth, 10.dp.toPx(), 8.dp.toPx())
            val real = stripes(done.map { it?.let(::Color) })
            val day = cloth.width / done.size
            val threads = max(1, (cloth.width / 8.dp.toPx()).toInt())
            val gap = cloth.width / threads
            onDrawBehind {
                for (i in 0 until threads) {
                    val x = (i + 0.5f) * gap
                    val color = done[(x / day).toInt().coerceIn(done.indices)]?.let(::Color) ?: wool
                    val thread = Path().apply {
                        moveTo(x, cloth.height - 1)
                        quadraticTo(x + 2.dp.toPx(), cloth.height + fringe * 0.5f, x - 0.5.dp.toPx(), size.height - 2.dp.toPx())
                    }
                    drawPath(thread, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                }
                clipPath(outline) {
                    drawRect(wool, Offset.Zero, cloth)
                    real.forEach {
                        drawRect(it.color, Offset(it.from * day, 0f), Size(it.count * day + 0.6f, cloth.height))
                    }
                    pattern.draw(this, 1f)
                }
            }
        },
    )
}

/** Un gomitolo. L'etichetta ripete il numero del colore, per non affidarsi alla sola tinta. */
@Composable
fun YarnBall(color: Int, label: String, modifier: Modifier = Modifier) = Box(modifier.size(36.dp)) {
    Canvas(Modifier.fillMaxSize()) { yarnBall(Color(color)) }
    if (label.isNotEmpty()) {
        Box(
            Modifier.align(Alignment.BottomEnd).sizeIn(minWidth = 18.dp, minHeight = 18.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) { Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface) }
    }
}

private fun DrawScope.yarnBall(color: Color) =
    yarnBall(color, Offset(size.width * 0.46f, size.height * 0.46f), size.minDimension * 0.42f)

fun DrawScope.yarnBall(color: Color, center: Offset, radius: Float) {
    val tail = Path().apply {
        moveTo(center.x - radius * 0.2f, center.y + radius * 0.93f)
        cubicTo(
            center.x + radius * 0.5f, center.y + radius * 1.15f, center.x + radius * 0.8f, center.y + radius * 0.75f,
            center.x + radius * 1.2f, center.y + radius * 0.95f,
        )
    }
    drawPath(tail, color, style = Stroke(radius * 0.14f, cap = StrokeCap.Round))
    val ball = Path().apply { addOval(Rect(center, radius)) }
    clipPath(ball) {
        drawCircle(color, radius, center)
        strands(center, radius, -34f, -0.25f)
        rotate(40f, center) {
            val patch = Path().apply {
                val middle = Offset(center.x, center.y - radius * 0.57f)
                addOval(Rect(middle.x - radius * 0.95f, middle.y - radius * 0.62f, middle.x + radius * 0.95f, middle.y + radius * 0.62f))
            }
            clipPath(patch) {
                drawCircle(color, radius, center)
                strands(center, radius, 3f, -0.55f)
            }
        }
    }
    // Un filo di contorno tiene visibili i colori vicini allo sfondo.
    drawCircle(shade.copy(alpha = 0.25f), radius, center, style = Stroke(radius * 0.05f))
}

private fun DrawScope.strands(center: Offset, radius: Float, angle: Float, first: Float) = rotate(angle, center) {
    for (i in 0 until 8) for ((tint, shift) in listOf(shade.copy(alpha = 0.28f) to 0f, Color.White.copy(alpha = 0.35f) to 0.06f)) {
        val y = center.y + radius * (first + i * 0.2f + shift)
        drawArc(
            tint, 180f, 180f, useCenter = false,
            topLeft = Offset(center.x - radius * 1.15f, y - radius * 0.55f), size = Size(radius * 2.3f, radius * 1.1f),
            style = Stroke(radius * 0.055f),
        )
    }
}
