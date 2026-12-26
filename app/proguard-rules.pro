# Retrofit inspects the generic signature of suspend functions at runtime.
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keep interface in.saath.voice.data.remote.SpeechApi { *; }

# Diagnostic counters and log messages are only consumed by development builds.
-assumenosideeffects class in.saath.voice.diagnostics.DevelopmentDiagnostics {
    public static void record(...);
}
