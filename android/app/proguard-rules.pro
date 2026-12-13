# Keep Capacitor plugins and @PluginMethod methods intact in release AAB builds
-keep class app.riffli.RiffPlugin { *; }
-keep class app.riffli.PlayBillingPlugin { *; }
-keepclassmembers class * extends com.getcapacitor.Plugin {
    @com.getcapacitor.PluginMethod <methods>;
}

# Keep Google Play Billing Library classes
-keep class com.android.billingclient.** { *; }
-keep class com.android.vending.billing.** { *; }
