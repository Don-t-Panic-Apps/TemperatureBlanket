// Disegni di lana del sito: gli stessi dell'app, con i colori di partenza.
const COLOURS = ["#2F5DA8", "#5F92C9", "#92BEDE", "#C7DFDC", "#FBF0B9", "#FACF7F", "#F4A25B", "#E26B46", "#BF2F35"]
const temperature = day => 15 - 10 * Math.cos((2 * Math.PI * (day - 20)) / 365) + 4 * Math.sin(day / 2.9) + 3 * Math.sin(day / 7.3)
const band = degrees => Math.max(0, Math.min(8, Math.floor(degrees / 5) + 1))
const yarn = day => COLOURS[band(temperature(day))]
const css = name => getComputedStyle(document.documentElement).getPropertyValue(name).trim()

function knit(g,x,y,w,h,sw,sh,dark,light){ // texture: gaps dark, highlight
 g.save();g.beginPath();g.rect(x,y,w,h);g.clip();g.lineCap='round'
 const n=Math.max(1,Math.round(w/sw));sw=w/n
 for(const [st,lw,dx] of [[dark,sw*.10,0],[light,sw*.10,sw*.16]]){g.strokeStyle=st;g.lineWidth=lw;g.beginPath()
 for(let r=-1;r*sh<h+sh;r++)for(let c=0;c<n;c++){const X=x+c*sw,Y=y+r*sh
  g.moveTo(X+dx,Y);g.lineTo(X+sw/2,Y+sh*.95-dx*.2);g.moveTo(X+sw-dx,Y);g.lineTo(X+sw/2,Y+sh*.95-dx*.2)}
 g.stroke()}g.restore()}
function ball(g,cx,cy,r,col){g.save();g.strokeStyle=col;g.lineWidth=r*.14;g.lineCap='round';g.beginPath();g.moveTo(cx-r*.2,cy+r*.93);g.bezierCurveTo(cx+r*.5,cy+r*1.15,cx+r*.8,cy+r*.75,cx+r*1.25,cy+r*.95);g.stroke()
 g.beginPath();g.arc(cx,cy,r,0,7);g.fillStyle=col;g.fill();g.clip();
 const set=(ang,off,cnt)=>{g.save();g.translate(cx,cy);g.rotate(ang);for(let i=0;i<cnt;i++){for(const [s,d] of [['rgba(30,10,40,.28)',0],['rgba(255,255,255,.35)',r*.06]]){g.strokeStyle=s;g.lineWidth=r*.055;g.beginPath();g.ellipse(0,off+i*r*.2+d,r*1.15,r*.55,0,Math.PI,2*Math.PI);g.stroke()}}g.restore()}
 set(-.6,-r*.25,8);g.save();g.beginPath();g.ellipse(cx+r*.35,cy-r*.45,r*.95,r*.62,.7,0,7);g.clip();g.fillStyle=col;g.fillRect(cx-r,cy-r,2*r,2*r);set(.75,-r*.55,8);g.restore();g.restore()}
