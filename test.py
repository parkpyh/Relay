from playwright.sync_api import sync_playwright
import os,base64,json
with sync_playwright() as p:
 b=p.chromium.launch(executable_path=os.getenv('CHROME_BIN'),args=['--no-sandbox'])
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
 t.reload()
 t.wait_for_selector('#connect')
 t.evaluate("""async()=>{
 thread=fresh();render()
 window.requests=[]
 phone=async q=>{
  requests.push(q.op)
  if(q.op==='latest')return JSON.stringify({current:1001,next:1002,repo:'parkpyh/Relay'})
  if(q.op==='list')return JSON.stringify({models:[{slug:'mock',display_name:'Test',visibility:'list'}]})
  if(q.op==='ask')return '테스트 답변'
  return ''
 }
 }""")
 t.fill('#prompt','첫 질문')
 t.click('#go')
 assert not t.locator('input[type=password]').count()
 assert 'OpenRouter' not in t.inner_text('body')
 t.locator('dialog button',has_text='Continue with ChatGPT').click()
 t.locator('dialog').wait_for(state='hidden')
 t.locator('#status').filter(has_text='ChatGPT 연결 완료').wait_for()
 assert t.input_value('#prompt')=='첫 질문'
 assert t.evaluate("requests.join(',')==='login,list'")
 t.click('#go')
 t.locator('article').filter(has_text='테스트 답변').wait_for()
 assert t.evaluate("requests.join(',')==='login,list,ask'")
 t.click('#connect')
 t.get_by_text('고급 설정',exact=False).first.click()
 assert t.locator('input[type=password]').count()==3
 t.click('#close')
 t.evaluate('checkUpdate()')
 t.click('#upgrade')
 assert '1002' in t.inner_text('dialog')
 print('account-first, draft, first reply, advanced settings and update OK')
