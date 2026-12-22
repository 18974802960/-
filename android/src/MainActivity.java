package studio.jianliu.mobile;

import android.app.Activity;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

public final class MainActivity extends Activity {
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final CountDownLatch voiceReady=new CountDownLatch(1);
  private TextToSpeech tts;
  private boolean ttsOk;
  private WebView web;
  private ValueCallback<Uri[]> chooser;
  private boolean selectingAudio;
  private volatile Uri[] clips=new Uri[0];
  private volatile Uri audio;
  private volatile boolean closed;
  private volatile boolean rendering;
  private String secret="";
  private File dir;
  private Uri[] selected;
  static final String PAGE="https://jianliu.invalid/";
  static void require(boolean ok,String message)throws IOException {if(!ok)throw new IOException(message);}
  static void put(File dir,String name,String text)throws IOException {
    try(FileOutputStream f=new FileOutputStream(new File(dir,name))){f.write(text.getBytes(StandardCharsets.UTF_8));}
  }
  static String read(InputStream in,int limit)throws IOException{
    try(InputStream f=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
      byte[] buf=new byte[8192];int n;
      while((n=f.read(buf))>0){require(out.size()+n<=limit,"内容过长");out.write(buf,0,n);}
      return new String(out.toByteArray(),StandardCharsets.UTF_8);
    }
  }
  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    tts=new TextToSpeech(this,status->{ttsOk=status==TextToSpeech.SUCCESS;voiceReady.countDown();});
    web=new WebView(this);
    setContentView(web);
    web.setOnApplyWindowInsetsListener((v,insets)->{
      v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;
    });
    web.setBackgroundColor(Color.rgb(243,245,245));
    WebSettings s=web.getSettings();
    s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(true);
    s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);
    web.addJavascriptInterface(new Channel(),"Jianliu");
    web.setWebViewClient(new WebViewClient(){
      @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest request){
        try{
          if(request.isForMainFrame()&&PAGE.equals(request.getUrl().toString()))
            return new WebResourceResponse("text/html","UTF-8",getAssets().open("index.html"));
        }catch(Exception ignored){}
        return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
      }
      @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest req){
        Uri u=req.getUrl();
        if("https".equalsIgnoreCase(u.getScheme())&&req.isForMainFrame()&&!PAGE.equals(u.toString())){
          try{startActivity(new Intent(Intent.ACTION_VIEW,u));}catch(Exception ignored){toast("请安装浏览器");}
        }
        return true;
      }
    });
    web.setWebChromeClient(new WebChromeClient(){
      @Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams p){
        if(chooser!=null)chooser.onReceiveValue(null);chooser=cb;
        selectingAudio=Arrays.toString(p.getAcceptTypes()).contains("audio")||p.getMode()!=FileChooserParams.MODE_OPEN_MULTIPLE;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(selectingAudio?"audio/*":"video/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,!selectingAudio);
        try{startActivityForResult(i,4);}catch(Exception ex){chooser=null;cb.onReceiveValue(null);toast("没有找到文件选择器");}
        return true;
      }
    });
    web.loadUrl(PAGE);
  }
  @Override public void onActivityResult(int req,int result,Intent intent){
    super.onActivityResult(req,result,intent);
    if(req!=4||chooser==null)return;
    List<Uri> list=new ArrayList<>();
    if(result==RESULT_OK&&intent!=null){
      ClipData data=intent.getClipData();
      if(data!=null){for(int i=0;i<data.getItemCount();i++)list.add(data.getItemAt(i).getUri());}
      else if(intent.getData()!=null)list.add(intent.getData());
    }
    list.removeIf(u->u==null||!"content".equals(u.getScheme()));
    Uri[] items=list.toArray(new Uri[0]);
    if(items.length>0){if(selectingAudio)audio=items[0];else clips=items;}
    chooser.onReceiveValue(items.length==0?null:items);chooser=null;
  }
  void toast(String msg){runOnUiThread(()->Toast.makeText(this,msg,Toast.LENGTH_LONG).show());}
  void js(String s){runOnUiThread(()->{if(!closed)web.evaluateJavascript(s,null);});}
  void progress(String s){js("if(window.JianliuProgress) window.JianliuProgress("+JSONObject.quote(s)+")");}
  void keep(boolean value){rendering=value;runOnUiThread(()->web.setKeepScreenOn(value));}
  void reset(){
    keep(false);
    if(dir!=null){
      File[] files=dir.listFiles();
      if(files!=null)for(File f:files)f.delete();
      dir.delete();dir=null;
    }
    selected=null;
  }
  @Override public void onBackPressed(){
    if(rendering){toast("正在处理，请稍候");return;}
    super.onBackPressed();
  }
  @Override public void onDestroy(){
    closed=true;secret="";worker.shutdownNow();
    if(tts!=null){tts.stop();tts.shutdown();}
    web.removeJavascriptInterface("Jianliu");web.destroy();super.onDestroy();
  }
  public final class Channel{
    @JavascriptInterface public void send(int id,String method,String payload){
      if(closed||payload.length()>2000000)return;
      worker.execute(()->{
        JSONObject r;
        try{r=handle(method,new JSONObject(payload));}
        catch(Exception e){
          String msg=e.getMessage();
          if(msg==null||msg.isEmpty())msg="操作失败，检查语音包、网络和媒体编码";
          if("voice".equals(method)||"export".equals(method))reset();
          r=new JSONObject();try{r.put("error",msg.substring(0,Math.min(msg.length(),280)));}catch(JSONException ignored){}
        }
        js("window.JianliuReply("+id+","+r.toString()+")");
      });
    }
  }
  JSONObject network(String method,JSONObject b)throws Exception{
    boolean test=method.equals("connect");
    String k=test?b.optString("secret").trim():secret;
    require(k.matches("[!-~]{8,256}"),"请输入 DeepSeek 密钥");
    String op=b.optString("op");
    String endpoint=test?"/models":op.equals("search")?"/v1/tools/search":op.equals("chat")?"/chat/completions":"";
    require(!endpoint.isEmpty(),"未知接口");
    HttpsURLConnection con=(HttpsURLConnection)new URL("https://api.deepseek.com"+endpoint).openConnection();
    try{
      con.setInstanceFollowRedirects(false);con.setConnectTimeout(18000);con.setReadTimeout(100000);
      con.setRequestProperty("Authorization","Bearer "+k);
      if(!test){
        con.setRequestMethod("POST");con.setDoOutput(true);
        con.setRequestProperty("Content-Type","application/json");
        try(OutputStream stream=con.getOutputStream()){stream.write(b.getJSONObject("payload").toString().getBytes(StandardCharsets.UTF_8));}
      }
      int code=con.getResponseCode();
      require(code==200,"DeepSeek HTTP "+code+" · "+(code==401?"请检查密钥":code==402?"请检查余额":code==404?"该接口暂不可用，请用站内搜索或导入":"请核对网络或服务额度"));
      JSONObject res=new JSONObject(read(con.getInputStream(),5000000));if(test)secret=k;return res;
    }finally{con.disconnect();}
  }
  void prepareTTS(String locale)throws Exception{
    require(voiceReady.await(12,TimeUnit.SECONDS)&&ttsOk,"系统语音未就绪，请安装语音包或导入录音");
    Locale target=Locale.forLanguageTag(locale);
    require(tts.setLanguage(target)>=TextToSpeech.LANG_COUNTRY_AVAILABLE,"缺少 "+locale+" 语音包，请在系统安装或导入录音");
    android.speech.tts.Voice voice=null;
    if(tts.getVoices()!=null)for(android.speech.tts.Voice v:tts.getVoices()){
      if(!v.isNetworkConnectionRequired()&&target.getLanguage().equals(v.getLocale().getLanguage())&&target.getCountry().equals(v.getLocale().getCountry())){
        if(voice==null||voice.getQuality()<v.getQuality())voice=v;
      }
    }
    require(voice!=null&&tts.setVoice(voice)==TextToSpeech.SUCCESS,"请下载 "+locale+" 离线语音，或导入录音");
  }
  JSONObject handle(String method,JSONObject q)throws Exception{
    switch(method){
      case "connect":case "deepseek":return network(method,q);
      case "forget":secret="";break;
      case "listen":
        prepareTTS(q.getString("locale"));
        tts.speak(q.getString("line"),TextToSpeech.QUEUE_FLUSH,null,"preview");break;
      case "voice":{
        reset();selected=clips.clone();
        require(selected.length==q.getInt("count")&&selected.length>0&&selected.length<=10,"请重新选择视频。每次最多十段。");
        require(q.getBoolean("rights")&&q.getBoolean("listen"),"请确认授权与口播");
        keep(true);
        String id=UUID.randomUUID().toString();dir=new File(getCacheDir(),id);
        require(dir.mkdir(),"无法建立项目");
        put(dir,"00-brief.json",q.toString());put(dir,"01-topics.json",new JSONObject().put("topic",q.opt("source")).toString());
        put(dir,"02-voice.txt",q.getString("text"));
        put(dir,"02-publish.json",new JSONObject().put("title",q.optString("title")).put("tags",q.optString("tags")).put("alt",q.optString("alt")).put("disclosure",q.optString("audio").equals("record")?"":q.optString("disclosure")).toString());
        boolean manual=q.getString("audio").equals("record");
        if(!manual)prepareTTS(q.getString("locale"));
        return Sound.generate(this,dir,tts,manual,audio,q);
      }
      case "scan":{
        int index=q.getInt("index");require(dir!=null&&index>=0&&index<selected.length,"项目已结束");
        return Movie.scan(this,selected[index],q);
      }
      case "reset":reset();break;
      case "export":{
        require(dir!=null&&selected!=null,"缺少制作项目");
        put(dir,"03-cues.json",q.getJSONArray("list").toString());put(dir,"03-subtitles.srt",q.getString("srt"));
        put(dir,"04-cuts.json",q.getJSONObject("plan").toString());
        JSONObject report=Movie.render(this,dir,selected,q);
        String id=dir.getName();
        report.put("id",id);
        File saved=new File(getFilesDir(),id);require(saved.mkdir(),"不能保存质检文件");
        put(dir,"05-check.json",report.toString());
        for(String name:new String[]{"02-voice.txt","02-publish.json","03-subtitles.srt","04-cuts.json","05-check.json"})
          put(saved,name,read(new FileInputStream(new File(dir,name)),1500000));
        Uri media=publish(new File(dir,"05-final.mp4"),true,"JL-"+id.substring(0,8)+".mp4");
        put(saved,"uri.txt",media.toString());reset();return report;
      }
      case "file":{
        String id=q.getString("id");require(id.matches("[a-f0-9-]{36}"),"无效项目");
        File saved=new File(getFilesDir(),id);
        String kind=q.getString("type");
        if(kind.equals("play")){
          Uri media=Uri.parse(read(new FileInputStream(new File(saved,"uri.txt")),1024));
          Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(media,"video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
          runOnUiThread(()->{try{startActivity(intent);}catch(Exception ex){toast("请在系统相册查看成片");}});
        }else{
          String name=kind.equals("srt")?"03-subtitles.srt":kind.equals("text")?"02-voice.txt":kind.equals("post")?"02-publish.json":"05-check.json";
          publish(new File(saved,name),false,"JL-"+id.substring(0,8)+"-"+name);toast("已保存到下载目录 / Jianliu");
        }
        break;
      }
      default:throw new IOException("不支持的操作");
    }
    return new JSONObject();
  }
  Uri publish(File f,boolean video,String name)throws Exception{
    ContentResolver cr=getContentResolver();ContentValues c=new ContentValues();
    c.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
    c.put(MediaStore.MediaColumns.MIME_TYPE,video?"video/mp4":name.endsWith("json")?"application/json":name.endsWith("srt")?"application/x-subrip":"text/plain");
    c.put(MediaStore.MediaColumns.RELATIVE_PATH,(video?Environment.DIRECTORY_MOVIES:Environment.DIRECTORY_DOWNLOADS)+"/Jianliu");
    c.put(MediaStore.MediaColumns.IS_PENDING,1);
    Uri uri=cr.insert(video?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:MediaStore.Downloads.EXTERNAL_CONTENT_URI,c);
    require(uri!=null,"无法写入相册或下载文件夹");
    try{
      try(InputStream in=new FileInputStream(f);OutputStream o=cr.openOutputStream(uri)){
        byte[] b=new byte[65536];int n;while((n=in.read(b))>0)o.write(b,0,n);
      }
      c.clear();c.put(MediaStore.MediaColumns.IS_PENDING,0);require(cr.update(uri,c,null,null)>0,"无法完成保存");return uri;
    }catch(Exception ex){cr.delete(uri,null,null);throw ex;}
  }
}