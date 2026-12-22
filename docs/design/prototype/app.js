const $=i=>document.getElementById(i),all=(q,f)=>document.querySelectorAll(q).forEach(f),NS='http://www.w3.org/2000/svg';
// The mark: two arched doors lying opposite ways make the S of Sesame. Upper one is the door, lower one its light.
const TOP='M83 21V54H49.5a16.5 16.5 0 0 1 0-33Z',LOW='M25 54V87H58.5a16.500 16.500 0 0 0 0-33Z',MARK=`<path fill="currentColor" d="${TOP}${LOW}"/>`;
$('mk').innerHTML=$('mk2').innerHTML=MARK;const DOOR='M1 31V13a11 11 0 0 1 22 0V31Z';
const still=matchMedia('(prefers-reduced-motion: reduce)').matches,cv=$('cv');let draw=null;try{draw=createScene(cv)}catch(e){console.error(e)}$('ph').toggleAttribute('data-flat',!draw);
// ---- the scene: every value eases toward its target, then the picture refines itself while at rest
const flat=h=>({...HOURS[h]});let hour='night',cur=flat(hour),dest=flat(hour);
const m={open:1,vel:0,to:1,lift:0,liftTo:0,par:0,parTo:0,glow:1,glowTo:1,warn:0,warnTo:0,soft:26,breathe:0};let n=0,last=0,tick=0,scale=1.5,slow=0;const best=Math.min(3,Math.max(2,devicePixelRatio||1));
const mix=(a,b,t)=>Array.isArray(a)?a.map((v,i)=>v+(b[i]-v)*t):a+(b-a)*t,AMBER=[7.2,1.25,.14],AMBERS=[1.15,.27,.07];
function frame(now){const raw=now-last,dt=Math.min(.04,raw/1000||.016);last=now;let mv=0;
  const target=m.to+(m.breathe&&!still?.014*Math.sin(now/620):0),a=(target-m.open)*m.soft-m.vel*2*Math.sqrt(m.soft);m.vel+=a*dt;m.open+=m.vel*dt;if(Math.abs(target-m.open)>.0004||Math.abs(m.vel)>.0008)mv=1;else{m.open=target;m.vel=0}
  for(const[k,q]of[['lift',7.5],['par',5],['glow',4],['warn',4]]){const d=m[k+'To']-m[k];if(Math.abs(d)>.0008){m[k]+=d*(1-Math.exp(-q*dt));mv=1}else m[k]=m[k+'To']}
  for(const k in cur){const v=mix(cur[k],dest[k],1-Math.exp(-3.4*dt)),d=Array.isArray(v)?Math.max(...v.map((x,i)=>Math.abs(x-dest[k][i]))):Math.abs(v-dest[k]);if(d>.002){cur[k]=v;mv=1}else cur[k]=dest[k]}
  if(m.breathe)mv=1;
  if(mv){n=0;if(raw>24&&raw<200){if(++slow>5&&scale>.8){scale-=.2;slow=0}}else slow=0}
  if(draw&&n<40){const u={...cur,uOpen:Math.max(0,m.open),uPar:m.par,uFloorY:-.274-m.lift,uZoom:1,uPan:0};u.uSun=mix(u.uSun,AMBER,m.warn).map(v=>v*m.glow);u.uSky=mix(u.uSky,AMBERS,m.warn).map(v=>v*m.glow);
    // the eye takes a moment to get used to the light
    u.uExpo*=1+Math.min(.22,Math.max(0,m.vel)*.30);const fast=Math.abs(m.vel)>.12||m.lift!==m.liftTo||m.par!==m.parTo;
    if(mv){draw(u,scale,tick++,fast?.5:.16);n=0}else{draw(u,best,n);draw(u,best,n+1);n+=2}}
  requestAnimationFrame(frame)}
// ---- states
const S={online:['可以上网','今天 08:52 自动登录，用时 21 秒',1,'online'],login:['需要登录','已连上访客 Wi-Fi，还不能上网',0,'login'],fail:['没等到验证码','短信可能晚到，也可能是手机号不对',0,'fail'],away:['不在访客 Wi-Fi','连上后自动登录，不用打开芝麻',0,'online'],
 w1:['正在找登录页','',.07,'work'],w2:['等验证码短信','收到会自动填，也可以点下面输入',.17,'code'],w3:['正在登录','验证码已填好',.36,'work'],w4:['最后确认','打开几个网页，看是不是真的通了',.55,'work'],
 o1:['连上就能上网','只设置一次，访客 Wi-Fi 以后自动登录',0,'o1'],o2:['你的手机号','用来收验证码，只存在这台手机上',.05,'o2'],o3:['验证码怎么填','',.13,'o3']};
