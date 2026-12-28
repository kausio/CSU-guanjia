package com.csu.dk.desktop;

/**
 * iPhone 液态玻璃随身版前端页面（1:1 对齐安卓 4.29.0 Apple Liquid Glass 视觉与 6 标签架构）。
 */
final class MobileWebUi {

    private MobileWebUi() {
    }

    static final String HTML = """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover">
<meta name="apple-mobile-web-app-capable" content="yes">
<meta name="apple-mobile-web-app-status-bar-style" content="black-translucent">
<meta name="apple-mobile-web-app-title" content="中南管家">
<link rel="manifest" href="/manifest.json">
<link rel="apple-touch-icon" href="/icon.svg">
<title>中南管家</title>
<style>
:root{
  --bg:linear-gradient(150deg,#d8e7fb 0%,#edf4fd 48%,#e1ebfa 100%);
  --orb1:radial-gradient(circle,rgba(0,122,255,.22),transparent 68%);
  --orb2:radial-gradient(circle,rgba(124,92,255,.16),transparent 70%);
  --glass-top:rgba(255,255,255,.86);
  --glass-bot:rgba(246,250,255,.70);
  --glass-dock:rgba(255,255,255,.84);
  --glass-row:rgba(255,255,255,.58);
  --rim:rgba(255,255,255,.92);
  --divider:rgba(199,216,238,.55);
  --shadow:0 10px 28px rgba(15,37,74,.09);
  --text:#111827;--text2:#5a6b82;--text3:#8b9bb2;
  --brand:#007aff;--brand-soft:rgba(0,122,255,.14);--brand-rim:rgba(0,122,255,.30);
  --ok:#16a36a;--ok-soft:rgba(22,163,106,.14);
  --warn:#f59e0b;--warn-soft:rgba(245,158,11,.15);
  --purple:#7c5cff;--purple-soft:rgba(124,92,255,.14);
  --err:#ef4444;
  --login-bg:linear-gradient(135deg,rgba(255,255,255,.84),rgba(230,240,255,.76));
}
@media(prefers-color-scheme:dark){
  :root:not([data-theme='light']){
    --bg:linear-gradient(150deg,#080d1b 0%,#101b36 50%,#0b1226 100%);
    --orb1:radial-gradient(circle,rgba(59,130,246,.30),transparent 68%);
    --orb2:radial-gradient(circle,rgba(124,58,237,.22),transparent 70%);
    --glass-top:rgba(29,43,76,.62);
    --glass-bot:rgba(19,29,54,.44);
    --glass-dock:rgba(24,36,64,.82);
    --glass-row:rgba(30,43,75,.48);
    --rim:rgba(255,255,255,.19);
    --divider:rgba(255,255,255,.12);
    --shadow:0 14px 36px rgba(0,0,0,.44);
    --text:#f0f5ff;--text2:#9eb0cc;--text3:#6d7f9c;
    --brand:#4da3ff;--brand-soft:rgba(77,163,255,.22);--brand-rim:rgba(77,163,255,.42);
    --ok:#4ade80;--ok-soft:rgba(34,197,94,.18);
    --warn:#fbbf24;--warn-soft:rgba(251,191,36,.18);
    --purple:#b79cff;--purple-soft:rgba(167,139,250,.18);
    --err:#f87171;
    --login-bg:linear-gradient(135deg,rgba(26,40,72,.68),rgba(18,32,61,.54));
  }
}
:root[data-theme='dark']{
  --bg:linear-gradient(150deg,#080d1b 0%,#101b36 50%,#0b1226 100%);
  --orb1:radial-gradient(circle,rgba(59,130,246,.30),transparent 68%);
  --orb2:radial-gradient(circle,rgba(124,58,237,.22),transparent 70%);
  --glass-top:rgba(29,43,76,.62);
  --glass-bot:rgba(19,29,54,.44);
  --glass-dock:rgba(24,36,64,.82);
  --glass-row:rgba(30,43,75,.48);
  --rim:rgba(255,255,255,.19);
  --divider:rgba(255,255,255,.12);
  --shadow:0 14px 36px rgba(0,0,0,.44);
  --text:#f0f5ff;--text2:#9eb0cc;--text3:#6d7f9c;
  --brand:#4da3ff;--brand-soft:rgba(77,163,255,.22);--brand-rim:rgba(77,163,255,.42);
  --ok:#4ade80;--ok-soft:rgba(34,197,94,.18);
  --warn:#fbbf24;--warn-soft:rgba(251,191,36,.18);
  --purple:#b79cff;--purple-soft:rgba(167,139,250,.18);
  --err:#f87171;
  --login-bg:linear-gradient(135deg,rgba(26,40,72,.68),rgba(18,32,61,.54));
}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html,body{margin:0;min-height:100%;font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','SF Pro Display',sans-serif;color:var(--text);background:var(--bg);background-attachment:fixed}
body::before,body::after{content:'';position:fixed;border-radius:50%;pointer-events:none;z-index:0}
body::before{width:340px;height:340px;top:-90px;right:-100px;background:var(--orb1)}
body::after{width:320px;height:320px;bottom:60px;left:-110px;background:var(--orb2)}
.app{position:relative;z-index:1;max-width:520px;margin:0 auto;padding:calc(env(safe-area-inset-top) + 14px) 16px calc(env(safe-area-inset-bottom) + 92px)}
.glass{background:linear-gradient(180deg,var(--glass-top),var(--glass-bot));backdrop-filter:blur(26px) saturate(185%);-webkit-backdrop-filter:blur(26px) saturate(185%);border:1.2px solid var(--rim);border-radius:20px;box-shadow:var(--shadow)}
.login-bar{background:var(--login-bg);backdrop-filter:blur(24px) saturate(180%);-webkit-backdrop-filter:blur(24px) saturate(180%);border:1.2px solid var(--rim);border-radius:20px;box-shadow:var(--shadow);padding:13px 15px;display:flex;align-items:center;justify-content:space-between;gap:10px;margin-top:12px}
.hero{background:linear-gradient(135deg,rgba(0,122,255,.92),rgba(37,99,235,.94) 55%,rgba(29,78,216,.96));color:#fff;border:1.2px solid rgba(255,255,255,.42);border-radius:24px;padding:18px;box-shadow:0 16px 34px rgba(0,122,255,.26);margin-top:12px}
.top-row{display:flex;justify-content:space-between;align-items:flex-start;gap:10px}
h1{margin:0;font-size:27px;font-weight:700;letter-spacing:-.4px;line-height:1.18}
.sub{font-size:12px;color:var(--text2);line-height:1.45}
.pill-row{display:flex;flex-wrap:wrap;gap:6px;margin-top:8px}
.pill{display:inline-flex;align-items:center;gap:4px;padding:4px 10px;border-radius:999px;font-size:11px;font-weight:600;background:var(--glass-row);border:1px solid var(--rim);color:var(--text2)}
.pill.brand{background:var(--brand-soft);color:var(--brand);border-color:var(--brand-rim)}
.pill.warn{background:var(--warn-soft);color:var(--warn);border-color:rgba(245,158,11,.28)}
.pill.ok{background:var(--ok-soft);color:var(--ok);border-color:rgba(22,163,106,.28)}
.pill.white{background:rgba(255,255,255,.20);color:#fff;border-color:rgba(255,255,255,.32)}
.icon-circle{width:36px;height:36px;border-radius:50%;border:1px solid var(--rim);background:var(--glass-top);backdrop-filter:blur(16px);-webkit-backdrop-filter:blur(16px);color:var(--text);display:inline-flex;align-items:center;justify-content:center;cursor:pointer;padding:0;flex-shrink:0}
.icon-circle:active,.btn:active,.svc-tile:active,.course-cell:active{transform:scale(.96)}
.card{padding:15px;margin-top:12px}
.grid2{display:grid;grid-template-columns:1fr 1fr;gap:11px;margin-top:12px}
.stat-card{padding:14px;cursor:pointer}
.stat-head{display:flex;justify-content:space-between;align-items:center}
.stat-ico{width:30px;height:30px;border-radius:10px;display:inline-flex;align-items:center;justify-content:center}
.stat-label{font-size:12px;color:var(--text2);font-weight:500}
.stat-val{font-size:22px;font-weight:700;margin-top:8px;letter-spacing:-.3px}
.stat-sub{font-size:11px;color:var(--text3);margin-top:3px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.sec-title{display:flex;justify-content:space-between;align-items:center;margin:16px 2px 8px}
.sec-title span:first-child{font-size:17px;font-weight:700}
.sec-link{font-size:12px;color:var(--brand);font-weight:600;cursor:pointer}
.row{padding:12px 13px;border-radius:14px;background:var(--glass-row);border:1px solid var(--rim);margin-top:8px}
.row:first-child{margin-top:0}
.course-item{display:flex;gap:11px;align-items:stretch}
.course-bar{width:4px;border-radius:4px;background:var(--brand);flex-shrink:0}
.svc-grid{display:grid;grid-template-columns:repeat(4,1fr);gap:10px}
.svc-tile{display:flex;flex-direction:column;align-items:center;gap:6px;padding:10px 4px;border-radius:16px;background:var(--glass-row);border:1px solid var(--rim);cursor:pointer;transition:transform .12s}
.svc-ico{width:38px;height:38px;border-radius:13px;display:flex;align-items:center;justify-content:center}
.svc-name{font-size:11px;font-weight:600;color:var(--text);text-align:center}
.btn{border:none;border-radius:999px;padding:9px 15px;font-size:13px;font-weight:600;cursor:pointer;display:inline-flex;align-items:center;justify-content:center;gap:5px;transition:transform .12s}
.btn-primary{background:linear-gradient(180deg,#1a8cff,#007aff);color:#fff;border:1px solid rgba(255,255,255,.35);box-shadow:0 6px 16px rgba(0,122,255,.28)}
.btn-glass{background:var(--glass-top);color:var(--text);border:1px solid var(--rim)}
.seg{display:grid;grid-template-columns:repeat(3,1fr);gap:4px;padding:4px;border-radius:16px;margin-top:12px}
.seg button{border:none;background:transparent;color:var(--text2);padding:8px 4px;border-radius:12px;font-size:13px;font-weight:600;cursor:pointer}
.seg button.active{background:var(--brand-soft);color:var(--brand);box-shadow:inset 0 0 0 1px var(--brand-rim)}
/* 周课表网格 */
.tt-bar{display:flex;justify-content:space-between;align-items:center;gap:8px;padding:10px 12px;margin-top:10px}
.tt-wrap{margin-top:10px;padding:10px 6px 12px;overflow-x:auto}
.tt-grid{display:grid;grid-template-columns:24px repeat(7,minmax(0,1fr));gap:3px;min-width:100%}
.tt-day-h{text-align:center;font-size:11px;font-weight:600;color:var(--text2);padding:5px 2px;border-radius:10px}
.tt-day-h.today{background:var(--brand-soft);color:var(--brand)}
.tt-sec{font-size:10px;color:var(--text3);display:flex;align-items:center;justify-content:center;height:46px}
.tt-col{position:relative;height:552px;background:repeating-linear-gradient(to bottom,rgba(148,163,184,.06) 0px,rgba(148,163,184,.06) 45px,var(--divider) 45px,var(--divider) 46px);border-radius:8px;cursor:pointer}
.tt-col.today{background:repeating-linear-gradient(to bottom,rgba(0,122,255,.06) 0px,rgba(0,122,255,.06) 45px,var(--divider) 45px,var(--divider) 46px)}
.course-cell{position:absolute;border-radius:9px;padding:3px 3px;font-size:10px;line-height:1.18;overflow:hidden;cursor:pointer;border:1px solid rgba(255,255,255,.52);box-shadow:0 3px 10px rgba(15,37,74,.08);display:flex;flex-direction:column;justify-content:space-between}
.course-cell.conflict{border-color:rgba(245,158,11,.85)}
.conflict-dot{position:absolute;top:3px;right:3px;width:5px;height:5px;border-radius:50%;background:var(--warn)}
.form-row{margin-top:10px}
.form-row label{display:block;font-size:12px;color:var(--text2);margin-bottom:4px;font-weight:600}
.form-row input,.form-row select{width:100%;padding:10px 12px;border-radius:12px;border:1px solid var(--rim);background:var(--glass-row);color:var(--text);font-size:14px;outline:none}
.form-grid2{display:grid;grid-template-columns:1fr 1fr;gap:10px}
.course-cell b{font-size:10.5px;display:-webkit-box;-webkit-line-clamp:3;-webkit-box-orient:vertical;overflow:hidden;word-break:break-all}
.course-cell span{font-size:9px;opacity:.88;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
/* 底部 6 标签悬浮液态玻璃胶囊 */
.dock-wrap{position:fixed;left:0;right:0;bottom:0;z-index:20;padding:6px 12px calc(env(safe-area-inset-bottom) + 10px);pointer-events:none}
.dock{pointer-events:auto;max-width:496px;margin:0 auto;display:grid;grid-template-columns:repeat(6,1fr);gap:2px;padding:5px;border-radius:30px;background:var(--glass-dock);backdrop-filter:blur(28px) saturate(195%);-webkit-backdrop-filter:blur(28px) saturate(195%);border:1.2px solid var(--rim);box-shadow:0 14px 36px rgba(15,37,74,.18)}
.tab{border:none;background:transparent;color:var(--text2);padding:7px 2px;border-radius:22px;font-size:10px;font-weight:600;display:flex;flex-direction:column;align-items:center;gap:2px;cursor:pointer}
.tab.active{background:var(--brand-soft);color:var(--brand);box-shadow:inset 0 0 0 1px var(--brand-rim)}
.tab svg{width:20px;height:20px;stroke:currentColor;fill:none;stroke-width:1.9;stroke-linecap:round;stroke-linejoin:round}
/* 详情弹窗 Sheet */
.sheet-bg{position:fixed;inset:0;z-index:40;background:rgba(10,18,36,.36);backdrop-filter:blur(6px);-webkit-backdrop-filter:blur(6px);display:flex;align-items:flex-end;justify-content:center;padding:16px 14px calc(env(safe-area-inset-bottom) + 16px)}
.sheet{width:100%;max-width:480px;padding:20px}
/* AI & 我的 */
.chip-row{display:flex;flex-wrap:wrap;gap:6px;margin-bottom:10px}
.chip{border:1px solid var(--rim);background:var(--glass-row);color:var(--text);border-radius:999px;padding:6px 11px;font-size:12px;cursor:pointer}
.chat-box{display:flex;flex-direction:column;gap:10px;min-height:240px}
.bubble{max-width:86%;padding:11px 14px;border-radius:18px;font-size:14px;line-height:1.5;white-space:pre-wrap}
.bubble.ai{align-self:flex-start;background:var(--glass-row);border:1px solid var(--rim);border-top-left-radius:6px}
.bubble.me{align-self:flex-end;background:linear-gradient(135deg,#1a8cff,#007aff);color:#fff;border-top-right-radius:6px}
.chat-bar{display:flex;gap:8px;margin-top:12px}
.chat-bar input{flex:1;padding:11px 14px;border-radius:999px;border:1px solid var(--rim);background:var(--glass-row);color:var(--text);font-size:14px;outline:none}
.menu-item{display:flex;justify-content:space-between;align-items:center;padding:13px 4px;border-bottom:1px solid var(--divider);cursor:pointer}
.menu-item:last-child{border-bottom:none}
.lock{position:fixed;inset:0;z-index:50;display:flex;align-items:center;justify-content:center;padding:24px;background:var(--bg)}
.lock-card{width:100%;max-width:340px;padding:26px 22px;text-align:center}
.pin-input{width:100%;margin:16px 0;padding:14px;border-radius:16px;border:1px solid var(--rim);background:var(--glass-row);color:var(--text);font-size:22px;text-align:center;letter-spacing:8px;outline:none}
.toast{position:fixed;top:calc(env(safe-area-inset-top) + 14px);left:50%;transform:translateX(-50%);z-index:60;padding:10px 18px;border-radius:999px;font-size:13px;font-weight:600;display:none}
.hidden{display:none!important}
</style>
</head>
<body>
<div id="toast" class="glass toast"></div>
<div id="sheetBg" class="sheet-bg hidden" onclick="if(event.target===this)closeSheet()">
  <div id="sheetBody" class="glass sheet"></div>
</div>
<div id="lock" class="lock hidden">
  <div class="glass lock-card">
    <div style="width:54px;height:54px;margin:0 auto 12px;border-radius:16px;background:linear-gradient(135deg,#1a8cff,#0056d6);color:#fff;font-size:26px;font-weight:700;display:flex;align-items:center;justify-content:center;box-shadow:0 10px 24px rgba(0,122,255,.32)">中</div>
    <div style="font-size:20px;font-weight:700">中南管家</div>
    <div class="sub" style="margin-top:4px">请输入电脑端显示的 6 位安全口令</div>
    <input id="pinInput" class="pin-input" type="tel" maxlength="6" placeholder="••••••">
    <button class="btn btn-primary" style="width:100%;padding:12px" onclick="unlock()">验证并进入</button>
    <div id="lockErr" style="color:var(--err);font-size:12px;margin-top:10px"></div>
  </div>
</div>
<div class="app">
  <div id="view-home"></div>
  <div id="view-timetable" class="hidden"></div>
  <div id="view-homework" class="hidden"></div>
  <div id="view-services" class="hidden"></div>
  <div id="view-ai" class="hidden"></div>
  <div id="view-profile" class="hidden"></div>
</div>
<div class="dock-wrap"><div class="dock">
  <button class="tab active" data-tab="home" onclick="go('home')">
    <svg viewBox="0 0 24 24"><path d="M3 10.5 12 3l9 7.5"/><path d="M5 9.5V20h14V9.5"/></svg>首页
  </button>
  <button class="tab" data-tab="timetable" onclick="go('timetable')">
    <svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="17" rx="3"/><path d="M3 9h18M8 2v4M16 2v4"/></svg>课表
  </button>
  <button class="tab" data-tab="homework" onclick="go('homework')">
    <svg viewBox="0 0 24 24"><path d="M9 11l3 3L22 4"/><path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11"/></svg>作业
  </button>
  <button class="tab" data-tab="services" onclick="go('services')">
    <svg viewBox="0 0 24 24"><rect x="3" y="3" width="7" height="7" rx="2"/><rect x="14" y="3" width="7" height="7" rx="2"/><rect x="3" y="14" width="7" height="7" rx="2"/><rect x="14" y="14" width="7" height="7" rx="2"/></svg>服务
  </button>
  <button class="tab" data-tab="ai" onclick="go('ai')">
    <svg viewBox="0 0 24 24"><path d="M12 3l1.8 4.6L18.5 9l-4.7 1.4L12 15l-1.8-4.6L5.5 9l4.7-1.4z"/><path d="M19 15l.8 2 2 .8-2 .8-.8 2-.8-2-2-.8 2-.8z"/></svg>AI
  </button>
  <button class="tab" data-tab="profile" onclick="go('profile')">
    <svg viewBox="0 0 24 24"><circle cx="12" cy="8" r="4"/><path d="M4 20c1.6-3.6 4.5-5 8-5s6.4 1.4 8 5"/></svg>我的
  </button>
</div></div>
<script>
let token=localStorage.getItem('zn_token')||'';
let curWeek=0,activeTab='home',ttMode='grid',hwSeg='lms',lastOverview=null,lastTodos=null;
const $=id=>document.getElementById(id);
const PALETTE=[
  ['rgba(0,122,255,.18)','#005fd1'],['rgba(124,92,255,.18)','#5b3de8'],
  ['rgba(22,163,106,.18)','#0e7c4d'],['rgba(245,158,11,.20)','#b45309'],
  ['rgba(14,165,233,.18)','#0369a1'],['rgba(236,72,153,.17)','#be185d']
];
const PALETTE_DARK=[
  ['rgba(77,163,255,.28)','#cbe4ff'],['rgba(167,139,250,.28)','#e4d9ff'],
  ['rgba(74,222,128,.24)','#c8f7d9'],['rgba(251,191,36,.26)','#fde8b0'],
  ['rgba(56,189,248,.26)','#c8ecff'],['rgba(244,114,182,.26)','#ffd1ea']
];
function isDark(){const t=document.documentElement.getAttribute('data-theme');return t==='dark'||(!t&&matchMedia('(prefers-color-scheme:dark)').matches)}
function colorFor(name){let h=0;for(let i=0;i<name.length;i++)h=(h*31+name.charCodeAt(i))>>>0;return (isDark()?PALETTE_DARK:PALETTE)[h%PALETTE.length]}
function toast(msg){const t=$('toast');t.textContent=msg;t.style.display='block';clearTimeout(t._tm);t._tm=setTimeout(()=>t.style.display='none',2400)}
function esc(s){return String(s||'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
function openSheet(html){$('sheetBody').innerHTML=html;$('sheetBg').classList.remove('hidden')}
function closeSheet(){$('sheetBg').classList.add('hidden')}
function setTheme(mode){if(mode==='system'){document.documentElement.removeAttribute('data-theme');localStorage.removeItem('zn_theme')}else{document.documentElement.setAttribute('data-theme',mode);localStorage.setItem('zn_theme',mode)}loadTab(activeTab)}
function toggleTheme(){setTheme(isDark()?'light':'dark')}
const savedTheme=localStorage.getItem('zn_theme');if(savedTheme)document.documentElement.setAttribute('data-theme',savedTheme);
async function api(path,opt){
  const headers=Object.assign({'Content-Type':'application/json'},(opt&&opt.headers)||{});
  if(token)headers['X-Token']=token;
  const res=await fetch(path,Object.assign({},opt,{headers}));
  if(res.status===401){$('lock').classList.remove('hidden');throw new Error('需要口令');}
  return res.json();
}
async function unlock(autoPin){
  const pin=autoPin||$('pinInput').value.trim();
  if(pin.length!==6){$('lockErr').textContent='请输入 6 位数字口令';return;}
  const res=await fetch('/api/auth',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({pin})});
  const d=await res.json();
  if(!d.ok){$('lockErr').textContent=d.error||'口令错误';$('lock').classList.remove('hidden');return;}
  token=d.token;localStorage.setItem('zn_token',token);$('lock').classList.add('hidden');$('lockErr').textContent='';
  if(location.search)history.replaceState(null,'','/');
  loadTab(activeTab);
}
function go(tab){
  activeTab=tab;
  document.querySelectorAll('.tab').forEach(b=>b.classList.toggle('active',b.dataset.tab===tab));
  ['home','timetable','homework','services','ai','profile'].forEach(k=>$('view-'+k).classList.toggle('hidden',k!==tab));
  loadTab(tab);
}
function loadTab(tab){
  if(tab==='home')loadHome();
  else if(tab==='timetable')loadTimetable(curWeek);
  else if(tab==='homework')loadHomework();
  else if(tab==='services')loadServices();
  else if(tab==='ai')renderAi();
  else if(tab==='profile')loadProfile();
}
function svg(path,color){return `<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="${color||'currentColor'}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${path}</svg>`}
async function loadHome(){
  try{
    const d=await api('/api/overview');lastOverview=d;
    const w=d.weather;
    const firstCourse=(d.todayCourses&&d.todayCourses.length>0)?d.todayCourses[0]:null;
    const courses=(d.todayCourses||[]).map(c=>`
      <div class="row course-item">
        <div class="course-bar"></div>
        <div style="flex:1;min-width:0">
          <div style="font-weight:700;font-size:14px">${esc(c.name)}</div>
          <div class="sub">第${c.startSection}-${c.endSection}节 · ${esc(c.timeRange)}</div>
          <div class="sub">${esc(c.location||'教室未定')}${c.teacher?' · '+esc(c.teacher):''}</div>
        </div>
      </div>`).join('')||`<div class="sub" style="text-align:center;padding:16px 4px">今天没有课程，好好休息或查看本周课表</div>`;
    const ex=d.nextExam?`
      <div class="sec-title"><span>最近考试</span><span class="sec-link" onclick="hwSeg='exams';go('homework')">全部考试 ›</span></div>
      <div class="glass card" style="margin-top:0">
        <div style="display:flex;justify-content:space-between;align-items:center">
          <span class="pill brand">${esc(d.nextExam.category||'考试')}</span>
          <span class="pill warn">${esc(d.nextExam.countdown)}</span>
        </div>
        <div style="font-weight:700;font-size:16px;margin-top:8px">${esc(d.nextExam.course)}</div>
        <div class="sub" style="margin-top:4px">${esc(d.nextExam.time)} · ${esc(d.nextExam.room)}</div>
      </div>`:'';
    const svcs=[
      ['课表','var(--brand-soft)','var(--brand)','<rect x="3" y="4" width="18" height="17" rx="3"/><path d="M3 9h18"/>','go("timetable")'],
      ['畅课作业','var(--warn-soft)','var(--warn)','<path d="M9 11l3 3L22 4"/><path d="M21 12v7H3V5h11"/>','hwSeg="lms";go("homework")'],
      ['考试安排','var(--purple-soft)','var(--purple)','<path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"/>','hwSeg="exams";go("homework")'],
      ['远程打卡','var(--ok-soft)','var(--ok)','<circle cx="12" cy="12" r="9"/><path d="M9 12l2 2 4-4"/>','doCheckin()'],
      ['校园卡','var(--ok-soft)','var(--ok)','<rect x="2" y="5" width="20" height="14" rx="3"/><path d="M2 10h20"/>','go("services")'],
      ['大物实验','var(--brand-soft)','var(--brand)','<path d="M9 3h6M10 3v5l-5 9a2 2 0 0 0 1.7 3h10.6a2 2 0 0 0 1.7-3l-5-9V3"/>','openLabSheet("scores")'],
      ['提醒事项','var(--warn-soft)','var(--warn)','<path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"/>','hwSeg="reminders";go("homework")'],
      ['AI 助手','var(--purple-soft)','var(--purple)','<path d="M12 3l1.8 4.6L18.5 9l-4.7 1.4L12 15l-1.8-4.6L5.5 9l4.7-1.4z"/>','go("ai")']
    ].map(s=>`<div class="svc-tile" onclick='${s[4]}'><div class="svc-ico" style="background:${s[1]}">${svg(s[3],s[2])}</div><div class="svc-name">${s[0]}</div></div>`).join('');
    $('view-home').innerHTML=`
      <div class="top-row">
        <div>
          <h1>${esc(d.greeting)}</h1>
          <div class="pill-row">
            <span class="pill">${esc(d.dateText)}</span>
            <span class="pill brand">第 ${d.week} 周</span>
            ${w?`<span class="pill">${esc(w.temp)} ${esc(w.desc)}</span>`:''}
            ${w&&w.umbrella?`<span class="pill warn">☂ 带伞</span>`:''}
          </div>
        </div>
        <div style="display:flex;gap:8px">
          <button class="icon-circle" onclick="toggleTheme()" title="切换深浅色">${svg(isDark()?'<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>':'<path d="M21 12.8A9 9 0 1 1 11.2 3 7 7 0 0 0 21 12.8z"/>')}</button>
          <button class="icon-circle" onclick="doSync()" title="同步">${svg('<path d="M21 12a9 9 0 1 1-2.6-6.4"/><path d="M21 3v6h-6"/>')}</button>
        </div>
      </div>
      <div class="login-bar">
        <div style="min-width:0">
          <div style="font-size:13px;font-weight:700;display:flex;align-items:center;gap:6px"><span style="color:var(--ok)">●</span>${esc(d.account)} · 已连接电脑端</div>
          <div class="sub" style="margin-top:2px">随时同步畅课待办、天气与打卡状态</div>
        </div>
        <button class="btn btn-primary" style="flex-shrink:0" onclick="doSync()">一键同步</button>
      </div>
      <div class="hero" onclick="go('timetable')">
        <div style="display:flex;justify-content:space-between;align-items:center">
          <span class="pill white">今日课程 · ${d.todayCount} 节</span>
          <span style="font-size:12px;opacity:.9">本周课表 ›</span>
        </div>
        <div style="font-size:21px;font-weight:700;margin-top:12px">${firstCourse?esc(firstCourse.name):'今天没有课程'}</div>
        <div style="font-size:13px;opacity:.88;margin-top:5px">${firstCourse?('第'+firstCourse.startSection+'-'+firstCourse.endSection+'节 · '+esc(firstCourse.timeRange)+' · '+esc(firstCourse.location||'')):'点击查看完整本周周课表'}</div>
      </div>
      <div class="grid2">
        <div class="glass stat-card" onclick="go('timetable')">
          <div class="stat-head"><span class="stat-label">今日课程</span><span class="stat-ico" style="background:var(--brand-soft)">${svg('<rect x="3" y="4" width="18" height="17" rx="3"/><path d="M3 9h18"/>','var(--brand)')}</span></div>
          <div class="stat-val">${d.todayCount} 节</div>
          <div class="stat-sub">${firstCourse?esc(firstCourse.name):'今日后续无课'}</div>
        </div>
        <div class="glass stat-card" onclick="go('services')">
          <div class="stat-head"><span class="stat-label">校园卡余额</span><span class="stat-ico" style="background:var(--ok-soft)">${svg('<rect x="2" y="5" width="20" height="14" rx="3"/><path d="M2 10h20"/>','var(--ok)')}</span></div>
          <div class="stat-val">${esc(d.cardBalance)}</div>
          <div class="stat-sub">${esc(d.cardUpdated||'已同步')}</div>
        </div>
        <div class="glass stat-card" onclick="hwSeg='lms';go('homework')">
          <div class="stat-head"><span class="stat-label">待办作业</span><span class="stat-ico" style="background:var(--warn-soft)">${svg('<path d="M9 11l3 3L22 4"/>','var(--warn)')}</span></div>
          <div class="stat-val">${d.todoCount} 项</div>
          <div class="stat-sub">畅课与本地作业</div>
        </div>
        <div class="glass stat-card" onclick="doCheckin()">
          <div class="stat-head"><span class="stat-label">今日打卡</span><span class="stat-ico" style="background:var(--purple-soft)">${svg('<circle cx="12" cy="12" r="9"/><path d="M9 12l2 2 4-4"/>','var(--purple)')}</span></div>
          <div class="stat-val" style="font-size:17px">${esc(d.checkinStatus)}</div>
          <div class="stat-sub">${esc(d.checkinTime||'点此远程打卡')}</div>
        </div>
      </div>
      <div class="sec-title"><span>今日课表</span><span class="sec-link" onclick="go('timetable')">周视图 ›</span></div>
      <div class="glass card" style="margin-top:0">${courses}</div>
      ${ex}
      <div class="sec-title"><span>快捷服务</span><span class="sec-link" onclick="go('services')">全部 ›</span></div>
      <div class="glass card" style="margin-top:0"><div class="svc-grid">${svcs}</div></div>`;
  }catch(e){}
}
function layoutDayCourses(list){
  const sorted=[...list].sort((a,b)=>a.startSection-b.startSection||(b.endSection-a.endSection));
  const placed=[];
  let i=0;
  while(i<sorted.length){
    const cluster=[sorted[i]];
    let maxEnd=sorted[i].endSection;
    let j=i+1;
    while(j<sorted.length&&sorted[j].startSection<=maxEnd){
      cluster.push(sorted[j]);
      maxEnd=Math.max(maxEnd,sorted[j].endSection);
      j++;
    }
    const laneEnds=[];
    const items=cluster.map(c=>{
      let lane=laneEnds.findIndex(end=>end<c.startSection);
      if(lane===-1){lane=laneEnds.length;laneEnds.push(c.endSection);}
      else{laneEnds[lane]=c.endSection;}
      return {c,lane};
    });
    const laneCount=laneEnds.length;
    items.forEach(it=>placed.push({c:it.c,lane:it.lane,laneCount}));
    i=j;
  }
  return placed;
}
async function loadTimetable(week){
  try{
    const q=week>0?('?week='+week):'';
    const d=await api('/api/timetable'+q);curWeek=d.week;
    let body='';
    if(ttMode==='grid'){
      const dayHeads=(d.days||[]).map(day=>{
        const isT=(day.dayOfWeek===d.todayDow&&d.week===d.currentWeek);
        return `<div class="tt-day-h ${isT?'today':''}">${esc(day.label)}</div>`;
      }).join('');
      const secCol=Array.from({length:12},(_,i)=>`<div class="tt-sec">${i+1}</div>`).join('');
      const cols=(d.days||[]).map(day=>{
        const isT=(day.dayOfWeek===d.todayDow&&d.week===d.currentWeek);
        const placed=layoutDayCourses(day.courses||[]);
        const blocks=placed.map(({c,lane,laneCount})=>{
          const top=(c.startSection-1)*46+2;
          const h=Math.max(1,(c.endSection-c.startSection+1))*46-4;
          const [bg,fg]=colorFor(c.name);
          const payload=encodeURIComponent(JSON.stringify(c));
          const leftPct=(lane*100/laneCount).toFixed(2);
          const widthPct=(100/laneCount).toFixed(2);
          const conf=laneCount>1;
          return `<div class="course-cell ${conf?'conflict':''}" style="top:${top}px;height:${h}px;left:calc(${leftPct}% + 1px);width:calc(${widthPct}% - 2px);background:${bg};color:${fg}" onclick="event.stopPropagation();showCourse('${payload}')">${conf?'<i class="conflict-dot"></i>':''}<b>${esc(c.name)}</b><span>${esc(c.location||'')}</span></div>`;
        }).join('');
        return `<div class="tt-col ${isT?'today':''}" onclick="onSlotClick(event,${day.dayOfWeek})">${blocks}</div>`;
      }).join('');
      body=`<div class="glass tt-wrap"><div class="tt-grid"><div></div>${dayHeads}<div>${secCol}</div>${cols}</div></div>`;
    }else{
      body=(d.days||[]).map(day=>{
        const isT=(day.dayOfWeek===d.todayDow&&d.week===d.currentWeek);
        const list=(day.courses||[]).map(c=>{
          const payload=encodeURIComponent(JSON.stringify(c));
          return `<div class="row course-item" style="cursor:pointer" onclick="showCourse('${payload}')"><div class="course-bar"></div><div><div style="font-weight:700">${esc(c.name)}</div><div class="sub">第${c.startSection}-${c.endSection}节 (${esc(c.timeRange)}) · ${esc(c.location||'')} ${esc(c.teacher||'')}</div></div></div>`;
        }).join('');
        if(!list)return '';
        return `<div class="glass card"><div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:6px"><span style="font-weight:700">${esc(day.label)}</span>${isT?'<span class="pill brand">今天</span>':''}</div>${list}</div>`;
      }).join('')||`<div class="glass card" style="text-align:center;padding:28px"><div style="font-weight:700">第 ${d.week} 周暂无课程</div></div>`;
    }
    $('view-timetable').innerHTML=`
      <div class="top-row">
        <div><h1>课表</h1><div class="sub">第 ${d.week} 周${d.week===d.currentWeek?'（本周）':'（本周第 '+d.currentWeek+' 周）'} · 点空白格添加，点课程编辑</div></div>
        <div style="display:flex;gap:6px">
          <button class="btn btn-primary" style="padding:8px 12px" onclick="openCourseEditor(null)">+ 添加</button>
          <button class="btn btn-glass" style="padding:8px 11px" onclick="ttMode=ttMode==='grid'?'list':'grid';loadTimetable(curWeek)">${ttMode==='grid'?'列表':'网格'}</button>
        </div>
      </div>
      <div class="glass tt-bar">
        <button class="btn btn-glass" style="padding:7px 12px" onclick="loadTimetable(Math.max(1,curWeek-1))">‹ 上周</button>
        <button class="btn btn-primary" style="padding:7px 14px" onclick="loadTimetable(${d.currentWeek})">第 ${d.week} 周</button>
        <button class="btn btn-glass" style="padding:7px 12px" onclick="loadTimetable(Math.min(${d.totalWeeks},curWeek+1))">下周 ›</button>
      </div>${body}`;
  }catch(e){}
}
const DAY_NAMES=['','周一','周二','周三','周四','周五','周六','周日'];
function showCourse(encoded){
  const c=JSON.parse(decodeURIComponent(encoded));
  openSheet(`
    <div style="display:flex;justify-content:space-between;align-items:center">
      <span class="pill brand">${DAY_NAMES[c.dayOfWeek]||''} · 第 ${c.startSection}-${c.endSection} 节</span>
      <button class="icon-circle" onclick="closeSheet()">✕</button>
    </div>
    <div style="font-size:20px;font-weight:700;margin-top:12px">${esc(c.name)}</div>
    <div class="row" style="margin-top:12px"><div class="sub">上课时间</div><div style="font-weight:600;margin-top:2px">${esc(c.timeRange)} · 周次：${esc(c.weeksText||'每周')}</div></div>
    <div class="row"><div class="sub">教室地点</div><div style="font-weight:600;margin-top:2px">${esc(c.location||'未填写')}</div></div>
    <div class="row"><div class="sub">任课教师</div><div style="font-weight:600;margin-top:2px">${esc(c.teacher||'未填写')}</div></div>
    ${c.note?`<div class="row"><div class="sub">备注</div><div style="font-weight:600;margin-top:2px">${esc(c.note)}</div></div>`:''}
    <div class="grid2" style="margin-top:14px">
      <button class="btn btn-primary" onclick="openCourseEditor('${encoded}')">编辑课程</button>
      <button class="btn btn-glass" style="color:var(--err)" onclick="deleteCourse(${c.idx},'${esc(c.name)}')">删除课程</button>
    </div>`);
}
function onSlotClick(ev,dayOfWeek){
  const rect=ev.currentTarget.getBoundingClientRect();
  const sec=Math.max(1,Math.min(12,Math.floor((ev.clientY-rect.top)/46)+1));
  const endSec=Math.min(12,sec+1);
  openCourseEditor(null,{dayOfWeek,startSection:sec,endSection:endSec});
}
function openCourseEditor(encoded,preset){
  const c=encoded?JSON.parse(decodeURIComponent(encoded)):null;
  const isEdit=!!c;
  const defDay=c?c.dayOfWeek:(preset&&preset.dayOfWeek?preset.dayOfWeek:1);
  const defStart=c?c.startSection:(preset&&preset.startSection?preset.startSection:1);
  const defEnd=c?c.endSection:(preset&&preset.endSection?preset.endSection:Math.min(12,defStart+1));
  const dayOpts=[1,2,3,4,5,6,7].map(n=>`<option value="${n}" ${defDay===n?'selected':''}>${DAY_NAMES[n]}</option>`).join('');
  const secOpts=sel=>Array.from({length:12},(_,i)=>i+1).map(n=>`<option value="${n}" ${sel===n?'selected':''}>第 ${n} 节</option>`).join('');
  openSheet(`
    <div style="display:flex;justify-content:space-between;align-items:center">
      <span style="font-size:18px;font-weight:700">${isEdit?'编辑课程':'添加课程'}</span>
      <button class="icon-circle" onclick="closeSheet()">✕</button>
    </div>
    <div class="form-row"><label>课程名称</label><input id="edName" placeholder="如：高等数学" value="${esc(c?c.name:'')}"></div>
    <div class="form-row"><label>星期</label><select id="edDay">${dayOpts}</select></div>
    <div class="form-grid2">
      <div class="form-row"><label>开始节次</label><select id="edStart">${secOpts(defStart)}</select></div>
      <div class="form-row"><label>结束节次</label><select id="edEnd">${secOpts(defEnd)}</select></div>
    </div>
    <div class="form-grid2">
      <div class="form-row"><label>教室地点</label><input id="edLoc" placeholder="如：新校区A座201" value="${esc(c?c.location:'')}"></div>
      <div class="form-row"><label>任课教师</label><input id="edTeacher" placeholder="选填" value="${esc(c?c.teacher:'')}"></div>
    </div>
    <div class="form-row"><label>上课周次（如 1-16、1-16单、1,3,5-10，留空=每周）</label><input id="edWeeks" placeholder="1-16" value="${esc(c?(c.weeksText==='每周'?'':c.weeksText):'1-16')}"></div>
    <div class="form-row"><label>备注（选填）</label><input id="edNote" placeholder="选填" value="${esc(c?c.note:'')}"></div>
    <div class="grid2" style="margin-top:16px">
      <button class="btn btn-glass" onclick="closeSheet()">取消</button>
      <button class="btn btn-primary" onclick="saveCourse(${isEdit?c.idx:-1})">${isEdit?'保存修改':'确认添加'}</button>
    </div>`);
}
async function saveCourse(idx){
  const payload={
    idx,
    name:$('edName').value.trim(),
    dayOfWeek:parseInt($('edDay').value,10),
    startSection:parseInt($('edStart').value,10),
    endSection:parseInt($('edEnd').value,10),
    location:$('edLoc').value.trim(),
    teacher:$('edTeacher').value.trim(),
    weeksText:$('edWeeks').value.trim(),
    note:$('edNote').value.trim()
  };
  if(!payload.name){toast('请输入课程名称');return;}
  if(payload.endSection<payload.startSection){toast('结束节次不能小于开始节次');return;}
  try{
    const d=await api(idx>=0?'/api/timetable/update':'/api/timetable/add',{method:'POST',body:JSON.stringify(payload)});
    if(!d.ok){toast(d.error||'保存失败');return;}
    closeSheet();toast(d.message||'已同步到电脑端');loadTimetable(curWeek);
  }catch(e){}
}
async function deleteCourse(idx,name){
  if(!confirm('确定要删除课程「'+name+'」吗？会同步删除电脑端课表中的该课程。'))return;
  try{
    const d=await api('/api/timetable/delete',{method:'POST',body:JSON.stringify({idx})});
    if(!d.ok){toast(d.error||'删除失败');return;}
    closeSheet();toast(d.message||'已删除');loadTimetable(curWeek);
  }catch(e){}
}
async function loadHomework(){
  try{
    const d=await api('/api/todos');lastTodos=d;
    let items='';
    if(hwSeg==='lms'){
      const a=(d.lmsTodos||[]).map(t=>`<div class="row"><div style="display:flex;justify-content:space-between;gap:8px"><span style="font-weight:700">${esc(t.title)}</span><span class="pill ${t.urgent?'warn':'brand'}">${esc(t.deadline)}</span></div><div class="sub" style="margin-top:4px">${esc(t.course)}</div></div>`).join('');
      const b=(d.homeworks||[]).map(h=>`<div class="row"><div style="font-weight:700">${esc(h.title)}</div><div class="sub">${esc(h.course)} · 截止 ${esc(h.deadline)}</div></div>`).join('');
      items=(a+b)||`<div class="sub" style="text-align:center;padding:24px 0">暂无待完成作业</div>`;
    }else if(hwSeg==='exams'){
      items=(d.exams||[]).map(e=>`<div class="row"><div style="display:flex;justify-content:space-between;align-items:center;gap:8px"><span style="font-weight:700">${esc(e.course)}</span><span class="pill warn">${esc(e.countdown)}</span></div><div class="sub" style="margin-top:4px">${esc(e.time)}</div><div class="sub">${esc(e.room)}</div></div>`).join('')||`<div class="sub" style="text-align:center;padding:24px 0">暂无待考安排</div>`;
    }else{
      items=(d.reminders||[]).map(r=>`<div class="row"><div style="font-weight:700">${esc(r.title)}</div><div class="sub" style="margin-top:3px">${esc(r.time)} ${esc(r.note)}</div></div>`).join('')||`<div class="sub" style="text-align:center;padding:24px 0">暂无提醒事项</div>`;
    }
    $('view-homework').innerHTML=`
      <div class="top-row">
        <div><h1>作业与考试</h1><div class="sub">畅课待办、考试座位与个人提醒</div></div>
        <button class="btn btn-glass" onclick="doSync()">同步</button>
      </div>
      <div class="glass seg">
        <button class="${hwSeg==='lms'?'active':''}" onclick="hwSeg='lms';loadHomework()">畅课作业 (${(d.lmsTodos||[]).length+(d.homeworks||[]).length})</button>
        <button class="${hwSeg==='exams'?'active':''}" onclick="hwSeg='exams';loadHomework()">考试 (${(d.exams||[]).length})</button>
        <button class="${hwSeg==='reminders'?'active':''}" onclick="hwSeg='reminders';loadHomework()">提醒 (${(d.reminders||[]).length})</button>
      </div>
      <div class="glass card">${items}</div>`;
  }catch(e){}
}
async function loadServices(){
  try{
    const d=await api('/api/services');
    $('view-services').innerHTML=`
      <h1>校园服务</h1><div class="sub" style="margin-top:4px">实时调用电脑端已登录的校园能力</div>
      <div class="grid2">
        <div class="glass card" style="margin-top:0" onclick="doSync()">
          <div class="svc-ico" style="background:var(--brand-soft)">${svg('<path d="M21 12a9 9 0 1 1-2.6-6.4"/><path d="M21 3v6h-6"/>','var(--brand)')}</div>
          <div style="font-weight:700;margin-top:10px">一键全量同步</div>
          <div class="sub" style="margin-top:3px">刷新畅课、天气与打卡</div>
        </div>
        <div class="glass card" style="margin-top:0" onclick="doCheckin()">
          <div class="svc-ico" style="background:var(--ok-soft)">${svg('<circle cx="12" cy="12" r="9"/><path d="M9 12l2 2 4-4"/>','var(--ok)')}</div>
          <div style="font-weight:700;margin-top:10px">远程一键打卡</div>
          <div class="sub" style="margin-top:3px">${esc(d.checkinStatus)}</div>
        </div>
        <div class="glass card" style="margin-top:0">
          <div class="svc-ico" style="background:var(--ok-soft)">${svg('<rect x="2" y="5" width="20" height="14" rx="3"/><path d="M2 10h20"/>','var(--ok)')}</div>
          <div style="font-weight:700;margin-top:10px">校园卡余额</div>
          <div class="stat-val" style="font-size:18px;margin-top:4px">${d.cardBalance?'¥'+esc(d.cardBalance):'--'}</div>
        </div>
        <div class="glass card" style="margin-top:0" onclick="go('timetable')">
          <div class="svc-ico" style="background:var(--brand-soft)">${svg('<rect x="3" y="4" width="18" height="17" rx="3"/><path d="M3 9h18"/>','var(--brand)')}</div>
          <div style="font-weight:700;margin-top:10px">教务课表</div>
          <div class="sub" style="margin-top:3px">已同步 ${d.courseCount} 门课程</div>
        </div>
      </div>
      <div class="glass card">
        <div class="row"><div style="font-weight:700">校园邮箱</div><div class="sub">${esc(d.mailSummary)}</div></div>
        <div class="row"><div style="font-weight:700">图书借阅</div><div class="sub">${esc(d.librarySummary)}</div></div>
        <div class="row" style="cursor:pointer;display:flex;justify-content:space-between;align-items:center" onclick="openLabSheet('scores')">
          <div><div style="font-weight:700">大物实验成绩与课表</div><div class="sub">${esc(d.labSummary)}</div></div>
          <span class="pill brand">查看 ›</span>
        </div>
      </div>`;
  }catch(e){}
}
async function openLabSheet(tab){
  const curTab=tab||'scores';
  try{
    const d=await api('/api/lab');
    const scores=d.scores||[];
    const sessions=d.sessions||[];
    let body='';
    if(curTab==='scores'){
      body=scores.map(s=>{
        const parts=s.parts||{};
        const partPills=Object.keys(parts).filter(k=>parts[k]).map(k=>`<span class="pill">${esc(k)} ${esc(parts[k])}</span>`).join('');
        const sc=s.labScore?esc(s.labScore)+' 分':'待评';
        return `<div class="row">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px">
            <span style="font-weight:700;font-size:14px">${esc(s.labName||'实验项目')}</span>
            <span class="pill ${s.labScore?'ok':''}">${sc}</span>
          </div>
          ${partPills?`<div class="pill-row" style="margin-top:6px">${partPills}</div>`:''}
          <div class="sub" style="margin-top:5px">${s.weeks?'第'+esc(s.weeks)+'周':''}${s.teacher?(s.weeks?' · ':'')+esc(s.teacher):''}</div>
        </div>`;
      }).join('')||`<div class="sub" style="text-align:center;padding:24px 0">暂无大物实验成绩，请先在电脑「大物实验」页登录并同步</div>`;
    }else{
      const wd=['','周一','周二','周三','周四','周五','周六','周日'];
      body=sessions.map(s=>`<div class="row">
        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px">
          <span style="font-weight:700;font-size:14px">${esc(s.lab||'物理实验')}</span>
          <span class="pill brand">第 ${s.week||1} 周</span>
        </div>
        <div class="sub" style="margin-top:4px">${wd[s.weekday]||''} ${esc(s.timePart||'')} · ${esc(s.room||'物理实验中心')}${s.teacher?' · '+esc(s.teacher):''}</div>
      </div>`).join('')||`<div class="sub" style="text-align:center;padding:24px 0">暂无实验课表缓存</div>`;
    }
    openSheet(`
      <div style="display:flex;justify-content:space-between;align-items:center">
        <div><span style="font-size:18px;font-weight:700">大物实验</span><div class="sub">最近同步：${esc(d.updatedText)}</div></div>
        <div style="display:flex;gap:6px">
          <button class="btn btn-primary" style="padding:7px 12px" onclick="refreshLab('${curTab}')">刷新</button>
          <button class="icon-circle" onclick="closeSheet()">✕</button>
        </div>
      </div>
      <div class="grid2" style="margin-top:10px">
        <div class="row" style="margin-top:0;text-align:center"><div class="sub">已出成绩</div><div style="font-size:20px;font-weight:700;margin-top:2px">${scores.length} 项</div></div>
        <div class="row" style="margin-top:0;text-align:center"><div class="sub">平均分</div><div style="font-size:20px;font-weight:700;color:var(--ok);margin-top:2px">${esc(d.avgScore)}</div></div>
      </div>
      <div class="glass seg" style="grid-template-columns:1fr 1fr;margin-top:10px">
        <button class="${curTab==='scores'?'active':''}" onclick="openLabSheet('scores')">实验成绩 (${scores.length})</button>
        <button class="${curTab==='sessions'?'active':''}" onclick="openLabSheet('sessions')">实验课表 (${sessions.length})</button>
      </div>
      <div style="max-height:46vh;overflow-y:auto;margin-top:10px">${body}</div>`);
  }catch(e){}
}
async function refreshLab(curTab){
  toast('正在通过电脑端刷新大物实验成绩…');
  try{
    const d=await api('/api/lab/refresh',{method:'POST'});
    toast(d.ok?(d.message||'刷新成功'):(d.error||'刷新失败'));
    openLabSheet(curTab);
  }catch(e){}
}
let aiInited=false;
function renderAi(){
  if(aiInited)return;aiInited=true;
  const qs=['我今天还有哪些课？','最近哪场考试最紧急？','帮我梳理待办作业','今天要带伞吗？'];
  const chips=qs.map(q=>`<button class="chip" onclick="sendAi('${q}')">${q}</button>`).join('');
  $('view-ai').innerHTML=`
    <h1>AI 助手</h1><div class="sub" style="margin-top:4px">自动结合你的课表、考试、作业与天气</div>
    <div class="glass card">
      <div class="chip-row">${chips}</div>
      <div id="chatBox" class="chat-box"><div class="bubble ai">你好！我是中南管家 AI。可以直接点上方快捷问题，或输入你想问的校园事项。</div></div>
      <div class="chat-bar"><input id="aiInput" placeholder="输入问题…" onkeydown="if(event.key==='Enter')sendAi()"><button class="btn btn-primary" onclick="sendAi()">发送</button></div>
    </div>`;
}
async function sendAi(preset){
  const inp=$('aiInput'),q=(preset||inp.value).trim();if(!q)return;if(!preset)inp.value='';
  const box=$('chatBox');
  box.innerHTML+=`<div class="bubble me">${esc(q)}</div><div class="bubble ai" id="aiWait">思考中…</div>`;
  try{
    const d=await api('/api/ai/chat',{method:'POST',body:JSON.stringify({question:q})});
    const w=$('aiWait');if(w)w.remove();
    box.innerHTML+=`<div class="bubble ai">${esc(d.ok?d.reply:('请求失败：'+(d.error||'未知错误')))}</div>`;
  }catch(e){const w=$('aiWait');if(w)w.textContent='网络异常';}
}
function loadProfile(){
  const acc=(lastOverview&&lastOverview.account)||'已连接电脑端';
  const ver=(lastOverview&&lastOverview.version)||'4.10.1';
  const curMode=localStorage.getItem('zn_theme')||'system';
  $('view-profile').innerHTML=`
    <h1>我的</h1>
    <div class="glass card" style="display:flex;align-items:center;gap:14px">
      <div style="width:52px;height:52px;border-radius:18px;background:linear-gradient(135deg,#1a8cff,#0056d6);color:#fff;font-size:22px;font-weight:700;display:flex;align-items:center;justify-content:center">中</div>
      <div>
        <div style="font-size:18px;font-weight:700">${esc(acc)}</div>
        <div class="sub" style="margin-top:2px">● 已连接到电脑版中南管家 v${esc(ver)}</div>
      </div>
    </div>
    <div class="glass card">
      <div style="font-weight:700;margin-bottom:8px">外观主题（Apple Liquid Glass）</div>
      <div class="glass seg" style="margin-top:0">
        <button class="${curMode==='light'?'active':''}" onclick="setTheme('light')">浅色</button>
        <button class="${curMode==='dark'?'active':''}" onclick="setTheme('dark')">深色</button>
        <button class="${curMode==='system'?'active':''}" onclick="setTheme('system')">跟随系统</button>
      </div>
    </div>
    <div class="glass card">
      <div class="menu-item" onclick="doSync()"><span>立即同步电脑端数据</span><span class="sub">›</span></div>
      <div class="menu-item" onclick="toast('点 Safari 底部「分享 → 添加到主屏幕」即可全屏使用')"><span>添加到 iPhone 主屏幕指引</span><span class="sub">›</span></div>
      <div class="menu-item" onclick="localStorage.removeItem('zn_token');token='';$('lock').classList.remove('hidden')"><span style="color:var(--err)">锁定并重新输入口令</span><span class="sub">›</span></div>
    </div>`;
}
async function doCheckin(){
  toast('正在通过电脑端执行打卡…');
  try{const d=await api('/api/action/checkin',{method:'POST'});toast(d.status||(d.ok?'打卡成功':'打卡失败'));loadTab(activeTab);}catch(e){}
}
async function doSync(){
  toast('正在同步电脑端数据…');
  try{const d=await api('/api/action/sync',{method:'POST'});toast(d.message||'同步完成');loadTab(activeTab);}catch(e){}
}
(async function boot(){
  const p=new URLSearchParams(location.search).get('pin');
  if(p&&p.length===6){await unlock(p);return;}
  loadHome();
})();
</script>
</body>
</html>
""";
}
