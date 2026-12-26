package in.saath.voice.interaction;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import in.saath.voice.R;
import androidx.annotation.NonNull;
import in.saath.voice.audio.AudioPlaybackManager;
import in.saath.voice.command.CommandType;
import in.saath.voice.command.CommandParser;
import in.saath.voice.command.InterpretedCommand;
import in.saath.voice.command.ResolutionResult;
import in.saath.voice.contact.Contact;
import in.saath.voice.contact.ContactRepository;
import in.saath.voice.permission.PermissionManager;
import in.saath.voice.speech.SpeechRecognizer;
import in.saath.voice.speech.SpeechResultListener;
import in.saath.voice.speech.SpeechSynthesisProvider;
import in.saath.voice.accessibility.WhatsAppNavigator;
import in.saath.voice.accessibility.WhatsAppNavigationFSM;
import in.saath.voice.conversation.ConfirmationParser;
import in.saath.voice.conversation.ConfirmationResult;
import in.saath.voice.config.SpeechConfiguration;
import in.saath.voice.diagnostics.DevelopmentDiagnostics;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class VoiceInteractionManager {
    private static volatile VoiceInteractionManager instance;
    private boolean active = false;
    private final Context context;
    private final SpeechRecognizer speechRecognizer;
    private final CommandParser commandParser;
    private final ContactRepository contactRepository;
    private final WhatsAppNavigator navigator;
    private final Handler handler;
    private final SpeechSynthesisProvider synthesisProvider;
    private AudioPlaybackManager playbackManager;
    private AudioPlaybackManager.PlaybackStateListener playbackListener;
    private InteractionCallback callback;
    private WhatsAppNavigationFSM navigationFSM;
    private Runnable timeoutTask;
    private Runnable confirmationTimeoutTask;
    private SpeechResultListener confirmationListener;
    private SpeechConfiguration getConfig() {
        return SpeechConfiguration.getInstance(context);
    }

    public enum ConversationState {
        IDLE, LISTENING_FOR_REQUEST, CONFIRMING, NAVIGATING, COMPLETED, CANCELLED, ERROR, CLARIFYING
    }

    public static interface InteractionCallback {
        void onListening();
        void onUnderstanding(String raw);
        void onIdentifyingContact(String contactName);
        void onPerformingAction();
        void onSuccess(String result);
        void onFailure(String error);
        void onCancelled();
    }

    private VoiceInteractionManager(Context context, SpeechRecognizer speechRecognizer,
                                    CommandParser commandParser, ContactRepository contactRepository,
                                    WhatsAppNavigator navigator, SpeechSynthesisProvider synthesisProvider) {
        this.context = context.getApplicationContext();
        this.speechRecognizer = speechRecognizer;
        this.commandParser = commandParser;
        this.contactRepository = contactRepository;
        this.navigator = navigator;
        this.synthesisProvider = synthesisProvider;
        this.handler = new Handler(Looper.getMainLooper());
        this.playbackManager = new AudioPlaybackManager(context);
        this.state = ConversationState.IDLE;
        this.pendingCommand = null;
        this.pendingConfirmationText = null;
        this.pendingContact = null;
        this.confirmationRetries = 0;
        this.conversationMemory = new HashMap<>();
        this.currentInterpretedCommand = null;
    }
    public static void resetInstance() {
        synchronized (VoiceInteractionManager.class) {
            instance = null;
        }
    }
    public static VoiceInteractionManager getInstance(Context context,
                                                        SpeechRecognizer speechRecognizer,
                                                        CommandParser commandParser,
                                                        ContactRepository contactRepository,
                                                        WhatsAppNavigator navigator, SpeechSynthesisProvider synthesisProvider) {
        if (instance == null) {
            synchronized (VoiceInteractionManager.class) {
                if (instance == null) {
                    instance = new VoiceInteractionManager(context, speechRecognizer,
                            commandParser, contactRepository, navigator, synthesisProvider);
                }
            }
        }
        return instance;
    }
    public void setCallback(InteractionCallback callback) {
        this.callback = callback;
    }
    public void setSynthesisProvider(SpeechSynthesisProvider synthesisProvider) {
        // Note: in current singleton pattern this is a no-op; callers should provide it at getInstance time.
    }
    public void setPlaybackStateListener(AudioPlaybackManager.PlaybackStateListener listener) {
        this.playbackListener = listener;
        if (playbackManager != null) {
            playbackManager.setListener(listener);
        }
    }
    private void speak(String text) {
        if (synthesisProvider == null || text == null || text.isEmpty()) {
            return;
        }
        if (playbackListener != null && playbackManager != null) {
            synthesisProvider.synthesize(text, new SpeechResultListener() {
                @Override public void onResult(String result) {
                    playbackManager.play(result);
                    if (speechRecognizer != null) {
                        speechRecognizer.stop();
                    }
                }
                @Override public void onError(String error) {
                    playbackManager.stop();
                    if (callback != null) {
                        callback.onFailure(error != null ? error : "Speech synthesis failed");
                    }
                }
            });
            return;
        }
        synthesisProvider.synthesize(text, new SpeechResultListener() {
            @Override public void onResult(String result) {}
            @Override public void onError(String error) {}
        });
    }
    private String generateConfirmation(InterpretedCommand cmd, Contact match) {
        String name = match != null ? match.getSpokenName() : "";
        int resId;
        if (cmd.getAction() == CommandType.OPEN_CHAT) {
            resId = R.string.str_confirmation_open_chat;
        } else if (cmd.getAction() == CommandType.FIND) {
            resId = R.string.str_confirmation_find;
        } else {
            resId = R.string.str_confirmation_default;
        }
        return context.getString(resId, name);
    }

    private String generateClarificationQuestion(InterpretedCommand cmd) {
        String field = determineMissingField(cmd);
        if (field == null) {
            return "I need a bit more information. Please try again.";
        }
        String lang = cmd.getLanguageHint() != null ? cmd.getLanguageHint() : "en";
        String template = getConfig().getClarificationTemplate(field, lang);
        if (template == null || template.isEmpty()) {
            template = "Please provide " + field + ".";
        }
        return template;
    }

    private String determineMissingField(InterpretedCommand cmd) {
        CommandType action = cmd.getAction();
        if (action == CommandType.UNKNOWN || action == CommandType.CANCEL) {
            return null;
        }
        if (action == CommandType.FIND || action == CommandType.OPEN_CHAT) {
            if (cmd.getContactName() == null || cmd.getContactName().isEmpty()) {
                return "recipient";
            }
        } else if (action == CommandType.CALL) {
            if (cmd.getContactName() == null || cmd.getContactName().isEmpty()) {
                return "recipient";
            }
            // generic call without voice/video specifier is already CALL; missing method if user didn't specify
            // but we treat it as CALL; missing recipient is enough
        } else if (action == CommandType.VOICE_CALL || action == CommandType.VIDEO_CALL) {
            if (cmd.getContactName() == null || cmd.getContactName().isEmpty()) {
                return "recipient";
            }
        }
        // If relationship is missing and we have a name, we might still need it for disambiguation, but for now only recipient
        if (cmd.getContactName() != null && !cmd.getContactName().isEmpty() && cmd.getRelationship() == null) {
            return "relationship";
        }
        return null;
    }

    public void start() {
        synchronized (this) {
            if (active) {
                if (callback != null) callback.onFailure("Another voice interaction is already active.");
                return;
            }
            active = true;
        }
        if (!PermissionManager.hasRecordAudio(context)) {
            if (callback != null) callback.onFailure("Microphone permission required.");
            synchronized (this) { active = false; }
            return;
        }
        interactionStart = System.currentTimeMillis();
        state = ConversationState.LISTENING_FOR_REQUEST;
        DevelopmentDiagnostics.logStateTransition("IDLE", "LISTENING_FOR_REQUEST", interactionStart);
        if (callback != null) callback.onListening();
        if (playbackListener != null && playbackManager != null) {
            playbackManager.setListener(playbackListener);
        }
        confirmationRetries = 0;
        confirmationTimeoutTask = null;
        if (speechRecognizer != null) {
            confirmationListener = new SpeechResultListener() {
                @Override public void onResult(String raw) {
                    if (callback != null) callback.onUnderstanding(raw);
                    if (state == ConversationState.LISTENING_FOR_REQUEST) {
                        handleInitialInput(raw);
                    } else if (state == ConversationState.CLARIFYING) {
                        handleClarificationInput(raw);
                    } else if (state == ConversationState.CONFIRMING) {
                        ConfirmationResult conf = ConfirmationParser.parse(raw, pendingCommand.getLanguageHint());
                        if (conf.getOutcome() == ConfirmationResult.Outcome.CONFIRMED) {
                            if (callback != null) callback.onPerformingAction();
                            navigationFSM = new WhatsAppNavigationFSM(navigator, pendingContact, handler, context);
                            navigationFSM.start();
                            state = ConversationState.NAVIGATING;
                            DevelopmentDiagnostics.logStateTransition("CONFIRMING", "NAVIGATING", System.currentTimeMillis());
                            if (speechRecognizer != null) {
                                speechRecognizer.stop();
                            }
                            timeoutTask = new Runnable() {
                                @Override public void run() {
                                    if (navigationFSM != null) {
                                        if (navigationFSM.getState() == WhatsAppNavigationFSM.NavigationState.COMPLETED) {
                                            if (callback != null) {
                                                callback.onSuccess(navigationFSM.getFeedback());
                                                speak(navigationFSM.getFeedback());
                                            }
                                        } else if (navigationFSM.getState() == WhatsAppNavigationFSM.NavigationState.CANCELLED ||
                                                navigationFSM.getState() == WhatsAppNavigationFSM.NavigationState.MANUAL_SELECTION) {
                                            if (callback != null) {
                                                callback.onFailure(navigationFSM.getFeedback());
                                                speak(navigationFSM.getFeedback());
                                            }
                                        }
                                        cleanup();
                                    }
                                }
                            };
                            handler.postDelayed(timeoutTask, getConfig().getWhatsAppTimeoutMs());
                        } else if (conf.getOutcome() == ConfirmationResult.Outcome.DENIED ||
                                conf.getOutcome() == ConfirmationResult.Outcome.CANCELLED) {
                            speak(context.getString(R.string.str_confirmation_denied));
                            state = ConversationState.CANCELLED;
                            cleanup();
                            if (callback != null) callback.onCancelled();
                        } else {
                            confirmationRetries++;
                            if (confirmationRetries < 2) {
                                speak(context.getString(R.string.str_confirmation_retry));
                                handler.removeCallbacks(confirmationTimeoutTask);
                                confirmationTimeoutTask = new Runnable() {
                                    @Override public void run() {
                                        if (state == ConversationState.CONFIRMING) {
                                            if (callback != null) callback.onFailure(context.getString(R.string.str_confirmation_timeout));
                                            state = ConversationState.ERROR;
                                            cleanup();
                                        }
                                    }
                                };
                                handler.postDelayed(confirmationTimeoutTask, getConfig().getConfirmationTimeoutMs());
                            } else {
                                speak("क्षमा करें, जवाब स्पष्ट नहीं था।");
                                state = ConversationState.ERROR;
                                cleanup();
                                if (callback != null) callback.onFailure("Confirmation unclear after multiple attempts.");
                            }
                        }
                    }
                }
                @Override public void onError(String error) {
                    if (state == ConversationState.LISTENING_FOR_REQUEST ||
                            state == ConversationState.CONFIRMING ||
                            state == ConversationState.NAVIGATING ||
                            state == ConversationState.CLARIFYING) {
                        if (callback != null) callback.onFailure(error);
                        state = ConversationState.ERROR;
                        cleanup();
                    }
                }
            };
            speechRecognizer.startListening(confirmationListener);
        }
    }

    private void handleInitialInput(String raw) {
        InterpretedCommand cmd = commandParser.parse(raw);
        if (cmd.getAction() == CommandType.CANCEL) {
            if (callback != null) callback.onCancelled();
            synchronized (VoiceInteractionManager.this) { active = false; }
            cleanup();
            return;
        }
        ResolutionResult res = commandParser.resolve(raw);
        if (res.needsClarification()) {
            currentInterpretedCommand = cmd;
            conversationMemory.clear();
            String question = generateClarificationQuestion(cmd);
            speak(question);
            state = ConversationState.CLARIFYING;
            DevelopmentDiagnostics.logStateTransition("LISTENING_FOR_REQUEST", "CLARIFYING", System.currentTimeMillis());
            return;
        }
        if (res.needsTeach() || res.needsUserSelection()) {
            if (callback != null) callback.onFailure(res.getStatusMessage());
            synchronized (VoiceInteractionManager.this) { active = false; }
            return;
        }
        List<Contact> matches = res.getMatches();
        Contact match = matches.isEmpty() ? null : matches.get(0);
        pendingCommand = cmd;
        pendingContact = match;
        pendingConfirmationText = generateConfirmation(cmd, match);
        state = ConversationState.CONFIRMING;
        DevelopmentDiagnostics.logStateTransition("LISTENING_FOR_REQUEST", "CONFIRMING", System.currentTimeMillis());
        askConfirmation(pendingConfirmationText);
        confirmationTimeoutTask = new Runnable() {
            @Override public void run() {
                if (state == ConversationState.CONFIRMING) {
                    if (callback != null) callback.onFailure(context.getString(R.string.str_confirmation_timeout));
                    state = ConversationState.ERROR;
                    cleanup();
                }
            }
        };
        handler.postDelayed(confirmationTimeoutTask, getConfig().getConfirmationTimeoutMs());
    }

    private void handleClarificationInput(String raw) {
        InterpretedCommand newCmd = commandParser.parse(raw);
        if (newCmd.getAction() == CommandType.CANCEL) {
            if (callback != null) callback.onCancelled();
            synchronized (VoiceInteractionManager.this) { active = false; }
            cleanup();
            return;
        }
        // Merge memory: if new command provides a name or relationship, update memory
        if (newCmd.getContactName() != null && !newCmd.getContactName().isEmpty()) {
            conversationMemory.put("recipient", newCmd.getContactName());
        }
        if (newCmd.getRelationship() != null && !newCmd.getRelationship().isEmpty()) {
            conversationMemory.put("relationship", newCmd.getRelationship());
        }
        // If action changed, update
        if (newCmd.getAction() != currentInterpretedCommand.getAction()) {
            currentInterpretedCommand = newCmd;
            conversationMemory.clear();
        } else {
            currentInterpretedCommand = mergeCommand(currentInterpretedCommand, newCmd);
        }
        ResolutionResult res = commandParser.resolve(raw);
        if (res.needsClarification()) {
            String question = generateClarificationQuestion(currentInterpretedCommand);
            speak(question);
            return;
        }
        if (res.needsTeach() || res.needsUserSelection()) {
            if (callback != null) callback.onFailure(res.getStatusMessage());
            synchronized (VoiceInteractionManager.this) { active = false; }
            return;
        }
        List<Contact> matches = res.getMatches();
        Contact match = matches.isEmpty() ? null : matches.get(0);
        pendingCommand = currentInterpretedCommand;
        pendingContact = match;
        pendingConfirmationText = generateConfirmation(currentInterpretedCommand, match);
        state = ConversationState.CONFIRMING;
        DevelopmentDiagnostics.logStateTransition("CLARIFYING", "CONFIRMING", System.currentTimeMillis());
        askConfirmation(pendingConfirmationText);
        confirmationTimeoutTask = new Runnable() {
            @Override public void run() {
                if (state == ConversationState.CONFIRMING) {
                    if (callback != null) callback.onFailure(context.getString(R.string.str_confirmation_timeout));
                    state = ConversationState.ERROR;
                    cleanup();
                }
            }
        };
        handler.postDelayed(confirmationTimeoutTask, getConfig().getConfirmationTimeoutMs());
    }

    private InterpretedCommand mergeCommand(InterpretedCommand base, InterpretedCommand update) {
        String name = update.getContactName() != null && !update.getContactName().isEmpty() ? update.getContactName() : base.getContactName();
        String rel = update.getRelationship() != null && !update.getRelationship().isEmpty() ? update.getRelationship() : base.getRelationship();
        String platform = update.getPlatform() != null ? update.getPlatform() : base.getPlatform();
        boolean negated = update.isNegated() ? update.isNegated() : base.isNegated();
        return new InterpretedCommand(base.getAction(), name, rel, negated, platform, update.getRawInput(), update.getLanguageHint());
    }

    private long interactionStart;
    public void stop() {
        long stopTime = System.currentTimeMillis();
        synchronized (this) {
            if (!active) return;
            active = false;
        }
        if (timeoutTask != null) {
            handler.removeCallbacks(timeoutTask);
            timeoutTask = null;
        }
        if (confirmationTimeoutTask != null) {
            handler.removeCallbacks(confirmationTimeoutTask);
            confirmationTimeoutTask = null;
        }
        if (navigationFSM != null) {
            navigationFSM.cancel();
        }
        if (callback != null) callback.onCancelled();
        if (playbackManager != null) {
            playbackManager.stop();
            playbackManager.release();
        }
        if (synthesisProvider != null) {
            synthesisProvider.stop();
        }
        if (speechRecognizer != null) {
            speechRecognizer.stop();
        }
        cleanup();
        state = ConversationState.CANCELLED;
        long duration = stopTime - interactionStart;
        DevelopmentDiagnostics.logE2E("VoiceInteraction", duration, true);
    }
    private void cleanup() {
        if (navigationFSM != null) {
            navigationFSM = null;
        }
        if (synthesisProvider != null) {
            synthesisProvider.stop();
        }
        if (speechRecognizer != null) {
            speechRecognizer.stop();
        }
    }

    private void askConfirmation(String text) {
        if (synthesisProvider == null || text == null || text.isEmpty()) {
            return;
        }
        if (playbackListener != null && playbackManager != null) {
            synthesisProvider.synthesize(text, new SpeechResultListener() {
                @Override public void onResult(String result) {
                    playbackManager.play(result);
                    if (speechRecognizer != null) {
                        speechRecognizer.stop();
                    }
                }
                @Override public void onError(String error) {
                    playbackManager.stop();
                    if (callback != null) {
                        callback.onFailure(error != null ? error : "Speech synthesis failed");
                    }
                }
            });
            return;
        }
        synthesisProvider.synthesize(text, new SpeechResultListener() {
            @Override public void onResult(String result) {}
            @Override public void onError(String error) {}
        });
    }
    private InterpretedCommand pendingCommand;
    private Contact pendingContact;
    private String pendingConfirmationText;
    private int confirmationRetries;
    private ConversationState state;
    private final int MAX_CONFIRMATION_RETRIES = 2;
    private Map<String, String> conversationMemory;
    private InterpretedCommand currentInterpretedCommand;
}
