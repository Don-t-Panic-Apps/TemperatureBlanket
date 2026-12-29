package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.core.BlanketSpec
import io.github.giuliorossetti.temperatureblanket.core.Model
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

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

/** Un giorno per elemento: i colori da lavorare, oppure null se non ci sono ancora. */
typealias DayColors = List<Int>?

class BlanketTints(val wool: Color, val knob: Color)

/** Affianca minima e massima nella sequenza delle strisce; un giorno vuoto occupa lo stesso spazio. */
private fun strands(days: List<DayColors>, count: Int): List<Color?> =
    days.flatMap { day -> List(count) { i -> day?.getOrNull(i)?.let(::Color) } }

/**
 * Disegna la coperta nell'area data, sullo schermo come in un'immagine da condividere.
 *
 * @param unit pixel per dp, per proporzionare punti e ferri alla destinazione
 * @param imagined colori ipotetici dei giorni mancanti, resi tenui
 */
class BlanketPainter(
    frame: Rect,
    private val unit: Float,
    done: List<DayColors>,
    imagined: List<DayColors>,
    private val spec: BlanketSpec,
    private val tints: BlanketTints,
    /** Sagoma di un maglione, per il campioncino di "modello mio". */
    private val sweater: Boolean = false,
) {
    private val hat = spec.model == Model.HAT
    private val scarf = spec.model == Model.SCARF && spec.pattern != Pattern.SQUARES
    private val pompom = if (hat) frame.width * 0.14f else 0f
    private val fringe = if (scarf) minOf(16 * unit, frame.height * 0.08f) else 0f

    /** Dove cadono le righe, tolti pompon e frange. */
    private val area = Rect(frame.left, frame.top + pompom * 1.5f, frame.right, frame.bottom - fringe)
    private val squares = spec.pattern == Pattern.SQUARES
    private val real = strands(done, spec.pattern.strands)
    private val dream = strands(imagined, spec.pattern.strands)
    private val worked = real.indexOfLast { it != null } + 1
    private val texture = KnitPattern(area.size, 10 * unit, 8 * unit)
    private val realStripes = stripes(real)
    private val dreamStripes = stripes(dream)

    private val teeth = max(4, (area.width / (32 * unit)).roundToInt())
    private val tooth = area.width / teeth
    private val peak = if (spec.pattern == Pattern.ZIGZAG) tooth * 0.42f else 0f
    private val row = (area.height - peak) / real.size

    fun draw(scope: DrawScope) = with(scope) {
        val shape = when {
            hat -> hatShape()
            sweater -> sweaterShape()
            else -> null
        }
        if (scarf) fringe()
        if (shape == null) fabric() else clipPath(shape) { fabric() }
        if (hat) pompom(Offset(area.center.x, area.top + pompom * 0.1f), real.lastOrNull { it != null } ?: tints.wool)
    }

    private fun DrawScope.fabric() = when {
        squares -> squares()
        spec.pattern == Pattern.ZIGZAG -> zigzag()
        else -> rows()
    }

    private fun at(x: Float, y: Float) = Offset(area.left + area.width * x, area.top + area.height * y)

    /** Cupola con il risvolto appena più largo. */
    private fun hatShape() = Path().apply {
        fun line(x: Float, y: Float) = at(x, y).let { lineTo(it.x, it.y) }
        fun curve(a: Offset, b: Offset, c: Offset) = cubicTo(a.x, a.y, b.x, b.y, c.x, c.y)
        at(0.04f, 0.85f).let { moveTo(it.x, it.y) }
        line(0.04f, 0.55f)
        curve(at(0.06f, 0.12f), at(0.3f, 0f), at(0.5f, 0f))
        curve(at(0.7f, 0f), at(0.94f, 0.12f), at(0.96f, 0.55f))
        line(0.96f, 0.85f)
        close()
        addRoundRect(RoundRect(Rect(at(0f, 0.77f), at(1f, 1f)), CornerRadius(area.height * 0.08f)))
    }

    private fun sweaterShape() = Path().apply {
        fun line(x: Float, y: Float) = at(x, y).let { lineTo(it.x, it.y) }
        at(0.36f, 0f).let { moveTo(it.x, it.y) }
        val neck = at(0.5f, 0.12f)
        val shoulder = at(0.64f, 0f)
        quadraticTo(neck.x, neck.y, shoulder.x, shoulder.y)
        listOf(0.76f to 0.05f, 1f to 0.62f, 0.86f to 0.7f, 0.75f to 0.42f, 0.75f to 1f, 0.25f to 1f, 0.25f to 0.42f, 0.14f to 0.7f, 0f to 0.62f, 0.24f to 0.05f)
            .forEach { (x, y) -> line(x, y) }
        close()
    }

    private fun DrawScope.fringe() {
        val color = real.firstOrNull() ?: tints.wool
        val threads = max(3, (area.width / (7 * unit)).toInt())
        for (i in 0 until threads) {
            val x = area.left + (i + 0.5f) * area.width / threads
            drawLine(color, Offset(x, area.bottom - unit), Offset(x + unit, area.bottom + fringe - 2 * unit), 3 * unit, StrokeCap.Round)
        }
    }

    private fun DrawScope.pompom(center: Offset, color: Color) {
        fun around(turn: Float, radius: Float) = center + Offset(cos(turn), sin(turn)) * (pompom * radius)
        val circle = 2 * PI.toFloat()
        drawCircle(color, pompom * 0.8f, center)
        for (i in 0 until 14) drawCircle(color, pompom * 0.34f, around(i / 14f * circle, 0.72f))
        for (i in 0 until 22) {
            val turn = i / 22f * circle
            val from = 0.25f + i % 3 * 0.2f
            drawLine(
                if (i % 2 == 0) shade.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.35f),
                around(turn, from), around(turn, from + 0.3f), pompom * 0.07f, StrokeCap.Round,
            )
        }
    }

    private fun DrawScope.rows() {
        val top = area.bottom - worked * row
        val outline = Path().apply { addRoundRect(RoundRect(area, CornerRadius(8 * unit))) }
        fun stripe(stripe: Stripe, alpha: Float) = drawRect(
            stripe.color, Offset(area.left, area.bottom - (stripe.from + stripe.count) * row),
            Size(area.width, stripe.count * row + 0.6f), alpha = alpha,
        )
        clipPath(outline) {
            drawRect(tints.wool, area.topLeft, area.size)
            dreamStripes.forEach { stripe(it, 0.42f) }
            realStripes.forEach { stripe(it, 1f) }
            translate(area.left, area.top) {
                clipRect(0f, 0f, area.width, top - area.top) { texture.draw(this, 0.45f) }
                clipRect(0f, top - area.top, area.width, area.height) { texture.draw(this, 1f) }
            }
        }
        if (worked < real.size && !hat && !sweater) needle(top - unit)
    }

    private fun DrawScope.needle(y: Float) {
        val start = Offset(area.left - 20 * unit, y)
        val end = Offset(area.right + 14 * unit, y)
        drawLine(bambooShade, start, end, 7 * unit, StrokeCap.Round)
        drawLine(bamboo, start.copy(y = y - unit), end.copy(y = y - unit), 4.5f * unit, StrokeCap.Round)
        drawCircle(tints.knob, 7 * unit, Offset(area.right + 18 * unit, y))
        val loops = max(8, (area.width / (10 * unit)).roundToInt())
        val loop = area.width / loops
        val color = real.getOrNull(worked - 1) ?: bamboo
        for (i in 0 until loops) {
            drawLine(
                color, Offset(area.left + (i + 0.3f) * loop, y + 6 * unit), Offset(area.left + (i + 0.6f) * loop, y - 5 * unit),
                loop * 0.42f, StrokeCap.Round,
            )
        }
    }

    /** Tutto ciò che sta sotto il bordo superiore della striscia numero [count]. */
    private fun under(count: Int) = Path().apply {
        val y = area.bottom - count * row
        moveTo(area.left, area.bottom + unit)
        lineTo(area.left, y)
        for (i in 0 until teeth) {
            lineTo(area.left + (i + 0.5f) * tooth, y - peak)
            lineTo(area.left + (i + 1) * tooth, y)
        }
        lineTo(area.right, area.bottom + unit)
        close()
    }

    private fun DrawScope.zigzag() = clipPath(under(real.size)) {
        drawRect(tints.wool, area.topLeft, area.size)
        // Dall'alto in basso: ogni striscia copre la parte inferiore di quella sopra.
        for (stripe in dreamStripes.asReversed()) {
            // I giorni già colorati coprono comunque la loro parte.
            drawPath(under(stripe.from + stripe.count), lerp(tints.wool, stripe.color, 0.42f))
        }
        if (dreamStripes.isNotEmpty() && dreamStripes.first().from > 0) drawPath(under(dreamStripes.first().from), tints.wool)
        for (stripe in realStripes.asReversed()) drawPath(under(stripe.from + stripe.count), stripe.color)
        translate(area.left, area.top) { texture.draw(this, 0.75f) }
    }

    private fun DrawScope.squares() {
        val side = area.width / spec.columns
        for (i in real.indices) {
            val corner = Offset(area.left + i % spec.columns * side, area.top + i / spec.columns * side)
            val color = real[i] ?: dream.getOrNull(i)?.let { lerp(tints.wool, it, 0.42f) } ?: tints.wool
            fun box(inset: Float, round: Float, tint: Color, stroke: Float?) = drawRoundRect(
                tint, corner + Offset(inset, inset), Size(side - inset * 2, side - inset * 2), CornerRadius(round),
                style = if (stroke == null) Fill else Stroke(stroke),
            )
            box(side * 0.03f, side * 0.16f, color, null)
            box(side * 0.2f, side * 0.2f, Color.White.copy(alpha = 0.45f), side * 0.07f)
            box(side * 0.31f, side * 0.16f, shade.copy(alpha = 0.22f), side * 0.07f)
            drawCircle(Color.White.copy(alpha = 0.6f), side * 0.08f, corner + Offset(side / 2, side / 2))
        }
    }

    companion object {
        /** Larghezza su altezza, vicina a quella vera ma sempre leggibile sullo schermo. */
        fun ratio(spec: BlanketSpec, days: Int): Float {
            val length = spec.lengthCm(days.toLong()).toFloat()
            return when {
                spec.model == Model.HAT -> (spec.actualWidthCm.toFloat() / 2 / length).coerceIn(0.8f, 1.2f)
                spec.model == Model.SCARF -> (spec.actualWidthCm.toFloat() / length).coerceIn(0.24f, 1.5f)
                spec.pattern == Pattern.SQUARES -> spec.columns / ceil(days / spec.columns.toFloat())
                else -> (spec.actualWidthCm.toFloat() / length).coerceIn(0.62f, 1.5f)
            }
        }
    }
}

/** La coperta in lavorazione, sui ferri quando è a righe. */
@Composable
fun Blanket(done: List<DayColors>, imagined: List<DayColors>, spec: BlanketSpec, description: String, modifier: Modifier = Modifier) {
    val tints = BlanketTints(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.primary)
    // I ferri sporgono ai lati; gli altri disegni non ne hanno bisogno.
    val sides = if (spec.model != Model.HAT && (spec.pattern == Pattern.ROWS || spec.pattern == Pattern.MIN_MAX)) 26.dp else 4.dp
    val ratio = BlanketPainter.ratio(spec, done.size)
    Box(modifier.fillMaxWidth().padding(start = sides, end = sides, top = 12.dp), contentAlignment = Alignment.Center) {
        Box(
            // Una sciarpa a tutta larghezza sarebbe alta diversi schermi.
            Modifier.widthIn(max = MAX_HEIGHT * ratio).fillMaxWidth().aspectRatio(ratio).semantics { contentDescription = description }
                .drawWithCache {
                    val painter = BlanketPainter(Rect(Offset.Zero, size), density, done, imagined, spec, tints)
                    onDrawBehind { painter.draw(this) }
                },
        )
    }
}

private val MAX_HEIGHT = 560.dp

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
