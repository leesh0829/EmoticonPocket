package app.conpocket;

import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Retained across rotation; work captures application storage, never an Activity. Main-thread state. */
final class ImportSession {
    interface Listener { void changed(); }
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    private boolean closed;
    boolean running;
    int generation;
    String progress;
    FolderImporter.Result result;

    void attach(Listener listener) { this.listener = listener; notifyListener(); }
    void detach() { listener = null; }

    void start(String progress, Callable<FolderImporter.Result> operation) {
        if (running || closed) return;
        running = true; generation++; result = null; this.progress = progress; notifyListener();
        worker.execute(() -> {
            FolderImporter.Result completed;
            try { completed = operation.call(); }
            catch (Exception exception) {
                String message = exception.getMessage();
                completed = new FolderImporter.Result(null,
                        message == null || message.isEmpty() ? "이모티콘을 가져오지 못했어요. 다시 시도해 주세요." : message);
            }
            FolderImporter.Result value = completed;
            main.post(() -> { running = false; result = value; notifyListener(); });
        });
    }

    private void notifyListener() { if (listener != null) listener.changed(); }
    void close() { detach(); closed = true; worker.shutdown(); }
}
