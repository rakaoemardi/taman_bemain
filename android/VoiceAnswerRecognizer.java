package id.tamanbermain.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.InputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** All recording and speech recognition run locally. No saved or transmitted audio. */
public final class VoiceAnswerRecognizer {
    public static final int REQUEST_MIC=412;
    private static final String MODEL_ASSET="offline-model/ggml-tiny-q5_1.bin";
    private static final String MODEL_SHA256="818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7";
    private static final boolean NATIVE_AVAILABLE;
    static {
        boolean loaded=false;
        try { System.loadLibrary("taman_whisper"); loaded=true; }
        catch (UnsatisfiedLinkError e) { /* Touch answers remain available. */ }
        NATIVE_AVAILABLE=loaded;
    }
    private final Activity activity;
    private final WebView web;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Job active;
    private boolean waitingPermission,destroyed;
    private long context; // accessed exclusively on the worker thread
    private static final class Job {
        final String token;
        volatile boolean cancelled;
        volatile AudioRecord recorder;
        Job(String token){this.token=token;}
        void cancel(){
            cancelled=true;
            AudioRecord r=recorder;
            if(r!=null)try{r.stop();}catch(RuntimeException ignored){}
        }
    }
    public VoiceAnswerRecognizer(Activity activity, WebView web){this.activity=activity;this.web=web;}
    @JavascriptInterface public void start(String id){
        if(id==null||!id.matches("[0-9]{1,15}"))return;
        activity.runOnUiThread(()->{
            if(destroyed||activity.isFinishing())return;
            cancelInternal();
            active=new Job(id);
            if(!NATIVE_AVAILABLE){finish(active,"error","Pengenal suara offline tidak tersedia pada perangkat ini.");return;}
            if(activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                waitingPermission=true;
                activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_MIC);
            }else begin(active);
        });
    }
    @JavascriptInterface public void cancel(){activity.runOnUiThread(this::cancelInternal);}
    public void permissionResult(int request,int[] results){
        if(request!=REQUEST_MIC||!waitingPermission)return;
        waitingPermission=false;
        if(active==null||destroyed)return;
        if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)begin(active);
        else finish(active,"error","Izin mikrofon belum diberikan. Kamu tetap bisa memilih jawaban.");
    }
    private void begin(Job job){
        event(job,"working",JSONObject.quote("Menyiapkan pengenal suara offline…"));
        worker.execute(()->{
            try{
                if(job.cancelled)return;
                if(context==0){
                    File model=prepareModel();
                    if(job.cancelled)return;
                    context=nativeInit(model.getAbsolutePath());
                    if(context==0)throw new IllegalStateException("model");
                }
                if(job.cancelled)return;
                short[] pcm=record(job);
                if(job.cancelled)return;
                if(pcm==null||pcm.length==0){resultOnUi(job,"error","Belum terdengar jelas. Coba bicara lagi.");return;}
                post(job,"working",JSONObject.quote("Mengenali jawaban secara offline…"));
                byte[] utf8;
                try{utf8=nativeRecognize(context,pcm,Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors())));}
                finally{Arrays.fill(pcm,(short)0);}
                if(job.cancelled)return;
                String text=utf8==null?"":new String(utf8,StandardCharsets.UTF_8).trim();
                if(text.isEmpty()||text.startsWith("[")||text.startsWith("(")){
                    resultOnUi(job,"error","Belum terdengar jelas. Coba ucapkan satu jawaban.");return;
                }
                JSONArray matches=new JSONArray();matches.put(text);
                activity.runOnUiThread(()->finishJson(job,"result",matches.toString()));
            }catch(Exception|LinkageError e){
                if(!job.cancelled)resultOnUi(job,"error","Pengenal suara offline belum berhasil. Coba lagi atau sentuh jawaban.");
            }
        });
    }
    private short[] record(Job job){
        int min=AudioRecord.getMinBufferSize(VoiceCaptureWindow.SAMPLE_RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IllegalStateException("microphone");
        AudioRecord r=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,VoiceCaptureWindow.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,VoiceCaptureWindow.FRAME*8));
        if(r.getState()!=AudioRecord.STATE_INITIALIZED){
            r.release();
            r=new AudioRecord(MediaRecorder.AudioSource.MIC,VoiceCaptureWindow.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,VoiceCaptureWindow.FRAME*8));
        }
        short[] all=new short[VoiceCaptureWindow.MAX_SAMPLES];
        short[] frame=new short[VoiceCaptureWindow.FRAME];
        VoiceCaptureWindow gate=new VoiceCaptureWindow();
        int length=0;
        try{
            if(r.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("microphone");
            job.recorder=r;
            if(job.cancelled)return null;
            r.startRecording();
            if(r.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("record state");
            post(job,"listening",JSONObject.quote("Ayo ucapkan jawaban!"));
            while(!job.cancelled&&length<all.length){
                int n=r.read(frame,0,Math.min(frame.length,all.length-length));
                if(n<0){if(job.cancelled)return null;throw new IllegalStateException("read");}
                if(n==0)break;
                System.arraycopy(frame,0,all,length,n);length+=n;
                if(gate.accept(frame,n))break;
            }
            if(!gate.hasSpeech()||job.cancelled)return null;
            return Arrays.copyOf(all,length);
        }finally{
            job.recorder=null;
            try{r.stop();}catch(RuntimeException ignored){}
            r.release();
            Arrays.fill(all,(short)0);Arrays.fill(frame,(short)0);
        }
    }
    private File prepareModel()throws Exception{
        File model=new File(activity.getFilesDir(),"taman-whisper-tiny-q5_1.bin");
        if(model.exists()&&MODEL_SHA256.equals(hash(model)))return model;
        File temp=new File(activity.getFilesDir(),"taman-whisper-tiny-q5_1.tmp");
        try{
            try(InputStream in=activity.getAssets().open(MODEL_ASSET);FileOutputStream out=new FileOutputStream(temp)){
                byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.getFD().sync();
            }
            if(!MODEL_SHA256.equals(hash(temp)))throw new IllegalStateException("model checksum");
            if(model.exists()&&!model.delete())throw new IllegalStateException("model replacement");
            if(!temp.renameTo(model))throw new IllegalStateException("model extraction");
            return model;
        }finally{if(temp.exists())temp.delete();}
    }
    private static String hash(File file)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new java.io.FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}
        StringBuilder s=new StringBuilder();for(byte b:md.digest())s.append(String.format(java.util.Locale.US,"%02x",b&255));return s.toString();
    }
    private void post(Job job,String state,String json){activity.runOnUiThread(()->event(job,state,json));}
    private void resultOnUi(Job job,String state,String text){activity.runOnUiThread(()->finish(job,state,text));}
    private void event(Job job,String state,String json){
        if(destroyed||active!=job||job.cancelled)return;
        web.evaluateJavascript("window.__tamanVoiceEvent && window.__tamanVoiceEvent("+JSONObject.quote(job.token)+","+JSONObject.quote(state)+","+json+")",null);
    }
    private void finish(Job job,String state,String text){finishJson(job,state,JSONObject.quote(text));}
    private void finishJson(Job job,String state,String json){
        if(destroyed||active!=job||job.cancelled)return;
        event(job,state,json);active=null;
    }
    private void cancelInternal(){
        Job old=active;active=null;waitingPermission=false;if(old!=null)old.cancel();
    }
    public void onPause(){
        if(active!=null&&!waitingPermission){
            Job old=active;
            event(old,"error",JSONObject.quote("Mikrofon dihentikan. Tekan lagi jika ingin menjawab."));
            cancelInternal();
        }
    }
    public void onDestroy(){
        destroyed=true;cancelInternal();
        worker.execute(()->{if(context!=0){nativeFree(context);context=0;}});
        worker.shutdown();
    }
    private static native long nativeInit(String modelPath);
    private static native byte[] nativeRecognize(long handle,short[] pcm,int threads);
    private static native void nativeFree(long handle);
}
