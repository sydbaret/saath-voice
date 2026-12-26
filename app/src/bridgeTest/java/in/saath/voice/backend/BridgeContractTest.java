package in.saath.voice.backend;

import android.content.Context;
import android.os.Bundle;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.gson.JsonParser;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.speech.AudioRecorderKt;
import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import kotlin.Unit;
import static org.junit.Assert.*;

/** Only loaded in a bridgeContract test APK. The host controls an isolated HTTPS fixture. */
public class BridgeContractTest {
    @Test public void roundTripAndRevoke() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        Bundle args = InstrumentationRegistry.getArguments();
        byte[] certificate = Base64.getDecoder().decode(args.getString("fixtureCertificate"));
        SpeechConfiguration config = new SpeechConfiguration(context) {
            @Override public String getBaseUrl() { return "https://127.0.0.1:44319/"; }
        };
        BackendClient client = new BackendClient(config);
        BackendConnectionManager manager = new BackendConnectionManager(client, config);
        File wav = File.createTempFile("synthetic", ".wav", context.getCacheDir());
        try {
            instrumentation.runOnMainSync(() -> manager.connect(certificate, args.getString("fixtureCode")));
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
            while (manager.getState().getValue().getConnecting() && System.nanoTime() < until) Thread.sleep(25);
            var state = manager.getState().getValue();
            assertTrue("Bridge state " + state.getIssue(), state.getConnected());
            // Exceed the fixture's HTTP keep-alive timeout over ADB. A closed
            // transport must not invalidate the still active paired session.
            Thread.sleep(7500);
            instrumentation.runOnMainSync(() -> manager.setForeground(true));
            byte[] audio = Arrays.copyOf(AudioRecorderKt.wavHeader(16000, 960000), 960044);
            // The fixture echoes this signal as a prompt. Silence is an invalid readback.
            for (int i = 45; i < audio.length; i += 2) audio[i] = (byte) (i % 64 < 32 ? 8 : -8);
            Files.write(wav.toPath(), audio);
            String reply = client.speechToTextMultipart(wav, "bn-IN", "saaras:v4", "transcribe")
                    .get(15, TimeUnit.SECONDS);
            String transcript = JsonParser.parseString(reply).getAsJsonObject().get("transcript").getAsString();
            assertEquals("সুপ্রভাত", transcript);
            byte[] prompt = client.textToSpeechBulbul(transcript, "bn-IN", "priya", 1.0, "wav", 15000)
                    .get(15, TimeUnit.SECONDS);
            assertArrayEquals(audio, prompt);
            assertTrue("Foreground check lost authorization", manager.getState().getValue().getConnected());
        } finally {
            // Instrumentation terminates the process as soon as the method returns.
            // Local disconnection alone does not show that DELETE reached the server.
            var finished = new CountDownLatch(1);
            instrumentation.runOnMainSync(() -> {
                var revoke = manager.unpair();
                if (revoke == null) finished.countDown();
                else revoke.invokeOnCompletion(error -> {
                    finished.countDown();
                    return Unit.INSTANCE;
                });
            });
            assertTrue(wav.delete());
            assertTrue("Unpair request did not finish", finished.await(18, TimeUnit.SECONDS));
        }
        assertFalse(manager.getState().getValue().getConnected());
        assertFalse(manager.getState().getValue().getPaired());
    }

    @Test public void providerAfterUnpairAndRestart() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("android", new SpeechConfiguration(context).getRecognitionProvider());
    }
}
