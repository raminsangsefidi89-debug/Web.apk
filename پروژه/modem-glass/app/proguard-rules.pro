# --- Modem Glass ---
-keep class com.ramin.modemglass.data.DeviceWatchWorker { *; }
-keep class com.ramin.modemglass.data.RouterTileService { *; }
-keep class com.ramin.modemglass.MainActivity { *; }

# --- OkHttp / Okio ---
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# --- ZXing ---
-dontwarn com.google.zxing.**

# --- Kotlin coroutines ---
-dontwarn kotlinx.coroutines.**

# --- JSch (SSH) — پیاده‌سازی‌ها با نام کلاس انتخاب می‌شوند ---
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn org.apache.logging.log4j.**
-dontwarn com.kohlschutter.**
-dontwarn net.java.dev.jna.**
