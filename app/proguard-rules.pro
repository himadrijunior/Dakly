# Dakly ProGuard rules
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*

# kotlinx.serialization
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class cfd.invokeil.mail.**$$serializer { *; }
-keepclassmembers class cfd.invokeil.mail.** { *** Companion; }
-keepclasseswithmembers class cfd.invokeil.mail.** { kotlinx.serialization.KSerializer serializer(...); }

# Tink
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
