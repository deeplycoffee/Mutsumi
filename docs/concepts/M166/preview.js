const assets='../../../app/src/main/res/drawable-nodpi/'
const paths={
 home:'M3 10 12 3l9 7v11h-6v-7H9v7H3Z',list:'M7 5h14M7 12h14M7 19h14M3 5h.2M3 12h.2M3 19h.2',
 stat:'M4 20V10h3v10zm7 0V4h3v16zm7 0v-7h3v7z',set:'M12 2 21 7v10l-9 5-9-5V7ZM16 12a4 4 0 1 1-8 0 4 4 0 1 1 8 0',
 plus:'M4 12h16M12 4v16',eye:'M2 12Q12 -3 22 12Q12 27 2 12M15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
 art:'M3 4h18v16H3zM3 17l6-6 4 4 3-3 5 5M16 8h.1',down:'M6 9l6 6 6-6',right:'M9 6l6 6-6 6',left:'M15 6l-6 6 6 6',
 rain:'M6 15a4 4 0 0 1 0-8 6 6 0 0 1 12 1 3.5 3.5 0 0 1 0 7H6M8 18l-1 3m6-3-1 3m6-3-1 3',
 food:'M4 3v6q3 4 6 0V3M7 3v18M18 21V3Q13 7 14 13H18',
 bus:'M4 7q0-4 4-4h8q4 0 4 4v11H4ZM4 12h16M8 15h.1M16 15h.1M7 19l-2 2m12-2 2 2',
 bag:'M4 8h16l1 13H3ZM8 10V6a4 4 0 0 1 8 0v4',
 pie:'M10 3a9 9 0 1 0 11 11H10ZM14 2v8h8a9 9 0 0 0-8-8',
 close:'M6 6l12 12M6 18 18 6',book:'M5 3h14v18H5zM9 3v18M12 8h4',
 find:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0M16 16l5 5',
 lock:'M5 10h14v11H5ZM8 10V7a4 4 0 0 1 8 0v3',moon:'M20 15A9 9 0 0 1 9 3a9 9 0 1 0 11 12Z',
 heart:'M12 21 3 12C-1 4 8 1 12 7c4-6 13-3 9 5Z',check:'M4 12l5 5L20 5',clock:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 6v6l4 2'
}
const icon=k=>'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="'+paths[k]+'"/></svg>'
const btn=(a,t,c='',label='')=>`<button data-a="${a}" class="${c}" ${label?'aria-label="'+label+'"':''}>${t}</button>`
const ib=(a,k,l)=>btn(a,icon(k),'',l)
const row=(a,b,c='')=>`<div class="row ${c}">${a}${b}</div>`
const box=(s,c='')=>`<div class="card ${c}">${s}</div>`
const badge=k=>'<span class="icon">'+icon(k)+'</span>'
const item=(a,t,v='',k='',hint='')=>btn(a,(k?badge(k):'')+'<span class="grow">'+t+(hint?'<br><small>'+hint+'</small>':'')+'</span><span class="sub">'+v+'</span>'+icon('right'),'row item')
const tabs=(names,current,key)=>'<div class="tabs">'+names.split(' ').map((n,i)=>btn(key+i,n,i===current?'on':'')).join('')+'</div>'
const line=(v,col='',c='')=>`<div class="track ${c}"><span style="width:${v}%;${col?'background:'+col:''}"></span></div>`
const designs=['雨窗 · 浮光','夜幕 · 星轨','晨间 · 素笺'],pages=['总览','流水','快记','统计','设置']
const photos=[['rain','soda','tuning'],['encore','cafe','paperbird'],['garden','dawn','earbuds']]
const colors=['#288d82','#e5a55a','#a78acc','#cf747b','#7194b9','#91ad74','#d37b3b']
const cats=['影音','书籍','医疗','通讯','餐饮','交通','日用']
// 12 月合成样本，金额单位为分
const bills=[[19,4,'山茶食堂',3650],[19,5,'地铁',600],[19,0,'光影影院',5800],[18,1,'旧雨书店',5600],[17,6,'便利店',3950],[16,2,'社区药房',3200],[15,3,'手机充值',2000],[14,4,'晚餐',6800],[12,0,'音乐会',7000],[11,5,'公交卡',6400],[9,4,'午餐',8600],[6,6,'生活超市',10000],[1,7,'工资',860000]]
const sum=xs=>xs.reduce((a,b)=>a+b[3],0),groups=cats.map((_,i)=>sum(bills.filter(x=>x[1]===i)))
const total=sum(bills.filter(x=>x[1]<7)),other=groups.slice(0,4).reduce((a,b)=>a+b)
const pct=(v,t)=>(v*100/t).toFixed(1)+'%'
const options={
 '账本':'切换账本|新建与归档|人民币 · 港币 · 美元|发薪日与账期|账户余额与信用卡欠款',
 '预算':'手动总预算|分类预算之和|月度分类预算|每周限额|工作日与周末限额|日期与复制|今日可用与预留|首页预警|周期账单',
 '待确认':'逐笔核对|批量分类与撤回|重复合并|补全商家|关联退款|文件对账|识别记录',
 '文件对账':'微信账单|CSV 与 XLSX|时间范围与分布|重复项比较|处理结果',
 '自动记账':'通知使用权|识别支付提醒|支付来源偏好|银行短信|支付成功页实验|逐笔提醒|商家分类|测试识别|识别记录',
 '主题与陪伴':'若葉 · 日常|雨音|Mortis · 舞台|随机轮播|临时换画|角色资源包|陪伴强度|对白|微动效|触觉反馈|天气陪伴|关闭陪伴',
 '首页布局':'封面天气|总预算|分类余量|其他支出|今日摘要与陪伴|待确认入口|周期账单提醒|最近流水',
 '隐私与安全':'隐私模式|应用锁|自动锁定|桌面隐藏金额|导出流水 CSV|创建加密备份|验证与恢复备份',
 '账户与分类':'账户余额|信用卡欠款|新增账户|分类管理|改名与归档|恢复',
 '筛选':'搜索备注|支出 · 收入 · 转账 · 退款 · 还款|账户|分类|显示已撤销|清除筛选',
 '多选':'选已加载|批量改类|批量删除|恢复|撤回改类',
 '更多录入':'文字与语音|常用模板|跨币种与实际到账|手续费|补记日期|备注与商家|文件对账',
 '画册':'月度封面|年度画册|分享预览|隐藏金额',
 '周期账单':'待付预留|新增计划|登记已付|编辑与停用',
 '统计详情':'近六期收支|每日净支出热力图|分类下钻|商家排行与上期对比|时段统计|账户净额趋势|信用卡欠款',
 '管理':'首页常用分类|按预算压力排序|分类周期|调整预算',
 '天气陪伴':'选择城市|逐小时天气|手动天气|关闭联网|天气来源'
}
function render(s){
 const {theme:t,page:p,hide,off}=s
 const cash=v=>hide?'••••':'¥'+(v/100).toLocaleString('en-US',{minimumFractionDigits:2,maximumFractionDigits:2})
 const iconCat=i=>['food','bus','bag'][i-4]||'pie'
 const billsList=xs=>hide?'<p>隐私模式已隐藏流水</p>':xs.map(([day,i,name,v])=>btn('bill'+bills.findIndex(x=>x[2]===name),badge(iconCat(i))+'<span class="grow">'+name+'<br><small>12 月 '+day+' 日 · '+(cats[i]||'收入')+'</small></span><b>'+(i===7?'+':'−')+cash(v)+'</b>','row item')).join('')||'<p>这天还没有流水，点 ＋ 记一笔。</p>'
 const act=(a,title=a)=>btn(a,title,'link')
 const title=(h,a='')=>row('<h3>'+h+'</h3>',a)
 const spark=t===1&&!off?'<div class="particles">'+Array.from({length:35},(_,i)=>`<span style="left:${i*37%99}%;top:${i*41%98}%;width:${i%3+1}px;height:${i%3+1}px;animation-delay:-${i/4}s"></span>`).join('')+'</div>':''
 const tools='<div class="tools">'+ib('hide',hide?'lock':'eye','切换隐私')+ib('art','art','临时换画')+'</div>'
 const hero=(body,compact=false)=>`<div class="hero ${compact?'compact':''}" style="--art:${off?'linear-gradient(120deg,#235951,#385772)':'url('+assets+photos[t][(s.photo+[0,1,0,2,1][p])%3]+'.jpg)'}">${spark}${body}</div>`
 const weather=off||hide?'':btn('天气',icon('rain')+' 杭州　8° 小雨 '+icon('right'),'weather')
 const seg='<div class="seg">'+groups.slice(0,4).map((n,i)=>'<span style="flex:'+n+';background:'+colors[i]+'"></span>').join('')+'</div>'
 const friend=off||hide?'':box(btn('talk','<div class="grow"><small>'+(t===1?'Mortis':'小睦')+'　·　12 月 19 日</small><p>'+['雨还没停，出门记得带伞。','今天的三笔，已经记好啦。','要听一会儿雨声吗？'][s.talk]+'</p></div><img alt="" src="'+assets+(t===1?'mortis':'mutsumi')+['_umbrella','_audit','_peek'][s.talk]+'.png">','row'),'friend')
 function home(){
 const top=hero(row(btn('账本','<span class="brand">小睦账本</span>'+icon('down')),tools)+btn('月份','12 月　·　净支出 '+icon('down'),'caption')+btn('流水','<small>¥</small>'+cash(total).replace('¥',''),'money')+weather)
 const budget=box(title('预算剩余',act('预算','调整预算　›'))+btn('预算明细','<b class="budget">'+cash(200000-total)+'</b><small>总额 '+cash(200000)+'</small>','row')+line(100-total/2000,'','tall')+row('<small>剩余 '+(hide?'••':pct(200000-total,200000))+'</small>',act('预算明细','还有 12 天 · 看明细 ›')),'over')
 const fixed=[4,5,6].map((i,j)=>{
 const limit=[80000,20000,30000][j],left=limit-groups[i]
 return row(badge(iconCat(i)),'<div class="grow">'+row(btn('cat'+i,cats[i]+' <small>本月 ▾</small>'),btn('cat'+i,'<b>余 '+cash(left)+'</b>'))+line(left*100/limit,['','var(--alt)','var(--hi)'][j])+row('<small>今日 '+cash(sum(bills.filter(x=>x[1]===i&&x[0]===19)))+'</small>','<small>剩余 '+(hide?'••':pct(left,limit))+'</small>')+'</div>','cat')
 }).join('')
 const rest=hide?'':btn('其他',badge('pie')+'<div class="grow">其他<small>　'+pct(other,total)+'</small></div>'+seg+'<b>'+cash(other)+'</b>'+icon('right'),'row other')
 return top+budget+box(title('分类余量','<div class="tools">'+act('管理')+act('预算','全部预算 ›')+'</div>')+fixed+rest)+friend+box(item('待确认','待确认','2 项','clock')+item('周期账单','周期账单','1 笔待付','list'))+box(title('最近流水',act('流水','全部 ›'))+billsList(bills.slice(0,5)))
 }

 function innerHead(name,buttons,sub){
 return hero(row('<h2>'+name+'</h2>','<div class="tools">'+buttons+'</div>')+btn('月份','2026 年 12 月 '+icon('down'),'caption')+sub,true)
 }
 function history(){
 const days=Array.from({length:32},(_,i)=>i)
 const cal='<div class="grid">'+[...'一二三四五六日'].map(d=>'<small>'+d+'</small>').join('')+(s.view===1?days.slice(14,21):days).map(d=>{
 const v=sum(bills.filter(x=>x[0]===d&&x[1]<7))
 return d?btn('day'+d,d+'<small>'+(!hide&&v?v/100:'　')+'</small>',s.day===d?'on':''):'<span></span>'
 }).join('')+'</div>'
 return innerHead('流水',ib('筛选','find','搜索')+btn('多选','多选'),'支出　'+cash(total)+'　　 收入　'+cash(860000))+
 box(tabs('月历 周历 列表',s.view,'view')+(s.view!==2?cal:'')+row(act('all','全部日期'),act('筛选','组合筛选 ›')),'over')+
 box(title(s.day?'12 月 '+s.day+' 日':'本月流水',act('待确认','待确认 · 2'))+billsList(bills.filter(x=>!s.day||x[0]===s.day)))
 }
 function circle(nums,names,value,caption,action){
 let a=0
 const scale=nums.reduce((a,b)=>a+b,0)
 const stops=nums.map((n,i)=>{const start=a;a+=n/scale*100;return colors[i]+' '+start+'% '+(a-.55)+'%, transparent '+(a-.55)+'% '+a+'%'}).join(',')
 return '<div class="ring" data-ring="'+action+'" style="background:conic-gradient('+stops+')"><div><small>'+caption+'</small><b>'+cash(value)+'</b></div></div>'+nums.map((v,i)=>btn(action+i,'<span class="dot" style="background:'+colors[i]+'"></span><span class="grow">'+names[i]+'</span><small>'+pct(v,scale)+'</small><b style="width:86px;text-align:right">'+cash(v)+'</b>'+icon('right'),'row item')).join('')
 }
 function bars(nums,key){
 return '<div class="bars">'+nums.map((n,i)=>btn(key+i,'','',String(i+1)).replace('<button','<button style="height:'+Math.max(1,n/Math.max(...nums,1)*100)+'%"')).join('')+'</div>'
 }
 function reports(){
 const nums=[groups[4],groups[6],groups[5],other]
 return innerHead('统计',btn('画册','画册')+btn('预算','预算'),btn('范围','本月　·　周 / 月 / 季 / 年 / 自定义'))+
 (hide?box('隐私模式已隐藏报表','over'):box(title('净支出',act('数字表',s.table?'切换图表':'数字表'))+'<b class="budget">'+cash(total)+'</b>'+ (s.table?billsList(bills):bars(Array.from({length:19},(_,i)=>sum(bills.filter(x=>x[0]===i+1&&x[1]<7))),'bar')+row('<small>12.01</small>','<small>12.19　今日</small>')),'over')+
 box(title('分类构成',act('统计详情','更多分析 ›'))+circle(nums,['餐饮','日用','交通','其他'],total,'本期支出','report'))+box(item('统计详情','商家排行','上期对比','stat')+item('统计详情','时段与热力图','','clock')+item('统计详情','近六期与账户净额','','book')))
 }
 function settings(){
 return hero(row('<h2>设置</h2>',tools)+'<div class="caption">'+(t===1?'Mortis · 舞台':'若葉 · 日常')+'</div>'+actTheme(),true)+
 box(item('主题与陪伴','主题与陪伴',off?'已关闭':'适中','heart')+item('天气陪伴','天气陪伴',off||hide?'暂停':'小雨 8°','rain')+item('首页布局','首页布局','自定义','home')+item('显示模式','显示模式','跟随系统','moon'),'over')+
 box(title('记账与核对')+item('自动记账','自动记账','权限与来源','check')+item('待确认','待确认','识别记录 · 对账','list')+item('账户与分类','账户与分类','管理','bag')+item('账本','账本与币种','个人 · CNY','book')+item('账本','发薪日与账期','每月 1 日','clock'))+
 box(item('引导','新手引导','','heart')+item('hide','隐私模式',hide?'已开启':'已关闭','eye')+item('隐私与安全','应用锁与本机数据','备份 · 恢复','lock'))
 }
 function actTheme(){return btn('主题与陪伴','换个主题 '+icon('right'))}
 function sheet(name){
 const n=Number(name.match(/\d+$/)?.[0])
 let h=name,b=''
 if(name==='其他'){
 b='<p class="sub">12 月未固定分类 · 占本期净支出 '+pct(other,total)+'<br>下方百分比按「其他」小计计算，点分类查看流水。</p>'+circle(groups.slice(0,4),cats,other,'其他 · 5 笔','cat')+btn('otherAll','查看全部 5 笔','primary')
 }else if(name.startsWith('cat')){
 h=cats[n]+' · '+cash(groups[n])
 const week=Array.from({length:7},(_,i)=>sum(bills.filter(x=>x[1]===n&&x[0]===13+i)))
 b='<p>12 月 · '+(n<4?'占其他 '+pct(groups[n],other):'本月分类支出')+'</p>'+title('近七天净支出',act('周期','本月 ▾'))+bars(week,'week')+row('<small>12.13</small>','<small>12.19</small>')+billsList(bills.filter(x=>x[1]===n))+act('预算','设置额度与日均趋势 ›')
 }else if(name==='otherAll'){h='其他 · 全部流水';b=billsList(bills.filter(x=>x[1]<4))}
 else if(name.startsWith('bill')){
 const [d,i,m,v]=bills[n];h=m;b='<p>12 月 '+d+' 日　·　'+(cats[i]||'收入')+'</p><b class="budget">'+cash(v)+'</b>'+item('多选','改类与撤销')+item('待确认','关联退款')
 }else if(name==='预算明细'){
 b=['总预算','本期净支出','待付预留','可自由支配'].map((x,i)=>row(x,'<b>'+cash([200000,total,20000,180000-total][i])+'</b>','item')).join('')+btn('预算','调整预算','primary')
 }else if(name==='天气'){
 h='杭州 · 小雨';b='<p>12 月 19 日　周六　·　示例预报</p>'+hero(weather+friendCaption(),true)+row(...['现在　8°','16 时　8°'].map(x=>'<p>'+x+'</p>'))+item('天气陪伴','逐小时天气与城市设置')
 }else if(name==='快记'){
 b=tabs('支出 收入 转账 还款',s.kind,'kind')+'<p class="money" style="text-align:right">'+(hide?'••••':'¥'+(s.amount||'0.00'))+'</p>'+tabs('餐饮 交通 日用 更多',s.kindCat,'pick')+item('账户与分类',s.kind>1?'付款 → 收款账户':'付款账户','现金','bag')+item('更多录入','今天 · 添加备注','语音 / 模板','clock')+'<div class="keys">'+['1','2','3','4','5','6','7','8','9','.','0','⌫'].map(x=>btn('key'+x,x)).join('')+'</div>'+btn('close','完成演示 · 不入账','primary')
 }else if(name==='引导'){
 h='从今天的第一笔开始';b=hero('<div class="caption">12 月 19 日　·　小雨</div><h2>今天，慢慢来。</h2>',true)+'<p>点底部 ＋ 记一笔。通知授权可以稍后再开。</p>'+item('快记','试记一笔','不会保存','plus')+item('预算','设置预算','随时可改','stat')+item('其他','看看钱花在哪儿','分类图表','pie')+btn('close','先逛逛','primary')
 }else if(options[name]){
 b='<p class="sub">功能入口示意 · 未连接设备和真实数据</p>'+options[name].split('|').map(x=>item(x,x)).join('')
 }else{
 const menu={'范围':'周|月|季|年|近 7 天|近 30 天|自定义','月份':'上个月|回到本月|下个月','周期':'本月|本周|今日','显示模式':'系统|浅色|深色'}[name]
 b=menu?menu.split('|').map(x=>item(x,x)).join(''):'<p>这里保留原应用的「'+name+'」入口。概念预览不执行实际操作。</p>'+btn('close','知道了','primary')
 }
 return '<div class="scrim"><div class="sheet" role="dialog" aria-label="'+h+'">'+row((s.stack.length>1?ib('back','left','返回'):'')+'<h2 class="grow">'+h+'</h2>',ib('close','close','关闭'))+b+'</div></div>'
 }
 function friendCaption(){return '<p>傍晚还有雨，记得带伞。</p>'}
 const content=[home,history,home,reports,settings][p]()
 const nav='<nav>'+pages.map((x,i)=>btn('page'+i,icon(['home','list','plus','stat','set'][i])+(i===2?'':x),i===2?'plus':i===p?'on':'',x)).join('')+'</nav>'
 return '<div class="scroll">'+content+'</div>'+nav+(s.stack.length?sheet(s.stack.at(-1)):'')
}

