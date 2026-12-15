# XbBridge is reached from JavaScript via @JavascriptInterface. Keep its
# public methods (the VM looks them up by name at runtime).
-keepclassmembers class com.six0k.space.XbBridge {
    @android.webkit.JavascriptInterface <methods>;
}
