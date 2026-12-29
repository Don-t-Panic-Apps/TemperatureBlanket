package io.github.giuliorossetti.temperatureblanket.core

/** Nomi da negozio di filati, per parlare dei colori senza codici. */
object ColorNames {
    private val names = """
        blu notte 1F2F5C|genziana 2F5DA8|azzurro cielo 6FA3D4|carta da zucchero 8FB0CC|ghiaccio B5D9E8|brina DCEBF2
        pervinca A9B8E8|lavanda B9A5D6|glicine 8E7CC3|prugna 5E4FA2|mora 45154F|petrolio 1F6F78|ottanio 21918C
        laguna 3288BD|menta A8DCC4|acquamarina 66C2A5|salvia 9DB593|muschio 6B8E4E|prato 5EC962|bosco 2F6B4F
        lime C5E06B|mela verde E3F296|mimosa FDE725|limone F7EE7A|burro FBF0B9|panna FBF6E6|sabbia E9DDC3|avena D9C7A3
        miele F9C46B|zafferano F2A93B|caramello D3A56F|albicocca F9B48A|pesca FAD5B0|cipria F4C6C3|rosa confetto F4A6B5
        corallo F0705A|zucca EE7F4B|terracotta B5603F|cannella 9A5B3A|ciliegia BF2F35|melagrana 9E0142|lampone C2366B
        castagna 5E2B20|cioccolato 4A3025|tortora B8A79A|nebbia C9CFC8|perla E3E1DC|ardesia 7C93A3|grafite 3B4A5A
        neve FFFFFF|carbone 2B2F36
    """.trim().split('|', '\n').map { entry ->
        Shade(entry.trim().substringBeforeLast(' '), requireNotNull(Palette.fromHex(entry.trim().substringAfterLast(' '))))
    }
    private val line = YarnLine("", "", YarnWeight.DK, 1, 1, "", names)
    private val catalog = YarnCatalog(listOf(line))

    /** Un nome per ciascun colore, nello stesso ordine; colori diversi hanno sempre nomi diversi. */
    fun of(colors: List<Int>): List<String> =
        catalog.assign(colors, line)?.shades?.map { it.shade.name } ?: colors.indices.map { "colore ${it + 1}" }
}
