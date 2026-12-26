package io.relay.pocket;
import android.net.Uri;
import android.util.Base64;
import org.json.*;
import java.util.*;
import java.security.*;
import java.security.spec.*;
import java.net.*;
import java.io.*;
import java.math.BigInteger;
class Auth {
 static String issuer="https://auth.openai.com",resource="https://api.openai.com/v1";
 static String enc(byte[] b){return Base64.encodeToString(b,11);}
 static byte[] dec(String s){return Base64.decode(s,11);}
 static String random(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return enc(b);}
 static void check(boolean b)throws Exception{if(!b)throw new Main.Failure(401);}
 static String form(String... fields)throws Exception{
  StringJoiner s=new StringJoiner("&");
  for(int i=0;i<fields.length;i+=2)s.add(fields[i]+"="+URLEncoder.encode(fields[i+1],"UTF-8"));return s.toString();
 }
 static JSONObject exchange(String body)throws Exception{
  return new JSONObject(Main.request(issuer+"/api/accounts/oauth/token",body,"application/x-www-form-urlencoded",null,null,null,null));
 }
 static String verify(String jwt,String client,String nonce)throws Exception{
  String[] a=jwt.split("\\.");JSONObject head=new JSONObject(new String(dec(a[0]),"UTF-8"));
  check(head.getString("alg").equals("RS256"));
  JSONArray keys=new JSONObject(Main.request(issuer+"/.well-known/jwks.json",null,null,null,null,null,null)).getJSONArray("keys");
  boolean valid=false;
  for(int i=0;i<keys.length();i++){
   JSONObject k=keys.getJSONObject(i);if(!head.getString("kid").equals(k.optString("kid")))continue;
   Signature sig=Signature.getInstance("SHA256withRSA");
   sig.initVerify(KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(new BigInteger(1,dec(k.getString("n"))),new BigInteger(1,dec(k.getString("e"))))));
   sig.update((a[0]+"."+a[1]).getBytes("UTF-8"));valid=sig.verify(dec(a[2]));
  }
  check(valid);JSONObject claims=new JSONObject(new String(dec(a[1]),"UTF-8"));
  check(issuer.equals(claims.getString("iss"))&&client.equals(claims.getString("aud"))&&nonce.equals(claims.getString("nonce"))&&claims.getLong("exp")>System.currentTimeMillis()/1000);
  return claims.getString("sub");
 }
 static void save(Main m,JSONObject o,String client,String sub)throws Exception{
  List<String> scopes=Arrays.asList(o.getString("scope").split(" "));
  check(scopes.contains("chatgpt.tokens.use.direct")&&scopes.contains("resource.invoke")&&!o.getString("access_token").isEmpty());
  m.put("plan",o.put("client",client).put("sub",sub).put("until",System.currentTimeMillis()+1000L*o.optLong("expires_in",300)).toString());
 }
 static synchronized String token(Main m)throws Exception{
  String v=m.get("plan");check(!v.isEmpty());JSONObject o=new JSONObject(v);
  if(o.getLong("until")<System.currentTimeMillis()+60000){
   String c=o.getString("client");JSONObject n=exchange(form("grant_type","refresh_token","refresh_token",o.getString("refresh_token"),"client_id",c,"resource",resource));
   for(String k:new String[]{"scope","refresh_token","id_token"})if(!n.has(k))n.put(k,o.opt(k));
   save(m,n,c,o.getString("sub"));o=n;
  }
  return o.getString("access_token");
 }
 static void login(Main m)throws Exception{
  String host=m.get("host");if(host.isEmpty()){host="urn:uuid:"+UUID.randomUUID();m.put("host",host);}
  String prev=m.get("plan");JSONObject old=prev.isEmpty()?new JSONObject():new JSONObject(prev);
  String client=old.optString("client","dynamic_agent_client"),state=random(),nonce=random(),v=random();
  try(ServerSocket server=new ServerSocket(0,3,InetAddress.getByName("127.0.0.1"))){
   server.setSoTimeout(180000);
   String redirect="http://127.0.0.1:"+server.getLocalPort()+"/auth/callback";
   m.open(issuer+"/api/accounts/authorize?"+form("response_type","code","client_id",client,"agent_name_hint","Relay","ext_agent_host_id",host,"scope","openid profile email offline_access resource.invoke chatgpt.tokens.use.direct","resource",resource,"state",state,"nonce",nonce,"redirect_uri",redirect,"code_challenge_method","S256","code_challenge",enc(MessageDigest.getInstance("SHA-256").digest(v.getBytes("UTF-8")))));
   try(Socket socket=server.accept()){
    socket.setSoTimeout(8000);BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream()));
    String first=reader.readLine();check(first.startsWith("GET /auth/callback?"));
    Uri u=Uri.parse("http://127.0.0.1"+first.split(" ")[1]);check(state.equals(u.getQueryParameter("state")));
    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nConnection: close\r\n\r\nRelay 앱으로 돌아가 연결 결과를 확인하세요.".getBytes("UTF-8"));
    String issued=u.getQueryParameter("client_id");
    if(prev.isEmpty()){check(issued!=null&&!issued.isEmpty()&&!issued.equals(client));client=issued;}
    else check(issued==null||issued.equals(client));
    String code=u.getQueryParameter("code");check(code!=null);
    JSONObject o=exchange(form("grant_type","authorization_code","code",code,"client_id",client,"code_verifier",v,"redirect_uri",redirect,"resource",resource));
    String sub=verify(o.getString("id_token"),client,nonce);check(prev.isEmpty()||sub.equals(old.getString("sub")));
    save(m,o,client,sub);
   }
  }
 }
 static synchronized void router(Main m)throws Exception{
  String state=random(),v=random();
  try(ServerSocket server=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"))){
   server.setSoTimeout(180000);
   String cb="http://localhost:"+server.getLocalPort()+"/callback";
   m.open("https://openrouter.ai/auth?"+form("callback_url",cb,"state",state,"code_challenge_method","S256","code_challenge",enc(MessageDigest.getInstance("SHA-256").digest(v.getBytes("UTF-8")))));
   String code=null;
   long end=System.currentTimeMillis()+180000;
   while(code==null&&System.currentTimeMillis()<end){
    try(Socket s=server.accept()){
     s.setSoTimeout(6000);
     String line=new BufferedReader(new InputStreamReader(s.getInputStream())).readLine();
     if(line==null||!line.startsWith("GET /callback?"))continue;
     Uri u=Uri.parse("http://localhost"+line.split(" ")[1]);
     check(state.equals(u.getQueryParameter("state")));
     code=u.getQueryParameter("code");check(code!=null);
     s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nConnection: close\r\n\r\nRelay Beta 앱으로 돌아가세요.".getBytes("UTF-8"));
    }catch(SocketTimeoutException ex){if(System.currentTimeMillis()>=end)throw ex;}
   }
   check(code!=null);
   String body=new JSONObject().put("code",code).put("code_verifier",v).put("code_challenge_method","S256").toString();
   String key=new JSONObject(Main.request("https://openrouter.ai/api/v1/auth/keys",body,"application/json",null,null,null,null)).getString("key");
   check(!key.isEmpty());m.put("router",key);
  }
 }
}