function mount(section,s){
 const el=section.querySelector('article')
 function paint(reset=false){
 const top=reset?0:el.querySelector('.scroll')?.scrollTop||0
 el.className=['glassTheme','night','paper'][s.theme]
 el.innerHTML=render(s)
 el.querySelector('.scroll').scrollTop=top
 }
 paint()
 el.onclick=e=>{
 const ring=e.target.closest('[data-ring]')
 if(ring){
 const r=ring.getBoundingClientRect(),x=e.clientX-r.left-r.width/2,y=e.clientY-r.top-r.height/2
 if(Math.hypot(x,y)<57)return
 const ratio=(Math.atan2(x,-y)/(2*Math.PI)+1)%1
 const data=ring.dataset.ring==='cat'?groups.slice(0,4):[groups[4],groups[6],groups[5],other]
 let end=0
 const index=data.findIndex(v=>(end+=v)>ratio*data.reduce((a,b)=>a+b))
 ring.parentElement.querySelector('[data-a="'+ring.dataset.ring+index+'"]').click()
 return
 }
 const a=e.target.closest('[data-a]')?.dataset.a||(e.target.classList.contains('scrim')?'close':'')
 if(!a)return
 const n=Number(a.match(/\d+$/)?.[0])
 let reset=false
 if(a==='close')s.stack=[]
 else if(a==='back')s.stack.pop()
 else if(a==='hide'||a==='隐私模式'){s.hide=!s.hide;s.stack=[]}
 else if(['若葉 · 日常','雨音','Mortis · 舞台'].includes(a)){s.theme=a==='Mortis · 舞台'?1:0;s.off=false;s.stack=[]}
 else if(a==='关闭陪伴'||a==='陪伴强度'){s.off=a==='关闭陪伴';s.stack=[]}
 else if(a==='art'||a==='临时换画'){s.photo=(s.photo+1)%3;s.stack=[]}
 else if(a==='talk')s.talk=(s.talk+1)%3
 else if(a==='数字表')s.table=!s.table
 else if(a==='page2'||a==='快记'){s.amount='';s.stack.push('快记')}
 else if(a.startsWith('page')||a==='流水'){
 s.page=a==='流水'?1:n;s.day=0;s.stack=[];reset=true
 }else if(a.startsWith('view')){s.view=n;s.day=0}
 else if(a.startsWith('day')||a.startsWith('bar')||a.startsWith('week')||a==='all'){
 s.day=a==='all'?0:a.startsWith('day')?n:a.startsWith('week')?13+n:n+1
 s.page=1;s.stack=[];s.view=0;reset=true
 }else if(a.startsWith('report'))s.stack.push(n===3?'其他':'cat'+[4,6,5][n])
 else if(a.startsWith('kind'))s.kind=n
 else if(a.startsWith('pick')){if(n===3)s.stack.push('账户与分类');else s.kindCat=n}
 else if(a.startsWith('key')){
 const x=a.slice(3),v=s.amount
 if(x==='⌫')s.amount=v.slice(0,-1)
 else if(/^\d{0,7}(\.\d{0,2})?$/.test(v+x))s.amount=(v+x).replace(/^\./,'0.')
 }else if(s.hide&&['待确认','预算明细','预算','管理','引导'].includes(a)||s.hide&&a.startsWith('cat'))s.stack.push('隐私模式已隐藏详情')
 else s.stack.push(a)
 paint(reset)
 }
}
const modes=['三版对照','浮光','星轨','素笺','引导与快记']
function show(mode){
 document.querySelector('#modes').innerHTML=modes.map((x,i)=>btn(i,x,i===mode?'active':'')).join('')
 const main=document.querySelector('main')
 main.innerHTML=''
 const order=mode===0?[0,0,0]:mode===4?[0,2,0]:[0,1,3,4]
 order.forEach((page,i)=>{
 const theme=mode===0?i:mode===4?0:mode-1
 const stack=mode===4?[['引导'],['快记'],['其他']][i]:[]
 const section=document.createElement('section')
 section.innerHTML='<h4><em>0'+(i+1)+'</em>'+(mode===0?designs[i]:mode===4?['初次引导','单手快记','其他 · 消费构成'][i]:pages[page])+'<small>'+(mode===0?['雾面玻璃','光粒渐变','自然留白'][i]:designs[theme])+'</small></h4><article></article>'
 main.appendChild(section)
 mount(section,{theme,page:page===2?0:page,photo:0,talk:0,view:0,day:page===1?19:0,stack,kind:0,kindCat:0,amount:'36.50'})
 })
}
document.querySelector('#modes').onclick=e=>{if(e.target.dataset.a)show(+e.target.dataset.a)}
show(Number(new URLSearchParams(location.search).get('mode'))||0)
