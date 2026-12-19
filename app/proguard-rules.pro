# Keep Parcelable models & Creators
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keep class com.manujayaraj.vibeflux.models.** { *; }

# Keep Media3 / ExoPlayer & MediaSession callbacks
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep Android AudioFX classes used via ExoPlayer audioSessionId
-keep class android.media.audiofx.** { *; }

# Keep OkHttp & Okio
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**

# Keep org.json
-keep class org.json.** { *; }

# Keep Kotlin Metadata & @Keep annotations
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class kotlin.Metadata { *; }
