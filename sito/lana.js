// Disegni di lana del sito: gli stessi dell'app, con i colori di partenza.
let COLOURS = ["#2F5DA8", "#5F92C9", "#92BEDE", "#C7DFDC", "#FBF0B9", "#FACF7F", "#F4A25B", "#E26B46", "#BF2F35"]
const season = day => 14 - 12 * Math.cos((2 * Math.PI * (day - 20)) / 365)
const temperature = day => season(day) + 4 * Math.sin(day / 2.9) + 3 * Math.sin(day / 7.3)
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
function ball(g,cx,cy,r,col,tail=true){g.save();if(tail){g.strokeStyle=col;g.lineWidth=r*.14;g.lineCap='round';g.beginPath();g.moveTo(cx-r*.2,cy+r*.93);g.bezierCurveTo(cx+r*.5,cy+r*1.15,cx+r*.8,cy+r*.75,cx+r*1.25,cy+r*.95);g.stroke()}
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
