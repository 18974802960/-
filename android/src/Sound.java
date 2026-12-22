package studio.jianliu.mobile;
import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static studio.jianliu.mobile.MainActivity.require;

final class Sound{
  static final int RATE=48000,MAX=120*RATE;
  static final class Pcm{
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    long phase;
    int peak;
    void add(ByteBuffer buf,int rate,int ch,int encoding)throws IOException{
      require(rate>0&&rate<=384000&&ch>0&&ch<=16,"音频声道或采样率无效");
      int size=encoding==AudioFormat.ENCODING_PCM_FLOAT?4:encoding==AudioFormat.ENCODING_PCM_16BIT?2:encoding==AudioFormat.ENCODING_PCM_8BIT?1:0;
      require(size!=0,"暂不支持此录音格式，请用十六位 WAV 或 M4A");
      buf.order(ByteOrder.LITTLE_ENDIAN);
      while(buf.remaining()>=size*ch){
        int v=0;
        for(int j=0;j<ch;j++){
          if(size==4)v+=Math.round(Math.min(1f,Math.max(-1f,buf.getFloat()))*32767);
          else if(size==2)v+=buf.getShort();
          else v+=((buf.get()&255)-128)<<8;
        }
        v/=ch;peak=Math.max(peak,Math.abs(v));phase+=RATE;
        while(phase>=rate){
          bytes.write(v&255);bytes.write((v>>8)&255);phase-=rate;
        }
        if(bytes.size()>MAX*2)throw new IOException("配音超过两分钟，请缩短文案或录音");
      }
    }
  }
  private static int encoding(MediaFormat f){
    return f.containsKey(MediaFormat.KEY_PCM_ENCODING)?f.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
  }
  static byte[] decode(Context context,Uri uri)throws Exception{
    MediaExtractor ex=new MediaExtractor();MediaCodec codec=null;
    try{
      if("file".equals(uri.getScheme()))ex.setDataSource(uri.getPath());else ex.setDataSource(context,uri,null);
      MediaFormat fmt=null;
      for(int i=0;i<ex.getTrackCount();i++){
        MediaFormat f=ex.getTrackFormat(i);
        if(f.getString(MediaFormat.KEY_MIME).startsWith("audio/")){ex.selectTrack(i);fmt=f;break;}
      }
      require(fmt!=null,"未找到可用音轨");
      Pcm out=new Pcm();
      String mime=fmt.getString(MediaFormat.KEY_MIME);
      if(mime.equals("audio/raw")){
        ByteBuffer data=ByteBuffer.allocateDirect(1024*1024);
        while(true){
          data.clear();int n=ex.readSampleData(data,0);if(n<0)break;
          data.position(0);data.limit(n);
          out.add(data,fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE),fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT),encoding(fmt));
          if(!ex.advance())break;
        }
      }else{
        codec=MediaCodec.createDecoderByType(mime);codec.configure(fmt,null,null,0);codec.start();
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        boolean inputEnd=false,done=false;
        long limit=System.currentTimeMillis()+90000;
        while(!done){
          require(System.currentTimeMillis()<limit,"录音解码超时");
          if(!inputEnd){
            int i=codec.dequeueInputBuffer(10000);
            if(i>=0){
              ByteBuffer b=codec.getInputBuffer(i);b.clear();int n=ex.readSampleData(b,0);
              if(n<0){codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputEnd=true;}
              else{codec.queueInputBuffer(i,0,n,ex.getSampleTime(),0);ex.advance();}
            }
          }
          int i=codec.dequeueOutputBuffer(info,10000);
          if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)fmt=codec.getOutputFormat();
          else if(i>=0){
            if(info.size>0){
              ByteBuffer b=codec.getOutputBuffer(i);b.position(info.offset);b.limit(info.offset+info.size);
              out.add(b,fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE),fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT),encoding(fmt));
            }
            done=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
            codec.releaseOutputBuffer(i,false);
          }
        }
      }
      require(out.peak>70&&out.bytes.size()>400,"检测到空白或无声配音，请检查录音或语音包");
      return out.bytes.toByteArray();
    }finally{ex.release();if(codec!=null)codec.release();}
  }
  static JSONObject generate(MainActivity activity,File dir,TextToSpeech tts,boolean manual,Uri recording,JSONObject q)throws Exception{
    JSONArray lines=q.getJSONArray("lines"),lengths=new JSONArray();
    int samples=0;
    try(FileOutputStream pcm=new FileOutputStream(new File(dir,"03-voice.pcm"))){
      if(manual){
        require(recording!=null,"请导入人声录音");
        byte[] bytes=decode(activity,recording);samples=bytes.length/2;pcm.write(bytes);
      }else{
        tts.stop();
        require(lines.length()>0&&lines.length()<=36,"配音句数无效");
        File wav=new File(dir,"spoken.wav");
        for(int i=0;i<lines.length();i++){
          String line=lines.getString(i);String nonce=UUID.randomUUID().toString();
          require(line.length()>0&&line.length()<=240,"每句最多二百四十字符");
          activity.progress("正在合成第 "+(i+1)+" / "+lines.length()+" 句");
          CountDownLatch latch=new CountDownLatch(1);boolean[] ok={false};
          tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
            @Override public void onStart(String id){}
            @Override public void onDone(String id){if(nonce.equals(id)){ok[0]=true;latch.countDown();}}
            @Override public void onError(String id){if(nonce.equals(id))latch.countDown();}
          });
          wav.delete();
          int status=tts.synthesizeToFile(line,new Bundle(),wav,nonce);
          require(status==TextToSpeech.SUCCESS&&latch.await(45,TimeUnit.SECONDS)&&ok[0],"系统配音失败，请检查语音包或改用录音");
          byte[] bytes=decode(activity,Uri.fromFile(wav));wav.delete();
          samples+=bytes.length/2;require(samples<=MAX,"配音超过两分钟");
          lengths.put(bytes.length/2);pcm.write(bytes);
        }
      }
    }
    JSONObject result=new JSONObject().put("samples",samples);
    if(!manual)result.put("totals",lengths);return result;
  }
  final List<byte[]> frames=new ArrayList<>();
  MediaFormat format;
  static Sound encode(File pcm,int samples)throws Exception{
    require(pcm.length()==samples*2L,"音频文件长度已变化");
    Sound result=new Sound();
    MediaFormat fmt=MediaFormat.createAudioFormat("audio/mp4a-latm",RATE,1);
    fmt.setInteger(MediaFormat.KEY_BIT_RATE,128000);
    fmt.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
    fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,8192);
    MediaCodec encoder=MediaCodec.createEncoderByType("audio/mp4a-latm");
    int blocks=(samples+1023)/1024;
    try(DataInputStream in=new DataInputStream(new FileInputStream(pcm))){
      encoder.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);encoder.start();
      MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
      int n=0;boolean done=false;
      long until=System.currentTimeMillis()+90000;
      while(!done){
        require(System.currentTimeMillis()<until,"AAC 编码超时");
        if(n<=blocks+1){
          int i=encoder.dequeueInputBuffer(12000);
          if(i>=0){
            long time=n*1024000000L/RATE;
            if(n==blocks+1)encoder.queueInputBuffer(i,0,0,time,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            else{
              byte[] buf=new byte[2048];int count=Math.min(1024,Math.max(0,samples-n*1024));
              if(count>0)in.readFully(buf,0,count*2);
              ByteBuffer b=encoder.getInputBuffer(i);b.clear();b.put(buf);encoder.queueInputBuffer(i,0,buf.length,time,0);
            }
            n++;
          }
        }
        int i=encoder.dequeueOutputBuffer(info,10000);
        if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)result.format=encoder.getOutputFormat();
        else if(i>=0){
          if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0&&info.presentationTimeUs>=-100){
            ByteBuffer b=encoder.getOutputBuffer(i);b.position(info.offset);b.limit(info.offset+info.size);
            byte[] data=new byte[info.size];b.get(data);result.frames.add(data);
          }
          done=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
          encoder.releaseOutputBuffer(i,false);
        }
      }
      require(result.format!=null&&result.frames.size()>=blocks,"AAC 样本不足，未导出");
      while(result.frames.size()>blocks)result.frames.remove(result.frames.size()-1);
      return result;
    }finally{encoder.release();}
  }
  void write(MediaMuxer mux,int track,int index){
    byte[] data=frames.get(index);MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    info.set(0,data.length,index*1024000000L/RATE,MediaCodec.BUFFER_FLAG_KEY_FRAME);
    mux.writeSampleData(track,ByteBuffer.wrap(data),info);
  }
}