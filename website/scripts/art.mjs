// Landscape and portrait compositions for the download site.
import { Resvg } from '@resvg/resvg-js'
import sharp from 'sharp'
import { readFileSync, copyFileSync } from 'node:fs'

const source = name => readFileSync('illustrations/'+name+'.svg','utf8')
const symbol = name => source(name).replace('<svg ','<symbol id="'+name+'" ').replace('</svg>','</symbol>')
let seed
function random() {
  seed = (Math.imul(seed,1664525) + 1013904223) >>> 0
  return seed / 4294967296
}
const between = (a,b) => a + (b-a)*random()
const any = list => list[Math.floor(random()*list.length)]
const repeat = (n,f) => Array.from({length:n},(_,i)=>f(i)).join('')
const path = (d,c) => '<path fill="'+c+'" d="'+d+'"/>'
const line = (d,c,w=1) => '<path d="'+d+'" stroke="'+c+'" stroke-width="'+w+'" fill="none" stroke-linecap="round"/>'
const ellipse = (x,y,a,b,c) => '<ellipse cx="'+x+'" cy="'+y+'" rx="'+a+'" ry="'+b+'" fill="'+c+'"/>'
const group = (x,y,s,content) => '<g transform="translate('+x+' '+y+') scale('+s+')">'+content+'</g>'
const place = (name,x,y,w,h) => '<use href="#'+name+'" x="'+x+'" y="'+y+'" width="'+w+'" height="'+h+'"/>'
const gradient = (name,stops) => '<linearGradient id="'+name+'" x2="0" y2="1">'+stops.map(([p,c])=>'<stop offset="'+p+'" stop-color="'+c+'"/>').join('')+'</linearGradient>'
const fill = name => 'url(#'+name+')'
const colors = ['#0b4850','#126155','#127661','#449254','#8eb849','#cee257']
function bush(x,y,r,light=0) {
  const p = light ? ['#206b54','#328452','#60a646','#a5c947','#d3dd5a'] : colors
  return ellipse(x,y,r,r*.58,p[1])+repeat(30,i=>{
    const a=between(0,Math.PI*2), k=between(.24,1)
    const xx=x+Math.cos(a)*k*r, yy=y+Math.sin(a)*k*r*.54
    const color=p[Math.min(p.length-1,Math.max(0,Math.floor((y-yy)/r*4+between(.5,3.3))))]
    return ellipse(xx,yy,r*between(.13,.37),r*between(.08,.26),color)
  })
}
function cypress(x,y,s) {
  return group(x,y,s,path('M-3 5L0-105 4 5','#305343')+path('M0-134Q19-85 16-22Q0-9-15-28Q-19-80 0-134','#124a4c')+
    repeat(62,()=>{const a=between(-120,-22), b=between(-1,1)*Math.min(12,(134+a)*.3)
      return ellipse(b,a,between(2,6),between(4,13),any(b<0?['#327849','#16594d','#579246']:['#133f48','#145952']))}))
}
function cloud(x,y,s) {
  // Warm, sunlit edge over cooler banks of shadow.
  const shape='M-310 0Q-284-12-242-9Q-239-35-201-30C-214-54-179-97-144-87Q-133-146-82-146C-77-205 13-252 57-198Q103-197 113-145C141-160 181-132 178-101Q220-112 231-62Q266-65 272-36Q308-34 317-13L436-3Q286 9 200 3L105 16 -95 9Z'
  return group(x,y,s,path(shape,fill('cloud'))+
    path('M-255-4Q-217-18-170-12Q-168-46-130-43C-129-78-92-117-41-101Q-11-161 46-127Q85-129 110-84C138-91 158-72 161-54Q213-65 222-27L273-10 341-6Q258 6 153 1L30 12Z','#d5eeff')+
    path('M-244-14Q-165-23-109-2C-93-25-62-26-37-25Q-23-65 14-64Q65-100 99-55Q129-62 152-32Q188-33 219-12L390-4 130 10Z','#eefaff')+
    path('M-183-62Q-172-91-135-79Q-123-140-57-136Q-49-161-39-162Q-37-141-6-130Q-50-132-74-112Q-129-106-131-71Z','#fcfffb')+
    repeat(26,()=>{const cx=between(-292,268),cy=between(-9,17);return ellipse(cx,cy,between(5,73),between(.4,3.2),any(['#fcfffb','#c9e9fc','#e1f4ff']))}))
}
function flowers(x,y,s,c) {
  return group(x,y,s,line('M0 0Q11-27 6-49','#509745',2)+path('M6-12Q25-32 21-20L6-9M5-16Q-8-44-8-31Q-4-19 5-16','#7cb84c')+
    repeat(6,i=>ellipse(6+Math.cos(i*1.047)*6,-48+Math.sin(i*1.047)*4.5,4.4,3.3,c))+ellipse(6,-48,3.6,3,'#ffa92f'))
}
function island(x,y,s,c) {
  return group(x,y,s,path('M-5 1L10-4 38-9 56-20 90-29 118-57 142-63 156-58 182-77 203-75 231-48 247-50 267-38 302-34 320-22 360-14 382-5 412 1Z',c)+
      path('M95-26L145-63 156-58 140-48 145-44 115-27 160-40 122-18 105-21 60-9ZM132-7L176-43 175-54 203-75 190-51 218-57 184-32Z','#ffffff24'))
}
function boat(x,y,s) {
  return group(x,y,s,ellipse(0,2,35,2,'#4aaaca')+path('M-24-5H27L19 0H-15Z','#324971')+line('M1-5V-67','#467795',1.6)+
    path('M-1-64L-2-10H-24Q-13-45-1-64M5-52L6-11H23Z','#fffdee')+path('M-1-64L-2-10H-7Z','#bfe6ed')+path('M2-65L17-62 2-59Z','#f6533c')+
    repeat(14,()=>ellipse(between(-19,20),between(4,18),between(2,8),.8,'#dbffff')))
}
function scene(w,h,mode) {
  seed=705
  const web=mode==='wide', tall=mode==='mobile', app=mode==='app', horizon=web?660:tall?1115:app?619:554
  const y=horizon
  const xR=web?1320:tall?674:app?666:806
  const xs=web?1:tall?.57:app?.75:.82
  const floor=x=>h-(web?135:tall?122:125)+x*(web?.22:.29)+Math.sin(x*.017)*12
  let svg='<svg xmlns="http://www.w3.org/2000/svg" width="'+w+'" height="'+h+'" viewBox="0 0 '+w+' '+h+'"><defs>'+
    gradient('sky',[[0,'#70bcf8'],[.27,'#a9dcff'],[.53,'#d2f0ff'],[y/h,'#fff6d3'],[1,'#ffedb1']])+
    gradient('cloud',[[0,'#fffff9'],[.58,'#ffffff'],[1,'#d7efff']])+
    gradient('sea',[[0,'#5dbce5'],[.31,'#2b9ed6'],[.7,'#147db9'],[1,'#0a668e']])+
    gradient('land',[[0,'#c5db54'],[.44,'#78b837'],[1,'#216841']])+
    '<radialGradient id="mist"><stop stop-color="#fff" stop-opacity=".48"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></radialGradient>'+
    symbol('cats')+symbol('beacon')+symbol('glider')+'</defs>'
  svg+=path('M0 0H'+w+'V'+h+'H0Z',fill('sky'))+ellipse(w*.48,y*.64,w*.56,y*.7,fill('mist'))
  // High streaks and cumulus frame the clear centre.
  svg+=repeat(22,()=>{const x=between(-150,w), yy=between(50,y*.8), len=between(48,315)
    return path('M'+x+' '+yy+'q'+len*.5+' -6 '+len+' -22q-'+len*.39+' 18 -'+len+' 22','#ffffff2e')})
  svg+=cloud(-30,y-(!app?244:195),web?1.32:tall?.83:.86)
  svg+=cloud(w+35,y-(web?312:213),web?1.17:.88)
  svg+=cloud(w*.87,y-84,web?.65:.46)+cloud(w*.1,y-33,web?1.13:.86)
  svg+=cloud(w*.68,y-23,web?.46:.28)+cloud(w*.37,y-17,web?.31:.27)
  if(app) svg+=cloud(w*.38,224,.28)
  svg+=island(-75,y+5,web?1.46:.96,'#8cc9de')+island(w*.17,y+5,web?.94:.6,'#a1d6e3')+island(w*.54,y+3,.66,'#acd8df')+island(w*.64,y+8,1.1,'#75bad8')
  svg+=path('M0 '+y+'H'+w+'V'+h+'H0Z',fill('sea'))
  svg+=repeat(900,()=>{
    const x=between(0,w), yy=between(y,h), z=(yy-y)/(h-y), a=between(2,42)*(z+.5)
    return path('M'+x+' '+yy+'l'+a+' -1 -'+a*.35+' '+(z*3+1)+'Z',any(['#6ecfe385','#075fab52','#bcf9fca6','#1d7cb57d','#ffffffa1']))
  })
  svg+=repeat(370,()=>{
    const yy=between(y,h), x=w*.46+between(-1,1)*(yy-y+72)*random()
    return ellipse(x,yy,between(.5,10),between(.35,1.4),'#fcffed')
  })
  svg+=repeat(26,()=>{const x=between(w*.28,w*.69),yy=between(y+10,h-20),r=between(1,4)
    return group(x,yy,r*.24,path('M0 -18Q0 0 14 0Q0 0 0 18Q0 0-14 0Q0 0 0-18','#fff'))})
  svg+=island(-156,y+18,1.12,'#458bb7')+island(w*.77,y+13,.8,'#428fbb')
  svg+=boat(w*.56,y+64,web?.9:.68)+boat(w*.45,y+23,.37)
  // Lighthouse and the small harbour road
  let coast=path('M-425 76L-389 57 -353 52 -327 20 -295 13 -273-10 -219-17 -182-67 -127-80 -86-75 -56-90 25-104 69-85 132-92 310-125V91L102 90 7 101 -111 100 -205 93 -328 90Z','#294e71')
  coast+=path('M-405 75L-339 52 -327 25 -295 17 -225-9 -188-63 -117-73 -29-83 52-87 70-44 3-5 -99 3 -159 43 -246 36 -271 61Z','#42789a')
  coast+=repeat(57,()=>{const x=between(-365,300),top=Math.max(-80,Math.abs(x)*.45-109)+between(-25,21),b=between(20,88)
    return path('M'+x+' '+top+'l'+between(13,52)+' -5 '+between(-20,5)+' '+b+' -'+between(8,28)+' '+between(5,19)+'Z',any(['#234a69','#365477','#476a82','#8c9182','#b8ae89','#68909c']))})
  coast+=path('M-369 55Q-332 9-298 7L-251-23Q-219-47-190-61L-153-79Q-90-113 34-114Q194-139 290-106L310 85Q198 18 136 44Q62 25 34 9L-45-38 -162-35 -277 13Z',fill('land'))
  coast+=path('M-320 35Q-191-42-58-54C-28-57-72-102 83-92Q-19-71-20-52Q-27-42-114-34Z','#eddd9e')
  coast+=repeat(12,i=>cypress(-176+i*30,between(-65,-92),between(.24,.68)))
  coast+=place('beacon',-177,-385,388,388)
  coast+=repeat(34,i=>{const x=between(-178,285);return bush(x,-59+Math.abs(x)*.13+between(-9,8),between(10,30),i%3)})
  coast+=repeat(38,()=>{const x=between(-389,280);return ellipse(x,between(92,103),between(7,70),between(.6,2),'#d3f5ed')})
  coast+=repeat(26,()=>{const x=between(-415,266),yy=between(88,111),k=between(.22,1)
    return group(x,yy,k,path('M-23 2L-16-7-9-10 2-22 13-19 27 1Z','#204766')+path('M-20 0L-11-10 2-22 5-17-1-7Z','#608594'))})
  svg+=group(xR,y+26,xs,coast)
  // Foreground heather and the headland
  const hill=repeat(Math.ceil(w/5)+1,i=>'L'+i*5+' '+floor(i*5))
  svg+=path('M0 '+h+hill+'V'+h+'Z',fill('land'))
  svg+=repeat(52,()=>{const x=between(-20,w*.31);return bush(x,floor(x)+between(-4,26),between(10,40),1)})
  svg+=repeat(550,()=>{const x=between(0,w*.64),yy=between(floor(x),h+1);if(yy>h+1)return ''
    return group(x,yy,between(.37,1.2),path('M0 0q-3-22 4-30l-1 16L16-32 8-8 25-17 6 1Z',any(['#8abb32','#83af35','#b6d656','#479248','#e5df56','#347d41'])))})
  const size=web?420:tall?331:app?398:340
  const catX=web?89:tall?9:12
  svg+=place('cats',catX,h-size*.718-40,size,size*.718)
  svg+=repeat(120,()=>{const x=between(-50,w*1.1),yy=h-(x<w*.44?between(-20,48):between(-65,22))-(x>w*.79?(x-w*.79)*.34:0)
    return bush(x,yy,between(16,67),x<w*.32?1:0)})
  svg+=repeat(160,()=>{const x=between(-20,w+10), yy=h-between(-21,x<catX+size*.87?24:12)-(x>w*.8?(x-w*.8)*.31:0)
    return flowers(x,yy,between(.24,1.17),any(['#fffef0','#fff9cb','#ffffff','#ff937d','#ffe948']))})
  if(app)svg+=place('glider',w*.59,166,120,90)+line('M24 389C218 389 341 203 228 224C140 239 259 404 516 212','#fff',3).replace('<path ','<path stroke-dasharray="10 14" ')
  const gull=(x,y,k)=>group(x,y,k,path('M-28-9Q-9-9 1 1 12-10 31-8Q13-5 2 7H-1Q-12-5-28-9','#22547a'))
  for(const [x,dy,k] of (web?[[.18,338,.56],[.21,365,.35],[.23,313,.31],[.72,197,.48],[.76,214,.29],[.69,177,.28]]:tall?[[.1,250,.47],[.17,218,.32],[.7,130,.39]]:[[.18,415,.64],[.25,447,.37],[.36,226,.41],[.42,200,.27]])) svg+=gull(x*w,y-dy,k)
  return svg+'</svg>'
}
async function render(w,h,mode,width,dest) {
  const svg=scene(w,h,mode)
  const rendered=new Resvg(svg,{fitTo:{mode:'width',value:width}}).render()
  const px=rendered.pixels
  for(let i=0;i<px.length;i+=4){
    const grain=(random()+random()-1)*12
    for(let c=0;c<3;c++)px[i+c]=Math.max(0,Math.min(255,px[i+c]+grain))
  }
  const image=sharp(px,{raw:{width:rendered.width,height:rendered.height,channels:4}}).removeAlpha()
  if(dest.endsWith('.jpg'))await image.jpeg({quality:91,chromaSubsampling:'4:4:4'}).toFile(dest)
  else await image.webp({quality:94}).toFile(dest)
}
for (const name of ['glider','cats','beacon']) copyFileSync('illustrations/'+name+'.svg','src/art/'+name+'.svg')
await render(1600,950,'wide',2560,'src/art/coast.jpg')
await render(820,1500,'mobile',1230,'src/art/coast-mobile.jpg')
