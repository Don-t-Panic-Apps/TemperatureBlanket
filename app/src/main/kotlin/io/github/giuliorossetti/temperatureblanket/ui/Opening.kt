package io.github.giuliorossetti.temperatureblanket.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.t
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Un momento dell'apertura, in millisecondi dall'avvio: vale 0 prima e 1 dopo. */
private class Moment(private val from: Float, private val to: Float, private val easing: Easing = LinearEasing) {
    fun at(time: Float) = easing.transform(((time - from) / (to - from)).coerceIn(0f, 1f))
}

private val springy = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
private val unroll = Moment(0f, 850f, FastOutSlowInEasing)
private val arrive = Moment(550f, 1050f, springy)
private val tag = Moment(650f, 1050f, springy)
private val roll = Moment(900f, 1800f)
private val hop = Moment(1125f, 1575f)
private val lift = Moment(1850f, 2400f, CubicBezierEasing(0.6f, 0f, 0.8f, 0.4f))

/** Durata di [Opening], in millisecondi. */
const val OPENING_MILLIS = 2400

private val dusk = Color(0xFF1E0A28)
private val raspberry = Color(0xFFB04A6C)

/**
 * Il sipario di lana all'avvio: la coperta si srotola, la pecorella salta il gomitolo, poi tutto si alza e scopre l'app.
 *
 * Sta sopra l'app già pronta, quindi non fa aspettare; un tocco la salta. Per chi usa TalkBack non esiste.
 */
@Composable
fun Opening(onEnd: () -> Unit) {
    val time = remember { Animatable(0f) }
    val veil = remember { Animatable(1f) }
    var skipped by remember { mutableStateOf(false) }
    val end by rememberUpdatedState(onEnd)
    LaunchedEffect(skipped) {
        if (skipped) {
            veil.animateTo(0f, tween(180))
        } else {
            time.animateTo(OPENING_MILLIS.toFloat(), tween(OPENING_MILLIS, easing = LinearEasing))
        }
        end()
    }
    val paper = MaterialTheme.colorScheme.background
    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer { alpha = veil.value }
            .pointerInput(Unit) { detectTapGestures { skipped = true } }
            .clearAndSetSemantics {},
    ) {
        val sheep = minOf(maxWidth * 0.55f, maxHeight * 0.34f, 240.dp)
        val ground = (maxHeight - sheep) * 0.8f + sheep * 0.95f
        // Con il telefono in orizzontale l'etichetta va di lato, o la pecorella ci salterebbe sopra.
        val tagPlace = if (maxHeight < 500.dp) BiasAlignment(-0.7f, 0f) else BiasAlignment(0f, -0.45f)
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = -lift.at(time.value) * (size.height + FRINGE.toPx()) }) {
            Spacer(
                Modifier.fillMaxSize().drawWithCache {
                    val cloth = Cloth(this)
                    onDrawBehind {
                        if (unroll.at(time.value) < 1f) drawRect(paper)
                        cloth.draw(this, unroll.at(time.value), lift.at(time.value))
                        rollingBall(roll.at(time.value), ground.toPx())
                    }
                },
            )
            Column(
                Modifier.align(tagPlace).padding(horizontal = 24.dp).graphicsLayer {
                    val grown = tag.at(time.value)
                    scaleX = grown
                    scaleY = grown
                    rotationZ = -3f
                }.background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(28.dp))
                    .stitched(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)).padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Temperature\nBlanket", style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    t("Un punto alla volta", "One stitch at a time"), Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary,
                )
            }
            Sheep(
                raspberry,
                Modifier.align(BiasAlignment(0f, 0.6f)).size(sheep).graphicsLayer {
                    val air = sin(hop.at(time.value) * PI.toFloat())
                    translationY = (1 - arrive.at(time.value)) * (ground + 40.dp).toPx() - air * 84.dp.toPx()
                    // In aria si allunga appena, come un cartone animato.
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    scaleX = 1 - air * 0.05f
                    scaleY = 1 + air * 0.05f
                },
            )
        }
    }
}

private val FRINGE = 26.dp

