package org.eink.inkprobe.notebook;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import java.util.function.Consumer;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
    void read(String token,Consumer<byte[]> callback) {
        if (!owns(token) || pending) { callback.accept(null); return; }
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
                if (!owns(token)) { callback.accept(null); return; }
                pending = false;
                if (length <= 0) { stop(); callback.accept(null); return; }
                remaining -= length;
                callback.accept(length==data.length?data:java.util.Arrays.copyOf(data,length));
                if (remaining == 0) stop();
            });
        });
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
