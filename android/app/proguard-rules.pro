# Keep line numbers & source filenames for readable crash stack traces
-keepattributes SourceFile,LineNumberTable

# OkHttp optional platform/TLS providers not present on Android
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
