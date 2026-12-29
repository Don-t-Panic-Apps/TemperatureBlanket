#!/usr/bin/env python3
"""Disegna le anteprime mostrate quando si condivide il sito, 1200×630.

Usa la finestra vera del sito, quindi va lanciato dopo sito/genera.py:
python3 tools/anteprima_social.py _site [percorso di Chrome]
"""
import sys
from pathlib import Path

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).parent.parent
SITE = Path(sys.argv[1]).resolve()
DAY = 285  # Autunno: l'albero è arancione e la coperta ha già quasi tutti i colori.
PAGES = {
    "it": ("it/index.html", "Un anno di tempo,<br>una riga alla volta", "App gratuita per Android"),
    "en": ("index.html", "A year of weather,<br>one row at a time", "Free app for Android"),
}
CARD = """<!doctype html><meta charset="utf-8"><style>
@font-face{font-family:G;src:url(%(fonts)s/grandstander_700.ttf)}@font-face{font-family:N;src:url(%(fonts)s/nunito_700.ttf)}
body{margin:0;width:1200px;height:630px;overflow:hidden;position:relative;background:#FBF0F1;color:#4A2C3A}
#strip{position:absolute;left:0;top:0;width:64px;height:630px}#view{position:absolute;right:44px;top:22px;width:512px}
div{position:absolute;left:118px;top:0;height:630px;display:flex;flex-direction:column;justify-content:center}
h1{font:700 80px/1 G;margin:0 0 26px}p{font:700 41px/1.15 G;margin:0 0 38px;color:#B24A6C}
span{align-self:flex-start;font:700 26px/1 N;background:#F9DCE3;color:#5A1C33;border-radius:99px;padding:17px 28px 18px;border:3px dashed #B24A6C}</style>
<canvas id="strip"></canvas><img id="view" src="%(view)s"><div><h1>Temperature<br>Blanket</h1><p>%(line)s</p><span>%(note)s</span></div>
<script>%(wool)s
const [g, w, h] = sharp(document.getElementById("strip"))
cloth(g, 0, 0, w, h, 365, i => yarn(364 - i), (x, y, a, b) => g.rect(x, y, a, b), 16)
Promise.all([document.fonts.ready, document.getElementById("view").decode()]).then(() => document.body.dataset.ready = 1)</script>"""

with sync_playwright() as p:
    browser = p.chromium.launch(executable_path=sys.argv[2] if len(sys.argv) > 2 else None)
    temp = ROOT / "build/anteprima.html"
    temp.parent.mkdir(exist_ok=True)
    for language, (path, line, note) in PAGES.items():
        site = browser.new_page(viewport={"width": 1280, "height": 1000}, device_scale_factor=2, reduced_motion="reduce", locale="en-GB")
        site.goto((SITE / path).as_uri())
        site.evaluate(f'const d = document.getElementById("day"); d.value = {DAY}; d.dispatchEvent(new Event("input"))')
        site.wait_for_timeout(600)
        view = site.evaluate('document.getElementById("window").toDataURL("image/png")')
        temp.write_text(CARD % dict(fonts=(ROOT / "app/src/main/res/font").as_uri(), view=view, line=line, note=note, wool=(ROOT / "sito/lana.js").read_text()))
        card = browser.new_page(viewport={"width": 1200, "height": 630})
        card.goto(temp.as_uri())
        card.wait_for_selector("[data-ready]")
        card.screenshot(path=ROOT / f"sito/anteprima-{language}.jpg", type="jpeg", quality=90)
    temp.unlink()
    browser.close()
