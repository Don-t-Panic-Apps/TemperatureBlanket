package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.t
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.giuliorossetti.temperatureblanket.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ---- Mattoni dell'interfaccia: tutto tondo, morbido, cucito a mano.

/** Impuntura lungo il bordo interno, come su un'etichetta di stoffa. */
fun Modifier.stitched(color: Color): Modifier = drawBehind {
    val inset = 6.dp.toPx()
    drawRoundRect(
        color, Offset(inset, inset), Size(size.width - inset * 2, size.height - inset * 2), CornerRadius(22.dp.toPx()),
        style = Stroke(
            1.5.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
        ),
    )
}

@Composable
fun BigButton(label: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = enabled) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }

@Composable
fun SoftButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    FilledTonalButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled) { Text(label) }

/** Un numero piccolo che si cambia con due tocchi. */
@Composable
fun Stepper(value: Int, label: String, range: IntRange, onValue: (Int) -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
) {
    val scheme = MaterialTheme.colorScheme
    @Composable
    fun step(symbol: String, name: String, next: Int) = Box(
        Modifier.size(48.dp).clip(CircleShape)
            .clickable(enabled = next in range, role = Role.Button) { onValue(next) }
            .semantics { contentDescription = name }.padding(6.dp).clip(CircleShape).background(scheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) { Text(symbol, style = MaterialTheme.typography.titleMedium, color = scheme.onSecondaryContainer) }
    step("−", t("Togli: $label", "Remove: $label"), value - 1)
    Text("$value", Modifier.widthIn(min = 24.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    step("+", t("Aggiungi: $label", "Add: $label"), value + 1)
}

@Composable
fun Pill(label: String, chosen: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.heightIn(min = 48.dp).clip(CircleShape).background(if (chosen) scheme.primary else scheme.secondaryContainer)
            .selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelLarge,
            color = if (chosen) scheme.onPrimary else scheme.onSecondaryContainer,
        )
    }
}

@Composable
fun SoftField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    hint: String? = null,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    lines: Int = 1,
    actions: KeyboardActions = KeyboardActions.Default,
) = TextField(
    value, onValue, modifier,
    label = { Text(label) }, singleLine = lines == 1, maxLines = lines, isError = isError,
    supportingText = hint?.let { { Text(it) } },
    keyboardOptions = keyboard, keyboardActions = actions,
    shape = RoundedCornerShape(20.dp),
    colors = TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        errorContainerColor = MaterialTheme.colorScheme.errorContainer,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent,
    ),
)

/** Tiene in disparte ciò che serve di rado: numeri, regolazioni, provenienza dei dati. */
@Composable
fun Tucked(title: String, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(startOpen) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape)
                .clickable(onClickLabel = if (open) t("Chiudi", "Close") else t("Apri", "Open"), role = Role.Button) { open = !open }.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Icon(
                painterResource(R.drawable.ic_next), null, Modifier.rotate(if (open) -90f else 90f),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

/** Il segno di una riga fatta. */
@Composable
fun Heart(modifier: Modifier = Modifier) {
    val plate = MaterialTheme.colorScheme.surfaceContainerLow
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(18.dp)) {
        drawCircle(plate)
        val s = size.minDimension
        drawPath(
            Path().apply {
                moveTo(s * 0.5f, s * 0.78f)
                cubicTo(s * 0.04f, s * 0.46f, s * 0.27f, s * 0.12f, s * 0.5f, s * 0.38f)
                cubicTo(s * 0.73f, s * 0.12f, s * 0.96f, s * 0.46f, s * 0.5f, s * 0.78f)
            },
            color,
        )
    }
}

// ---- Illustrazioni

private val wool = Color(0xFFFFF7F1)
private val woolShade = Color(0xFFEBD5D3)
private val fur = Color(0xFF7A5560)
private val blush = Color(0xFFF3B7BE)
private val ink = Color(0xFF4A1E32)

/**
 * La pecorella che accompagna il lavoro, con la sciarpa nel colore del giorno.
 *
 * @param hop quando cambia fa un saltino: è la risposta a una riga completata
 */
@Composable
fun Sheep(scarf: Color, modifier: Modifier = Modifier, hop: Any? = null) {
    val color by animateColorAsState(scarf, tween(600), label = "sciarpa")
    val jump = remember { Animatable(0f) }
    var last by remember { mutableStateOf(hop) }
    LaunchedEffect(hop) {
        if (hop == last) return@LaunchedEffect
        last = hop
        jump.animateTo(-0.1f, tween(140))
        jump.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
    }
    Canvas(modifier.aspectRatio(1f).graphicsLayer { translationY = jump.value * size.height }) {
        scale(size.width / 100f, Offset.Zero) { sheep(color) }
    }
}

private fun DrawScope.oval(x: Float, y: Float, rx: Float, ry: Float, color: Color, angle: Float = 0f) =
    rotate(angle, Offset(x, y)) { drawOval(color, Offset(x - rx, y - ry), Size(rx * 2, ry * 2)) }

private fun DrawScope.arc(x: Float, y: Float, r: Float, from: Float, sweep: Float, color: Color, width: Float) = drawArc(
    color, from, sweep, false, Offset(x - r, y - r), Size(r * 2, r * 2), style = Stroke(width, cap = StrokeCap.Round),
)

