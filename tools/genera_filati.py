#!/usr/bin/env python3
"""Genera app/src/main/assets/filati.tsv dalle tinte di temperature-blanket.com (CC BY 4.0).

Uso: git clone --depth 1 https://github.com/jdvlpr/temperature-blanket-web-app /tmp/tbw
     python3 tools/genera_filati.py /tmp/tbw/src/lib/data/yarns app/src/main/assets/filati.tsv

I file TypeScript vengono solo letti, mai eseguiti. Restano fuori le tinte segnalate come non più
disponibili e i filati poco adatti a una coperta (pizzo, mohair, tweed) o introvabili in Europa.
"""
import os
import re
import sys

BRANDS = {
    "alize": "Alize", "drops": "DROPS", "ferner-wolle": "Ferner Wolle", "gepard": "Gepard", "grundl": "Gründl",
    "himalaya": "Himalaya", "hobbii": "Hobbii", "katia": "Katia", "king-cole": "King Cole",
    "knitting-for-olive": "Knitting for Olive", "lana-grossa": "Lana Grossa", "nako": "Nako",
    "paintbox-yarns": "Paintbox Yarns", "rowan": "Rowan", "sandnes": "Sandnes Garn", "schachenmayr": "Schachenmayr",
    "scheepjes": "Scheepjes", "sirdar": "Sirdar", "stylecraft": "Stylecraft", "tessiland": "Tessiland",
    "tricot-cafe": "Tricot Cafè", "we-love-yarn": "We Love Yarn", "wendy": "Wendy", "woll-butt": "Woll Butt",
    "yarn-and-colors": "Yarn and Colors", "yarnart": "YarnArt",
}
WEIGHTS = {"f": "FINE", "s": "FINE", "d": "DK", "w": "ARAN", "a": "ARAN", "b": "CHUNKY", "sb": "CHUNKY"}
SKIP = re.compile(r"tweed|mohair|silk|embroidery|heathers", re.I)
# La fonte riporta 214 iarde: il produttore e i rivenditori dichiarano 295 m.
METRES = {("stylecraft", "Special DK"): 295}
NAMES = {"Heyfield Bonus DK": "Hayfield Bonus DK"}  # refuso nella fonte
STRING = r"(?:'((?:[^'\\]|\\.)*)'|\"((?:[^\"\\]|\\.)*)\")"


def field(text, key):
    match = re.search(rf"\b{key}:\s*{STRING}", text)
    return re.sub(r"\\(.)", r"\1", match[1] or match[2] or "").strip() if match else None


def shades(text):
    for block in re.split(r"\bsource:\s*\{", text)[1:]:
        source, _, colors = block.partition("colors:")
        if re.search(r"\b(unavailable|unlisted)\s*:", source):
            continue
        url = field(source, "href")
        for item in re.findall(r"\{([^{}]*\bhex:[^{}]*)\}", colors):
            color = re.search(r"hex:\s*['\"]#([0-9a-fA-F]{6})['\"]", item)
            name = field(item, "name")
            if color and name and not re.search(r"\b(unavailable|unlisted)\w*\s*:", item):
                yield url, color[1].upper(), " ".join(name.split())


def main(root, target):
    lines, yarns, total = [], 0, 0
    for brand, label in BRANDS.items():
        for yarn in sorted(os.listdir(os.path.join(root, brand))):
            folder = os.path.join(root, brand, yarn)
            if not os.path.isfile(os.path.join(folder, "colorways.ts")):
                continue
            meta = open(os.path.join(folder, "yarn.ts"), encoding="utf-8").read()
            name, weight = field(meta, "name"), field(meta, "weightId")
            grams = re.search(r"grams:\s*([\d.]+)", meta)
            yards = re.search(r"yards:\s*([\d.]+)", meta)
            if weight not in WEIGHTS or SKIP.search(name) or not grams or not yards:
                continue
            found = list(dict.fromkeys(shades(open(os.path.join(folder, "colorways.ts"), encoding="utf-8").read())))
            if len(found) < 15:
                continue
            metres = METRES.get((brand, name), round(float(yards[1]) * 0.9144))
            lines.append("\t".join(["Y", label, NAMES.get(name, name), WEIGHTS[weight], str(metres), f"{float(grams[1]):g}", found[0][0]]))
            lines += [f"C\t{color}\t{shade}" for _, color, shade in found]
            yarns += 1
            total += len(found)
    with open(target, "w", encoding="utf-8", newline="\n") as out:
        out.write("# Yarn colorways from https://temperature-blanket.com licensed under CC BY 4.0, selected and reformatted\n")
        out.write("\n".join(lines) + "\n")
    print(f"{yarns} filati, {total} tinte")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
