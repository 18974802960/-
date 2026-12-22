package studio.jianliu.mobile;
import android.content.Context;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.util.Base64;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;
import org.json.*;
import static studio.jianliu.mobile.MainActivity.require;

final class Movie {
  static final int W=720,H=1280,FPS=30;
  interface Notify {void show(String msg);}
  static final class Source implements Closeable{
    MediaMetadataRetriever reader=new MediaMetadataRetriever();
    int duration,count,first;
    boolean indexed;
    List<Bitmap> batch;
    void clearBatch(){
      if(batch!=null)for(Bitmap b:batch)if(b!=null&&!b.isRecycled())b.recycle();
      batch=null;
    }
    Source(Context context, Uri uri)throws Exception{
      try{
        reader.setDataSource(context,uri);
        duration=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
        try{
          count=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT));
          int w=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
          int h=Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
          indexed=w*h<=1280*720&&count>1&&"0".equals(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
        }catch(Exception ignored){indexed=false;}
        require(duration>=1100&&duration<=180000,"单个视频应在一秒多到三分钟之间");
      }catch(Exception e){close();throw e;}
    }
    Bitmap frame(long us,int width,int height)throws Exception{
      require(us<duration*1000L,"镜头超出原片时长");
      if(indexed&&width==W){
        int idx=(int)Math.min(count-1,Math.round((double)us*count/(1000d*duration)));
        try{
          if(batch==null||idx<first||idx>=first+batch.size()){
            clearBatch();first=idx;
            batch=reader.getFramesAtIndex(first,Math.min(6,count-first));
          }
          Bitmap src=batch.get(idx-first);
          if(src!=null)return src.copy(Bitmap.Config.ARGB_8888,false);
        }catch(RuntimeException ignored){clearBatch();indexed=false;}
      }
      Bitmap bmp=reader.getScaledFrameAtTime(us,MediaMetadataRetriever.OPTION_CLOSEST,width,height);
      require(bmp!=null,"原片无法解码，请尝试 H.264 MP4");
      return bmp;
    }
    public void close(){clearBatch();try{reader.release();}catch(Exception ignored){}}
  }
  static final class Layer{
    final Bitmap target;
    final Canvas draw;
    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    final int w,h,y,end;
    final Rect dst;
    Layer(int width,int height,JSONObject q)throws Exception{
      w=width;h=height;dst=new Rect(0,0,w,h);
      int start=q.getInt("top"),size=q.getInt("height");
      require(start>=0&&start+size<=100&&size>=0&&size<=50,"字幕遮挡越界");
      y=h*start/100;end=size>0?(h*(start+size)+99)/100:y;
      target=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);draw=new Canvas(target);
    }
    void drawFrame(Bitmap frame){
      int sw=frame.getWidth(),sh=frame.getHeight();
      int a=Math.min(sw,Math.max(1,sh*w/h)),b=Math.min(sh,Math.max(1,sw*h/w));
      int x=(sw-a)/2,z=(sh-b)/2;
      paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);
      draw.drawBitmap(frame,new Rect(x,z,x+a,z+b),dst,paint);
      if(end>y){paint.setColor(0xff11141d);draw.drawRect(0,y,w,end,paint);}
      frame.recycle();
    }
    void subtitle(String text){
      paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextAlign(Paint.Align.CENTER);
      paint.setTextSize(41f);
      float width=paint.measureText(text);
      if(width>w*.81f)paint.setTextSize(41f*w*.81f/width);
      paint.setStrokeJoin(Paint.Join.ROUND);paint.setStyle(Paint.Style.STROKE);
      paint.setColor(Color.BLACK);paint.setStrokeWidth(6f);draw.drawText(text,w*.48f,h*.767f,paint);
      paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.FILL);draw.drawText(text,w*.48f,h*.767f,paint);
    }
  }
  static JSONObject scan(Context context,Uri uri,JSONObject q)throws Exception{
    try(Source in=new Source(context,uri)){
      Layer layer=new Layer(16,24,q);int samples=(in.duration*4)/1000;
      byte[] values=new byte[384*samples];int[] px=new int[384];int j=0;
      for(int i=0;i<samples;i++){
        require(!Thread.currentThread().isInterrupted(),"分析已中断");
        layer.drawFrame(in.frame(i*250000L,160,256));
        layer.target.getPixels(px,0,16,0,0,16,24);
        for(int argb:px)values[j++]=(byte)((77*((argb>>16)&255)+150*((argb>>8)&255)+29*(argb&255))>>8);
      }
      layer.target.recycle();return new JSONObject().put("data",Base64.encodeToString(values,Base64.NO_WRAP));
    }
  }
  static final class ColorWriter{
    final int[] rgb=new int[W*H];
    final byte[] yRow=new byte[W],uRow=new byte[W/2],vRow=new byte[W/2];
    static void write(Image.Plane plane,int y,byte[] row){
      ByteBuffer buffer=plane.getBuffer();int offset=plane.getRowStride()*y;
      int step=plane.getPixelStride();
      if(step==1){buffer.position(offset);buffer.put(row);}
      else for(int i=0;i<row.length;i++)buffer.put(offset+i*step,row[i]);
    }
    void fill(Bitmap src,Image img){
      src.getPixels(rgb,0,W,0,0,W,H);
      Image.Plane[] planes=img.getPlanes();
      for(int y=0;y<H;y++){
        int p=y*W;
        for(int x=0;x<W;x++){
          int c=rgb[p++],r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;
          yRow[x]=(byte)(((66*r+129*g+25*b+128)>>8)+16);
          if(((x|y)&1)==0){
            uRow[x>>1]=(byte)(((-38*r-74*g+112*b+128)>>8)+128);
            vRow[x>>1]=(byte)(((112*r-94*g-18*b+128)>>8)+128);
          }
        }
        write(planes[0],y,yRow);
        if((y&1)==0){write(planes[1],y>>1,uRow);write(planes[2],y>>1,vRow);}
      }
    }
  }
  static final class Encoder implements Closeable{
    final MediaCodec codec;
    final MediaMuxer mux;
    final Sound sound;
    final ColorWriter writer=new ColorWriter();
    final MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    int vTrack=-1,aTrack=-1,audioIndex=0,frames=0,out=0;
    boolean ended=false,started=false;
    Encoder(File path,Sound audio)throws Exception{
      sound=audio;
      MediaFormat fmt=MediaFormat.createVideoFormat("video/avc",W,H);
      fmt.setInteger(MediaFormat.KEY_BIT_RATE,4600000);
      fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
      fmt.setInteger(MediaFormat.KEY_FRAME_RATE,FPS);
      fmt.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0);
      fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
      codec=MediaCodec.createEncoderByType("video/avc");
      try{codec.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);codec.start();
        mux=new MediaMuxer(path.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
      }catch(Exception e){codec.release();throw e;}
    }
    void drain(long wait)throws Exception{
      while(true){
        int i=codec.dequeueOutputBuffer(info,wait);wait=0;
        if(i==MediaCodec.INFO_TRY_AGAIN_LATER)return;
        if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
          require(!started,"视频编码格式切换");vTrack=mux.addTrack(codec.getOutputFormat());aTrack=mux.addTrack(sound.format);
          mux.start();started=true;
        }else if(i>=0){
          if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
            require(started,"编码器没有输出格式");
            long pts=out*1000000L/FPS;
            while(audioIndex<sound.frames.size()&&audioIndex*1024000000L/Sound.RATE<=pts)sound.write(mux,aTrack,audioIndex++);
            info.presentationTimeUs=pts;
            mux.writeSampleData(vTrack,codec.getOutputBuffer(i),info);out++;
          }
          ended=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
          codec.releaseOutputBuffer(i,false);
          if(ended)return;
        }
      }
    }
    void send(Bitmap frame)throws Exception{
      long limit=System.currentTimeMillis()+20000;
      int i;
      while((i=codec.dequeueInputBuffer(12000))<0){
        drain(5000);require(System.currentTimeMillis()<limit,"手机编码器无响应");
      }
      long time=frames*1000000L/FPS;
      if(frame==null){codec.queueInputBuffer(i,0,0,time,MediaCodec.BUFFER_FLAG_END_OF_STREAM);return;}
      Image image=codec.getInputImage(i);
      require(image!=null,"此设备不支持灵活 YUV 编码，请使用 Windows 版");
      writer.fill(frame,image);
      codec.queueInputBuffer(i,0,W*H*3/2,time,0);frames++;drain(0);
    }
    void finish()throws Exception{
      send(null);long limit=System.currentTimeMillis()+40000;
      while(!ended){drain(12000);require(System.currentTimeMillis()<limit,"视频封装超时");}
      require(out==frames&&started,"编码器丢帧，未导出");
      while(audioIndex<sound.frames.size())sound.write(mux,aTrack,audioIndex++);
      mux.stop();started=false;
    }
    public void close(){
      try{codec.release();}catch(Exception ignored){}
      try{if(started)mux.stop();}catch(Exception ignored){}
      try{mux.release();}catch(Exception ignored){}
    }
  }
  static JSONObject verify(File path,int expected,int samples)throws Exception{
    MediaExtractor ex=new MediaExtractor();
    try{
      ex.setDataSource(path.getPath());
      long v=0,a=0;int vc=0,ac=0;
      for(int i=0;i<ex.getTrackCount();i++){
        MediaFormat f=ex.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);
        if("video/avc".equals(mime)){
          require(f.getInteger(MediaFormat.KEY_WIDTH)==W&&f.getInteger(MediaFormat.KEY_HEIGHT)==H,"分辨率不正确");
          v=f.getLong(MediaFormat.KEY_DURATION);
        }else if("audio/mp4a-latm".equals(mime))a=f.getLong(MediaFormat.KEY_DURATION);
        else continue;
        ex.selectTrack(i);ex.seekTo(0,MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        require(Math.abs(ex.getSampleTime())<2000,"轨道起点不一致");
        int count=0;
        do{if(ex.getSampleTime()>=0)count++;}while(ex.advance());
        if(mime.startsWith("video"))vc=count;else ac=count;
        ex.unselectTrack(i);
      }
      require(vc==expected&&Math.abs(v-expected*1000000L/FPS)<=2000,"视频帧数或时长不符");
      require(ac*1024>=samples&&a+500>=samples*1000000L/Sound.RATE&&Math.abs(v-a)<=33334,"音频长度不足或音画偏差超过一帧");
      return new JSONObject().put("frames",vc).put("videoSec",v/1e6).put("audioSec",a/1e6).put("deltaMs",Math.round(Math.abs(v-a)/100.0)/10.0);
    }finally{ex.release();}
  }
  static JSONObject render(Context context,File dir,Uri[] selected,JSONObject q)throws Exception{
    JSONObject n=q.getJSONObject("n"),plan=q.getJSONObject("plan");
    JSONArray cuts=plan.getJSONArray("cuts"),list=q.getJSONArray("list");
    int samples=n.getInt("samples"),frames=n.getInt("frames");
    require(samples>=24000&&samples<=Sound.MAX&&frames==(samples+1599)/1600&&list.length()>0,"时间轴与口播不一致");
    Sound voice=Sound.encode(new File(dir,"03-voice.pcm"),samples);
    File out=new File(dir,"05-final.mp4");
    Layer layer=new Layer(W,H,q);int frame=0,caption=0,still=0;int[] prev=new int[200];
    try(Encoder encoder=new Encoder(out,voice)){
      for(int i=0;i<cuts.length();i++){
        JSONObject cut=cuts.getJSONObject(i);int source=cut.getInt("file"),length=cut.getInt("frames");
        long start=Math.round(cut.getDouble("at")*1000000);
        require(source>=0&&source<selected.length&&length>0&&length<=frames&&start>=0,"片段索引不匹配");
        try(Source input=new Source(context,selected[source])){
          for(int j=0;j<length;j++){
            require(!Thread.currentThread().isInterrupted(),"任务中断");
            if(context instanceof MainActivity&&frame%9==0)((MainActivity)context).progress("本地合成 "+(frame*100/frames)+"% · 请保持前台");
            layer.drawFrame(input.frame(start+j*1000000L/FPS,W,H));
            int delta=0;
            for(int k=0;k<200;k++){
              int pix=layer.target.getPixel(36+(k%10)*72,32+(k/10)*64);
              delta+=Math.abs((prev[k]&255)-(pix&255))+Math.abs(((prev[k]>>8)&255)-((pix>>8)&255));prev[k]=pix;
            }
            still=delta<50?still+1:0;
            require(still<24,"检测到静止画面，请换用动态素材");
            double time=frame/(double)FPS;
            while(caption+1<list.length()&&list.getJSONObject(caption).getDouble("end")<=time)caption++;
            JSONObject cue=list.getJSONObject(caption);
            if(cue.getDouble("start")<=time&&time<cue.getDouble("end"))layer.subtitle(cue.getString("text"));
            encoder.send(layer.target);frame++;
          }
        }
      }
      require(frame==frames,"片段总长度不等于配音时长");encoder.finish();
    }finally{layer.target.recycle();}
    return verify(out,frames,samples).put("removed",plan.optInt("rejected")).put("cuts",cuts.length());
  }
}