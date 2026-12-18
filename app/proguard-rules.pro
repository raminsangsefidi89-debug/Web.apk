# Arena Web — ProGuard / R8
# فقط نگه‌داشتن اجزای ضروری؛ بقیه shrink می‌شود تا APK کوچک بماند.

-keep class com.ramin.arenaweb.MainActivity { *; }
-keep class com.ramin.arenaweb.RaminSplashView { *; }
-keep class com.ramin.arenaweb.ArenaWebApp { *; }
-keep class com.ramin.arenaweb.PreconnectHelper { *; }

# WebView / JS interface (اگر در آینده اضافه شد)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# انیمیشن و Canvas
-keep class android.view.View { *; }
