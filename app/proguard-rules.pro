# Motus Player v2.1.1 — R8 / ProGuard keep rules

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-keep class kotlin.Metadata { *; }

# Entry points & DI
-keep class com.motusplayer.v2.MotusApplication { *; }
-keep class com.motusplayer.v2.MainActivity { *; }
-keep class com.motusplayer.core.player.MotusPlaybackService { *; }
-keep class com.motusplayer.core.player.SystemMediaPlayerEngine { *; }
-keep class com.motusplayer.ui.**ViewModel { *; }

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.motusplayer.library.db.** { *; }

# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }

# libmpv JNI callbacks (libplayer.so)
-keep class is.xyz.mpv.** { *; }
-keep interface is.xyz.mpv.** { *; }
-keep class com.motusplayer.engine.mpv.** { *; }

# Annotations / optional TLS warnings
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.google.errorprone.**
-dontwarn javax.annotation.**
