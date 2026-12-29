package id.tamanbermain.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;

/** Uses the Android speech service with an active internet connection; no bundled model. */
public final class VoiceAnswerRecognizer {
    public static final int REQUEST_MIC = 412;
    private static final String NO_INTERNET = "Jawaban suara memerlukan internet. Aktifkan koneksi atau sentuh jawaban.";
    private final Activity activity;
    private final WebView web;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Job active;
    private boolean permissionRequested, destroyed;
    private static final class Job {
        final String token;
        SpeechRecognizer recognizer;
        Job(String token) { this.token = token; }
    }

    public VoiceAnswerRecognizer(Activity activity, WebView web) {
        this.activity = activity;
        this.web = web;
        // Remove only the extracted model and temporary model from previous versions.
        for (String name : new String[]{"taman-whisper-tiny-q5_1.bin", "taman-whisper-tiny-q5_1.tmp"}) {
            new File(activity.getFilesDir(), name).delete();
        }
    }

    private boolean online() {
        ConnectivityManager manager = (ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) return false;
        Network network = manager.getActiveNetwork();
        NetworkCapabilities caps = network == null ? null : manager.getNetworkCapabilities(network);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    @JavascriptInterface public void start(String id) {
        if (id == null || !id.matches("[0-9]{1,15}")) return;
        activity.runOnUiThread(() -> {
            if (destroyed || activity.isFinishing()) return;
            cancelInternal();
            Job job = new Job(id);
            active = job;
            if (!online()) { finish(job, "error", NO_INTERNET); return; }
            if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                if (!permissionRequested) {
                    permissionRequested = true;
                    activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
                }
            } else begin(job);
        });
    }

    @JavascriptInterface public void cancel() { activity.runOnUiThread(this::cancelInternal); }

    public void permissionResult(int request, int[] results) {
        if (request != REQUEST_MIC || !permissionRequested) return;
        permissionRequested = false;
        if (active == null || destroyed) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) begin(active);
        else finish(active, "error", "Izin mikrofon belum diberikan. Kamu tetap bisa memilih jawaban.");
    }

    private void begin(Job job) {
        if (active != job || destroyed) return;
        if (!online()) { finish(job, "error", NO_INTERNET); return; }
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            finish(job, "error", "Layanan pengenal suara Android belum tersedia. Sentuh pilihan jawaban.");
            return;
        }
        try {
            job.recognizer = SpeechRecognizer.createSpeechRecognizer(activity);
            job.recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    event(job, "listening", JSONObject.quote("Ayo ucapkan jawaban!"));
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    event(job, "working", JSONObject.quote("Mengenali jawaban…"));
                }
                @Override public void onError(int error) {
                    if (!online() || error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
                        finish(job, "error", NO_INTERNET);
                    } else if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        finish(job, "error", "Belum terdengar jelas. Coba ucapkan satu jawaban.");
                    } else {
                        finish(job, "error", "Pengenal suara belum berhasil. Coba lagi atau sentuh pilihan jawaban.");
                    }
                }
                @Override public void onResults(Bundle results) {
                    if (active != job) return;
                    if (!online()) { finish(job, "error", NO_INTERNET); return; }
                    ArrayList<String> texts = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (texts == null || texts.isEmpty()) {
                        finish(job, "error", "Belum terdengar jelas. Coba lagi.");
                        return;
                    }
                    JSONArray alternatives = new JSONArray();
                    for (String text : texts) if (text != null) alternatives.put(text);
                    finishJson(job, "result", alternatives.toString());
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            event(job, "working", JSONObject.quote("Menyiapkan pengenal suara…"));
            job.recognizer.startListening(intent);
            handler.postDelayed(networkCheck, 500);
        } catch (RuntimeException e) {
            finish(job, "error", "Layanan pengenal suara belum tersedia. Coba lagi atau sentuh pilihan jawaban.");
        }
    }

    private final Runnable networkCheck = new Runnable() {
        @Override public void run() {
            Job job = active;
            if (job == null || destroyed || job.recognizer == null) return;
            if (!online()) finish(job, "error", NO_INTERNET);
            else handler.postDelayed(this, 500);
        }
    };

    private void event(Job job, String state, String json) {
        if (destroyed || active != job) return;
        web.evaluateJavascript("window.__tamanVoiceEvent && window.__tamanVoiceEvent("
                + JSONObject.quote(job.token) + "," + JSONObject.quote(state) + "," + json + ")", null);
    }
    private void finish(Job job, String state, String message) { finishJson(job, state, JSONObject.quote(message)); }
    private void finishJson(Job job, String state, String json) {
        if (destroyed || active != job) return;
        event(job, state, json);
        cancelInternal();
    }
    private void cancelInternal() {
        handler.removeCallbacks(networkCheck);
        Job previous = active;
        active = null;
        if (previous != null && previous.recognizer != null) {
            try { previous.recognizer.cancel(); } catch (RuntimeException ignored) {}
            try { previous.recognizer.destroy(); } catch (RuntimeException ignored) {}
        }
    }
    public void onPause() {
        if (active != null && !permissionRequested) {
            finish(active, "error", "Mikrofon dihentikan. Tekan lagi jika ingin menjawab.");
        }
    }
    public void onDestroy() {
        destroyed = true;
        cancelInternal();
    }
}
