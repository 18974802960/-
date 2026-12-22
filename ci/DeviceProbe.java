package studio.jianliu.mobile;
import android.app.*;
import android.os.*;
import android.net.*;
import android.content.*;
import android.webkit.*;
import android.graphics.*;
import android.media.*;
import java.util.*;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;

public final class DeviceProbe extends Instrumentation {
  public void onCreate(Bundle args){super.onCreate(args);start();}
  static void check(boolean pass,String m)throws Exception{if(!pass)throw new Exception(m);}
  String eval(WebView w,String src)throws Exception{
    String[] res={"?"};CountDownLatch ready=new CountDownLatch(1);
    runOnMainSync(()->w.evaluateJavascript(src,s->{res[0]=s;ready.countDown();}));
    check(ready.await(16,TimeUnit.SECONDS),"query timeout");return res[0];
  }
  @Override public void onStart(){
    Bundle result=new Bundle();
    try{
      Context c=getTargetContext();
      Activity main=startActivitySync(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      WebView w=(WebView)((android.view.ViewGroup)main.findViewById(android.R.id.content)).getChildAt(0);
      boolean ready=false;
      for(int i=0;i<80&&!ready;i++){
        Thread.sleep(300);
        ready="18".equals(eval(w,"document.getElementById('lang')?.options.length"));
      }
      check(ready,"market UI not initialized "+eval(w,"document.body?.innerText.slice(0,240)"));
      String ui=eval(w,"(function(){document.getElementById('example').click();return document.getElementById('text').value.includes('rice')})()");
      check("true".equals(ui),"sample draft "+ui);
      check("true".equals(eval(w,"typeof Jianliu.send==='function'")),"native channel missing");
      File dir=new File(c.getCacheDir(),"qa");dir.mkdirs();
      File source=new File(dir,"input.mp4");
      File pcm=new File(dir,"03-voice.pcm");
      try(OutputStream stream=new BufferedOutputStream(new FileOutputStream(pcm))){
        for(int j=0;j<102240;j++){int z=(int)(8000*Math.sin(2*Math.PI*j*440/48000));stream.write(z&255);stream.write((z>>8)&255);}
      }
      Sound speech=Sound.encode(pcm,102240);
      Bitmap bitmap=Bitmap.createBitmap(Movie.W,Movie.H,Bitmap.Config.ARGB_8888);
      Canvas canvas=new Canvas(bitmap);Paint paint=new Paint();
      try(Movie.Encoder enc=new Movie.Encoder(source,speech)){
        for(int i=0;i<78;i++){
          canvas.drawColor(Color.rgb(20+i*2,60+i*2,160-i));
          paint.setColor(Color.WHITE);canvas.drawCircle(80+i*6,380,80,paint);
          enc.send(bitmap);
        }
        enc.finish();
      }
      JSONObject options=new JSONObject().put("top",74).put("height",13);
      JSONObject sample=Movie.scan(c,Uri.fromFile(source),options);
      check(sample.getString("data").length()>2000,"sample failed");
      JSONObject cut=new JSONObject().put("file",0).put("at",0).put("frames",64);
      options.put("plan",new JSONObject().put("cuts",new JSONArray().put(cut)));
      options.put("n",new JSONObject().put("samples",102240).put("frames",64));
      options.put("list",new JSONArray().put(new JSONObject().put("start",0).put("end",2.13).put("text","剪流 • Test")));
      JSONObject report=Movie.render(c,dir,new Uri[]{Uri.fromFile(source)},options);
      check(report.getInt("frames")==64,"wrong frame count");
      File done=new File(dir,"05-final.mp4");
      try(Movie.Source test=new Movie.Source(c,Uri.fromFile(done))){
        Bitmap shot=test.frame(600000L,720,1280);
        int color=shot.getPixel(360,1040);
        check(Color.red(color)<50&&Color.green(color)<50&&Color.blue(color)<55,"mask not applied");
        long white=0;
        for(int y=930;y<997;y+=2)for(int x=120;x<600;x+=2)if(Color.green(shot.getPixel(x,y))>200)white++;
        check(white>20,"caption missing");
      }
      Uri published=((MainActivity)main).publish(done,true,"Jianliu-QA.mp4");
      check(published!=null,"MediaStore failed");
      c.getContentResolver().delete(published,null,null);
      result.putString("summary","JIANLIU_OK media store, captions, mask, launch, sample, 18 markets, "+report);
      finish(Activity.RESULT_OK,result);
    }catch(Throwable e){
      result.putString("failure",android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);
    }
  }
}