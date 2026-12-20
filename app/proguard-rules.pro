# PhotoClean (포토클린) ProGuard / R8 rules
# Google Play Billing
-keep class com.android.vending.billing.** { *; }
-dontwarn com.android.vending.billing.**

# Kotlin coroutines
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# Keep enum names used by SessionStore snapshots / preference keys
-keepclassmembers enum com.photoclean.app.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
