package io.github.giuliorossetti.temperatureblanket.ui

import io.github.giuliorossetti.temperatureblanket.core.t
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import io.github.giuliorossetti.temperatureblanket.R
import io.github.giuliorossetti.temperatureblanket.core.Palette
import io.github.giuliorossetti.temperatureblanket.core.Model
import io.github.giuliorossetti.temperatureblanket.core.Pattern
import io.github.giuliorossetti.temperatureblanket.core.WorkRun
import io.github.giuliorossetti.temperatureblanket.core.YarnEstimate
import io.github.giuliorossetti.temperatureblanket.data.CalendarView
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Disegna fuori dallo schermo, con gli stessi pennelli dell'interfaccia. */
fun drawBitmap(width: Int, height: Int, block: DrawScope.() -> Unit): Bitmap {
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat()), block)
    return image.asAndroidBitmap()
}

fun sheepBitmap(side: Int, scarf: Int): Bitmap = drawBitmap(side, side) { scale(side / 100f, Offset.Zero) { sheep(Color(scarf)) } }

/** Immagine da condividere e schema da stampare. I file stanno nella cache e si sostituiscono ogni volta. */
class Exporter(private val context: Context) {
    private val lettering: Typeface get() = requireNotNull(ResourcesCompat.getFont(context, R.font.grandstander_700))
    private val body: Typeface get() = requireNotNull(ResourcesCompat.getFont(context, R.font.nunito_600))

