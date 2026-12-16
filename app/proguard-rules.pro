# Keep JavascriptInterface methods for WebView bridge
-keepclassmembers class online.cuongcody.dualsubtv.MainActivity$TvJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
