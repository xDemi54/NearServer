# NanoHTTPD uses reflection on some response internals — keep it intact.
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**

# ZXing
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep model classes serialized to/from the web layer.
-keep class com.nearserver.app.core.model.** { *; }
