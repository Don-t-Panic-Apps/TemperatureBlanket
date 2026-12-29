// Le parti vive della pagina: finestra, gomitolo che rotola, telefono e laboratorio dei colori.
const $ = id => document.getElementById(id)
const data = JSON.parse($("data").textContent)
const calm = matchMedia("(prefers-reduced-motion: reduce)")
let palette = data.palettes[0]
const clamp = (x, a = 0, b = 1) => Math.max(a, Math.min(b, x))
const ease = x => 1 - (1 - x) ** 3

/** Una tela che si disegna solo quando serve e solo mentre si vede. */
function scene(canvas, paint) {
  const s = { visible: false, moving: false, last: 0, g: null, w: 0, h: 0 }
  const frame = now => {
    s.queued = false
    if (!s.g) [s.g, s.w, s.h] = sharp(canvas)
    s.g.clearRect(0, 0, s.w, s.h)
    paint(s, Math.min(60, now - (s.last || now)), now)
    s.last = now
    if (s.moving && s.visible && !document.hidden) s.ask(); else s.last = 0
  }
  s.ask = () => { if (!s.queued) { s.queued = true; requestAnimationFrame(frame) } }
  s.resize = () => { s.g = null; s.ask() }
  new IntersectionObserver(([e]) => { s.visible = e.isIntersecting; if (s.visible) s.ask() }, { rootMargin: "80px" }).observe(canvas)
  document.addEventListener("visibilitychange", () => { if (s.visible) s.ask() })
  scenes.push(s)
  return s
}
const scenes = []

/** Disegni pesanti già pronti, uno per colore. */
const flock = new Map()
function sheepImage(colour, size) {
  const ratio = Math.min(3, devicePixelRatio || 1), key = colour + size
  if (!flock.has(key)) {
    const c = document.createElement("canvas"); c.width = c.height = Math.round(size * ratio)
    const g = c.getContext("2d"); g.scale(ratio, ratio); sheep(g, size, colour); flock.set(key, c)
  }
  return flock.get(key)
}
function offscreen(w, h, paint) {
  const ratio = Math.min(3, devicePixelRatio || 1), c = document.createElement("canvas")
  c.width = Math.round(w * ratio); c.height = Math.round(h * ratio)
  const g = c.getContext("2d"); g.scale(ratio, ratio); paint(g); return c
}
function needle(g, x1, x2, y, k = 1) {
  g.lineCap = "round"
  for (const [c, w, d] of [["#A97B45", 8, 1.5], ["#DDB47C", 5, 0]]) { g.strokeStyle = c; g.lineWidth = w * k; g.beginPath(); g.moveTo(x1, y + d * k); g.lineTo(x2, y + d * k); g.stroke() }
  g.fillStyle = "#B24A6C"; g.beginPath(); g.arc(x2 + 5 * k, y + k, 7 * k, 0, 7); g.fill()
}

/* La sciarpa accanto alla pagina: un anno intero, che si lavora mentre si legge. */
const scarf = $("scarf")
let strip = null
function drawStrip() {
  const [g, , height] = sharp(scarf), width = parseFloat(css("--scarf")) || 26
  strip = { g, width, height, ratio: scarf.width / scarf.getBoundingClientRect().width }
  strip.cloth = document.createElement("canvas")
  strip.cloth.width = Math.round(width * strip.ratio); strip.cloth.height = scarf.height
  const c = strip.cloth.getContext("2d"); c.scale(strip.ratio, strip.ratio)
  // Dall'alto in basso, come si legge: la cima è gennaio.
  c.translate(0, height); c.scale(1, -1)
  cloth(c, 0, 0, width, height, 365, yarn, (x, y, w, h) => c.rect(x, y, w, h), width > 50 ? 14 : 8.7)
  strip.empty = css("--empty")
  work()
}
function work() {
  if (!strip) return
  const { g, width, height, ratio } = strip, room = document.documentElement.scrollHeight - innerHeight
  const read = room > 0 ? Math.min(1, scrollY / room) : 1, visible = Math.min(height, innerHeight)
  const done = Math.max(.12, .12 + .88 * read) * visible
  g.clearRect(0, 0, width + 12, height)
  g.fillStyle = strip.empty; g.fillRect(width * .5 - 1, done, 2, height - done)
  const pixels = Math.max(1, Math.round(done * ratio * height / visible))
  g.drawImage(strip.cloth, 0, 0, strip.cloth.width, Math.min(strip.cloth.height, pixels), 0, 0, width, done)
  if (read < .995) {
    g.lineCap = "round"
    for (const [colour, w, dy] of [["#A97B45", 7, 1], ["#DDB47C", 4.5, 0]]) {
      g.strokeStyle = colour; g.lineWidth = w; g.beginPath(); g.moveTo(-6, done + dy); g.lineTo(width + 5, done + dy); g.stroke()
    }
  }
}