    suspend fun image(view: CalendarView): File = withContext(Dispatchers.Default) {
        val bitmap = drawBitmap(WIDTH, HEIGHT) {
            drawRect(Color(PAPER))
            val done = view.unitColors
            val ratio = BlanketPainter.ratio(view.blanket, done.size)
            val box = Rect(110f, 90f, WIDTH - 110f, 1090f)
            val width = min(box.width, box.height * ratio)
            val height = width / ratio
            val area = Rect(Offset(box.center.x - width / 2, box.bottom - height), Size(width, height))
            BlanketPainter(area, 2.6f, done, emptyList(), view.blanket, BlanketTints(Color(WOOL), Color(BERRY))).draw(this)
            val canvas = drawContext.canvas.nativeCanvas
            canvas.drawText(fit(view.calendar.name, paint(lettering, 64f), 760f), 80f, 1196f, paint(lettering, 64f))
            canvas.drawText(
                t("Dal ${Texts.date(view.calendar.startDate)} al ${Texts.date(view.calendar.endDate)}", "From ${Texts.date(view.calendar.startDate)} to ${Texts.date(view.calendar.endDate)}"), 80f, 1252f, paint(body, 36f, MUTED),
            )
            val scarf = view.rows.lastOrNull()?.colors?.lastOrNull() ?: BERRY
            translate(WIDTH - 250f, HEIGHT - 240f) { scale(2.1f, Offset.Zero) { sheep(Color(scarf)) } }
        }
        withContext(Dispatchers.IO) {
            target("coperta.png").apply { outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
    }

    /** Schema in A4: i colori con i loro codici, poi le righe raggruppate, da spuntare a matita. */
    suspend fun pattern(view: CalendarView, yarn: YarnEstimate?): File = withContext(Dispatchers.IO) {
        val document = PdfDocument()
        try {
            var page: PdfDocument.Page? = null
            layout(view, yarn, { number ->
                document.startPage(PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, number).create()).also { page = it }.canvas
            }) { document.finishPage(page) }
            target("schema.pdf").apply { outputStream().use(document::writeTo) }
        } finally {
            document.close()
        }
    }

    /** Impagina lo schema chiedendo una tela per ogni pagina, larga [A4_WIDTH] e alta [A4_HEIGHT] punti. */
    fun layout(view: CalendarView, yarn: YarnEstimate?, start: (Int) -> android.graphics.Canvas, finish: () -> Unit) {
        val scale = requireNotNull(view.scale)
        val sheet = Sheet(start, finish)
        val spec = view.blanket
        sheet.text(view.calendar.name, paint(lettering, 24f), 30f)
        sheet.text(t("Dal ${Texts.date(view.calendar.startDate)} al ${Texts.date(view.calendar.endDate)}", "From ${Texts.date(view.calendar.startDate)} to ${Texts.date(view.calendar.endDate)}"), paint(body, 11f, MUTED), 16f)
        sheet.text(
            t("${spec.model.label} ${spec.pattern.label.lowercase()}, ${spec.technique.label.lowercase()}, filato ${spec.weight.label.lowercase()}. ", "${spec.model.label}, ${spec.pattern.label.lowercase()}, ${spec.technique.label.lowercase()}, ${spec.weight.label.lowercase()} yarn. ") +
                (if (spec.model == Model.CUSTOM) t("Si fa ", "You work ") else t("Alla fine misura ${Texts.size(spec, view.units.size)}, ", "Finished size ${Texts.size(spec, view.units.size)}, ")) + "${Texts.pieces(spec, 1)} ${Texts.every(spec)}" +
                (if (spec.pattern == Pattern.MIN_MAX) t(" per colore, prima la minima e poi la massima.", " per colour, the lowest first and then the highest.") else ".") +
                if (spec.pattern == Pattern.SQUARES) t(" Ogni fila ha ${spec.columns} quadrati.", " Each line has ${spec.columns} squares.") else "",
            paint(body, 11f, MUTED), 18f,
        )
        sheet.text(t("${Texts.castOn(spec)}. In tutto ${if (spec.model == Model.CUSTOM) Texts.total(spec, view.units.size) else Texts.rows(spec, view.units.size * spec.rowsPerUnit)}.", "${Texts.castOn(spec)}. In all, ${if (spec.model == Model.CUSTOM) Texts.total(spec, view.units.size) else Texts.rows(spec, view.units.size * spec.rowsPerUnit)}."), paint(body, 12f), 26f)
        sheet.text(t("I colori", "The colours"), paint(lettering, 16f), 22f)
        scale.definition.colors.forEachIndexed { index, color ->
            val shade = view.shades[color]?.let { ", ${it.lineName} ${it.shade}" }.orEmpty()
            val balls = yarn?.bands?.getOrNull(index)?.balls?.takeIf { it > 0 }?.let { ", ${Texts.balls(it)}" }.orEmpty()
            sheet.color(listOf(color), "${Texts.capitalize(scale.names[index])}: ${Texts.warmth(scale.definition, index)}, ${Palette.toHex(color)}$shade$balls")
        }
        sheet.gap(14f)
        sheet.text(t("Le righe, dalla prima", "The rows, from the first"), paint(lettering, 16f), 22f)
        val marked = view.rows.filter { it.marked }.mapTo(HashSet()) { it.date }
        for (run in WorkRun.group(view.rows.map { it.date to it.bands })) {
            val dates = (view.unitAt(run.dates.first())?.start ?: run.dates.first()).let { from ->
                if (from == run.dates.last()) Texts.date(from) else "${Texts.date(from)} – ${Texts.date(run.dates.last())}"
            }
            sheet.color(
                run.bands.map(scale.definition.colors::get), "${Texts.capitalize(Texts.work(spec, scale.names, run))}   $dates",
                checked = run.dates.all { it in marked },
            )
        }
        if (view.rows.size < view.units.size) {
            sheet.gap(8f)
            sheet.text(t("I giorni che mancano non hanno ancora un colore: ristampa lo schema più avanti.", "The missing days don't have a colour yet: print the pattern again later on."), paint(body, 11f, MUTED), 16f)
        }
        sheet.close()
    }

    fun share(file: File, type: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // L'anteprima del selettore legge il file da clipData.
        send.clipData = android.content.ClipData.newUri(context.contentResolver, title, uri)
        context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun target(name: String) = File(File(context.cacheDir, "shared").apply { mkdirs() }, name)

    private fun paint(face: Typeface, size: Float, tint: Int = INK) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face
        textSize = size
        color = tint
    }

    private fun fit(text: String, paint: Paint, width: Float): String =
        if (paint.measureText(text) <= width) text else text.take(paint.breakText(text, true, width - paint.measureText("…"), null)).trimEnd() + "…"

    /** Scrive dall'alto in basso e cambia pagina quando serve. */
    private inner class Sheet(private val start: (Int) -> android.graphics.Canvas, private val finish: () -> Unit) {
        private var number = 1
        private var canvas = start(number)
        private var y = MARGIN

        private fun room(height: Float) {
            if (y + height <= A4_HEIGHT - MARGIN) return
            close()
            canvas = start(++number)
            y = MARGIN
        }

        fun gap(height: Float) {
            y += height
        }

        fun text(text: String, paint: Paint, height: Float) {
            val width = A4_WIDTH - 2 * MARGIN
            var rest = text
            while (rest.isNotEmpty()) {
                val fits = paint.breakText(rest, true, width, null)
                val cut = if (fits == rest.length) fits else rest.lastIndexOf(' ', fits).takeIf { it > 0 } ?: fits
                val last = cut == rest.length
                val line = if (last) height else paint.textSize * 1.4f
                room(line)
                canvas.drawText(rest.take(cut), MARGIN, y + paint.textSize, paint)
                y += line
                rest = rest.drop(cut).trimStart()
            }
        }

        fun color(colors: List<Int>, text: String, checked: Boolean? = null) {
            room(18f)
            val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = INK
                strokeWidth = 0.8f
            }
            var x = MARGIN
            if (checked != null) {
                canvas.drawRoundRect(RectF(x, y + 2, x + 11, y + 13), 2.5f, 2.5f, outline)
                if (checked) {
                    canvas.drawLine(x + 2.5f, y + 7.5f, x + 5, y + 10.5f, outline)
                    canvas.drawLine(x + 5, y + 10.5f, x + 9, y + 4.5f, outline)
                }
                x += 18
            }
            for (color in colors) {
                val box = RectF(x, y + 1, x + 22, y + 14)
                canvas.drawRoundRect(box, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
                canvas.drawRoundRect(box, 4f, 4f, outline)
                x += 26
            }
            val paint = paint(body, 11f)
            canvas.drawText(fit(text, paint, A4_WIDTH - MARGIN - x - 4), x + 4, y + 11.5f, paint)
            y += 18
        }

        fun close() {
            canvas.drawText(t("Pagina $number", "Page $number"), MARGIN, A4_HEIGHT - 24f, paint(body, 9f, MUTED))
            finish()
        }
    }

    companion object {
        const val A4_WIDTH = 595
        const val A4_HEIGHT = 842
        private const val WIDTH = 1080
        private const val HEIGHT = 1350
        private const val MARGIN = 44f
        private const val INK = 0xFF4A2C3A.toInt()
        private const val MUTED = 0xFF7A5A68.toInt()
        private const val PAPER = 0xFFFBF0F1.toInt()
        private const val WOOL = 0xFFF0DCE0.toInt()
        private const val BERRY = 0xFFB24A6C.toInt()
    }
}
