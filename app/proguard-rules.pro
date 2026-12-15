
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

-keepattributes Signature, InnerClasses, EnclosingMethod, AnnotationDefault, *Annotation*

-keep class com.kyant.taglib.** { *; }

-keep class org.jaudiotagger.tag.** { *; }
-dontwarn org.jaudiotagger.**

-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.sound.sampled.**
-dontwarn javax.swing.filechooser.FileFilter
-dontwarn javax.lang.model.**

-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class androidx.media3.exoplayer.ffmpeg.** { *; }

-keep class androidx.media3.decoder.midi.** { *; }
-keep class com.jsyn.** { *; }
-keep class com.softsynth.** { *; }
-dontwarn com.jsyn.**
-dontwarn com.softsynth.**

-keepclassmembers class com.lostf1sh.pixelplayeross.data.model.** { *; }

-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

-keep class com.lostf1sh.pixelplayeross.data.preferences.PreferenceBackupEntry { *; }
-keep class com.lostf1sh.pixelplayeross.data.backup.model.** { *; }
-keep class com.lostf1sh.pixelplayeross.data.backup.module.** { *; }
-keep class com.lostf1sh.pixelplayeross.data.database.FavoritesEntity { *; }
-keep class com.lostf1sh.pixelplayeross.data.database.SongEngagementEntity { *; }
-keep class com.lostf1sh.pixelplayeross.data.database.LyricsEntity { *; }
-keep class com.lostf1sh.pixelplayeross.data.database.SearchHistoryEntity { *; }
-keep class com.lostf1sh.pixelplayeross.data.database.TransitionRuleEntity { *; }
-keep class com.lostf1sh.pixelplayeross.data.database.AudioBookmarkEntity { *; }

# youtubedl-android reads GitHub's release feed and yt-dlp's output through Jackson, and unpacks
# Python and FFmpeg with commons-compress, which refers to codecs the app doesn't ship.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.databind.ObjectMapper { *; }
-keepnames class com.fasterxml.jackson.** { *; }
-keepclassmembers class * { @com.fasterxml.jackson.annotation.* *; }
-keep class org.apache.commons.compress.archivers.zip.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.commons.compress.**
-dontwarn java.beans.**

-keep class io.ktor.server.engine.** { *; }
-keep class io.ktor.server.cio.** { *; }
-dontwarn io.ktor.**
-dontwarn kotlinx.coroutines.**
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn reactor.blockhound.**

-keep class com.atilika.kuromoji.** { *; }
-keepnames class com.atilika.kuromoji.** { *; }
-dontwarn com.atilika.kuromoji.**

-keep class net.sourceforge.pinyin4j.** { *; }
-keepclassmembers class net.sourceforge.pinyin4j.** { *; }
-dontwarn net.sourceforge.pinyin4j.**

-keep class * extends androidx.glance.appwidget.action.ActionCallback { <init>(); }

-assumenosideeffects class timber.log.Timber {
    public static void v(...);
    public static void d(...);
    public static void i(...);
    public static timber.log.Timber$Tree tag(java.lang.String);
}
-assumenosideeffects class timber.log.Timber$Tree {
    public void v(...);
    public void d(...);
    public void i(...);
}
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