/** Disegno su una tela di 100 × 100. */
internal fun DrawScope.sheep(scarf: Color) {
    oval(50f, 95f, 30f, 3.5f, ink.copy(alpha = 0.12f))
    oval(39f, 91f, 6f, 5f, fur)
    oval(61f, 91f, 6f, 5f, fur)
    val puffs = List(11) { i ->
        val turn = i / 11f * 2 * PI.toFloat()
        Offset(50 + 25 * cos(turn), 66 + 17 * sin(turn))
    }
    puffs.forEach { drawCircle(woolShade, 11.9f, it) }
    puffs.forEach { drawCircle(wool, 10.5f, it) }
    oval(50f, 66f, 27f, 19f, wool)
    for ((x, y) in listOf(33f to 72f, 66f to 73f, 42f to 82f, 58f to 83f, 72f to 64f, 28f to 62f)) {
        arc(x, y, 3.4f, 23f, 126f, woolShade, 1.6f)
    }
    oval(28f, 34f, 9.5f, 5f, fur, -26f)
    oval(72f, 34f, 9.5f, 5f, fur, 26f)
    oval(27.5f, 34.5f, 6f, 2.8f, blush, -26f)
    oval(72.5f, 34.5f, 6f, 2.8f, blush, 26f)
    oval(50f, 39f, 17.5f, 18.5f, fur)
    val tuft = listOf(Offset(38f, 24f) to 7f, Offset(46f, 20f) to 8f, Offset(55f, 20f) to 8f, Offset(63f, 25f) to 7f, Offset(50f, 26f) to 8f)
    tuft.forEach { (center, radius) -> drawCircle(woolShade, radius + 1.2f, center) }
    tuft.forEach { (center, radius) -> drawCircle(wool, radius, center) }
    for (x in listOf(42f, 58f)) arc(x, 38f, 3.6f, 14f, 152f, wool, 1.9f)
    for (x in listOf(37f, 63f)) drawCircle(Color(0xA6F396A0), 3.2f, Offset(x, 45f))
    oval(50f, 45f, 2.6f, 1.7f, blush)
    arc(47.6f, 48f, 2.4f, 11f, 138f, wool, 1.5f)
    arc(52.4f, 48f, 2.4f, 29f, 137f, wool, 1.5f)

    for (i in 0 until 4) drawLine(scarf, Offset(58.6f + i * 2.6f, 84f), Offset(58.4f + i * 2.7f, 89f), 1.7f, StrokeCap.Round)
    val tail = Path().apply { addRoundRect(RoundRect(Rect(57f, 62f, 68f, 85f), CornerRadius(3f))) }
    drawPath(tail, scarf)
    clipPath(tail) { translate(57f, 62f) { knitTexture(Size(11f, 23f), 3.7f, 3.6f, 0.9f) } }
    val wrap = Path().apply {
        moveTo(30f, 53f)
        quadraticTo(50f, 67f, 70f, 53f)
        quadraticTo(74f, 58f, 70f, 63f)
        quadraticTo(50f, 76f, 30f, 63f)
        quadraticTo(26f, 58f, 30f, 53f)
        close()
    }
    drawPath(wrap, scarf)
    clipPath(wrap) { translate(26f, 52f) { knitTexture(Size(48f, 24f), 4f, 4f, 0.9f) } }
}

private val ballSpots = listOf(
    150f to 190f, 550f to 190f, 245f to 150f, 455f to 150f, 350f to 130f, 200f to 250f, 500f to 250f, 300f to 225f, 405f to 225f, 350f to 280f,
)

/** Cestino di vimini con dentro i colori della coperta, al massimo dieci gomitoli. */
@Composable
fun WoolBasket(colors: List<Int>, modifier: Modifier = Modifier) = Canvas(modifier.aspectRatio(700f / 460f)) {
    scale(size.width / 700f, Offset.Zero) {
        val shown = if (colors.size <= ballSpots.size) colors else List(ballSpots.size) { colors[it * colors.size / ballSpots.size] }
        shown.zip(ballSpots).forEach { (color, spot) -> yarnBall(Color(color), Offset(spot.first, spot.second), 62f) }
        val body = Path().apply {
            moveTo(70f, 250f)
            lineTo(630f, 250f)
            quadraticTo(615f, 440f, 540f, 445f)
            lineTo(160f, 445f)
            quadraticTo(85f, 440f, 70f, 250f)
            close()
        }
        clipPath(body) {
            drawRect(Color(0xFFD9A56C), size = Size(700f, 460f))
            for (row in 0 until 6) for (column in -1 until 13) {
                drawRoundRect(
                    if (row % 2 == 1) Color(0xFFE6BA85) else Color(0xFFEBC494),
                    Offset(column * 56f + row % 2 * 28f + 20f, 262f + row * 34f), Size(50f, 27f), CornerRadius(13f),
                )
            }
        }
        drawRoundRect(Color(0xFFC98F55), Offset(48f, 232f), Size(604f, 34f), CornerRadius(17f))
        var x = 66f
        while (x < 640f) {
            drawLine(Color(0xFFE6BA85), Offset(x, 258f), Offset(x + 12f, 240f), 5f, StrokeCap.Round)
            x += 26f
        }
    }
}
