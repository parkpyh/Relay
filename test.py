from playwright.sync_api import sync_playwright
import os,base64,json
with sync_playwright() as p:
 b=p.chromium.launch(args=['--no-sandbox'])
 t=b.new_page(viewport={'width':360,'height':760})
 t.on('pageerror',lambda e:print('ERROR',e))
 t.on('console',lambda e:print(e.text[:140]) if e.type=='error' else None)
 t.add_init_script('''window.Phone={call(id,raw){let q=JSON.parse(raw);if(q.op==='save')window.saved=q.bytes;setTimeout(()=>receive(id,'',0),1)}}''')
 t.goto('http://127.0.0.1:8011/');t.wait_for_timeout(300)
 t.screenshot(path='/tmp/home.png')
 t.get_by_text('기기에서 체험하기').click();t.wait_for_timeout(200)
 for ext in ['pptx','xlsx','docx','md']:
  x=t.evaluate('''async ext=>{let blob=await makeFile(ext,thread.messages.at(-1).text);let f=new File([blob],'a.'+ext);let text=await extract(f);return [text,await new Promise(ok=>{let r=new FileReader;r.onload=()=>ok(r.result.split(',')[1]);r.readAsDataURL(blob)})]}''',ext)
  print(ext,x[0][:90]);assert '50%' in x[0];open('/tmp/check.'+ext,'wb').write(base64.b64decode(x[1]))
 t.reload();t.wait_for_timeout(250);assert t.evaluate('thread.files.length')==1
 t.evaluate('''async()=>{catalog={plan:[{id:'a',label:'a',p:'plan'}],gem:[{id:'b',label:'b',p:'gem'}]};allowed={plan:true,gem:true};mode=1;window.calls=[];ask=async(m,text)=>{calls.push(text);if(m.p==='plan')throw {code:429};return '인계 성공'};await run('계속',routes())}''')
 assert t.evaluate("calls.length===2 && calls[0]===calls[1] && calls[1].includes('1월,12') && thread.messages.at(-1).text==='인계 성공'")
 print('handoff OK')
 raw=base64.b64encode(open('sample.pdf','rb').read()).decode()
 assert '1234' in t.evaluate("raw=>extract(new File([Uint8Array.from(atob(raw),c=>c.charCodeAt(0))],'test.pdf'))",raw)
 print('PDF OK')
 t.evaluate("mode=2;ask=async(m,text)=>m.p==='plan'?'Draft':text.includes('Draft')?'Verified':'Failed';run('Review',routes())")
 t.wait_for_timeout(400)
 assert t.evaluate("thread.messages.at(-1).text==='Verified'")
 print('verification OK')
 t.evaluate("""async()=>{
 phone=async q=>JSON.stringify(q.op==='latest'?{current:1001,next:1002,repo:'parkpyh/Relay'}:{data:[{id:'a:free',pricing:{prompt:'0',completion:'0'}},{id:'b',pricing:{prompt:'1',completion:'2'}}]})
 await list('router'); await checkUpdate()
 }""")
 assert t.evaluate("catalog.router.length===1 && catalog.router[0].id==='a:free'")
 t.click('#upgrade')
 assert '1002' in t.inner_text('dialog')
 print('update and free model filter OK')
