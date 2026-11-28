# Project-specific ProGuard / R8 rules for AuraNav TTS

# Preserve line numbers for crash stack traces
-keepattributes SourceFile,LineNumberTable

# Retrofit & OkHttp
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn okio.**
-dontwarn javax.annotation.**

# Moshi reflective JSON models (Cloud TTS DTOs & app models)
-keep class com.example.tts.CloudTts** { *; }
-keep class com.example.model.** { *; }

# Room database & entities
-keep class com.example.data.cache.** { *; }
