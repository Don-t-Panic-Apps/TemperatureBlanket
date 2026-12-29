#!/usr/bin/env python3
"""Disegna icona e copertina per il Play Store. Serve Playwright con Chrome: python3 tools/grafica_store.py [percorso di Chrome]"""
import re
import sys
from pathlib import Path

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).parent.parent
OUT = ROOT / "fastlane/metadata/android"
TEXTS = {"it-IT": ("Un anno di tempo,<br>una riga alla volta"), "en-GB": ("A year of weather,<br>one row at a time")}
wool = (ROOT / "sito/maglia.js").read_text().split("const scarf =")[0]
fonts = (ROOT / "app/src/main/res/font").as_uri()
# Il negozio arrotonda da sé gli angoli dell'icona.
icon = re.sub(r'rx="16"', 'rx="0"', (ROOT / "docs/logo.svg").read_text())

COVER = """<meta charset=utf-8><style>
@font-face{font-family:G;src:url(%s/grandstander_700.ttf)}
body{margin:0;width:1024px;height:500px;background:#FBF0F1;overflow:hidden;position:relative}
h1,p{position:absolute;left:64px;margin:0;font-family:G;color:#4A2C3A}
h1{top:128px;font-size:70px;line-height:1.02}p{top:300px;font-size:33px;line-height:1.2;color:#B24A6C}
canvas{position:absolute;left:0;top:0;width:1024px;height:500px}</style>
<canvas id=c></canvas><h1>Temperature<br>Blanket</h1><p>%s</p>
<script>%s
document.fonts.ready.then(() => {
  const [g] = sharp(document.getElementById("c"))
  cloth(g, 560, 74, 470, 440, 122, i => yarn(i * 3), (x, y, w, h) => g.rect(x, y, w, h), 17)
  g.lineCap = "round"
  for (const [c, w, d] of [["#A97B45", 13, 2], ["#DDB47C", 8.5, 0]]) { g.strokeStyle = c; g.lineWidth = w; g.beginPath(); g.moveTo(530, 72 + d); g.lineTo(1030, 72 + d); g.stroke() }
  g.fillStyle = "#B24A6C"; g.beginPath(); g.arc(528, 73, 13, 0, 7); g.fill()
  g.translate(588, 166); sheep(g, 330, "#B24A6C"); document.body.dataset.ready = 1
})</script>"""

with sync_playwright() as p:
    browser = p.chromium.launch(executable_path=sys.argv[1] if len(sys.argv) > 1 else None)
    temp = ROOT / "build/store.html"
    temp.parent.mkdir(exist_ok=True)
    for language, line in TEXTS.items():
        folder = OUT / language / "images"
        folder.mkdir(parents=True, exist_ok=True)
        page = browser.new_page(viewport={"width": 1024, "height": 500})
        temp.write_text(COVER % (fonts, line, wool))
        page.goto(temp.as_uri())
        page.wait_for_selector("[data-ready]")
        page.screenshot(path=folder / "featureGraphic.png")
        page.set_viewport_size({"width": 512, "height": 512})
        page.set_content(f"<style>body{{margin:0;background:transparent}}svg{{display:block}}</style>{icon}")
        page.screenshot(path=folder / "icon.png", omit_background=True)
    temp.unlink()
    browser.close()
