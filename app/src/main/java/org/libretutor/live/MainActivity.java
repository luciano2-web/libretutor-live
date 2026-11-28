package org.libretutor.live;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements TextToSpeech.OnInitListener {
    private static final int AUDIO_PERMISSION = 101;
    private WebView webView;
    private SpeechRecognizer recognizer;
    private TextToSpeech textToSpeech;
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient());
        webView.addJavascriptInterface(new NativeBridge(), "LibreTutorNative");
        textToSpeech = new TextToSpeech(this, this);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            textToSpeech.setLanguage(Locale.getDefault());
            textToSpeech.setSpeechRate(1.02f);
        }
    }

    private void emit(String event, String payload) {
        runOnUiThread(() -> webView.evaluateJavascript(
                "window.LibreTutor && window.LibreTutor.onNative(" + JSONObject.quote(event) + "," + JSONObject.quote(payload) + ")",
                null));
    }

    private void requestSpeech() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION);
            return;
        }
        startSpeechRecognizer();
    }

    private void startSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            emit("speechError", "El reconocimiento de voz no está disponible en este dispositivo.");
            return;
        }
        if (recognizer != null) recognizer.destroy();
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { emit("listening", "true"); }
            @Override public void onBeginningOfSpeech() { emit("listening", "true"); }
            @Override public void onRmsChanged(float rmsdB) { emit("level", String.valueOf(Math.max(0, Math.min(1, (rmsdB + 2) / 12)))); }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { emit("listening", "false"); }
            @Override public void onError(int error) { emit("speechError", "No pude oírte. Tocá el micrófono para intentar de nuevo."); }
            @Override public void onResults(Bundle results) {
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                emit("speechResult", matches == null || matches.isEmpty() ? "" : matches.get(0));
            }
            @Override public void onPartialResults(Bundle partialResults) {
                ArrayList<String> matches = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) emit("speechPartial", matches.get(0));
            }
            @Override public void onEvent(int eventType, Bundle params) { }
        });
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        recognizer.startListening(intent);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == AUDIO_PERMISSION && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startSpeechRecognizer();
        } else if (requestCode == AUDIO_PERMISSION) {
            emit("speechError", "Se necesita permiso de micrófono para conversar por voz.");
        }
    }

    @Override
    protected void onDestroy() {
        if (recognizer != null) recognizer.destroy();
        if (textToSpeech != null) textToSpeech.shutdown();
        networkExecutor.shutdownNow();
        webView.destroy();
        super.onDestroy();
    }

    public class NativeBridge {
        @JavascriptInterface public void listen() { runOnUiThread(MainActivity.this::requestSpeech); }
        @JavascriptInterface public void stopListening() { runOnUiThread(() -> { if (recognizer != null) recognizer.stopListening(); }); }
        @JavascriptInterface public void speak(String text) {
            runOnUiThread(() -> {
                if (textToSpeech != null) {
                    textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, null, "libretutor-answer");
                }
            });
        }
        @JavascriptInterface public void stopSpeaking() {
            runOnUiThread(() -> { if (textToSpeech != null) textToSpeech.stop(); });
        }
        @JavascriptInterface public void chat(String requestId, String baseUrl, String apiKey, String model, String messagesJson) {
            networkExecutor.execute(() -> performChat(requestId, baseUrl, apiKey, model, messagesJson));
        }
    }

    private void performChat(String requestId, String baseUrl, String apiKey, String model, String messagesJson) {
        HttpURLConnection connection = null;
        try {
            String endpoint = baseUrl.replaceAll("/+$", "");
            if (!endpoint.endsWith("/chat/completions")) endpoint += "/chat/completions";
            URL url = new URL(endpoint);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(60000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("Accept", "application/json");
            if (apiKey != null && !apiKey.trim().isEmpty()) connection.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
            if (baseUrl.contains("openrouter.ai")) {
                connection.setRequestProperty("HTTP-Referer", "https://github.com/luciano2-web/libretutor-live");
                connection.setRequestProperty("X-Title", "LibreTutor Live");
            }

            JSONObject body = new JSONObject();
            body.put("model", model);
            body.put("messages", new JSONArray(messagesJson));
            body.put("temperature", 0.35);
            body.put("max_tokens", 700);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            String response = readFully(stream);
            if (status < 200 || status >= 300) throw new Exception("HTTP " + status + ": " + summarizeError(response));
            JSONObject json = new JSONObject(response);
            String content = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content");
            if (content.trim().isEmpty()) throw new Exception("La API devolvió una respuesta vacía.");
            emit("chatResult", new JSONObject().put("id", requestId).put("content", content).toString());
        } catch (Exception error) {
            try {
                emit("chatError", new JSONObject().put("id", requestId).put("message", error.getMessage()).toString());
            } catch (Exception ignored) { }
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readFully(InputStream input) throws Exception {
        if (input == null) return "";
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line);
        }
        return result.toString();
    }

    private static String summarizeError(String response) {
        try {
            JSONObject json = new JSONObject(response);
            Object error = json.opt("error");
            if (error instanceof JSONObject) return ((JSONObject) error).optString("message", "Error de API");
            return String.valueOf(error);
        } catch (Exception ignored) {
            return response.length() > 220 ? response.substring(0, 220) : response;
        }
    }
}
