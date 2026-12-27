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
