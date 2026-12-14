# MapLibre Native Rules
-keep class org.maplibre.android.** { *; }
-dontwarn org.maplibre.android.**

# Kotlinx Serialization Rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
    @kotlinx.serialization.SerialName <fields>;
}
-keepclassmembers class *$$serializer {
    *** INSTANCE;
}
-keepclassmembers class * {
    *** Companion;
}

# Supabase Rules
-keep class io.github.jan.supabase.** { *; }
-dontwarn io.github.jan.supabase.**

# Ktor Client Rules
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