/* La finestra: un anno che passa, la coperta che cresce e la pecorella che ci sale sopra. */
const slider = $("day"), toggle = $("play")
const live = { day: 30, playing: !calm.matches, rest: 0, hop: 0, flakes: [], year: null }
const mix = (a, b, t) => "#" + [0, 2, 4].map(i => Math.round(parseInt(a.substr(1 + i, 2), 16) * (1 - t) + parseInt(b.substr(1 + i, 2), 16) * t).toString(16).padStart(2, "0")).join("")
function along(stops, x) {
  for (let i = 1; i < stops.length; i++) if (x <= stops[i][0]) return mix(stops[i - 1][1], stops[i][1], clamp((x - stops[i - 1][0]) / (stops[i][0] - stops[i - 1][0])))
  return stops[stops.length - 1][1]
}
const raining = day => Math.sin(day / 2.3) + Math.sin(day / 5.1) > 1.15
function hill(g, y, h, lift, colour) {
  g.fillStyle = colour; g.beginPath(); g.moveTo(-10, 430); g.lineTo(-10, y)
  g.bezierCurveTo(110, y - h, 230, y + lift, 330, y - h * .4); g.bezierCurveTo(410, y - h, 470, y - h * .3, 530, y); g.lineTo(530, 430); g.fill()
}
const windowScene = scene($("window"), (s, passed, now) => {
  const g = s.g, day = Math.min(364, Math.floor(live.day)), t = temperature(day), k = s.w / 520
  if (s.moving && live.playing) {
    if (live.rest > 0) { live.rest -= passed; if (live.rest <= 0) live.day = 0 } else {
      live.day += passed * .0165
      if (live.day >= 364.9) { live.day = 364.9; live.rest = 2600 }
    }
    slider.value = Math.floor(live.day); tell(false)
  }
  g.save(); g.scale(k, k)
  const frame = () => { g.beginPath(); g.roundRect(26, 14, 468, 398, [200, 200, 22, 22]) }
  g.save(); frame(); g.clip()
  const smooth = season(day)
  const sky = g.createLinearGradient(0, 0, 0, 400)
  sky.addColorStop(0, along([[4, "#9FB7D3"], [12, "#9CCBE6"], [25, "#7CC3E8"]], smooth)); sky.addColorStop(1, along([[4, "#E3E8F0"], [14, "#E4F1EE"], [25, "#FDEBC4"]], smooth))
  g.fillStyle = sky; g.fillRect(0, 0, 520, 420)
  // Il sole sale con la bella stagione e gira piano i suoi raggi.
  const wet = t > 3 && raining(day), sun = 230 - 9 * (smooth - 5)
  g.save(); g.translate(402, Math.max(74, sun)); g.globalAlpha = wet || t <= 3 ? .35 : 1
  g.strokeStyle = "#F9C46B"; g.lineWidth = 6; g.lineCap = "round"; g.rotate(now / 9000)
  for (let i = 0; i < 12; i++) { g.rotate(Math.PI / 6); g.beginPath(); g.moveTo(44, 0); g.lineTo(44 + clamp(t / 25) * 18 + 3, 0); g.stroke() }
  g.fillStyle = "#F9C46B"; g.beginPath(); g.arc(0, 0, 33, 0, 7); g.fill(); g.restore()
  const cloud = (x, y, z, c) => { g.fillStyle = c; for (const [a, b, r] of [[0, 0, 24], [26, -12, 28], [54, -2, 24], [28, 8, 26]]) { g.beginPath(); g.arc(x + a * z, y + b * z, r * z, 0, 7); g.fill() } }
  const drift = now / 90, grey = wet ? "#A9B6C6" : "#FFFFFFD9"
  cloud((drift % 640) - 90, 120, 1, grey); cloud(((drift * .6 + 330) % 640) - 90, 84, .75, grey); if (wet) cloud(((drift * .8 + 180) % 640) - 90, 150, 1.15, "#97A6B8")
  const ground = along([[0, "#F5F8FC"], [40, "#EAF0EE"], [75, "#A9C98B"], [150, "#7DB36B"], [230, "#94B062"], [285, "#C9A45A"], [330, "#C2B08A"], [352, "#F5F8FC"], [365, "#F5F8FC"]], day)
  hill(g, 330, 70, 30, mix(ground, "#8FA7B8", .28)); hill(g, 366, 34, 10, ground)
  // L'albero: fiori, foglie, autunno e rami spogli.
  g.strokeStyle = "#7A5B4B"; g.lineCap = "round"
  for (const [x1, y1, x2, y2, w] of [[88, 372, 88, 286, 13], [88, 322, 62, 288, 7], [88, 312, 116, 280, 7], [88, 290, 88, 258, 7]]) { g.lineWidth = w; g.beginPath(); g.moveTo(x1, y1); g.lineTo(x2, y2); g.stroke() }
  const leaves = day < 70 ? 0 : day < 110 ? (day - 70) / 40 : day < 290 ? 1 : clamp(1 - (day - 290) / 35)
  if (leaves > 0) {
    const foliage = along([[70, "#F7C6D0"], [115, "#F4B3C2"], [135, "#8FBF74"], [230, "#6FA65C"], [270, "#E3A548"], [315, "#C9683C"]], day)
    for (const [x, y, r] of [[56, 272, 30], [118, 266, 32], [88, 240, 36], [84, 276, 32]]) { g.fillStyle = foliage; g.beginPath(); g.arc(x, y, r * leaves, 0, 7); g.fill() }
  }
  // Neve o pioggia, secondo i gradi del giorno.
  const kind = t <= 3 ? "snow" : wet ? "rain" : ""
  while (live.flakes.length < 70) live.flakes.push({ x: Math.random() * 520, y: Math.random() * 420, z: .5 + Math.random() })
  if (kind) for (const f of live.flakes) {
    f.y += passed * (kind === "snow" ? .045 : .42) * f.z; f.x += kind === "snow" ? Math.sin(now / 700 + f.z * 9) * .5 : -passed * .05
    if (f.y > 420) { f.y = -8; f.x = Math.random() * 540 }
    if (kind === "snow") { g.fillStyle = "#FFFFFF"; g.beginPath(); g.arc(f.x, f.y, 3.4 * f.z, 0, 7); g.fill() } else { g.strokeStyle = "#7E9BB8"; g.lineWidth = 2; g.beginPath(); g.moveTo(f.x, f.y); g.lineTo(f.x - 2, f.y + 13 * f.z); g.stroke() }
  }
  g.restore()
  g.strokeStyle = css("--frame"); g.lineWidth = 15; frame(); g.stroke()
  g.lineWidth = 8; g.beginPath(); g.moveTo(260, 14); g.lineTo(260, 412); g.moveTo(26, 226); g.lineTo(494, 226); g.stroke()
  g.lineCap = "round"; g.lineWidth = 20; g.beginPath(); g.moveTo(16, 416); g.lineTo(504, 416); g.stroke()
  // La coperta: la stoffa dell'anno è pronta, se ne mostra quanta ne è stata lavorata.
  const W = 290, H = 318, X = 115, bottom = 604
  live.year ||= offscreen(W, H, c => cloth(c, 0, 0, W, H, 365, yarn, (x, y, w, h) => c.roundRect(x, y, w, h, [0, 0, 10, 10]), 17))
  const tall = Math.max(6, H * (live.day + 1) / 365), top = bottom - tall, r = live.year.height / H
  g.drawImage(live.year, 0, live.year.height - tall * r, live.year.width, tall * r, X, top, W, tall)
  needle(g, X - 34, X + W + 26, top, 1.35)
  live.hop = Math.max(0, live.hop - passed / 620)
  const jump = Math.sin(live.hop * Math.PI) * 62, sway = live.playing && !calm.matches ? Math.sin(now / 420) * .022 : 0
  g.save(); g.translate(260, top + 4 - jump); g.rotate(sway); g.drawImage(sheepImage(yarn(day), 212), -106, -201, 212, 212); g.restore()
  g.restore()
})
function tell(aloud) {
  const day = Math.min(364, Math.floor(live.day)), t = Math.round(temperature(day)), date = new Date(2026, 0, 1 + day)
  const when = new Intl.DateTimeFormat(document.documentElement.lang === "en" ? "en-GB" : "it", { day: "numeric", month: "long" }).format(date)
  const what = `${t < 0 ? "−" : ""}${Math.abs(t)} ${Math.abs(t) === 1 ? data.degree : data.degrees}, ${palette.names[band(temperature(day))]}`
  if ($("date").textContent !== when) { $("date").textContent = when; $("what").textContent = what; $("dot").style.background = yarn(day) }
  if (aloud) slider.setAttribute("aria-valuetext", `${when}, ${what}`)
}
function play(on) {
  live.playing = on; toggle.textContent = on ? data.pause : data.play
  windowScene.moving = on || live.hop > 0; windowScene.ask()
}
slider.addEventListener("input", () => { live.day = +slider.value; live.rest = 0; play(false); tell(true); windowScene.ask() })
toggle.addEventListener("click", () => { if (live.day >= 364) live.day = 0; play(!live.playing) })
$("window").addEventListener("click", () => {
  if (calm.matches) return
  live.hop = 1; windowScene.moving = true; windowScene.ask()
  setTimeout(() => { if (!live.playing) { windowScene.moving = false } }, 700)
})

