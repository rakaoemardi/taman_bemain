package id.tamanbermain.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;

/** One-shot Indonesian speech recognition. No transcript or audio is stored. */
public final class VoiceAnswerRecognizer {
    public static final int REQUEST_MIC = 412;
    private final Activity activity;
    private final WebView web;
    private SpeechRecognizer engine;
    private String token;
    private int generation;
    private boolean waitingPermission, destroyed;
    private AlertDialog consent;
    public VoiceAnswerRecognizer(Activity activity, WebView web) {
        this.activity = activity; this.web = web;
    }
    @JavascriptInterface public void start(String id) {
        if (id == null || !id.matches("[0-9]{1,15}")) return;
        activity.runOnUiThread(() -> {
            if (destroyed || activity.isFinishing()) return;
            cancelInternal();
            token = id;
            if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                waitingPermission = true;
                activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
            } else begin();
        });
    }
    @JavascriptInterface public void cancel() {
        activity.runOnUiThread(this::cancelInternal);
    }
    public void permissionResult(int request, int[] results) {
        if (request != REQUEST_MIC || !waitingPermission) return;
        waitingPermission = false;
        if (token == null || destroyed) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) begin();
        else finish("error", "Izin mikrofon belum diberikan. Kamu tetap bisa memilih jawaban.");
    }
    private void begin() {
        if (token == null || destroyed) return;
        try {
            if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)) {
                listen(true);
            } else requestSystemConsent();
        } catch (Exception e) { requestSystemConsent(); }
    }
    private void requestSystemConsent() {
        if (destroyed || token == null) return;
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            finish("error", "Pengenal suara tidak tersedia. Pilih jawaban dengan sentuhan."); return;
        }
        if (activity.getPreferences(0).getBoolean("voice_system_consent", false)) {
            listen(false); return;
        }
        consent = new AlertDialog.Builder(activity)
            .setTitle("Izin orang tua")
            .setMessage("Pengenal suara lokal bahasa Indonesia tidak tersedia. Layanan pengenal suara Android mungkin menggunakan internet dan memproses suara di luar perangkat. Izinkan sebagai alternatif? Jawaban sentuhan tetap tersedia.")
            .setNegativeButton("Tidak", (d,w) -> finish("error", "Silakan pilih jawaban dengan sentuhan."))
            .setPositiveButton("Izinkan", (d,w) -> {
                activity.getPreferences(0).edit().putBoolean("voice_system_consent", true).apply();
                listen(false);
            }).setOnCancelListener(d -> finish("error", "Pengenalan suara dibatalkan.")).create();
        consent.show();
    }
    private void listen(boolean local) {
        if (destroyed || token == null) return;
        destroyEngine();
        final int current = ++generation;
        try {
            engine = local && Build.VERSION.SDK_INT >= 31
                ? SpeechRecognizer.createOnDeviceSpeechRecognizer(activity)
                : SpeechRecognizer.createSpeechRecognizer(activity);
            engine.setRecognitionListener(new RecognitionListener() {
                private boolean active(){return !destroyed && token != null && generation == current;}
                @Override public void onReadyForSpeech(Bundle p){if(active()) send("listening", JSONObject.quote("Ayo ucapkan jawaban!"));}
                @Override public void onBeginningOfSpeech(){}
                @Override public void onRmsChanged(float rms){}
                @Override public void onBufferReceived(byte[] b){}
                @Override public void onEndOfSpeech(){if(active()) send("working", JSONObject.quote("Mendengarkan jawaban…"));}
                @Override public void onError(int code){
                    if(!active()) return;
                    if(local && (code==12 || code==13 || code==SpeechRecognizer.ERROR_CLIENT)) {
                        destroyEngine(); requestSystemConsent(); return;
                    }
                    String message = (code==SpeechRecognizer.ERROR_NO_MATCH || code==SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                        ? "Belum terdengar jelas. Coba bicara lagi."
                        : (code==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "Izin mikrofon diperlukan." : "Suara belum dapat dikenali. Coba lagi atau sentuh jawaban.");
                    finish("error", message);
                }
                @Override public void onResults(Bundle results){
                    if(!active()) return;
                    ArrayList<String> matches=results==null?null:results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if(matches==null||matches.isEmpty()){finish("error","Belum terdengar jelas. Coba lagi.");return;}
                    JSONArray arr=new JSONArray();
                    for(int i=0;i<Math.min(matches.size(),5);i++) if(matches.get(i)!=null) arr.put(matches.get(i));
                    finallyResult("result",arr.toString());
                }
                @Override public void onPartialResults(Bundle p){}
                @Override public void onEvent(int a,Bundle b){}
            });
            Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"id-ID");
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,5);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            engine.startListening(intent);
        }catch(Exception e){
            if(local){destroyEngine();requestSystemConsent();}
            else finish("error","Pengenal suara belum tersedia. Silakan sentuh jawaban.");
        }
    }
    private void send(String status,String json) {
        if(token==null||destroyed)return;
        web.evaluateJavascript("window.__tamanVoiceEvent && window.__tamanVoiceEvent("+JSONObject.quote(token)+","+JSONObject.quote(status)+","+json+")",null);
    }
    private void finish(String status,String text){finallyResult(status,JSONObject.quote(text));}
    private void finallyResult(String status,String json){
        String id=token;
        token=null; waitingPermission=false; destroyEngine();
        if(id!=null&&!destroyed) web.evaluateJavascript("window.__tamanVoiceEvent && window.__tamanVoiceEvent("+JSONObject.quote(id)+","+JSONObject.quote(status)+","+json+")",null);
    }
    private void destroyEngine(){
        generation++;
        SpeechRecognizer old=engine;engine=null;
        if(old!=null){try{old.cancel();}catch(Exception ignored){}try{old.destroy();}catch(Exception ignored){}}
    }
    private void cancelInternal(){
        token=null;waitingPermission=false;destroyEngine();
        if(consent!=null){consent.dismiss();consent=null;}
    }
    public void onPause(){
        if(engine!=null)finish("error","Mikrofon dihentikan. Tekan lagi jika ingin menjawab.");
    }
    public void onDestroy(){destroyed=true;cancelInternal();}
}
