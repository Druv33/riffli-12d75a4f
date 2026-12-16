# Keep Capacitor plugins and @PluginMethod methods intact in release AAB builds
-keep class app.riffli.RiffPlugin { *; }
-keep class app.riffli.PlayBillingPlugin { *; }
-keepclassmembers class * extends com.getcapacitor.Plugin {
    @com.getcapacitor.PluginMethod <methods>;
}

# Keep Google Play Billing Library classes
-keep class com.android.billingclient.** { *; }
-keep class com.android.vending.billing.** { *; }

-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.Library { *; }
# JNA's desktop-only Native.AWT methods are never used by Vosk on Android.
-dontwarn java.awt.Component
-dontwarn java.awt.GraphicsEnvironment
-dontwarn java.awt.HeadlessException
-dontwarn java.awt.Window
