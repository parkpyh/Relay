package io.relay.pocket;
import android.app.*;
import android.os.Bundle;
import android.content.*;
import android.net.Uri;
import android.webkit.*;
import android.util.Base64;
import android.security.keystore.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

public class Main extends Activity {
 WebView web; SharedPreferences prefs; SecretKey key; ValueCallback<Uri[]> picker;
 byte[] saving; String saveId;
 protected void onCreate(Bundle b){
  super.onCreate(b);
  prefs=getSharedPreferences("vault",0);
  try{
   KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
   if(!ks.containsAlias("relay")){
    KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
    gen.init(new KeyGenParameterSpec.Builder("relay",3).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
    gen.generateKey();
   }
   key=(SecretKey)ks.getKey("relay",null);
  }catch(Exception e){finish();return;}
  getWindow().setDecorFitsSystemWindows(false);
  android.widget.FrameLayout frame=new android.widget.FrameLayout(this);
  frame.setBackgroundColor(0xfff6f7f2);
  web=new WebView(this);
  frame.addView(web,new android.widget.FrameLayout.LayoutParams(-1,-1));
  // Resize the actual WebView viewport, including when the keyboard opens.
  frame.setOnApplyWindowInsetsListener((v,w)->{
   android.graphics.Insets i=w.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.ime()|android.view.WindowInsets.Type.displayCutout());
   v.setPadding(i.left,i.top,i.right,i.bottom);return android.view.WindowInsets.CONSUMED;
  });
  setContentView(frame);
  frame.requestApplyInsets();
  android.view.WindowInsetsController bars=getWindow().getInsetsController();
  if(bars!=null){
   int light=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
           |android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
   bars.setSystemBarsAppearance(light,light);
  }
  WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(true);
  web.setWebViewClient(new WebViewClient(){
   public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest req){return true;}
   public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest req){
    Uri u=req.getUrl();String path=u.getPath();
    try{if("relay.invalid".equals(u.getHost())&&path.matches("/[a-zA-Z0-9_.-]+"))
     return new WebResourceResponse(path.endsWith("html")?"text/html":path.endsWith("css")?"text/css":"application/javascript","UTF-8",getAssets().open(path.substring(1)));
    }catch(Exception ignored){}
    return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
   }
  });
  web.setWebChromeClient(new WebChromeClient(){
   public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams p){
    if(picker!=null)picker.onReceiveValue(null);picker=cb;
    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),1);return true;
   }
  });
  web.addJavascriptInterface(new Bridge(),"Phone");web.loadUrl("https://relay.invalid/index.html");
 }
 public void onBackPressed(){web.evaluateJavascript("back()",v->{if(!"true".equals(v))moveTaskToBack(true);});}
 protected void onActivityResult(int r,int code,Intent data){
  if(r==1&&picker!=null){
   ArrayList<Uri> list=new ArrayList<>();
   if(code==RESULT_OK&&data!=null){
    ClipData c=data.getClipData();if(c!=null){for(int i=0;i<c.getItemCount();i++)list.add(c.getItemAt(i).getUri());}
    else if(data.getData()!=null)list.add(data.getData());
   }
   picker.onReceiveValue(list.isEmpty()?null:list.toArray(new Uri[0]));picker=null;
  }else if(r==2&&saving!=null){
   final byte[] bytes=saving;final String id=saveId;saving=null;
   new Thread(()->{try{
    if(code!=RESULT_OK)throw new Exception();
    try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){out.write(bytes);}
    reply(id,"저장 완료",0);
   }catch(Exception e){reply(id,"저장을 완료하지 못했습니다",1);}}).start();
  }
 }
 synchronized void put(String p,String value)throws Exception{
  if(value.isEmpty()){prefs.edit().remove(p).commit();return;}
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key);
  c.updateAAD(p.getBytes("UTF-8"));
  String v=Base64.encodeToString(c.getIV(),2)+"."+Base64.encodeToString(c.doFinal(value.getBytes("UTF-8")),2);
  if(!prefs.edit().putString(p,v).commit())throw new IOException();
 }
 synchronized String get(String p)throws Exception{
  String v=prefs.getString(p,"");if(v.isEmpty())return "";
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");String[] a=v.split("\\.");
  c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Base64.decode(a[0],2)));c.updateAAD(p.getBytes("UTF-8"));
  return new String(c.doFinal(Base64.decode(a[1],2)),"UTF-8");
 }
 void reply(String id,String msg,int status){
  runOnUiThread(()->web.evaluateJavascript("receive("+JSONObject.quote(id)+","+JSONObject.quote(msg)+","+status+")",null));
 }
 static class Failure extends IOException {int code; Failure(int n){code=n;}}
 static String request(String url,String body,String type,String header,String auth,String stream,Main main)throws Exception{
  HttpURLConnection h=(HttpURLConnection)new URL(url).openConnection();
  h.setInstanceFollowRedirects(false);h.setConnectTimeout(15000);h.setReadTimeout(100000);
  if(header!=null)h.setRequestProperty(header,auth);
  if("x-api-key".equals(header))h.setRequestProperty("anthropic-version","2023-06-01");
  try{
   if(body!=null){h.setDoOutput(true);h.setRequestProperty("Content-Type",type);try(OutputStream out=h.getOutputStream()){out.write(body.getBytes("UTF-8"));}}
   int status=h.getResponseCode();if(status/100!=2)throw new Failure(status);
   StringBuilder result=new StringBuilder();boolean done=false;
   try(BufferedReader reader=new BufferedReader(new InputStreamReader(h.getInputStream(),"UTF-8"))){
    String line;while((line=reader.readLine())!=null){
     if(stream==null)result.append(line);
     else if(line.startsWith("data:")&&!line.contains("[DONE]")){
      JSONObject event=new JSONObject(line.substring(5).trim());String t=event.optString("type");
      if(t.equals("response.output_text.delta")){String d=event.getString("delta");result.append(d);main.reply(stream,d,-1);}
      if(t.equals("response.completed")){done=true;break;}
      if(t.equals("error")||t.equals("response.failed")||t.equals("response.incomplete"))throw new Failure(502);
     }
    }
   }
   if(stream!=null&&!done)throw new Failure(502);
   return result.toString();
  }finally{h.disconnect();}
 }
 void open(String url){runOnUiThread(()->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))));}
 byte[] pdf(String text)throws Exception{
  android.text.TextPaint paint=new android.text.TextPaint(1);paint.setTextSize(12);paint.setColor(0xff193c33);
  android.text.StaticLayout layout=android.text.StaticLayout.Builder.obtain(text,0,text.length(),paint,505).setLineSpacing(4,1).build();
  ByteArrayOutputStream bytes=new ByteArrayOutputStream();
  android.graphics.pdf.PdfDocument doc=new android.graphics.pdf.PdfDocument();try{
   int start=0,n=1;
   while(start<layout.getLineCount()){
    int top=layout.getLineTop(start),end=start+1;
    while(end<layout.getLineCount()&&layout.getLineBottom(end)-top<=736)end++;
    android.graphics.pdf.PdfDocument.Page page=doc.startPage(new android.graphics.pdf.PdfDocument.PageInfo.Builder(595,842,n).create());
    android.graphics.Canvas c=page.getCanvas();c.drawText("RELAY    /    "+n,45,36,paint);
    c.save();c.translate(45,57-top);c.clipRect(0,top,505,layout.getLineBottom(end-1));layout.draw(c);c.restore();
    doc.finishPage(page);n++;start=end;
   }
   doc.writeTo(bytes); }finally{doc.close();
  }
  return bytes.toByteArray();
 }
 class Bridge {
  @JavascriptInterface public void call(String id,String raw){
   new Thread(()->{try{
    JSONObject q=new JSONObject(raw);String op=q.getString("op"),p=q.optString("p");
    if(op.equals("save")||op.equals("pdf")){
     if(saving!=null)throw new IOException();
     saving=op.equals("pdf")?pdf(q.getString("text")):Base64.decode(q.getString("bytes"),0);saveId=id;
     runOnUiThread(()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(q.optString("mime","application/octet-stream")).putExtra(Intent.EXTRA_TITLE,q.optString("name")),2));return;
    }
    if(op.equals("latest")){reply(id,Updates.latest(Main.this).toString(),0);return;}
    if(op.equals("update")){reply(id,Updates.install(Main.this,q.getLong("next")),0);return;}
    if(op.equals("routerLogin")){Auth.router(Main.this);reply(id,"",0);return;}
    if(!Arrays.asList("router","plan","open","claude","gem").contains(p))throw new IOException();
    if(op.equals("help")){
     open(p.equals("claude")?"https://platform.claude.com/settings/keys":p.equals("gem")?"https://aistudio.google.com/apikey":"https://platform.openai.com/api-keys");reply(id,"",0);return;
    }
    if(op.equals("clear")){put(p,"");reply(id,"",0);return;}
    if(op.equals("has")){reply(id,get(p).isEmpty()?"":"yes",0);return;}
    if(op.equals("login")&&p.equals("plan")){Auth.login(Main.this);reply(id,"",0);return;}
    boolean list=op.equals("list");String supplied=q.optString("key");
    String token=p.equals("plan")?Auth.token(Main.this):list&&!supplied.isEmpty()?supplied:get(p);
    if(token.isEmpty())throw new Failure(401);
    String path=list?"models":"responses",host="https://api.openai.com/v1/",header="Authorization",auth="Bearer "+token;
    if(p.equals("router")){
     host="https://openrouter.ai/api/v1/";path=list?"models":"chat/completions";
     if(!list){String model=new JSONObject(q.getString("body")).getString("model");if(!model.endsWith(":free")&&!model.equals("openrouter/free"))throw new Failure(403);}
    }
    if(p.equals("claude")){host="https://api.anthropic.com/v1/";path=list?"models?limit=100":"messages";header="x-api-key";auth=token;}
    if(p.equals("gem")){host="https://generativelanguage.googleapis.com/v1beta/models";String model=q.optString("model");if(!list&&!model.matches("[a-zA-Z0-9._-]+"))throw new IOException();path=list?"?pageSize=1000":"/"+model+":generateContent";header="x-goog-api-key";auth=token;}
    String res=request(host+path,list?null:q.getString("body"),"application/json",header,auth,!list&&!p.equals("router")&&header.equals("Authorization")?id:null,Main.this);
    if(list&&!supplied.isEmpty()&&!p.equals("plan"))put(p,supplied);
    reply(id,res,0);
   }catch(Failure e){reply(id,"HTTP "+e.code,e.code);}
   catch(Exception e){reply(id,"연결 실패 · 네트워크 또는 로그인 상태를 확인하세요",1);}}).start();
  }
 }
}