/** La coperta a tutto schermo: una riga di maglia per colore, dall'inverno all'estate e ritorno. */
private class Cloth(scope: CacheDrawScope) {
    private val stitch = with(scope) { Size(24.dp.toPx().roundToInt().toFloat(), 20.dp.toPx().roundToInt().toFloat()) }
    private val colors = ceil(scope.size.height / stitch.height).toInt().let { count ->
        val scale = Palette.coldToWarm(9)
        List(count) { i ->
            val season = 0.5 - 0.5 * cos(2 * PI * i / count)
            Color(scale[(season * 8 + 0.9 * sin(i * 2.3)).roundToInt().coerceIn(scale.indices)])
        }
    }

    // Una sola maglia ripetuta: a ogni fotogramma si stende un'immagine, non migliaia di linee.
    private val knit = ImageBitmap(stitch.width.toInt(), stitch.height.toInt()).let { tile ->
        CanvasDrawScope().draw(scope, scope.layoutDirection, Canvas(tile), stitch) { knitTexture(stitch, stitch.width, stitch.height, 0.8f) }
        ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    }

    fun draw(scope: DrawScope, unrolled: Float, lifted: Float) = with(scope) {
        val radius = (34 - 18 * unrolled).dp.toPx()
        val edge = unrolled * (size.height + radius * 2)
        clipRect(bottom = minOf(edge, size.height)) {
            colors.forEachIndexed { row, color -> drawRect(color, Offset(0f, row * stitch.height), Size(size.width, stitch.height + 1)) }
            drawRect(knit)
        }
        if (unrolled < 1f) tube(edge, radius) else fringe(lifted)
    }

    /** La parte ancora arrotolata, che gira mentre scende. */
    private fun DrawScope.tube(edge: Float, radius: Float) {
        val area = Size(size.width, radius * 2)
        val top = edge - radius
        drawRect(
            Brush.verticalGradient(listOf(dusk.copy(alpha = 0.28f), Color.Transparent), top + area.height, top + area.height + radius),
            Offset(0f, top + area.height), Size(size.width, radius),
        )
        drawRect(colors[(edge / stitch.height).toInt().coerceIn(colors.indices)], Offset(0f, top), area)
        translate(top = edge * 2) { drawRect(knit, Offset(0f, top - edge * 2), area) }
        drawRect(
            Brush.verticalGradient(
                0f to dusk.copy(alpha = 0.18f), 0.3f to Color.White.copy(alpha = 0.3f), 1f to dusk.copy(alpha = 0.4f),
                startY = top, endY = top + area.height,
            ),
            Offset(0f, top), area,
        )
    }

    private fun DrawScope.fringe(lifted: Float) {
        val gap = 11.dp.toPx()
        for (i in 0..(size.width / gap).toInt()) {
            val x = (i + 0.5f) * gap
            val sway = sin(i * 0.7f + lifted * 9) * 4.dp.toPx()
            drawLine(
                colors.last(), Offset(x, size.height), Offset(x + sway, size.height + FRINGE.toPx() - 4.dp.toPx()), 5.dp.toPx(), StrokeCap.Round,
            )
        }
    }
}

/** Il gomitolo attraversa lo schermo da sinistra lasciandosi dietro il filo. */
private fun DrawScope.rollingBall(progress: Float, ground: Float) {
    if (progress == 0f) return
    val radius = 27.dp.toPx()
    val x = -radius * 1.5f + progress * (size.width + radius * 3)
    val center = Offset(x, ground - radius)
    val thread = Path().apply {
        moveTo(-radius, ground)
        val wave = radius * 2
        var from = -radius
        while (from + wave < x) {
            quadraticTo(from + wave / 4, ground - radius * 0.35f, from + wave / 2, ground)
            quadraticTo(from + wave * 3 / 4, ground + radius * 0.25f, from + wave, ground)
            from += wave
        }
        lineTo(x, ground)
    }
    drawPath(thread, raspberry, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
    drawOval(dusk.copy(alpha = 0.2f), Offset(x - radius, ground - radius * 0.15f), Size(radius * 2, radius * 0.4f))
    clipPath(Path().apply { addOval(Rect(center, radius)) }) {
        rotate((x / radius) * 180f / PI.toFloat(), center) { yarnBall(raspberry, center, radius) }
    }
}
