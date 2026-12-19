const styles=[
 [
  "编辑杂志风",
  "十二月手记",
  "把账本当月刊读，先看本月净支出，再翻到最近流水。",
  "dawn",
  "faf6ee 282520 716455 904425 b89369 fffdf8",
  "用暖白纸、细双线与竖裁人像做刊头。金额用大号衬线数字，流水像目录，日期和金额对齐。"
 ],
 [
  "玻璃拟态",
  "雨窗余额",
  "扣除待付预留，看看接下来 12 天平均每天能花多少。",
  "rain",
  "e1f1ec 143c38 496862 116453 79c7ae f3fbf8",
  "用整幅雨景承托一层透光的金额面板。先显示日均，再拆出待付与剩余，正文保持实底。"
 ],
 [
  "瑞士国际主义风格",
  "收支坐标",
  "并排比较收入、净支出与结余，沿同一条基线读数。",
  "tuning",
  "f5f5f1 151717 535659 c2301b f65b31 ffffff",
  "用紧网格、黑白红、非对称大数字。两条等比例横线比较收入和支出，金额靠右，照片剪成横条。"
 ],
 [
  "黑胶唱片封套",
  "本月曲序",
  "把消费排行当作曲目，点唱片查看「其他」的构成。",
  "encore",
  "f5e8cd 27211e 695543 a3271a e75232 fff6e2",
  "暖纸封套切开炭黑唱片，红色印刷。唱片中心嵌人物，曲序按金额降序，避免假播放控件。"
 ],
 [
  "枯山水",
  "留白庭院",
  "沿同心砂纹看预算余量，先给每天留出固定开销。",
  "garden",
  "f5f3e9 293a2c 57624e 48623e b6bd86 fbfaf3",
  "用苔绿、沙白、石形裁切和同心细纹围绕单个主金额。用低密度列表和细线留出思考空间。"
 ],
 [
  "交通导视",
  "账务换乘站",
  "从两笔待确认出发，沿线路依次核对、预留、查流水。",
  "lasttrain",
  "f1f4fa 112c4e 4a607c 164aa8 fbbf3b ffffff",
  "以深蓝站牌、黄黑方向标和连续站点组织操作。每站描述一件可完成的账务动作，图标配文字。"
 ],
 [
  "粘土拟态",
  "小睦口袋",
  "先记一笔，再让陪伴角色带你检查今天的三笔开销。",
  "soda",
  "f7eaf1 482f53 705878 77408c e5a8d4 fff8fc",
  "用粉紫软陶、圆润按键和双层内阴影。伞下角色靠近快记键，大按钮让初用者明白第一步。"
 ],
 [
  "蓝晒图鉴",
  "七日蓝晒",
  "把最近七天逐日排开，点柱形追溯哪一天花得最多。",
  "summer",
  "103e65 effaff b9d8ee b9f4f4 62c5dd 16496f",
  "用普鲁士蓝负片、细线图版号与叶脉线描。七日金额有共同零线，图表下方给出可操作的峰值日期。"
 ],
 [
  "几何大胆风",
  "分类拼图",
  "按面积比较消费，直接点大色块进入分类或「其他」。",
  "cafe",
  "fff6e8 212239 675668 5638a0 ff994b fffbf4",
  "用比例矩形分区承载类别、金额和占比。用紫、杏、黄、薄荷形成明确边界，人物只占页眉。"
 ],
 [
  "新野兽派",
  "今日小票",
  "用一张能核对的收据看今日明细和合计，再处理待确认。",
  "earbuds",
  "f6f1dd 181810 575446 343423 d9fb50 fffef6",
  "硬边、粗黑框、荧光黄和票据齿口。按钮像印章；时间、项目与金额横向对齐，合计下直接补记。"
 ]
]
const query=new URLSearchParams(location.search)
const grid=query.has('grid')||!location.search
const choice=Number(query.get('id'))||1
const actionView=query.has('flow')
const no=i=>('0'+i).slice(-2)
const select=document.querySelector('select')
select.innerHTML=styles.map(([k,n],i)=>'<option value="'+(i+1)+'">'+no(i+1)+'　'+k+' · '+n+'</option>').join('')
select.value=choice
select.onchange=()=>location.search='?id='+select.value+(actionView?'&flow=1':'')
document.querySelector('#flow').onclick=()=>location.search='?id='+choice+(actionView?'':'&flow=1')
if(actionView)document.querySelector('#flow').textContent='四屏对照'
const baseRender=render
const daily=bills.filter(x=>x[0]===19),income=sum(bills.filter(x=>x[1]===7))
const budgetLeft=200000-total,reserved=20000
const weekly=Array.from({length:7},(_,i)=>sum(bills.filter(x=>x[0]===13+i&&x[1]<7)))
const mix=[other,groups[4],groups[6],groups[5]]
const labels=['其他','餐饮','日用','交通'],links=['其他','cat4','cat6','cat5']
const number=v=>(v/100).toLocaleString('en-US',{minimumFractionDigits:2,maximumFractionDigits:2})
function front(s,parts){
 const {id,off,hide}=s
 const price=v=>hide?'••••':'¥'+number(v)
 const amount=(a,label,v)=>btn(a,'<span>'+label+'　›</span><b>'+price(v)+'</b>','focus')
 const net=amount('流水','12 月净支出',total)
 const left=amount('预算明细','预算剩余',budgetLeft)
 const today=amount('流水','今日已花 · 3 笔',sum(daily))
 const quick=btn('page2',icon('plus')+'记一笔','record')
 const more=btn('其他','其他 '+price(other)+icon('pie')+' ›','more')
 const pending=btn('待确认','待确认 2 笔　→','pending')
 const avatar='<div class="portrait"></div>'
 const stamp='<em>DEC　19　/　SAT</em>'
 const data=(name,v,a='预算明细')=>btn(a,'<span>'+name+'</span><b>'+price(v)+'</b>','kv')
 const tray=(pairs)=>'<div class="tray">'+pairs.map(x=>data(...x)).join('')+'</div>'
 const billsToday=daily.map((x,i)=>btn('bill'+i,'<small>'+cats[x[1]]+'</small><span>'+x[2]+'</span><b>'+price(x[3])+'</b>','receipt')).join('')
 const list=mix.map((n,i)=>btn(links[i],'<em>'+no(i+1)+'</em><span>'+labels[i]+'</span><small>'+pct(n,total)+'</small><b>'+price(n)+'</b>'+icon('right'),'trackrow')).join('')
 const weather=off||hide?'':btn('天气',icon('rain')+' 8° 小雨','sky')
 const top=row(btn('账本','小睦账本'+icon('down'),'logo'),'<div class="tools">'+weather+ib('hide',hide?'lock':'eye','隐私')+ib('art','art','换画')+'</div>','mast')
 const meta=row(btn('月份','2026 年 12 月　⌄'),btn('引导','使用引导　›'),'meta')
 const lead=(a,b)=>row('<h3>'+a+'</h3>',b,'lead')
 const go=(a,t)=>btn(a,t+'　›','link')
 const art='<div class="scene">'+avatar+'</div>'
 const guide=parts.friend||''
 let body='',used=''
 const board=(x,c='')=>'<div class="feature '+c+'">'+x+'</div>'
 if(hide)body=board(art+net+btn('hide',icon('lock')+' 隐私已开启，点此显示金额','record'))
 else switch(id){
 case 1:
 body=board('<div class="coverline">DECEMBER <em>№ 12</em></div>'+row('<div>'+net+'<hr>'+data('预算剩余',budgetLeft)+'</div>',avatar,'spread')+row(stamp,pending,'byline'))+lead('今日流水',go('流水','全部流水'))+billsToday+row(more,quick,'shortcut')
 break
 case 2:
 body=board('<div class="frost">'+amount('预算明细','剩余 12 天 · 日均可支配',Math.floor((budgetLeft-reserved)/12))+'<small>已扣除 '+price(reserved)+' 待付预留</small>'+tray([['剩余预算',budgetLeft],['本月净支出',total,'流水']])+'</div>')+row(quick,pending,'shortcut')+guide
 used='friend'
 break
 case 3:
 body=board(row('<b class="giant">12<span>.</span></b>',avatar)+amount('page3','本月收支结余',income-total)+[['收入',income],['净支出',total]].map(([t,v])=>data(t,v,'流水')+line(v/income*100,t==='收入'?'var(--ink)':'var(--key)')).join(''))+row(quick,pending,'shortcut')+lead('支出排行',go('page3','查看统计'))+list
 break
 case 4:
 body=board('<div class="lp">'+btn('其他',avatar,'disc','其他分类图表')+'<div><em>SIDE A　/　12</em>'+net+go('其他','点唱片看其他')+'</div></div>')+lead('本月消费曲序',go('page3','完整排行'))+list+row(quick,pending,'shortcut')
 break
 case 5:
 body=board(avatar+left+'<p>本月预算　'+price(200000)+'　·　剩余 '+pct(budgetLeft,200000)+'</p>'+line(budgetLeft/2000))+tray([['已花',total,'流水'],['待付预留',reserved,'周期账单'],['自由支配',budgetLeft-reserved]])+row(more,quick,'shortcut')+guide
 used='friend'
 break
 case 6:
 body=board(row('<div><em>DEC　19</em><h2>核对中心</h2></div>',avatar)+btn('待确认','<b>02</b> 笔待确认　　开始核对 →','station'))+
 '<div class="route">'+[['待确认','核对到账提醒','确认后入账'],['周期账单','查看周期账单','预留 '+price(reserved)],['流水','核查今日 3 笔',price(sum(daily))],['其他','其他支出构成',price(other)]].map(([a,t,v],i)=>btn(a,'<em>'+no(i+1)+'</em><span>'+t+'</span><small>'+v+'</small>'+icon('right'),'trackrow')).join('')+'</div>'+row(net,quick,'shortcut')
 break
 case 7:
 body=board(row('<div>'+today+quick+'</div>',off?'':btn('talk','<img alt="小睦" src="'+assets+'mutsumi_'+['umbrella','audit','scarf'][s.talk]+'.png">','toy'))+'<p>'+(off?'今天　12 月 19 日':['雨还没停，出门记得带伞。','三笔都记好啦。','今天有点冷，围好围巾。'][s.talk])+'</p>')+row(pending,more,'shortcut')+lead('今日小记',go('流水','看月历'))+billsToday
 break
 case 8:{
 const peak=weekly.indexOf(Math.max(...weekly))
 body=board(row('<div><em>PLATE　07　/　DEC</em>'+amount('page3','近七日净支出',weekly.reduce((a,b)=>a+b))+'</div>',avatar)+
 '<div class="week">'+weekly.map((n,i)=>btn('bar'+(12+i),'<small>'+n/100+'</small><span style="height:'+(n/Math.max(...weekly)*95+1)+'px"></span>'+(13+i))).join('')+'</div>'+go('bar'+(12+peak),'峰值在 12 月 '+(13+peak)+' 日 · 查看流水'))+row(quick,more,'shortcut')+guide
 used='friend'
 break}
 case 9:{
 const tile=i=>btn(links[i],labels[i]+'　›<b>'+price(mix[i])+'</b><small>'+pct(mix[i],total)+'</small>','tile t'+i)
 body=board(row(net,avatar)+ '<div class="mosaic">'+[0,2].map(i=>'<div style="flex:'+(mix[i]+mix[i+1])+'">'+tile(i)+tile(i+1)+'</div>').join('')+'</div>')+row(quick,pending,'shortcut')+guide
 used='friend'
 break}
 case 10:
 body=board(row('<div><em>NO. 1219</em><h2>今日小票</h2></div>',avatar)+billsToday+today+quick)+row(pending,more,'shortcut')+tray([['12 月净支出',total,'流水'],['预算剩余',budgetLeft]])
 break
 }
 const summary=[1,2,5,10].includes(id)&&!hide
 const baseline=summary?row(go('预算明细','本月预算 · '+price(200000)),go('预算','调整预算 ›'),'compactBudget'):parts.budget
 return top+meta+'<div class="custom">'+body+'</div>'+baseline+parts.categories+(used?'':guide)+parts.later
}
render=function(s){
 const html=baseRender(s)
 if(!s.id)return html
 const doc=document.createElement('div')
 doc.innerHTML=html
 const scroll=doc.firstElementChild
 if(!s.page){
 const [hero,budget,category,...rest]=scroll.children
 budget.classList.remove('over')
 scroll.innerHTML=front(s,{budget:budget.outerHTML,categories:category.outerHTML,friend:scroll.querySelector('.friend')?.outerHTML,later:rest.filter(x=>!x.classList.contains('friend')).map(x=>x.outerHTML).join('')})
 }
 if(s.id===9){
 const map=scroll.querySelector('.mosaic')
  if(map){
   map.style.gridTemplateRows=(mix[0]+mix[1])+'fr '+(mix[2]+mix[3])+'fr'
   map.querySelectorAll('.tile').forEach((el,i)=>el.style.flex=mix[i]+' 1 0')
  }
 }
 if(s.page===3&&!s.hide){
  const [cover,trend,share]=scroll.children
  if([1,4,5,7,9].includes(s.id)){
   trend.classList.remove('over')
   share.classList.add('over')
   scroll.insertBefore(share,trend)
  }
 }
 if(s.page===4){
  const [cover,look,accounts,security]=scroll.children
  const priority=[3,6,10].includes(s.id)?accounts:s.id===8?security:look
  if(priority!==look){
   look.classList.remove('over')
   priority.classList.add('over')
   scroll.insertBefore(priority,look)
  }
 }
 const pic=s.off?'linear-gradient(130deg,#284640,#21303b)':'url('+assets+(s.photo?photos[s.theme][s.photo]:styles[s.id-1][3])+'.jpg)'
 scroll.style.setProperty('--picture',pic)
 if(s.off)scroll.classList.add('off')
 if(s.id===9&&s.page===3){
  const palette=['#ffab5a','#a5e3c8','#ffda60','#502f99']
  let chart=scroll.innerHTML
  palette.forEach((c,i)=>chart=chart.replaceAll(colors[i],c))
  scroll.innerHTML=chart
 }
 return doc.innerHTML
}
function build(){
 const main=document.querySelector('main')
 main.innerHTML=''
 document.body.className=grid?'gridview':'single'
 const aside=document.querySelector('aside')
 aside.innerHTML=grid?'<h2>十种记账方式</h2>点击任一标题，展开四个页面。':'<h2>'+styles[choice-1][1]+'</h2>'+styles[choice-1][2]
 const ids=grid?styles.map((_,i)=>i+1):Array(4).fill(choice)
 ids.forEach((id,i)=>{
 const section=document.createElement('section')
 const [style,name,desc,photo,palette]=styles[id-1]
 section.className='d'+id
 palette.split(' ').forEach((hex,j)=>section.style.setProperty('--c'+j,'#'+hex))
 const page=grid||actionView?0:[0,1,3,4][i]
 const overlay=['引导','快记','其他','预算明细'][i]
 section.innerHTML='<h4><a href="?id='+id+'"><em>'+no(grid?id:i+1)+'</em>'+(grid?name:actionView?overlay:pages[page])+'<small>'+style+'</small></a></h4><article></article>'
 main.appendChild(section)
 mount(section,{id,theme:[4,9].includes(id)?1:0,page,photo:0,talk:0,view:page===1?([1,4,10].includes(id)?2:[5,6,8].includes(id)?1:0):0,day:page===1&&![1,4].includes(id)?19:0,stack:actionView?[overlay]:[],kind:0,kindCat:0,amount:'36.50'})
 })
}
build()
