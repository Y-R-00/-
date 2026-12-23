# ==============================================================================
# 𝐆𝑳𝐎𝐂𝐊 𝐘𝐎𝐔𝐒𝐈𝐕𝐀𝐑 — ProGuard / R8 Release Optimization Rules
# ==============================================================================

# Preserve stack trace line numbers & source file names for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve annotations, signatures, generics, and Kotlin metadata for reflection
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault
-keep class kotlin.Metadata { *; }

# Keep AndroidX / Project @Keep annotations and all data models
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keep class com.example.data.model.** { *; }
-keepclassmembers class com.example.data.model.** { *; }

# ------------------------------------------------------------------------------
# Firebase (Core, Auth, Firestore, App Check, AI Logic / Generative AI)
# ------------------------------------------------------------------------------
# Firebase & Play Services AARs bundle their own consumer ProGuard rules; keep
# Firestore serialization annotations & Credential Manager reflection targets.
-dontwarn com.google.firebase.**
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
    @com.google.firebase.firestore.DocumentId <fields>;
    @com.google.firebase.firestore.ServerTimestamp <fields>;
    @com.google.firebase.firestore.Exclude *;
}
-dontwarn com.google.android.gms.**

# Google Play Integrity / reCAPTCHA / Credential Manager / Google ID
-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**
-dontwarn com.google.android.recaptcha.**

# ------------------------------------------------------------------------------
# Room Database & SQLite
# ------------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.example.data.local.** { *; }
-dontwarn androidx.room.paging.**

# ------------------------------------------------------------------------------
# DataStore Preferences & Protobuf Lite
# ------------------------------------------------------------------------------
-keep class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite { *; }
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}
-dontwarn androidx.datastore.**

# ------------------------------------------------------------------------------
# OkHttp, Retrofit, Okio & Moshi
# ------------------------------------------------------------------------------
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

-keepattributes Signature,RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**
-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation interface <1>

-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep class com.squareup.moshi.** { *; }
-dontwarn com.squareup.moshi.**

# ------------------------------------------------------------------------------
# Kotlinx Coroutines & Kotlinx Serialization (safe guards)
# ------------------------------------------------------------------------------
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-dontwarn kotlinx.serialization.**

# ------------------------------------------------------------------------------
# Jetpack Compose & Coil Image Loading
# ------------------------------------------------------------------------------
-dontwarn androidx.compose.**
-dontwarn coil.**
-keep class coil.util.** { *; }

# Keep Parcelable & Serializable implementations
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}