/* Il gomitolo che rotola da un passo all'altro. */
const roll = scene($("roll"), s => {
  const box = $("roll").getBoundingClientRect(), p = calm.matches ? 1 : clamp((innerHeight * .92 - box.top) / (innerHeight * .62))
  const { g, w, h } = s, r = Math.min(30, h * .36), end = r + 4 + (w - 2 * r - 8) * p, base = h - 8
  const wave = x => base - 5 - Math.sin(x / 26) * 5
  g.strokeStyle = COLOURS[band(4 + 26 * p)]; g.lineWidth = 5; g.lineCap = "round"; g.beginPath(); g.moveTo(4, wave(4))
  for (let x = 8; x < end; x += 4) g.lineTo(x, wave(x))
  g.lineTo(end, base - 2); g.stroke()
  g.save(); g.translate(end, base - r); g.rotate(end / r); ball(g, 0, 0, r, COLOURS[band(4 + 26 * p)], false); g.restore()
})

/* Il telefono e i titoli restano fermi insieme: scorrendo, o toccando un titolo, si apre la schermata giusta. */
const story = $("story"), pin = $("pin"), chapters = [...story.querySelectorAll("li")], screens = $("screens")
let chapter = -1
function show(now) {
  if (now === chapter) return
  chapter = now
  chapters.forEach((li, i) => { li.classList.toggle("now", i === now); li.classList.toggle("done", i < now) });
  [...$("dots").children].forEach((dot, i) => dot.setAttribute("aria-current", i === now));
  [...screens.children].forEach((image, i) => { image.className = "screen " + (i === now ? "now" : i < now ? "past" : "next"); if (Math.abs(i - now) < 2) image.loading = "eager" })
  $("phone").style.setProperty("--tilt", calm.matches ? "0deg" : now % 2 ? "2deg" : "-2deg")
}
const pinned = () => getComputedStyle(pin).position === "sticky"
function turn() {
  if (!pinned()) { if (chapter < 0) show(0); return }
  const box = story.getBoundingClientRect(), room = box.height - pin.offsetHeight
  show(Math.min(chapters.length - 1, Math.floor(clamp(-box.top / room) * chapters.length)))
}
function open(i) {
  if (!pinned()) return show(i)
  const box = story.getBoundingClientRect(), room = box.height - pin.offsetHeight
  scrollTo({ top: scrollY + box.top + room * (i + .5) / chapters.length, behavior: calm.matches ? "auto" : "smooth" })
}
chapters.forEach((li, i) => {
  const image = li.querySelector("img"), title = li.querySelector("h3")
  image.loading = i < 2 ? "eager" : "lazy"; image.className = "screen"; screens.append(image)
  const button = document.createElement("button"), dot = document.createElement("button")
  button.type = dot.type = "button"; button.textContent = dot.ariaLabel = title.textContent
  title.replaceChildren(button); $("dots").append(dot)
  for (const b of [button, dot]) b.addEventListener("click", () => open(i))
})
document.documentElement.classList.add("alive")

