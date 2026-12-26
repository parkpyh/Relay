const loaded={}
function loadJS(name){return loaded[name]??=new Promise((ok,no)=>{let s=el('script');s.src=name+'.js';s.onload=ok;s.onerror=no;document.head.append(s)})}
async function extract(f){
 const ext=f.name.split('.').pop().toLowerCase()
 if(f.size>12*1024*1024)throw Error('파일당 최대 12MB')
 if(/^(txt|csv|md|json|tsv|js|py|html|log)$/.test(ext))return f.text()
 let data=new Uint8Array(await f.arrayBuffer()),lines=[]
 if(ext==='pdf'){
  globalThis.pdfjsWorker=await import('./worker.mjs');let pdf=await import('./pdf.mjs');pdf.GlobalWorkerOptions.workerSrc=new URL('worker.mjs',location.href).href
  let doc=await pdf.getDocument({data,isEvalSupported:false,useSystemFonts:true}).promise
  if(doc.numPages>300)throw Error('PDF는 최대 300쪽')
  for(let i=1;i<=doc.numPages;i++){
   let page=await doc.getPage(i),txt=(await page.getTextContent()).items.map(x=>x.str).join(' ')
   if(txt.trim())lines.push('p.'+i+' '+txt);page.cleanup()
  }await doc.destroy()
 }else if(['docx','pptx','xlsx'].includes(ext)){
  let size=0
  let entries=fflate.unzipSync(data,{filter:e=>{size+=e.originalSize;if(size>48*1024*1024)throw Error('압축 해제 용량 초과');return /^(word\/document|ppt\/slides\/slide\d+|xl\/(sharedStrings|worksheets\/sheet\d+))\.xml$/.test(e.name)}})
  const xml=k=>new DOMParser().parseFromString(fflate.strFromU8(entries[k]),'application/xml')
  const tags=(node,t)=>Array.from(node.getElementsByTagNameNS('*',t))
  const strings=entries['xl/sharedStrings.xml']?tags(xml('xl/sharedStrings.xml'),'si').map(x=>x.textContent):[]
  for(let k of Object.keys(entries).sort((a,b)=>a.localeCompare(b,'en',{numeric:true}))){
   if(k.includes('sharedStrings'))continue
   const doc=xml(k)
   if(ext==='xlsx')for(let row of tags(doc,'row'))lines.push(k.split('/').pop()+' '+tags(row,'c').map(c=>{
    let v=tags(c,'v')[0]?.textContent??c.textContent
    return c.getAttribute('r')+'='+(c.getAttribute('t')==='s'?strings[v]:v)
   }).join(' | '))
   else lines.push(k+'\n'+tags(doc,'p').map(p=>tags(p,'t').map(x=>x.textContent).join('')).join('\n'))
  }
 }else throw Error('지원 형식은 PDF, XLSX, DOCX, PPTX, TXT, CSV, MD, JSON이에요.')
 return lines.join('\n')
}
$('#plus').onclick=()=>$('#pick').click()
$('#pick').onchange=async e=>{
 lock(true)
 try{for(let f of e.target.files){
  if(thread.files.length>=6)throw Error('대화당 첨부 6개까지 가능해요')
  notify(f.name+' 읽는 중…')
  let text=await extract(f);if(!text.trim())throw Error('텍스트가 없습니다. 스캔 문서는 OCR이 필요해요.')
  thread.files.push({name:f.name,blob:f,text:text.slice(0,1000000),cut:text.length>1000000})
  await persist();render()
 }}catch(e){notify(e.message)}finally{e.target.value='';lock(false)}
}
function exportsPanel(text){
 sheet('결과물 저장')
 el('p','기기에서 생성해요. 추가 AI 호출은 없어요.','',panel)
 for(let [ext,t] of Object.entries({pdf:'PDF 문서',pptx:'PowerPoint 슬라이드',xlsx:'Excel 표와 답변',docx:'Word 문서',md:'Markdown 원문'}))
 button(t,async()=>{D.close();lock(true);try{
  notify('파일 만드는 중…');if(ext==='pdf'){notify(await phone({op:'pdf',text,name:'Relay-'+Date.now()+'.pdf',mime:'application/pdf'}));return}let blob=await makeFile(ext,text)
  let bytes=await new Promise((ok,no)=>{let r=new FileReader();r.onload=()=>ok(r.result.split(',')[1]);r.onerror=no;r.readAsDataURL(blob)})
  notify(await phone({op:'save',bytes,name:'Relay-'+Date.now()+'.'+ext,mime:blob.type||'application/octet-stream'}))
 }finally{lock(false)}},panel,'item',ext.toUpperCase())
}
async function makeFile(ext,text){
 let lines=text.split('\n'),clean=s=>s.replace(/^#+\s*/,'').replace(/\*\*/g,'')
 if(ext==='docx'){
  await loadJS('doc');let children=lines.map(l=>new docx.Paragraph({text:clean(l),heading:l.startsWith('#')?docx.HeadingLevel.HEADING_2:undefined}))
  return docx.Packer.toBlob(new docx.Document({sections:[{children}]}))
 }
 if(ext==='xlsx'){
  await loadJS('excel');let book=new ExcelJS.Workbook(),s=book.addWorksheet('Relay')
  for(let line of lines){
   if(/^\s*\|?[\s|:-]+\|/.test(line))continue
   let cells=clean(line).replace(/^\||\|$/g,'').split('|').map(x=>x.trim()).map(x=>/^-?(0|[1-9]\d{0,12})(\.\d+)?$/.test(x)?Number(x):x)
   let row=s.addRow(cells);row.alignment={wrapText:true,vertical:'middle'}
   if(line.startsWith('#')||row.number===1){row.font={bold:true,color:{argb:'FFFFFFFF'}};row.fill={type:'pattern',pattern:'solid',fgColor:{argb:'FF1D4638'}}}
  }
  s.columns.forEach((c,i)=>c.width=i?24:54)
  return new Blob([await book.xlsx.writeBuffer()],{type:'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'})
 }
 if(ext==='pptx'){
  await loadJS('ppt');let deck=new PptxGenJS();deck.layout='LAYOUT_WIDE'
  let title='Relay',body=[],num=0
  function flush(){
   let slide=deck.addSlide();slide.background={color:'F5F7F0'}
   function add(t,y,h,size,color,bold=false){slide.addText(t,{x:.8,y,w:11.7,h,fontFace:'Malgun Gothic',fontSize:size,bold,color,fit:'shrink',margin:0})}
   add('RELAY     /     '+String(++num).padStart(2,'0'),.5,.4,13,'537865',true)
   add(title,1.1,1.1,32,'163F34',true);add(body.join('\n'),2.4,4.4,20,'294C42');body=[]
  }
  for(let l of lines.filter(s=>s.trim())){
   if(l.startsWith('#')){if(body.length||title!=='Relay')flush();title=clean(l);continue}
   for(let piece of clean(l).match(/.{1,40}/gu)||[]){if(body.length>=8)flush();body.push(piece)}
  }flush()
  return deck.write({outputType:'blob'})
 }
 return new Blob([text],{type:'text/markdown'})
}