let tm=[],state='';const later=(t,f)=>tm.push(setTimeout(f,t)),clear=()=>{tm.forEach(clearTimeout);tm=[]};
function say(a,b){const h=$('hd'),set=()=>{$('t1').innerText=a;$('t2').textContent=b;h.classList.remove('out')};if($('t1').innerText&&!still){h.classList.add('out');setTimeout(set,170)}else set()}
function show(k){state=k;$('ph').toggleAttribute('data-lit',S[k][2]===1);$('ph').toggleAttribute('data-setup',k[0]==='o'&&k!=='online');const s=S[k];say(s[0],s[1]);m.to=s[2];m.soft=k==='online'?7:k[0]==='w'?16:30;m.breathe=k==='w2'?1:0;m.glowTo=k==='away'?.22:1;m.warnTo=k==='fail'?1:0;all('.foot',f=>f.classList.toggle('on',f.id==='f-'+s[3]));
  $('dr').setAttribute('aria-label',k==='online'?'重新检查':'登录');$('dr').style.display=/online|login|fail/.test(k)?'':'none';all('#st button',b=>b.setAttribute('aria-pressed',b.dataset.k===k));if(k==='w2'){$('code').value='';paint()}n=0}
function look(at){$('ph').dataset.at=at;all('.view',v=>v.classList.toggle('on',v.id===at));m.liftTo=at==='settings'?1.75:at==='records'?-1.46:0;all('#pg button',b=>b.setAttribute('aria-pressed',b.dataset.k===at));n=0}
function go(k){clear();look('home');show(k)}
function play(){const was=state==='online';clear();look('home');if(was){show('login');later(1300,run)}else run()}
function run(){show('w1');later(1700,()=>{show('w2');for(let i=1;i<=6;i++)later(2300+i*95,()=>{$('code').value='•'.repeat(i);paint()});later(3500,finish)})}
function finish(){clear();buzz(12);show('w3');later(1300,()=>show('w4'));later(2700,()=>{show('online');buzz([10,60,24])})}
const buzz=p=>navigator.userActivation?.hasBeenActive&&navigator.vibrate?.(p);
function paint(){const v=$('code').value.length;all('#doors svg',(s,i)=>{s.setAttribute('class',i<v?'f':i===v&&document.activeElement===$('code')?'c':'')})}
const svg=(vb,d,extra='')=>`<svg viewBox="${vb}" aria-hidden="true"><path d="${d}"/>${extra}</svg>`;
$('doors').insertAdjacentHTML('afterbegin',Array(6).fill(svg('0 0 24 32',DOOR)).join(''));
$('code').oninput=e=>{clear();e.target.value=e.target.value.replace(/[^\d]/g,'');paint();if(e.target.value.length===6){e.target.blur();later(420,finish)}};$('code').onfocus=$('code').onblur=paint;
all('.opt',o=>{o.insertAdjacentHTML('beforeend','<svg viewBox="0 0 22 22" aria-hidden="true"><circle cx="11" cy="11" r="9.500"/><circle class="dot" cx="11" cy="11" r="5"/></svg>');o.onclick=()=>all('.opt',x=>x.setAttribute('aria-checked',x===o))});
// ---- a week of doors: lit = opened by itself, ajar = you did it, shut = never connected
const WEEK=[['三',1],['四',1],['五',2],['六',0],['日',0],['一',1],['今天',1]],A='M1 37V14.500a13 13 0 0 1 26 0V37Z';
$('days').innerHTML=WEEK.map(([d,k],i)=>`<span class="${i===6?'now':''}"><svg viewBox="0 0 28 38" aria-hidden="true"><path d="${A}" fill="${k===1?'var(--lit)':'none'}" stroke="var(--off)" stroke-width="1.500"/>${k===2?'<path d="M14 1.500a13 13 0 0 1 13 13V37H14Z" fill="var(--lit)"/>':''}</svg>${d}</span>`).join('');
$('toR').setAttribute('aria-label','登录记录。最近七天：四天自动登录，一天手动登录，两天没有连接');
$('recs').innerHTML=[['今天',[['08:52','自动','21 秒']]],['昨天',[['13:40','自动','18 秒'],['08:47','自动','24 秒']]],['12 月 18 日 周五',[['09:06','手动','52 秒']]],['12 月 17 日 周四',[['14:15','自动','19 秒'],['08:55','自动','22 秒']]],['12 月 16 日 周三',[['09:01','自动','20 秒']]]].map(([d,l])=>`<div class="day">${d}</div>`+l.map(r=>`<div class="rec"><b>${r[0]}</b><span>${r[1]}</span><i>${r[2]}</i></div>`).join('')).join('');
// ---- light of the day
const NAMES={morning:'清晨',noon:'正午',dusk:'傍晚',night:'夜晚'},CLK={morning:'08:52',noon:'12:30',dusk:'18:10',night:'21:40'};
function light(h,now){hour=h;dest=flat(h);if(now)cur=flat(h);$('ph').classList.toggle('dark',h==='dusk'||h==='night');$('skyv').textContent=NAMES[h];$('clk').textContent=CLK[h];all('#hr button',b=>b.setAttribute('aria-pressed',b.dataset.k===h));n=0}
const seg=(id,o,f)=>{$(id).innerHTML=Object.entries(o).map(([k,v])=>`<button data-k="${k}">${v}</button>`).join('');all('#'+id+' button',b=>b.onclick=()=>f(b.dataset.k))};
seg('st',{online:'能上网',login:'需要登录',fail:'需要你处理',away:'不在访客 Wi-Fi'},go);seg('hr',NAMES,h=>light(h));seg('pg',{home:'首页',records:'登录记录',settings:'设置',o1:'首次设置'},k=>{if(k==='o1'){go('o1');all('#pg button',b=>b.setAttribute('aria-pressed',b.dataset.k===k))}else{if(state!=='online')go('online');look(k)}});
all('[data-do]',b=>b.onclick=()=>{const d=b.dataset.do;d==='play'?play():d==='stop'?go('login'):d==='phone'?go('o2'):show(d)});all('[data-back]',b=>b.onclick=()=>look('home'));
$('toS').onclick=()=>look('settings');$('toR').onclick=()=>look('records');$('pl').onclick=play;$('dr').onclick=()=>{if(state==='online'){show('w4');m.to=.8;later(1300,()=>show('online'))}else play()};
all('[role=switch]',b=>b.onclick=()=>b.setAttribute('aria-checked',b.getAttribute('aria-checked')!=='true'));$('sky').onclick=()=>{const k=Object.keys(NAMES);light(k[(k.indexOf(hour)+1)%4])};
$('num').oninput=e=>{const d=e.target.value.replace(/\D/g,'').slice(0,11);e.target.value=d.replace(/^(\d{3})(\d{0,4})(\d{0,4}).*/,(_,a,b,c)=>[a,b,c].filter(Boolean).join(' '));$('n2').disabled=d.length!==11};
let y0=null;$('ph').addEventListener('pointerdown',e=>y0=e.clientY);$('ph').addEventListener('pointerup',e=>{if(y0===null)return;const d=e.clientY-y0;y0=null;if(Math.abs(d)<70||$('ph').dataset.at!=='home'||state!=='online')return;look(d<0?'records':'settings')});
if(!still)$('ph').addEventListener('pointermove',e=>{const r=$('ph').getBoundingClientRect();m.parTo=((e.clientX-r.left)/r.width-.5)*-1.5});$('ph').addEventListener('pointerleave',()=>m.parTo=0);
// ---- icon: one bold shape in one family of colour. [ground], [door], [light]
const TONES={ink:['黑芝麻',['#262423','#171615'],'#f8efdf',['#c9b594','#f8efdf']],cream:['白芝麻',['#faf4e8','#f1e6d2'],'#1f1c1a',['#1f1c1a','#8f7a5c']],apricot:['杏色',['#ffc07a','#ff8f5e'],'#ffffff',['#ffe0cd','#ffffff']],blue:['蓝色',['#3f7bff','#1f55e8'],'#ffffff',['#a9c4ff','#ffffff']]};
function icon(z,t){const g='g'+z,[n,b,d,l]=TONES[t],lg=(k,c,a)=>`<linearGradient id="${g+k}" ${a}><stop stop-color="${c[0]}"/><stop offset="1" stop-color="${c[1]}"/></linearGradient>`;return`<svg width="${z}" height="${z}" viewBox="0 0 108 108" role="img" aria-label="应用图标，${n}"><defs>${lg('b',b,'x2="0" y2="1"')+lg('l',l,'x2="1"')}</defs><g clip-path="inset(0 round 26px)"><rect width="108" height="108" fill="url(#${g}b)"/><path d="${LOW}" fill="url(#${g}l)"/><path d="${TOP}" fill="${d}"/></g></svg>`}
function tone(t){$('icons').innerHTML=icon(96,t)+icon(48,t)+icon(28,t)+`<svg width="24" height="24" viewBox="25 21 58 66" role="img" aria-label="单色图标">${MARK}</svg>`;all('#tn button',b=>b.setAttribute('aria-pressed',b.dataset.k===t))}
seg('tn',Object.fromEntries(Object.entries(TONES).map(([k,v])=>[k,v[0]])),tone);tone('ink');
const q=new URLSearchParams(location.search);light(q.get('h')||'night',1);show(q.get('s')||'online');if(q.get('p'))look(q.get('p'));m.open=m.to;m.lift=m.liftTo;m.warn=m.warnTo;m.glow=m.glowTo;if(q.get('c')){$('code').value='•'.repeat(+q.get('c'));paint()}requestAnimationFrame(frame);
