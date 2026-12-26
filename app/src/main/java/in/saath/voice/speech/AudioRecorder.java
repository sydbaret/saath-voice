package in.saath.voice.speech;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.permission.PermissionManager;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

public class AudioRecorder {
    public interface Callback {
        void onStatus(String status);
        void onRecordingComplete(File file);
        void onError(String error);
    }

    private final Context context;
    private final Handler mainHandler;
    private final Callback callback;
    private AudioRecord audioRecord;
    private File tempFile;
    private Thread recordThread;
    private volatile boolean isRecording = false;
    private volatile boolean isCancelled = false;
    private long lastSpeechTime = 0;
    private long recordingStartTime = 0;
    private RandomAccessFile raf;

    private SpeechConfiguration getConfig() {
        return SpeechConfiguration.getInstance(context);
    }

    public AudioRecorder(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.callback = callback;
    }

    public void start() {
        if (!PermissionManager.hasRecordAudio(context)) {
            callback.onError("Microphone permission required.");
            return;
        }
        String prefix = getConfig().getRecordFilePrefix();
        String suffix = getConfig().getRecordFileSuffix();
        tempFile = new File(context.getCacheDir(), prefix + System.currentTimeMillis() + suffix);
        try {
            if (!tempFile.createNewFile()) {
                tempFile.delete();
                tempFile.createNewFile();
            }
        } catch (IOException e) {
            callback.onError("Failed to create temp file: " + e.getMessage());
            return;
        }
        isRecording = true;
        isCancelled = false;
        recordThread = new Thread(this::recordLoop);
        recordThread.start();
        callback.onStatus("Listening for speech...");
    }

    public void stop() {
        isRecording = false;
        if (recordThread != null) {
            try { recordThread.join(2000); } catch (InterruptedException ignored) {}
        }
        cleanupRecorder();
        if (tempFile != null && tempFile.exists()) {
            callback.onRecordingComplete(tempFile);
        }
    }

    public void cancel() {
        isRecording = false;
        isCancelled = true;
        if (recordThread != null) {
            try { recordThread.join(2000); } catch (InterruptedException ignored) {}
        }
        cleanupRecorder();
        if (tempFile != null && tempFile.exists()) {
            tempFile.delete();
        }
        callback.onStatus("Recording cancelled.");
    }

    private void cleanupRecorder() {
        if (audioRecord != null) {
            audioRecord.stop();
            audioRecord.release();
            audioRecord = null;
        }
        if (raf != null) {
            try { raf.close(); } catch (IOException ignored) {}
            raf = null;
        }
    }

    private void recordLoop() {
        int bufferSize = AudioRecord.getMinBufferSize(getConfig().getSampleRate(), getConfig().getChannelConfig(), getConfig().getAudioFormat());
        if (bufferSize <= 0) {
            mainHandler.post(() -> callback.onError("Invalid buffer size"));
            return;
        }
        audioRecord = new AudioRecord(
            MediaRecorder.AudioSource.MIC,
            getConfig().getSampleRate(),
            getConfig().getChannelConfig(),
            getConfig().getAudioFormat(),
            bufferSize
        );
        int totalBytes = 0;
        try {
            raf = new RandomAccessFile(tempFile, "rw");
            writeWavHeader(raf);
            byte[] buffer = new byte[bufferSize];
            while (isRecording && !isCancelled) {
                int read = audioRecord.read(buffer, 0, buffer.length);
                if (read > 0) {
                    lastSpeechTime = System.currentTimeMillis();
                    raf.write(buffer, 0, read);
                    totalBytes += read;
                }
                if (isSilence(buffer, read)) {
                    long silenceDuration = System.currentTimeMillis() - lastSpeechTime;
                    if (lastSpeechTime == 0) {
                        // initial silence
                        if (System.currentTimeMillis() - recordingStartTime > getConfig().getInitialSilenceMs()) {
                            // still waiting
                        }
                    } else {
                        if (silenceDuration > getConfig().getMaxPauseMs()) {
                            mainHandler.post(() -> callback.onStatus("No speech detected. Stopping..."));
                            break;
                        } else if (silenceDuration > getConfig().getPauseTimeoutMs()) {
                            mainHandler.post(() -> callback.onStatus("Pausing... (speak when ready)"));
                        }
                    }
                } else {
                    if (lastSpeechTime == 0) {
                        lastSpeechTime = System.currentTimeMillis();
                        recordingStartTime = lastSpeechTime;
                    }
                }
                if (System.currentTimeMillis() - recordingStartTime > getConfig().getMaxDurationMs()) {
                    mainHandler.post(() -> callback.onStatus("Maximum duration reached."));
                    break;
                }
            }
            if (!isCancelled) {
                mainHandler.post(() -> callback.onStatus("Recording complete."));
            }
        } catch (IOException e) {
            mainHandler.post(() -> callback.onError(e.getMessage()));
        } finally {
            cleanupRecorder();
            if (!isCancelled && tempFile != null && tempFile.exists()) {
                try {
                    raf.seek(40);
                    writeIntLE(raf, totalBytes);
                } catch (IOException ignored) {}
                try { raf.close(); } catch (IOException ignored) {}
                raf = null;
            }
        }
    }

    private boolean isSilence(byte[] buffer, int read) {
        if (read == 0) return true;
        for (int i = 0; i < read; i++) {
            if (Math.abs(buffer[i]) > getConfig().getSilenceThreshold()) return false;
        }
        return true;
    }

    private void writeWavHeader(RandomAccessFile raf) throws IOException {
        writeIntLE(raf, 0x46464652); // "RIFF"
        writeIntLE(raf, 0); // file size placeholder
        writeIntLE(raf, 0x45564157); // "WAVE"
        writeIntLE(raf, 0x666d7420); // "fmt "
        writeIntLE(raf, 16); // fmt chunk size
        writeByte(raf, 1); // format tag PCM
        writeByte(raf, 1); // channels
        writeIntLE(raf, getConfig().getSampleRate()); // sample rate
        writeIntLE(raf, getConfig().getSampleRate() * 2); // byte rate
        writeByte(raf, 2); // block align
        writeByte(raf, 16); // bits per sample
        writeIntLE(raf, 0x64617461); // "data"
        writeIntLE(raf, 0); // data size placeholder
    }

    private void writeIntLE(RandomAccessFile raf, int value) throws IOException {
        raf.write(value & 0xff);
        raf.write((value >> 8) & 0xff);
        raf.write((value >> 16) & 0xff);
        raf.write((value >> 24) & 0xff);
    }

    private void writeByte(RandomAccessFile raf, int value) throws IOException {
        raf.write(value & 0xff);
    }
}