/* Il laboratorio: colori, disegno e modello, lavorati riga per riga. */
const choice = { model: "blanket", pattern: "rows" }
const shapes = {
  blanket: [100, 30, 360, 370, g => (x, y, a, b) => g.roundRect(x, y, a, b, 10)],
  scarf: [222, 12, 116, 376, g => (x, y, a, b) => g.roundRect(x, y, a, b, 8)],
  hat: [120, 92, 320, 316, g => (x, y, a, b) => {
    g.moveTo(x + a * .04, y + b * .8); g.lineTo(x + a * .04, y + b * .55); g.bezierCurveTo(x + a * .06, y + b * .12, x + a * .3, y, x + a * .5, y)
    g.bezierCurveTo(x + a * .7, y, x + a * .94, y + b * .12, x + a * .96, y + b * .55); g.lineTo(x + a * .96, y + b * .8); g.closePath(); g.roundRect(x, y + b * .77, a, b * .23, 24)
  }],
  mine: [66, 14, 428, 400, g => (x, y, a, b) => {
    g.moveTo(x + a * .36, y); g.quadraticCurveTo(x + a * .5, y + b * .12, x + a * .64, y)
    for (const [u, v] of [[.76, .05], [1, .62], [.86, .7], [.75, .42], [.75, 1], [.25, 1], [.25, .42], [.14, .7], [0, .62], [.24, .05]]) g.lineTo(x + a * u, y + b * v)
    g.closePath()
  }],
}
const made = { cloth: null, progress: 1 }
const count = () => ({ hat: 53, mine: 122 })[choice.model] || 122
const dayOf = i => Math.min(364, Math.round((i * 365) / count()))
const low = i => COLOURS[band(temperature(dayOf(i)) - 5)], high = i => COLOURS[band(temperature(dayOf(i)) + 5)]
function weave() {
  const [x, y, w, h, shape] = shapes[choice.model], n = count(), step = h / n
  return offscreen(560, 430, g => {
    if (choice.pattern === "rows") return cloth(g, x, y, w, h, n, i => yarn(dayOf(i)), shape(g), 14)
    if (choice.pattern === "minmax") return cloth(g, x, y, w, h, n * 2, i => (i % 2 ? high : low)(i >> 1), shape(g), 14)
    g.save(); g.beginPath(); shape(g)(x, y, w, h); g.clip()
    if (choice.pattern === "zigzag") {
      const teeth = Math.max(2, Math.round(w / 52)), a = w / teeth, deep = a * .42
      for (let i = -Math.ceil(deep / step); i < n; i++) {
        const base = y + h - i * step
        g.fillStyle = yarn(dayOf(Math.max(0, i))); g.beginPath(); g.moveTo(x, base)
        for (let j = 0; j < teeth; j++) { g.lineTo(x + (j + .5) * a, base - deep); g.lineTo(x + (j + 1) * a, base) }
        g.lineTo(x + w, y - 5); g.lineTo(x, y - 5); g.fill()
      }
    } else {
      const columns = choice.model === "scarf" ? 3 : 10, side = w / columns, lines = Math.round(h / side)
      for (let i = 0; i < columns * lines; i++) {
        const c = i % columns, l = Math.floor(i / columns), px = x + (l % 2 ? columns - 1 - c : c) * side, py = y + h - (l + 1) * side
        g.fillStyle = yarn(Math.round((i * 365) / (columns * lines))); g.fillRect(px, py, side + .6, side + .6)
        g.strokeStyle = "rgba(255,255,255,.4)"; g.lineWidth = 2
        for (const d of [.14, .3]) g.strokeRect(px + side * d, py + side * d, side * (1 - 2 * d), side * (1 - 2 * d))
        g.strokeStyle = "rgba(74,30,50,.3)"; g.strokeRect(px, py, side, side)
      }
    }
    if (choice.pattern === "zigzag") knit(g, x, y, w, h, 14, 11, "rgba(30,10,40,.22)", "rgba(255,255,255,.22)")
    g.restore()
  })
}
const studio = scene($("cloth"), (s, passed) => {
  const { g } = s, k = s.w / 560, [x, y, w, h] = shapes[choice.model]
  made.cloth ||= weave()
  made.progress = calm.matches ? 1 : clamp(made.progress + passed / 1500)
  if (made.progress >= 1) s.moving = false
  g.save(); g.scale(k, k)
  const p = ease(made.progress), top = y + h * (1 - p), r = made.cloth.height / 430
  g.globalAlpha = .13; g.drawImage(made.cloth, 0, 0, 560, 430); g.globalAlpha = 1
  g.drawImage(made.cloth, 0, top * r, made.cloth.width, (430 - top) * r, 0, top, 560, 430 - top)
  if (choice.model === "scarf") {
    g.strokeStyle = yarn(0); g.lineWidth = 5; g.lineCap = "round"
    for (let a = x + 7; a < x + w; a += 12) { g.beginPath(); g.moveTo(a, y + h); g.lineTo(a + 2, y + h + 32); g.stroke() }
  }
  if (made.progress < 1) needle(g, x - 24, x + w + 18, top, 1.2)
  if (choice.model === "hat" && p > .97) pompom(g, x + w / 2, y - 14, 46 * ease(clamp((p - .97) / .03)), yarn(364))
  g.restore()
})
function pompom(g, x, y, r, colour) {
  g.fillStyle = colour
  for (let i = 0; i < 14; i++) { const a = (i / 14) * 6.283; g.beginPath(); g.arc(x + r * .72 * Math.cos(a), y + r * .72 * Math.sin(a), r * .34, 0, 7); g.fill() }
  g.beginPath(); g.arc(x, y, r * .8, 0, 7); g.fill(); g.lineCap = "round"
  for (let i = 0; i < 22; i++) {
    const a = (i / 22) * 6.283, f = .25 + (i % 3) * .2
    g.strokeStyle = i % 2 ? "rgba(255,255,255,.4)" : "rgba(74,30,50,.22)"; g.lineWidth = r * .07
    g.beginPath(); g.moveTo(x + r * f * Math.cos(a), y + r * f * Math.sin(a)); g.lineTo(x + r * (f + .3) * Math.cos(a), y + r * (f + .3) * Math.sin(a)); g.stroke()
  }
}
/** Gli stessi conti dell'app, con filato aran a maglia rasata. */
function stitches() {
  if (choice.model === "mine") return null
  if (choice.pattern === "squares") return data.squares
  const straight = { blanket: 120, scarf: 30, hat: 50 }[choice.model] * 1.8, multiple = choice.pattern === "zigzag" ? 12 : choice.model === "hat" ? 8 : 1
  return data.caston.replace("{n}", Math.round((straight * (choice.pattern === "zigzag" ? 1.2 : 1)) / multiple) * multiple)
}
function remake() {
  const plain = choice.model === "hat" || choice.model === "mine", options = document.forms.lab.pattern
  for (const o of options) o.disabled = (o.value === "squares" && plain) || (o.value === "zigzag" && choice.model === "mine")
  if ([...options].find(o => o.value === choice.pattern).disabled) { choice.pattern = "rows"; options.value = "rows" }
  made.cloth = null; made.progress = 0; studio.moving = true; studio.ask()
  $("result").textContent = stitches() || data.own
}
document.forms.lab.addEventListener("change", e => {
  if (e.target.name === "palette") {
    palette = data.palettes.find(p => p.id === e.target.value); COLOURS = palette.colours
    live.year = null; $("date").textContent = ""; tell(false); paintBalls(); drawStrip(); windowScene.ask(); roll.ask(); flockScene.ask()
  } else choice[e.target.name] = e.target.value
  remake()
})