function sheep(g,s,col){g.save();g.scale(s/100,s/100);const wool='#FFF7F1',sh='#EBD5D3',face='#7A5560',skin='#F3B7BE'
 const c=(x,y,r,f)=>{g.fillStyle=f;g.beginPath();g.arc(x,y,r,0,7);g.fill()},e=(x,y,a,b,t,f)=>{g.fillStyle=f;g.beginPath();g.ellipse(x,y,a,b,t,0,7);g.fill()}
 e(50,95,30,3.5,0,'rgba(74,44,58,.12)')
 e(39,91,6,5,0,face);e(61,91,6,5,0,face)
 const puffs=[];for(let i=0;i<11;i++){const t=i/11*Math.PI*2;puffs.push([50+25*Math.cos(t),66+17*Math.sin(t),10.5])}
 puffs.forEach(([x,y,r])=>c(x,y,r+1.4,sh));puffs.forEach(([x,y,r])=>c(x,y,r,wool));e(50,66,27,19,0,wool)
 g.strokeStyle=sh;g.lineWidth=1.6;g.lineCap='round';for(const [x,y] of [[33,72],[66,73],[42,82],[58,83],[72,64],[28,62]]){g.beginPath();g.arc(x,y,3.4,.4,2.6);g.stroke()}
 e(28,34,9.5,5,-.45,face);e(72,34,9.5,5,.45,face);e(27.5,34.5,6,2.8,-.45,skin);e(72.5,34.5,6,2.8,.45,skin)
 e(50,39,17.5,18.5,0,face)
 for(const f of [sh,wool]){const k=f==sh?1.2:0;for(const [x,y,r] of [[38,24,7],[46,20,8],[55,20,8],[63,25,7],[50,26,8]])c(x,y,r+k,f)}
 g.strokeStyle='#FFF1EC';g.lineWidth=1.9;for(const x of [42,58]){g.beginPath();g.arc(x,38,3.6,.25,Math.PI-.25);g.stroke()}
 c(37,45,3.2,'rgba(243,150,160,.65)');c(63,45,3.2,'rgba(243,150,160,.65)')
 e(50,45,2.6,1.7,0,skin);g.lineWidth=1.5;g.beginPath();g.arc(47.6,48,2.4,.2,2.6);g.stroke();g.beginPath();g.arc(52.4,48,2.4,.5,2.9);g.stroke()
 // scarf
 const scarf=()=>{g.beginPath();g.moveTo(30,53);g.quadraticCurveTo(50,67,70,53);g.quadraticCurveTo(74,58,70,63);g.quadraticCurveTo(50,76,30,63);g.quadraticCurveTo(26,58,30,53);g.closePath()}
 const tail=()=>{g.beginPath();g.roundRect(57,62,11,23,3)}
 g.fillStyle=col;tail();g.fill();g.save();tail();g.clip();knit(g,57,62,11,23,3.7,3.6,'rgba(74,30,50,.28)','rgba(255,255,255,.3)');g.restore()
 g.strokeStyle=col;g.lineWidth=1.7;for(let i=0;i<4;i++){g.beginPath();g.moveTo(58.6+i*2.6,84);g.lineTo(58.4+i*2.7,89);g.stroke()}
 g.fillStyle=col;scarf();g.fill();g.save();scarf();g.clip();knit(g,26,52,48,24,4,4,'rgba(74,30,50,.28)','rgba(255,255,255,.3)');g.restore()
 g.restore()}

/** Prepara una tela nitida e restituisce il contesto, con misure in pixel CSS. */
function sharp(canvas) {
  const ratio = Math.min(3, devicePixelRatio || 1), { width, height } = canvas.getBoundingClientRect()
  canvas.width = Math.round(width * ratio); canvas.height = Math.round(height * ratio)
  const g = canvas.getContext("2d"); g.scale(ratio, ratio)
  return [g, width, height]
}

/** Una stoffa con la forma data; row dice il colore di ogni riga, dal basso. */
function cloth(g, x, y, w, h, count, row, shape, stitch) {
  g.save(); g.beginPath(); shape(x, y, w, h); g.clip()
  const step = h / count
  for (let i = 0; i < count; i++) { g.fillStyle = row(i); g.fillRect(x, y + h - (i + 1) * step, w, step + .7) }
  knit(g, x, y, w, h, stitch, stitch * .8, "rgba(30,10,40,.26)", "rgba(255,255,255,.26)")
  g.restore()
}

const scarf = document.getElementById("scarf"), sheepCanvas = document.getElementById("sheep"), ballCanvas = document.getElementById("ball"), makes = document.getElementById("makes")
let strip = null

