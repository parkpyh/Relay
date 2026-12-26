"""Run from the repo root with Playwright and Chromium installed."""
from http.server import ThreadingHTTPServer,SimpleHTTPRequestHandler
import threading, os
from playwright.sync_api import sync_playwright
class Handler(SimpleHTTPRequestHandler):
 def log_message(self,*args):pass
server=ThreadingHTTPServer(('127.0.0.1',0),Handler)
threading.Thread(target=server.serve_forever,daemon=True).start()
with sync_playwright() as pw:
 browser=pw.chromium.launch(executable_path=os.getenv('CHROME_BIN'))
 page=browser.new_page(is_mobile=True,has_touch=True,device_scale_factor=2)
 page.add_init_script("window.Phone={call(id,raw){setTimeout(()=>receive(id,'',0),1)}}")
 page.goto('http://127.0.0.1:%s/assets/index.html'%server.server_port)
 page.wait_for_selector('.hero')
 sizes=[(280,560),(320,480),(360,640),(384,780),(412,816),(480,900),(600,860),(680,740),(768,1024),(1024,768),(1280,800),(900,410),(640,300),(480,240),(360,310),(320,246),(740,188),(640,155),(344,882),(280,322),(540,720),(820,1180),(1024,600),(320,370),(360,350),(412,390),(320,341),(280,350)]
 errors=[]
 for w,h in sizes:
  page.set_viewport_size(dict(width=w,height=h))
  for scale in (1,1.3,2):
   page.evaluate("""scale=>{
    const all=[...document.querySelectorAll('body,body *')];
    for(let e of all)e.style.removeProperty('font-size');
    let sizes=all.map(e=>parseFloat(getComputedStyle(e).fontSize));
    all.forEach((e,i)=>e.style.fontSize=(sizes[i]*scale)+'px');
    document.querySelector('#model').textContent='Very long model name 2026';
    document.querySelector('#mode').textContent='자동 전환';
    document.querySelector('#connect').textContent='연결 5'
   }""",scale)
   for state in (0,1):
    problems=page.evaluate("""state=>{
      document.querySelector('#status').textContent=state?'첨부 2개 · 긴 자료는 관련 부분만 전달':'';
      document.querySelector('#files').innerHTML=state?'<button>long filename 0123456789.csv ×</button>':'';
      const problems=[];
      if(document.documentElement.scrollWidth>innerWidth+1)problems.push('overflow');
      for(const id of ['menu','connect','go','plus','model','mode','prompt']){
       const e=document.getElementById(id),r=e.getBoundingClientRect();
       if(e.getClientRects().length===0&&['menu','connect'].includes(id))continue;
       if(r.left<0||r.right>innerWidth+1||r.bottom>innerHeight+1||r.top<0||r.width<28||r.height<26||!e.contains(document.elementFromPoint(r.x+r.width/2,r.y+r.height/2))) problems.push(id)
      }return problems
    }""",state)
    if problems:errors.append((w,h,scale,state,problems))
 print('cases',len(sizes)*6,'failures',len(errors),errors[:16])
 assert not errors
server.shutdown()
