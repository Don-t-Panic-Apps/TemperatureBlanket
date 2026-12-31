#!/usr/bin/env python3
"""Genera il sito: python3 sito/genera.py --schermate app/build/screenshots/sito --app app-release.apk --in _site

Senza --app il pulsante diventa «Il download arriva a breve».
"""
import argparse
import html
import json
import shutil
import string
import urllib.request
from pathlib import Path

from testi import EN, IT

HERE = Path(__file__).parent
ROOT = HERE.parent
APP = "temperature-blanket.apk"
# I social vogliono indirizzi completi, anche per l'immagine di anteprima.
HOME = "https://don-t-panic-apps.github.io/TemperatureBlanket/"
ORG = "Don't Panic Apps"
ORG_URL = "https://don-t-panic-apps.github.io/"
# L'immagine del profilo su GitHub, usata finché non c'è un logo in sito/organizzazione.png.
ORG_LOGO = "https://avatars.githubusercontent.com/u/375123362?s=200&v=4"
# Le palette dell'app, con i nomi che lei stessa dà ai colori.
PALETTES = json.loads((HERE / "colori.json").read_text())


def logo(out):
    """Copia o scarica il logo dell'organizzazione. Senza rete il sito si genera lo stesso, solo con il nome."""
    own = HERE / "organizzazione.png"
    try:
        data = own.read_bytes() if own.exists() else urllib.request.urlopen(ORG_LOGO, timeout=20).read()
    except OSError as error:
        print(f"Logo dell'organizzazione non disponibile: {error}")
        return False
    (out / "organizzazione.png").write_bytes(data)
    return True


def page(t, mb, has_logo, template="modello.html"):
    e = html.escape
    lang = t["lang"]

    def radio(group, value, label, checked, extra=""):
        return f'<label><input type="radio" name="{group}" value="{value}"{" checked" if checked else ""}><span>{extra}{e(label)}</span></label>'

    def stripes(colours):
        step = 100 / len(colours)
        return ",".join(f"{c} {i * step:.1f}% {(i + 1) * step:.1f}%" for i, c in enumerate(colours))

    button = (
        f'<a class="button" href="{t["base"]}{APP}" download>{e(t["download"])}</a>\n<p class="note">{e(t["size"].format(mb=mb))}</p>'
        if mb else f'<p class="button off">{e(t["soon"])}</p>\n<p class="note">{e(t["soon_note"])}</p>'
    )

    def phone(name, alt, lazy=True):
        return (f'<img src="{t["base"]}img/{t["lang"]}/{name}.png" width="1080" height="1920" alt="{e(alt)}"'
                + (' loading="lazy">' if lazy else ">"))

    values = {k: e(v) for k, v in t.items() if isinstance(v, str) and k not in ("credits", "made")}
    values.update(
        home=HOME, address=HOME + t["path"], preview=f"{HOME}anteprima-{lang}.jpg",
        credits=t["credits"], button=button,
        made=t["made"].format(org=f'<a href="{ORG_URL}">{e(ORG)}</a>'),
        org_url=ORG_URL,
        org_mark=f'<img src="{t["base"]}organizzazione.png" width="96" height="96" alt="" loading="lazy">' if has_logo else "",
        org_logo=f'<a href="{ORG_URL}"><img src="{t["base"]}organizzazione.png" width="64" height="64" alt="{e(ORG)}"></a>' if has_logo else "",
        how="\n".join(f"<li><h3>{e(a)}</h3><p>{e(b)}</p></li>" for a, b in t["how"]),
        shots="\n".join(f'<li>{phone(n, alt)}<div><h3>{e(a)}</h3><p>{e(b)}</p></div></li>' for n, a, b, alt in t["shots"]),
        palettes="\n".join(
            radio("palette", p["id"], p["label"][lang], i == 0, f'<i style="background:linear-gradient(90deg,{stripes(p["colours"])})"></i>')
            for i, p in enumerate(PALETTES)
        ),
        models="\n".join(radio("model", k, v, i == 0) for i, (k, v) in enumerate(t["models"])),
        patterns="\n".join(radio("pattern", k, v, i == 0) for i, (k, v) in enumerate(t["patterns"])),
        extra="\n".join(f"<li>{e(x)}</li>" for x in t["extra"]),
        install="\n".join(f"<li><h3>{e(a)}</h3><p>{b}</p></li>" for a, b in t["install"]),
        faq="\n".join(f"<details><summary>{e(q)}</summary><p>{e(a)}</p></details>" for q, a in t["faq"]),
        data=json.dumps(
            {**t["live"], "palettes": [{"id": p["id"], "colours": p["colours"], "names": p["names"][lang]} for p in PALETTES]}, ensure_ascii=False,
        ).replace("<", "\\u003c"),
        privacy="\n".join((f"<h2>{e(a)}</h2>\n" if a else "") + "\n".join(f"<p>{x}</p>" for x in b) for a, b in t["privacy"]),
        redirect='<script src="lingua.js"></script>' if t["lang"] == "en" else "",
    )
    return string.Template((HERE / template).read_text()).substitute(values)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--schermate", type=Path)
    p.add_argument("--app", type=Path)
    p.add_argument("--in", dest="out", type=Path, default=ROOT / "_site")
    a = p.parse_args()
    shutil.rmtree(a.out, ignore_errors=True)
    (a.out / "it").mkdir(parents=True)
    (a.out / "font").mkdir()
    for f in ("stile.css", "lana.js", "maglia.js", "lingua.js", "anteprima-it.jpg", "anteprima-en.jpg"):
        shutil.copy(HERE / f, a.out)
    shutil.copy(ROOT / "docs/logo.svg", a.out)
    for f in (ROOT / "app/src/main/res/font").glob("*.ttf"):
        shutil.copy(f, a.out / "font")
    for f in (ROOT / "docs/licenze").glob("*.txt"):
        shutil.copy(f, a.out / "font")
    mb = None
    if a.app:
        shutil.copy(a.app, a.out / APP)
        mb = max(1, round(a.app.stat().st_size / 1e6))
    has_logo = logo(a.out)
    for t in (IT, EN):
        target = a.out / "img" / t["lang"]
        target.mkdir(parents=True)
        for name, *_ in t["shots"]:
            source = a.schermate / t["lang"] / f"{name}.png" if a.schermate else None
            if source and source.exists():
                shutil.copy(source, target)
            else:
                raise SystemExit(f"Manca la schermata {t['lang']}/{name}.png: esegui prima i test dell'app.")
        (a.out / t["path"] / "index.html").write_text(page(t, mb, has_logo))
        (a.out / t["path"] / "privacy.html").write_text(page(t, mb, has_logo, "privacy.html"))
    print(f"Sito pronto in {a.out}" + ("" if mb else ", senza download: manca l'app firmata"))


if __name__ == "__main__":
    main()
