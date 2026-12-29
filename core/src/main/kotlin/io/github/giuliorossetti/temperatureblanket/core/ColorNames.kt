package io.github.giuliorossetti.temperatureblanket.core

/** Nomi da negozio di filati, per parlare dei colori senza codici. */
object ColorNames {
    private val names = """
        blu notte/midnight blue 1F2F5C|genziana/gentian 2F5DA8|azzurro cielo/sky blue 6FA3D4|carta da zucchero/dusty blue 8FB0CC
        ghiaccio/ice B5D9E8|brina/frost DCEBF2|pervinca/periwinkle A9B8E8|lavanda/lavender B9A5D6
        glicine/wisteria 8E7CC3|prugna/plum 5E4FA2|mora/blackberry 45154F|petrolio/petrol 1F6F78
        ottanio/teal 21918C|laguna/lagoon 3288BD|menta/mint A8DCC4|acquamarina/aquamarine 66C2A5
        salvia/sage 9DB593|muschio/moss 6B8E4E|prato/meadow 5EC962|bosco/forest 2F6B4F
        lime/lime C5E06B|mela verde/green apple E3F296|mimosa/mimosa FDE725|limone/lemon F7EE7A
        burro/butter FBF0B9|panna/cream FBF6E6|sabbia/sand E9DDC3|avena/oat D9C7A3
        miele/honey F9C46B|zafferano/saffron F2A93B|caramello/caramel D3A56F|albicocca/apricot F9B48A
        pesca/peach FAD5B0|cipria/powder pink F4C6C3|rosa confetto/candy pink F4A6B5|corallo/coral F0705A
        zucca/pumpkin EE7F4B|terracotta/terracotta B5603F|cannella/cinnamon 9A5B3A|ciliegia/cherry BF2F35
        melagrana/pomegranate 9E0142|lampone/raspberry C2366B|castagna/chestnut 5E2B20|cioccolato/chocolate 4A3025
        tortora/taupe B8A79A|nebbia/mist C9CFC8|perla/pearl E3E1DC|ardesia/slate 7C93A3
        grafite/graphite 3B4A5A|neve/snow FFFFFF|carbone/charcoal 2B2F36
    """.trim().split('|', '\n').map { entry ->
        Shade(entry.trim().substringBeforeLast(' '), requireNotNull(Palette.fromHex(entry.trim().substringAfterLast(' '))))
    }
    private val line = YarnLine("", "", YarnWeight.DK, 1, 1, "", names)
    private val catalog = YarnCatalog(listOf(line))

    /** Un nome per ciascun colore, nello stesso ordine; colori diversi hanno sempre nomi diversi. */
    fun of(colors: List<Int>): List<String> =
        catalog.assign(colors, line)?.shades?.map { shade -> shade.shade.name.split('/').let { (italian, english) -> t(italian, english) } } ?: colors.indices.map { t("colore ${it + 1}", "colour ${it + 1}") }
}