/* Le pecore da contare. */
const herd = { count: 0, jump: 1 }
const flockScene = scene($("herd"), (s, passed) => {
  const { g, w, h } = s, size = h * .74, p = herd.jump = calm.matches ? 1 : clamp(herd.jump + passed / 900)
  if (p >= 1) s.moving = false
  const colour = COLOURS[(herd.count + 4) % 9], from = w * .5 - size * 1.45, x = p >= 1 ? w * .5 - size / 2 : from + (w * .5 - size / 2 - from) * p
  g.fillStyle = css("--empty"); g.beginPath(); g.ellipse(w / 2, h * .93, size * .62, h * .035, 0, 0, 7); g.fill()
  g.drawImage(sheepImage(colour, Math.round(size)), x, h * .93 - size * .95 - Math.sin(p * Math.PI) * h * .2, size, size)
})
$("count").addEventListener("click", () => {
  herd.count++; herd.jump = 0; flockScene.moving = true; flockScene.ask()
  $("counted").textContent = (herd.count === 1 ? data.sheep1 : data.sheep).replace("{n}", herd.count) + (herd.count === 10 ? " " + data.asleep : "")
})

function paintBalls() { document.querySelectorAll(".extra li").forEach((li, i) => li.style.setProperty("--yarn", COLOURS[i % 9])); [...chapters, ...$("dots").children].forEach((x, i) => x.style.setProperty("--yarn", COLOURS[[0, 2, 4, 5, 7, 8][i % 6]])) }
for (const link of document.querySelectorAll("[data-lingua]")) link.addEventListener("click", () => { try { sessionStorage.lingua = link.dataset.lingua } catch (e) {} })
let waiting = false
addEventListener("scroll", () => { if (!waiting) { waiting = true; requestAnimationFrame(() => { waiting = false; work(); turn(); if (roll.visible) roll.ask() }) } }, { passive: true })
matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => { drawStrip(); scenes.forEach(s => s.ask()) })
let last = innerWidth
addEventListener("resize", () => { if (innerWidth !== last) { last = innerWidth; live.year = made.cloth = null; drawStrip(); scenes.forEach(s => s.resize()) } else work(); turn() })
addEventListener("load", () => { work(); turn() })
document.forms.lab.reset()
tell(true); play(live.playing); drawStrip(); paintBalls(); remake(); turn()