/** La sciarpa accanto alla pagina: un anno intero, che si lavora mentre si legge. */
function drawStrip() {
  const [g, , height] = sharp(scarf), width = parseFloat(css("--scarf")) || 26
  strip = { g, width, height, ratio: scarf.width / scarf.getBoundingClientRect().width }
  strip.cloth = document.createElement("canvas")
  strip.cloth.width = Math.round(width * strip.ratio); strip.cloth.height = scarf.height
  const c = strip.cloth.getContext("2d"); c.scale(strip.ratio, strip.ratio)
  // Dall'alto in basso, come si legge: la cima è gennaio.
  c.translate(0, height); c.scale(1, -1)
  cloth(c, 0, 0, width, height, 365, i => yarn(i), (x, y, w, h) => c.rect(x, y, w, h), width > 50 ? 14 : 8.7)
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

function drawSheep(colour) {
  const [g, w] = sharp(sheepCanvas); sheep(g, w, colour)
}

const data = JSON.parse(document.getElementById("data").textContent), slider = document.getElementById("degrees")
function answer() {
  const degrees = +slider.value, i = band(degrees)
  document.getElementById("value").textContent = `${degrees < 0 ? "−" : ""}${Math.abs(degrees)} ${data.degrees}`
  document.getElementById("colour").textContent = data.today.replace("{c}", data.names[i])
  slider.setAttribute("aria-valuetext", `${degrees} ${data.degrees}, ${data.names[i]}`)
  const [g, w, h] = sharp(ballCanvas), r = Math.min(w, h) * .39
  ball(g, w * .45, h * .47, r, COLOURS[i])
  drawSheep(COLOURS[i])
}

function drawMakes() {
  const [g, w] = sharp(makes); g.scale(w / 1060, w / 1060)
  const box = (x, y, a, b) => g.roundRect(x, y, a, b, 8), week = i => yarn(i * 7), line = (x, y) => g.lineTo(x, y)
  cloth(g, 10, 30, 250, 290, 122, i => yarn(i * 3), box, 12)
  cloth(g, 325, 20, 72, 278, 122, i => yarn(i * 3), box, 12)
  g.strokeStyle = yarn(0); g.lineWidth = 4; g.lineCap = "round"
  for (let x = 330; x < 396; x += 9) { g.beginPath(); g.moveTo(x, 299); g.lineTo(x + 2, 320); g.stroke() }
  cloth(g, 470, 82, 236, 238, 53, week, (x, y, a, b) => {
    g.moveTo(x, y + b); line(x, y + b * .55); g.bezierCurveTo(x + a * .02, y + b * .12, x + a * .3, y, x + a * .5, y)
    g.bezierCurveTo(x + a * .7, y, x + a * .98, y + b * .12, x + a, y + b * .55); line(x + a, y + b); g.closePath()
  }, 14)
  cloth(g, 461, 266, 254, 54, 12, week, (x, y, a, b) => g.roundRect(x, y, a, b, 18), 14)
  const px = 588, py = 72, pr = 36
  g.fillStyle = week(52)
  for (let i = 0; i < 14; i++) { const a = (i / 14) * 6.283; g.beginPath(); g.arc(px + pr * .72 * Math.cos(a), py + pr * .72 * Math.sin(a), pr * .34, 0, 7); g.fill() }
  g.beginPath(); g.arc(px, py, pr * .8, 0, 7); g.fill()
  for (let i = 0; i < 22; i++) {
    const a = (i / 22) * 6.283, f = .25 + (i % 3) * .2
    g.strokeStyle = i % 2 ? "rgba(255,255,255,.4)" : "rgba(74,30,50,.22)"; g.lineWidth = pr * .07
    g.beginPath(); g.moveTo(px + pr * f * Math.cos(a), py + pr * f * Math.sin(a)); g.lineTo(px + pr * (f + .3) * Math.cos(a), py + pr * (f + .3) * Math.sin(a)); g.stroke()
  }
  cloth(g, 752, 24, 300, 296, 122, i => yarn(i * 3), (x, y, a, b) => {
    const p = (u, v) => line(x + a * u, y + b * v)
    g.moveTo(x + a * .36, y); g.quadraticCurveTo(x + a * .5, y + b * .12, x + a * .64, y)
    for (const [u, v] of [[.76, .05], [1, .62], [.86, .7], [.75, .42], [.75, 1], [.25, 1], [.25, .42], [.14, .7], [0, .62], [.24, .05]]) p(u, v)
    g.closePath()
  }, 12)
}

for (const link of document.querySelectorAll("[data-lingua]")) link.addEventListener("click", () => { try { sessionStorage.lingua = link.dataset.lingua } catch (e) {} })
slider.addEventListener("input", answer)
addEventListener("scroll", () => requestAnimationFrame(work), { passive: true })
matchMedia("(prefers-color-scheme: dark)").addEventListener("change", drawStrip)
function draw() { drawStrip(); drawMakes(); answer() }
let last = innerWidth
addEventListener("resize", () => { if (innerWidth !== last) { last = innerWidth; draw() } else work() })
addEventListener("load", work)
draw()
