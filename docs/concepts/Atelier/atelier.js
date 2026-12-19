const editions=[
 [2,'雨窗余额','rain','eaf3f0 173c37 506b65 10685d 73c7af ffffff',['#157d70','#e5a35e','#85a9cf','#aa91b7']],
 [4,'本月曲序','encore','201720 fcf0e5 d2b9bd f7bfa3 db7483 30232d',['#f29582','#f5cd86','#a797dc','#91c4ba']],
 [9,'分类拼图','sunset','f6f3fa 2b2441 645c74 523c89 bc99db ffffff',['#483578','#ffc58c','#a5e2d1','#ffdda2']],
 [5,'留白庭院','garden','faf8f0 25392d 5c665a 42634e abbe91 fffdf6',['#406651','#c88b52','#99ac7b','#939aaf']]
]
const period=[['其他',other,'其他'],['餐饮',groups[4],'cat4'],['日用',groups[6],'cat6'],['交通',groups[5],'cat5']]
const ordered=period.slice().sort((a,b)=>b[1]-a[1])
const num=v=>(v/100).toLocaleString('en-US',{minimumFractionDigits:2})
const cash=v=>'¥'+num(v)
const left=200000-total
const today=sum(bills.filter(x=>x[0]===19))
const days=Array.from({length:7},(_,i)=>sum(bills.filter(x=>x[0]===13+i&&x[1]!==7)))
const tap=(a,label)=>btn(a,label+' '+icon('right'),'go')
function cover(s){
 const [id,title,art]=s.edition
 const image=s.off?'none':'url('+assets+(s.photo?photos[s.theme][s.photo]:art)+'.jpg)'
 const weather=s.hide||s.off?'':btn('天气',icon('rain')+' 8° 小雨','sky')
 const heading=btn('账本','小睦账本 '+icon('down'),'word')
 const tools='<div class="tools">'+weather+ib('hide',s.hide?'lock':'eye','切换隐私')+'</div>'
 const label=id===2?'日均可支配':id===5?'预算剩余':'净支出'
 const value=id===2?Math.floor((left-20000)/12):id===5?left:total
 const note=id===2?'余 12 天 · 已预留 ¥200':id===5?'总预算 ¥2,000 · 剩余 68.2%':'今日 3 笔　'+cash(today)
 return '<div class="art" style="--pic:'+image+'">'+row(heading,tools)+
 '<div class="headline">'+btn('月份','12 月  ·  '+label+icon('down'))+
 btn(id===2||id===5?'预算明细':'流水',s.hide?'••••':'<span>¥</span>'+num(value),'heroValue')+
 '<div>'+(s.hide?'隐私已开启':note)+'</div></div>'+ib('art','art','更换封面')+'</div>'
}
function pulse(){
 const path=days.map((n,i)=>(i?'L':'M')+(i*50+15)+' '+(83-n/145)).join(' ')
 const points=days.map((n,i)=>'<circle cx="'+(i*50+15)+'" cy="'+(83-n/145)+'" r="3.6"/>').join('')
 const svg='<svg viewBox="-10 0 350 93" preserveAspectRatio="none"><defs><linearGradient id="teal" x2="0" y2="1"><stop stop-color="#269f8c" stop-opacity=".38"/><stop offset="1" stop-color="#269f8c" stop-opacity=".01"/></linearGradient></defs><path d="'+path+'V90H15Z" fill="url(#teal)"/><path d="'+path+'" stroke="currentColor" fill="none" stroke-width="2.4" stroke-linejoin="round"/><g fill="white" stroke="currentColor" stroke-width="2">'+points+'</g></svg>'
 return '<div class="pulse">'+row('<h3>近七日净支出 <small>点日期查账</small></h3>',tap('page3',cash(days.reduce((a,b)=>a+b))))+
 '<div class="plot">'+svg+days.map((n,i)=>btn('bar'+(i+12),'<small>'+n/100+'</small>'+[13,14,15,16,17,18,'今天'][i])).join('')+'</div></div>'
}
function vinyl(s){
 let angle=0
 const arcs=ordered.map(([name,v,a],i)=>{
 const delta=360*v/total
 const start=angle
 angle+=delta
 return '<circle cx="100" cy="100" r="91" fill="none" stroke="'+s.edition[4][i]+'" stroke-width="12" pathLength="360" stroke-dasharray="'+(delta-2)+' 360" transform="rotate('+(start-89)+' 100 100)" data-a="'+a+'"/>'
 }).join('')
 const record='<div class="record"><svg viewBox="0 0 200 200">'+arcs+'</svg>'+btn('page3','<i>Side A</i><small>12 月</small>','hub')+'</div>'
 const legend=ordered.map(([name,v,a],i)=>btn(a,'<span style="--dot:'+s.edition[4][i]+'">'+name+'</span><small>'+pct(v,total)+'</small><b>'+cash(v)+'</b>','song')).join('')
 return '<div class="vinyl">'+row('<h3>支出曲序</h3>',tap('page3','本月占比'))+row(record,'<div class="songs">'+legend+'</div>')+'</div>'
}
function mosaic(){
 const rect=(index)=>{
 const [name,n,a]=ordered[index]
 const k=['pie','food','bag','bus'][index]
 return '<button class="block b'+index+'" data-a="'+a+'" style="flex:'+n+'"><span>'+icon(k)+name+'</span><b>'+cash(n)+'</b><small>'+pct(n,total)+'</small></button>'
 }
 const col=(a,b)=>'<div style="flex:'+(ordered[a][1]+ordered[b][1])+'">'+rect(a)+rect(b)+'</div>'
 return '<div class="pieces">'+row('<h3>钱花在哪儿</h3>',tap('page3','全部统计'))+'<div class="blocks">'+col(0,2)+col(1,3)+'</div></div>'
}
function garden(){
 return '<div class="garden">'+row('<h3>十二月支出</h3>',tap('page3',cash(total)))+
 ordered.map(([name,v,a],i)=>btn(a,'<span>'+name+'</span><div><i style="width:'+pct(v,total)+';background:var(--s'+i+')"></i></div><small>'+pct(v,total)+'</small><b>'+cash(v)+'</b>','branch')).join('')+'</div>'
}
function summary(id){
 const values=id===5?[['待付预留',20000],['自由支配',left-20000]]:id===2?[['本月净支出',total],['预算剩余',left]]:[['预算剩余',left],['日均可支配',Math.floor((left-20000)/12)]]
 const pairs=values.map(([label,v])=>btn(label==='本月净支出'?'流水':'预算明细','<span>'+label+' ›</span><b>'+cash(v)+'</b>')).join('')
 return '<div class="summary">'+row(pairs,'')+line(left/2000)+row(tap('预算','调整预算'),btn('待确认','待确认 · 2 笔 '+icon('right'),'go'))+'</div>'
}
const original=render
render=function(s){
 if(!s.edition)return original(s)
 const [id,,art,,palette]=s.edition
 const root=document.createElement('div')
 root.innerHTML=original(s)
 const scroll=root.firstElementChild
 if(s.page===0){
 const [hero,budget,categories,...rest]=scroll.children
 const companion=rest.find(el=>el.classList.contains('friend'))
 const charts={2:pulse,4:vinyl,5:garden,9:mosaic}
 const intro=s.hide?'<div class="masked">'+btn('hide','显示金额','primary')+'</div>':charts[id](s)
 const strip=s.hide?'':summary(id)
 const extra=id===2&&!s.hide?btn('其他',icon('pie')+' 其他支出　'+cash(other)+'　·　看构成 '+icon('right'),'breakdown'):''
 const menu=row(tap('引导','使用引导'),tap('周期账单','周期账单'),'help')
 const core=id===2||id===5?strip+intro+extra:intro+strip
 scroll.innerHTML=cover(s)+'<div class="stack">'+core+'</div>'+(companion?.outerHTML||'')+menu+categories.outerHTML+rest.filter(n=>n!==companion).map(n=>n.outerHTML).join('')
 }else{
 if(s.page===3&&!s.hide){
  const [hero,trend,split]=scroll.children
  const map=[1,2,3,0]
  let markup=split.innerHTML
  map.forEach((i,k)=>markup=markup.replaceAll(colors[k],palette[i]))
  split.innerHTML=markup
  if(id===4||id===9){
   split.classList.add('over')
   trend.classList.remove('over')
   scroll.insertBefore(split,trend)
  }
 }
 if(!s.off&&!s.photo)scroll.querySelector('.hero').style.setProperty('--art','url('+assets+art+'.jpg)')
 }
 return root.innerHTML
}
const query=new URLSearchParams(location.search)
const selected=editions.find(x=>x[0]===+query.get('id'))
const flow=query.has('flow')
const main=document.querySelector('main')
main.innerHTML=''
document.querySelector('#links').innerHTML=[['','四版对照'],...editions.map(x=>['id='+x[0],x[1]]),['flow','操作预览']].map(([k,t])=>'<a class="'+(k===location.search.slice(1)?'selected':'')+'" href="index.html'+(k?'?'+k:'')+'">'+t+'</a>').join('')
const models=[]
editions.forEach((edition,i)=>{
 const e=selected||edition
 const [id,label,art,palette,segments]=e
 const page=selected?[0,1,3,4][i]:0
 const modal=['引导','其他','快记','预算明细'][i]
 const section=document.createElement('section')
 section.className='v'+id
 palette.split(' ').forEach((hex,k)=>section.style.setProperty('--c'+k,'#'+hex))
 segments.forEach((hex,k)=>section.style.setProperty('--s'+k,hex))
 section.innerHTML='<h4><a href="?id='+id+'"><em>0'+id+'</em>'+(selected?pages[page]:label)+'<small>'+(flow?modal:selected?label:['日均与趋势','唱片分区','面积与占比','平面排版'][i])+'</small></a></h4><article></article>'
 main.appendChild(section)
 const state={edition:e,theme:id===4||id===9?1:0,page,photo:0,talk:0,view:0,day:page===1?19:0,stack:flow?[modal]:[],kind:0,kindCat:0,amount:'36.50'}
 models.push(state)
 mount(section,state)
})
