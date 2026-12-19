const variants=[
 [4,'本月曲序','encore','fbf7ee 2b2720 716356 963c29 d99a67 fffdf8',['#b7432a','#bb8046','#577469','#756776']],
 [9,'分类拼图','sunset','f5f1f7 352943 6d5d79 57407c c297ac fffbfe',['#523c7b','#e8a27b','#6eb3a3','#dbb654']],
 [5,'留白庭院','dawn','f7f6ee 233e32 546858 315c46 a0ac80 fcfbf6',['#38664f','#be7a43','#8da475','#838ba2']]
]
const dataSet=[['其他',other,'其他','pie'],['餐饮',groups[4],'cat4','food'],['日用',groups[6],'cat6','bag'],['交通',groups[5],'cat5','bus']].sort((a,b)=>b[1]-a[1])
const days=Array.from({length:7},(_,i)=>sum(bills.filter(x=>x[0]===13+i&&x[1]!==7)))
const left=200000-total
const yuan=n=>'¥'+(n/100).toLocaleString('en-US',{minimumFractionDigits:2})
const go=(a,t)=>btn(a,t+icon('right'),'jump')
const rule='<div class="rule"><span></span></div>'
const headerPair=(t,a)=>row('<h3>'+t+'</h3>',a,'pair')
const basic=render
function cover(s,id){
 const name=btn('账本','小睦账本'+icon('down'),'logo')
 const tools='<div class="tools">'+ib('hide',s.hide?'lock':'eye','隐私')+ib('art','art','切换封面')+'</div>'
 const climate=s.hide||s.off?'':btn('天气',icon('rain')+' 8°　小雨','climate')
 const date=btn('月份','12 月　·　'+(id===5?'预算剩余':'净支出')+icon('down'),'month')
 const balance=s.hide?'••••':yuan(id===5?left:total).replace('¥','<small>¥</small>')
 return '<div class="print">'+row(name,tools)+climate+'<div class="headline">'+date+btn(id===5?'预算明细':'流水',balance,'amount')+'</div></div>'
}
function sleeve(){
 const dial=dataSet.map(([label,n,a],i)=>{
  const angle=dataSet.slice(0,i).reduce((v,x)=>v+360*x[1]/total,0)
  return '<circle pathLength="360" cx="110" cy="110" r="104" fill="none" stroke="var(--s'+i+')" stroke-width="7" stroke-dasharray="'+(360*n/total-1.5)+' 360" transform="rotate('+(angle-89)+' 110 110)" data-a="'+a+'"/>'
 }).join('')
 const disc='<div class="disc"><div class="wax"></div><svg viewBox="0 0 220 220">'+dial+'</svg><button class="label" data-a="spin" aria-label="转动唱片切换分类"><span>DEC</span><i></i><small>12</small></button></div>'
 const tracks=dataSet.map(([label,n,a],i)=>btn(a,'<span><u style="background:var(--s'+i+')"></u>'+label+'</span><b>'+yuan(n)+'</b><small>'+pct(n,total)+'</small>','trackLine')).join('')
 return '<div class="sleeve">'+disc+'<div class="notes">'+headerPair('本月曲序',go('page3','统计'))+tracks+'</div></div>'
}
function tiles(){
 const tile=i=>{
 const [name,value,key,k]=dataSet[i]
 return '<button class="tile n'+i+'" style="flex:'+value+'" data-a="'+key+'"><span>'+icon(k)+name+'</span><b>'+yuan(value)+'</b><small>'+pct(value,total)+'</small></button>'
 }
 const col=(a,b)=>'<div style="flex:'+(dataSet[a][1]+dataSet[b][1])+'">'+tile(a)+tile(b)+'</div>'
 return '<div class="mosaic">'+headerPair('支出构成',go('page3','按金额排序'))+'<div class="tiles">'+col(0,2)+col(1,3)+'</div></div>'
}
function ridge(){
 const max=Math.max(...days)
 const y=days.map(v=>111-v*78/max)
 const curve=y.slice(1).reduce((p,v,i)=>p+' C '+(50+i*50)+' '+y[i]+', '+(50+i*50)+' '+v+', '+(75+i*50)+' '+v,'M 25 '+y[0])
 const fill=' L 350 125 L0 125 Z'
 const id='wash'+Math.random().toString(36).slice(2)
 const mist='<path fill="#96ab9233" d="M0 80 Q42 33 83 76 T168 71 T245 59 T350 78V125H0Z"/><path fill="#729f8030" d="M0 93 Q30 56 80 92 T150 95 T250 80 T350 99V125H0Z"/>'
 const graph='<svg viewBox="0 0 350 125" preserveAspectRatio="none"><defs><linearGradient id="'+id+'" x2="0" y2="1"><stop stop-color="#487d65" stop-opacity=".7"/><stop offset="1" stop-color="#c5d5b8" stop-opacity=".22"/></linearGradient></defs>'+mist+'<path fill="url(#'+id+')" d="'+curve+fill+'"/><path fill="none" stroke="#315c46" stroke-width="1.9" d="'+curve+'"/>'+y.map((v,i)=>'<circle cx="'+(25+50*i)+'" cy="'+v+'" r="3.4" fill="#fcfcf4" stroke="#315c46" stroke-width="1.7"/>').join('')+'</svg>'
 return '<div class="ridge">'+headerPair('近七日净支出',go('page3',yuan(days.reduce((a,b)=>a+b))))+'<div class="hills">'+graph+days.map((v,i)=>btn('bar'+(12+i),'<b style="top:'+(y[i]-24)+'px">'+v/100+'</b><small>'+(i===6?'今天':13+i)+'</small>','peak')).join('')+'</div></div>'
}
function gardenList(){
 return '<div class="gardenList">'+headerPair('本月去向',go('page3',yuan(total)))+'<div class="ribbon">'+dataSet.map(([label,v,a],i)=>'<button aria-label="'+label+'" data-a="'+a+'" style="flex:'+v+';background:var(--s'+i+')"></button>').join('')+'</div><div class="names">'+dataSet.map(([label,v,a],i)=>btn(a,'<span><u style="background:var(--s'+i+')"></u>'+label+'</span><b>'+yuan(v)+'</b>')).join('')+'</div></div>'
}
function balanceBand(id){
 const values=id===5?[['待付预留',20000],['日均可支配',(left-20000)/12]]:[['预算剩余',left],['日均可支配',(left-20000)/12]]
 return '<div class="band">'+row(...values.map(([label,n])=>btn('预算明细','<span>'+label+icon('right')+'</span><b>'+yuan(n)+'</b>')))+line(left/2000)+row(go('预算','余 '+pct(left,200000)+' · 调整预算'),go('待确认','待确认 2 笔'))+'</div>'
}
function themePicker(s){
 return '<div class="picker"><h3>界面主题</h3>'+variants.map(([id,name,pic])=>btn('style'+id,'<span class="sample" style="background-image:url('+assets+pic+'.jpg)"></span><span class="grow">'+name+'</span>'+(s.variant[0]===id?icon('check'):''),'row')).join('')+'<small>仅在此预览框内切换，保留账目与隐私状态。</small></div>'
}
render=function(s){
 if(!s.variant)return basic(s)
 const [id,name,art,,palette]=s.variant
 const root=document.createElement('div')
 root.innerHTML=basic(s)
 const scroll=root.firstElementChild
 const picture=s.off?'linear-gradient(115deg,#253a37,#576257)':'url('+assets+(s.photo?photos[s.theme][s.photo]:art)+'.jpg)'
 scroll.style.setProperty('--artwork',picture)
 if(s.page===0){
  const [hero,budget,categories,...rest]=scroll.children
  const friend=rest.find(x=>x.classList.contains('friend'))
  const part=id===4?sleeve():id===9?tiles():ridge()+gardenList()
  const body=s.hide?btn('hide','显示账目','primary'):part+balanceBand(id)
  const menu=row(go('引导','使用引导'),go('周期账单','周期账单'),'help')
  scroll.innerHTML=cover(s,id)+'<div class="surface">'+body+'</div>'+(friend?.outerHTML||'')+menu+categories.outerHTML+rest.filter(x=>x!==friend).map(x=>x.outerHTML).join('')
 }else{
  scroll.querySelector('.hero').style.setProperty('--art',picture)
  if(s.page===4)scroll.children[1].insertAdjacentHTML('afterbegin',themePicker(s))
  if(s.page===3&&!s.hide){
   const [hero,trend,share]=scroll.children
   let section=share.innerHTML
   ;[1,2,3,0].forEach((k,i)=>section=section.replaceAll(colors[i],palette[k]))
   share.innerHTML=section
   if(id!==5){
    trend.classList.remove('over')
    share.classList.add('over')
    scroll.insertBefore(share,trend)
   }
  }
 }
 return root.innerHTML
}
const reduced=matchMedia('(prefers-reduced-motion: reduce)')
const spring='linear(0, .36 12%, .78 24%, 1.03 36%, 1.08 47%, 1.03 60%, .99 76%, 1)'
function animate(el,frames,duration=440){
 if(el&&!reduced.matches)el.animate(frames,{duration,easing:CSS.supports('animation-timing-function',spring)?spring:'ease-out'})
}
function frameInit(frame,s){
 const el=frame.querySelector('article')
 const [id,title,,palette,segments]=s.variant
 frame.className='v'+id
 palette.split(' ').forEach((c,k)=>frame.style.setProperty('--c'+k,'#'+c))
 segments.forEach((c,k)=>frame.style.setProperty('--s'+k,c))
 frame.querySelector('h4 a').href='?id='+id
 frame.querySelector('h4 a').innerHTML='<em>0'+id+'</em>'+title+'<small>'+(['唱片与曲序','磨砂拼图','山水趋势'][variants.indexOf(s.variant)])+'</small>'
 mount(frame,s)
 const delegate=el.onclick
 let index=-1
 el.onpointerdown=e=>{
  const b=e.target.closest('button')
  if(b&&!reduced.matches)b.animate([{transform:'scale(1)'},{transform:'scale(.955)'}],{duration:110,fill:'forwards'})
 }
 el.onpointerup=el.onpointercancel=()=>el.querySelectorAll('button').forEach(b=>b.getAnimations().forEach(x=>{if(!x.animationName)x.cancel()}))
 el.onclick=e=>{
  const target=e.target.closest('[data-a]')
  const a=target?.dataset.a
  if(e.target.classList.contains('wax')){el.querySelector('.label').click();return}
  if(a==='spin'){
   index=(index+1)%dataSet.length
   animate(el.querySelector('.wax'),[{transform:'rotate(0)'},{transform:'rotate(165deg)'}],780)
   animate(target,[{transform:'scale(.85)'},{transform:'scale(1)'}])
   el.querySelectorAll('.trackLine').forEach((b,i)=>{
    b.classList.toggle('marked',i===index)
    if(i===index)animate(b,[{transform:'scale(.95)'},{transform:'none'}])
   })
   target.querySelector('span').textContent=dataSet[index][0]
   target.querySelector('small').textContent=pct(dataSet[index][1],total)
   return
  }
  if(a?.startsWith('style')){
   s.variant=variants.find(x=>x[0]===+a.slice(5))
   s.theme=s.variant[0]===5?0:1
   s.photo=0
   s.page=0
   s.stack=[]
   frameInit(frame,s)
   animate(el.querySelector('.surface'),[{transform:'translateY(24px)'},{transform:'none'}])
   animate(el.querySelector('.print'),[{opacity:.65},{opacity:1}],380)
   return
  }
  const old=s.stack.length
  delegate(e)
  if(s.stack.length>old)animate(el.querySelector('.sheet'),[{transform:'translateY(40px) scale(.975)'},{transform:'none'}])
  else if(old&&!s.stack.length)animate(el.querySelector('.surface'),[{transform:'scale(.977)'},{transform:'scale(1)'}])
  else if(a?.startsWith('page'))animate(el.querySelector('.scroll'),[{transform:'translateY(10px)'},{transform:'none'}])
  else if(a==='talk')animate(el.querySelector('.friend img'),[{transform:'translateY(7px) scale(.85)'},{transform:'none'}])
  else if(a==='art')animate(el.querySelector('.print'),[{opacity:.6},{opacity:1}])
  else if(a){
   const next=Array.from(el.querySelectorAll('[data-a]')).find(node=>node.dataset.a===a)
   animate(next,[{transform:'scale(.93)'},{transform:'scale(1)'}],370)
  }
 }
}
const query=new URLSearchParams(location.search)
const selected=variants.find(x=>x[0]===+query.get('id'))
const flow=query.has('flow')
const main=document.querySelector('main')
main.innerHTML=''
document.querySelector('#links').innerHTML=[['','三版对照'],...variants.map(x=>['id='+x[0],x[1]]),['flow','主题与快记']].map(([k,t])=>'<a class="'+(k===location.search.slice(1)?'selected':'')+'" href="index.html'+(k?'?'+k:'')+'">'+t+'</a>').join('')
const states=[]
const order=selected?[0,1,3,4]:flow?[4,0,0]:[0,0,0]
order.forEach((page,i)=>{
 const frame=document.createElement('section')
 frame.innerHTML='<h4><a></a></h4><article></article>'
 main.appendChild(frame)
 const variant=selected||variants[i]
 const s={variant,theme:variant[0]===5?0:1,page,photo:0,talk:0,view:0,day:page===1?19:0,stack:flow&&i?[i===1?'其他':'快记']:[],kind:0,kindCat:0,amount:'36.50'}
 states.push(s)
 frameInit(frame,s)
 if(selected||flow)frame.querySelector('h4 small').textContent=flow?['主题切换','其他支出','快记'][i]:pages[page]
})
