#!/usr/bin/env python3
"""Genera il sito: python3 sito/genera.py --schermate app/build/screenshots/sito --app app-release.apk --in _site

Senza --app il pulsante diventa «Il download arriva a breve».
"""
import argparse
import html
import json
import shutil
import string
from pathlib import Path

from testi import EN, IT

HERE = Path(__file__).parent
ROOT = HERE.parent
APP = "temperature-blanket.apk"


def page(t, mb, template="modello.html"):
    e = html.escape
    button = (
        f'<a class="button" href="{t["base"]}{APP}" download>{e(t["download"])}</a>\n<p class="note">{e(t["size"].format(mb=mb))}</p>'
        if mb else f'<p class="button off">{e(t["soon"])}</p>\n<p class="note">{e(t["soon_note"])}</p>'
    )

    def phone(name, alt, lazy=True):
        return (f'<img class="phone" src="{t["base"]}img/{t["lang"]}/{name}.png" width="1080" height="1920" alt="{e(alt)}"'
                + (' loading="lazy">' if lazy else ">"))

    values = {k: e(v) for k, v in t.items() if isinstance(v, str) and k not in ("credits",)}
    values.update(
        credits=t["credits"], button=button, hero=phone(t["shots"][0][0], t["shots"][0][3], lazy=False),
        how="\n".join(f"<li><h3>{e(a)}</h3><p>{e(b)}</p></li>" for a, b in t["how"]),
        shots="\n".join(f'<li>{phone(n, alt)}<div><h3>{e(a)}</h3><p>{e(b)}</p></div></li>' for n, a, b, alt in t["shots"]),
        makes="\n".join(f"<li>{e(m)}</li>" for m in t["makes"]),
        extra="\n".join(f"<li>{e(x)}</li>" for x in t["extra"]),
        install="\n".join(f"<li><h3>{e(a)}</h3><p>{b}</p></li>" for a, b in t["install"]),
        faq="\n".join(f"<details><summary>{e(q)}</summary><p>{e(a)}</p></details>" for q, a in t["faq"]),
        data=json.dumps({"names": t["names"], "today": t["today"], "degrees": t["degrees"]}, ensure_ascii=False),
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
    for f in ("stile.css", "maglia.js", "lingua.js"):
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
    for t in (IT, EN):
        target = a.out / "img" / t["lang"]
        target.mkdir(parents=True)
        for name, *_ in t["shots"]:
            source = a.schermate / t["lang"] / f"{name}.png" if a.schermate else None
            if source and source.exists():
                shutil.copy(source, target)
            else:
                raise SystemExit(f"Manca la schermata {t['lang']}/{name}.png: esegui prima i test dell'app.")
        (a.out / t["path"] / "index.html").write_text(page(t, mb))
        (a.out / t["path"] / "privacy.html").write_text(page(t, mb, "privacy.html"))
    print(f"Sito pronto in {a.out}" + ("" if mb else ", senza download: manca l'app firmata"))


if __name__ == "__main__":
    main()
