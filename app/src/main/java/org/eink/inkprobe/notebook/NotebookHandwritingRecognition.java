package org.eink.inkprobe.notebook;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/** Offline recognition of a line of committed pen tracks. Never draws live ink. */
final class NotebookHandwritingRecognition {
    private static final String MODEL = "handwriting/PP-OCRv6_small_rec.onnx";
    private static final int HEIGHT = 48, MIN_WIDTH = 160, MAX_WIDTH = 640;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Executor WORKER = Executors.newSingleThreadExecutor(task -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        task.run();
    }, "Scriflow handwriting recognition"));
    // Only accessed by WORKER. Session reuse avoids parsing the weights for every line.
    private static Model model;

    interface Listener { void recognized(List<String> candidates, boolean failed); }

    static Request recognize(Context context, int padHeight, List<NotebookPage.Stroke> snapshot, Listener listener) {
        return recognize(context, padHeight, snapshot, listener, false);
    }

    static Request recognizeTime(Context context, NotebookPage page, Listener listener) {
        return recognize(context, page.height, page.strokes, listener, true);
    }

    private static Request recognize(Context context, int padHeight, List<NotebookPage.Stroke> snapshot,
                                     Listener listener, boolean time) {
        Request request = new Request(context.getApplicationContext(), padHeight, snapshot, listener, time);
        WORKER.execute(request);
        return request;
    }

    static final class Request implements Runnable {
        private final Context app;
        private final int padHeight;
        private final List<NotebookPage.Stroke> strokes;
        private final Listener listener;
        private final boolean time;
        private volatile boolean cancelled;
        private OrtSession.RunOptions running;

        private Request(Context app, int padHeight, List<NotebookPage.Stroke> strokes, Listener listener, boolean time) {
            this.app = app; this.padHeight = padHeight; this.strokes = strokes; this.listener = listener; this.time = time;
        }

        synchronized void cancel() {
            cancelled = true;
            if (running != null) try { running.setTerminate(true); }
            catch (OrtException ignored) { /* A cancelled request still cannot publish. */ }
        }

        @Override public void run() {
            if (cancelled) return;
            try {
                Sample sample = raster(strokes, padHeight, () -> cancelled);
                if (cancelled) return;
                if (model == null) model = new Model(app);
                List<String> result;
                try (OrtSession.RunOptions options = new OrtSession.RunOptions()) {
                    synchronized (this) {
                        if (cancelled) return;
                        running = options;
                    }
                    try { result = model.recognize(sample, options, () -> cancelled, time); }
                    finally { synchronized (this) { running = null; } }
                }
                complete(result, false);
            } catch (CancellationException ignored) {
                // The ink belongs to a now newer revision.
            } catch (OrtException | IOException | RuntimeException | LinkageError error) {
                if (cancelled) return;
                Log.w("ScriflowHandwriting", "Could not recognize handwriting", error);
                complete(Collections.emptyList(), true);
            }
        }

        private void complete(List<String> words, boolean failed) {
            MAIN.post(() -> { if (!cancelled) listener.recognized(words, failed); });
        }
    }

    private static final class Model {
        private final OrtEnvironment environment = OrtEnvironment.getEnvironment();
        private final List<String> alphabet = new ArrayList<>();
        private final OrtSession session;

        Model(Context app) throws IOException, OrtException {
            alphabet.add(""); // CTC blank
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    app.getAssets().open("handwriting/alphabet.txt"), StandardCharsets.UTF_8))) {
                for (String character; (character = reader.readLine()) != null; ) alphabet.add(character);
            }
            alphabet.add(" "); // The exported model appends space to its advertised alphabet.
            AssetFileDescriptor asset = app.getAssets().openFd(MODEL);
            try (FileInputStream source = asset.createInputStream();
                    OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
                options.setIntraOpNumThreads(1);
                options.setInterOpNumThreads(1);
                ByteBuffer weights = source.getChannel().map(FileChannel.MapMode.READ_ONLY,
                    asset.getStartOffset(), asset.getLength());
                session = environment.createSession(weights, options);
            }
        }

        List<String> recognize(Sample sample, OrtSession.RunOptions options, BooleanSupplier cancelled, boolean time) throws OrtException {
            try (OnnxTensor input = OnnxTensor.createTensor(environment, sample.pixels, new long[]{1, 3, HEIGHT, sample.width});
                    OrtSession.Result output = session.run(Collections.singletonMap("x", input), options)) {
                OnnxTensor tensor = (OnnxTensor) output.get(0);
                long[] shape = tensor.getInfo().getShape();
                if (shape.length != 3 || shape[0] != 1 || shape[2] != alphabet.size())
                    throw new IllegalArgumentException("Handwriting dictionary does not match the model");
                return NotebookHandwritingCandidates.decode(tensor.getFloatBuffer(), (int) shape[1], alphabet, cancelled, time);
            }
        }
    }

    private static final class Sample {
        final FloatBuffer pixels;
        final int width;
        Sample(FloatBuffer pixels, int width) { this.pixels = pixels; this.width = width; }
    }

    private static Sample raster(List<NotebookPage.Stroke> strokes, int padHeight, BooleanSupplier cancelled) {
        float margin = Math.max(1f, padHeight * .014f);
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (NotebookPage.Stroke stroke : strokes) {
            left = Math.min(left, stroke.minX - margin);
            top = Math.min(top, stroke.minY - margin);
            right = Math.max(right, stroke.maxX + margin);
            bottom = Math.max(bottom, stroke.maxY + margin);
        }
        float inkWidth = right - left, inkHeight = bottom - top;
        // Leave headroom for a single horizontal stroke such as 一.
        float height = Math.max(inkHeight, Math.min(inkWidth * .64f, padHeight * .36f));
        float scale = Math.min((HEIGHT - 4) / height, (MAX_WIDTH - 4) / inkWidth);
        int contentWidth = Math.min(MAX_WIDTH, (int) Math.ceil(inkWidth * scale) + 4);
        int width = Math.max(MIN_WIDTH, (contentWidth + 7) / 8 * 8);
        Bitmap bitmap = Bitmap.createBitmap(contentWidth, HEIGHT, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.WHITE);
            canvas.translate(2 - left * scale, (HEIGHT - inkHeight * scale) / 2 - top * scale);
            canvas.scale(scale, scale);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            // Normalize thickness only in the model input so light pressure and custom nibs
            // do not erase strokes there. Live ink stays entirely on the native surface.
            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(2.5f / scale);
            for (NotebookPage.Stroke stroke : strokes) {
                if (cancelled.getAsBoolean()) throw new CancellationException();
                drawTrack(canvas, paint, stroke, cancelled);
            }
            int[] pixels = new int[contentWidth * HEIGHT];
            bitmap.getPixels(pixels, 0, contentWidth, 0, 0, contentWidth, HEIGHT);
            FloatBuffer tensor = ByteBuffer.allocateDirect(3 * width * HEIGHT * Float.BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
            for (int channel = 0; channel < 3; channel++) {
                for (int y = 0; y < HEIGHT; y++) {
                    for (int x = 0; x < contentWidth; x++) tensor.put((pixels[y * contentWidth + x] & 255) / 127.5f - 1);
                    for (int x = contentWidth; x < width; x++) tensor.put(0);
                }
            }
            tensor.flip();
            return new Sample(tensor, width);
        } finally { bitmap.recycle(); }
    }

    static void drawTrack(Canvas canvas, Paint paint, NotebookPage.Stroke stroke, BooleanSupplier cancelled) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        NotebookPage.Point first = stroke.points.get(0);
        if (stroke.minX == stroke.maxX && stroke.minY == stroke.maxY) {
            canvas.drawPoint(first.x, first.y, paint);
            return;
        }
        Path path = new Path();
        path.moveTo(first.x, first.y);
        for (int i = 1; i < stroke.points.size(); i++) {
            if ((i & 255) == 0 && cancelled.getAsBoolean()) throw new CancellationException();
            NotebookPage.Point point = stroke.points.get(i);
            path.lineTo(point.x, point.y);
        }
        canvas.drawPath(path, paint);
    }

    private NotebookHandwritingRecognition() { }
}
