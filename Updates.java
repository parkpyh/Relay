package io.relay.pocket;
import android.content.*;
import android.content.pm.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import org.json.*;

public class Updates extends ContentProvider {
 static final String REPO="parkpyh/Relay";
 static final String MIME="application/vnd.android.package-archive";
 static final Uri URI=Uri.parse("content://io.relay.pocket.beta.update/Relay.apk");
 static File file(Context c){return new File(c.getCacheDir(),"verified.apk");}
 public boolean onCreate(){return true;}
 public String getType(Uri u){return MIME;}
 public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
  if(!URI.equals(u)||!"r".equals(mode))throw new FileNotFoundException();
  return ParcelFileDescriptor.open(file(getContext()),ParcelFileDescriptor.MODE_READ_ONLY);
 }
 public Cursor query(Uri u,String[] projection,String selection,String[] args,String sort){
  if(!URI.equals(u))return null;
  MatrixCursor c=new MatrixCursor(new String[]{"_display_name","_size"});
  c.addRow(new Object[]{"Relay.apk",file(getContext()).length()});return c;
 }
 public int delete(Uri u,String a,String[] b){throw new UnsupportedOperationException();}
 public int update(Uri u,ContentValues v,String a,String[] b){throw new UnsupportedOperationException();}
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
 static void require(boolean ok)throws IOException{if(!ok)throw new IOException("invalid release");}
 static JSONObject latest(Main m)throws Exception{
  long current=m.getPackageManager().getPackageInfo(m.getPackageName(),0).getLongVersionCode();
  JSONObject out=new JSONObject().put("current",current).put("repo",REPO);
  String raw=Main.request("https://api.github.com/repos/"+REPO+"/releases/latest",null,null,"Accept","application/vnd.github+json",null,null);
  JSONObject release=new JSONObject(raw);String tag=release.getString("tag_name");
  require(tag.matches("beta-[0-9]{1,9}"));
  long next=Long.parseLong(tag.substring(5));out.put("next",next);
  if(next<=current)return out;
  JSONArray items=release.getJSONArray("assets");
  for(int i=0;i<items.length();i++){
   JSONObject a=items.getJSONObject(i);if(!a.getString("name").equals("Relay.apk"))continue;
   String digest=a.getString("digest");require(digest.matches("sha256:[a-f0-9]{64}"));
   return out.put("hash",digest.substring(7)).put("url","https://github.com/"+REPO+"/releases/download/"+tag+"/Relay.apk");
  }
  throw new IOException();
 }
 static synchronized String install(Main m,long wanted)throws Exception{
  PackageManager pm=m.getPackageManager();
  if(!pm.canRequestPackageInstalls()){
   m.runOnUiThread(()->m.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+m.getPackageName()))));return "설치 권한을 확인한 후 다시 눌러주세요.";
  }
  JSONObject release=latest(m);require(wanted==release.getLong("next")&&wanted>release.getLong("current"));
  File tmp=File.createTempFile("release",".apk",m.getCacheDir());
  try{
   URL url=new URL(release.getString("url"));MessageDigest digest=MessageDigest.getInstance("SHA-256");
   for(int i=0;i<5;i++){
    require("https".equals(url.getProtocol())&&(url.getHost().equals("github.com")||url.getHost().endsWith(".githubusercontent.com")));
    HttpURLConnection h=(HttpURLConnection)url.openConnection();h.setInstanceFollowRedirects(false);h.setReadTimeout(45000);h.setConnectTimeout(15000);
    try{
     int code=h.getResponseCode();
     if(code>=300&&code<400){url=new URL(url,h.getHeaderField("Location"));continue;}
     require(code==200);
     try(InputStream in=h.getInputStream();OutputStream out=new FileOutputStream(tmp)){
      int count=0,n;byte[] buf=new byte[32768];while((n=in.read(buf))!=-1){count+=n;require(count<64000000);out.write(buf,0,n);digest.update(buf,0,n);}
     }
     break;
    }finally{h.disconnect();}
   }
   StringBuilder hex=new StringBuilder();for(byte b:digest.digest())hex.append(String.format("%02x",b&255));
   require(hex.toString().equals(release.getString("hash")));
   PackageInfo apk=pm.getPackageArchiveInfo(tmp.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
   PackageInfo own=pm.getPackageInfo(m.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
   require(apk!=null&&own.packageName.equals(apk.packageName)&&apk.getLongVersionCode()==wanted);
   Signature[] a=apk.signingInfo.getApkContentsSigners(),b=own.signingInfo.getApkContentsSigners();
   require(a.length==1&&b.length==1&&a[0].equals(b[0]));
   require(tmp.renameTo(file(m)));
   m.runOnUiThread(()->{try{m.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(URI,MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
    catch(Exception e){android.widget.Toast.makeText(m,"설치 화면을 열 수 없습니다",1).show();}});
   return "서명 확인 완료 · 시스템 설치 화면을 확인하세요.";
  }finally{tmp.delete();}
 }
}
