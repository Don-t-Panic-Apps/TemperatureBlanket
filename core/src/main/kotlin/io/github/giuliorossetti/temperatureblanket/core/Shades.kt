package io.github.giuliorossetti.temperatureblanket.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Una linea di filato con la sua cartella colori. */
data class YarnLine(
    val brand: String,
    val name: String,
    val weight: YarnWeight,
    val ballMetres: Int,
    val ballGrams: Int,
    val url: String,
    val shades: List<Shade>,
) {
    val fullName: String get() = "$brand $name"
}

data class Shade(val name: String, val color: Int)

data class ShadeMatch(val line: YarnLine, val shade: Shade, val difference: Double)

/** Una tinta per ciascun colore richiesto, tutte della stessa linea. */
data class LineMatch(val line: YarnLine, val shades: List<ShadeMatch>) {
    /** Media quadratica: un solo colore molto lontano pesa più di tanti piccoli scarti. */
    val difference: Double = sqrt(shades.sumOf { it.difference * it.difference } / shades.size)
}

/** Colore CIE L*a*b* (illuminante D65). */
data class Lab(val l: Double, val a: Double, val b: Double) {

    /** Differenza percepita CIEDE2000: sotto 2 è appena visibile, oltre 10 i colori sono diversi. */
    fun differenceFrom(other: Lab): Double {
        val meanC = (hypot(a, b) + hypot(other.a, other.b)) / 2
        val g = 0.5 * (1 - sqrt(meanC.pow(7) / (meanC.pow(7) + POW25_7)))
        val a1 = a * (1 + g)
        val a2 = other.a * (1 + g)
        val c1 = hypot(a1, b)
        val c2 = hypot(a2, other.b)
        val h1 = hue(b, a1)
        val h2 = hue(other.b, a2)
        val gray = c1 * c2 == 0.0
        val turn = h2 - h1
        val dh = when {
            gray -> 0.0
            abs(turn) <= 180 -> turn
            turn > 180 -> turn - 360
            else -> turn + 360
        }
        val meanH = when {
            gray -> h1 + h2
            abs(turn) <= 180 -> (h1 + h2) / 2
            h1 + h2 < 360 -> (h1 + h2 + 360) / 2
            else -> (h1 + h2 - 360) / 2
        }
        val deltaL = other.l - l
        val deltaC = c2 - c1
        val deltaH = 2 * sqrt(c1 * c2) * sinDeg(dh / 2)
        val meanL = (l + other.l) / 2
        val meanC1 = (c1 + c2) / 2
        val t = 1 - 0.17 * cosDeg(meanH - 30) + 0.24 * cosDeg(2 * meanH) + 0.32 * cosDeg(3 * meanH + 6) -
            0.20 * cosDeg(4 * meanH - 63)
        val sl = 1 + 0.015 * (meanL - 50).pow(2) / sqrt(20 + (meanL - 50).pow(2))
        val sc = 1 + 0.045 * meanC1
        val sh = 1 + 0.015 * meanC1 * t
        val rotation = -2 * sqrt(meanC1.pow(7) / (meanC1.pow(7) + POW25_7)) *
            sinDeg(60 * exp(-((meanH - 275) / 25).pow(2)))
        val x = deltaL / sl
        val y = deltaC / sc
        val z = deltaH / sh
        return sqrt(x * x + y * y + z * z + rotation * y * z)
    }

    companion object {
        private val POW25_7 = 25.0.pow(7)

        fun of(rgb: Int): Lab {
            fun linear(shift: Int): Double {
                val c = (rgb shr shift and 0xFF) / 255.0
                return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            }
            fun f(t: Double) = if (t > 216.0 / 24389) cbrt(t) else (24389.0 / 27 * t + 16) / 116
            val r = linear(16)
            val g = linear(8)
            val b = linear(0)
            val x = f((0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047)
            val y = f(0.2126729 * r + 0.7151522 * g + 0.0721750 * b)
            val z = f((0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883)
            return Lab(116 * y - 16, 500 * (x - y), 200 * (y - z))
        }

        private fun hue(b: Double, a: Double) =
            if (a == 0.0 && b == 0.0) 0.0 else Math.toDegrees(atan2(b, a)).let { if (it < 0) it + 360 else it }

        private fun sinDeg(x: Double) = sin(Math.toRadians(x))
        private fun cosDeg(x: Double) = cos(Math.toRadians(x))
    }
}

class YarnCatalog(val lines: List<YarnLine>) {
    private val labs = lines.associateWith { line -> line.shades.map { Lab.of(it.color) } }

    /** Le tinte di una linea, dalla più vicina al colore. */
    fun closest(color: Int, line: YarnLine): List<ShadeMatch> {
        val target = Lab.of(color)
        return line.shades.mapIndexed { i, shade -> ShadeMatch(line, shade, target.differenceFrom(labs.getValue(line)[i])) }
            .sortedBy { it.difference }
    }

    /** Le linee ordinate per quanto bene, da sole, coprono tutti i colori della coperta. */
    fun linesFor(colors: List<Int>, weight: YarnWeight): List<LineMatch> =
        lines.filter { it.weight == weight }.mapNotNull { assign(colors, it) }.sortedBy { it.difference }

    /**
     * Tinte diverse per colori diversi: due fasce con lo stesso gomitolo non si distinguerebbero più.
     * Si assegna via via la coppia più simile rimasta. Null se la linea ha meno tinte dei colori.
     */
    fun assign(colors: List<Int>, line: YarnLine): LineMatch? {
        val wanted = colors.distinct()
        if (wanted.isEmpty() || line.shades.size < wanted.size) return null
        val lineLabs = labs.getValue(line)
        val pairs = wanted.flatMap { color ->
            val target = Lab.of(color)
            line.shades.indices.map { Triple(color, it, target.differenceFrom(lineLabs[it])) }
        }.sortedBy { it.third }
        val chosen = HashMap<Int, ShadeMatch>()
        val taken = HashSet<Int>()
        for ((color, index, difference) in pairs) {
            if (color in chosen || !taken.add(index)) continue
            chosen[color] = ShadeMatch(line, line.shades[index], difference)
        }
        return LineMatch(line, colors.map(chosen::getValue))
    }

    companion object {
        /** Formato di `filati.tsv`: una riga Y per la linea, seguita da una riga C per ogni tinta. */
        fun parse(text: Sequence<String>): YarnCatalog {
            val lines = mutableListOf<YarnLine>()
            var header: List<String>? = null
            var shades = mutableListOf<Shade>()
            fun close() {
                val (_, brand, name, weight, metres, grams, url) = header ?: return
                lines += YarnLine(brand, name, YarnWeight.valueOf(weight), metres.toInt(), grams.toDouble().toInt(), url, shades)
            }
            for (row in text) {
                if (row.isBlank() || row.startsWith("#")) continue
                val cells = row.split('\t')
                if (cells[0] == "Y") {
                    close()
                    header = cells
                    shades = mutableListOf()
                } else {
                    shades += Shade(cells[2], requireNotNull(Palette.fromHex(cells[1])) { row })
                }
            }
            close()
            return YarnCatalog(lines)
        }

        private operator fun <T> List<T>.component6() = this[5]
        private operator fun <T> List<T>.component7() = this[6]
    }
}
