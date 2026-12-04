package org.eink.inkprobe.notebook;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Base64;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.mozilla.geckoview.GeckoResult;

/** Mono PCM for the official ASR endpoint. Android owns capture and stops it on pause. */
final class NotebookDeepSeekRecorder {
    private static final int RATE = 16000, CHUNK = 8192;
    private final ExecutorService reads = Executors.newSingleThreadExecutor();
    private AudioRecord source;
    private String id;
    private int remaining;
    private boolean pending;

    String start(android.content.Context context) {
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("Microphone permission required");
        stop();
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) throw new IllegalStateException("No compatible microphone");
        source = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, Math.max(min, CHUNK * 2));
        try {
            source.startRecording();
            if (source.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("Microphone unavailable");
        } catch (RuntimeException error) { stop(); throw error; }
        remaining = RATE * 2 * 120;
        id = UUID.randomUUID().toString();
        return id;
    }
    boolean owns(String token) { return id != null && id.equals(token); }
    GeckoResult<Object> read(String token) {
        if (!owns(token) || pending) return GeckoResult.fromValue(null);
        GeckoResult<Object> result = new GeckoResult<>();
        AudioRecord recorder = source;
        int count = Math.min(CHUNK, remaining);
        pending = true;
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        reads.execute(() -> {
            byte[] data = new byte[count];
            int size;
            try { size = recorder.read(data, 0, count); }
            catch (RuntimeException error) { size = -1; }
            final int length = size;
            main.post(() -> {
                if (!owns(token)) { result.complete(null); return; }
                pending = false;
                if (length <= 0) { stop(); result.complete(null); return; }
                remaining -= length;
                result.complete(Base64.encodeToString(data, 0, length, Base64.NO_WRAP));
                if (remaining == 0) stop();
            });
        });
        return result;
    }
    void stop() {
        AudioRecord old = source;
        id = null;
        source = null;
        pending = false;
        if (old != null) {
            try { old.stop(); } catch (IllegalStateException ignored) { }
            old.release();
        }
    }
    void close() { stop(); reads.shutdown(); }
}
