# JNI entry points
-keep class com.vchess.app.engine.StockfishBridge { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.vchess.app.** { *** Companion; }
-keep,includedescriptorclasses class com.vchess.app.**$$serializer { *; }
-keepclasseswithmembers class com.vchess.app.** { kotlinx.serialization.KSerializer serializer(...); }
# Anthropic SDK / Jackson / OkHttp
-keep class com.anthropic.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn com.anthropic.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn java.beans.**
-dontwarn javax.annotation.**
-dontwarn kotlin.reflect.jvm.internal.**
# Optional dependencies of the Anthropic SDK (OpenTelemetry, JSON-schema generator) not used at runtime
-dontwarn com.google.auto.value.**
-dontwarn io.opentelemetry.**
-dontwarn com.github.victools.**
-dontwarn java.lang.reflect.AnnotatedType
-dontwarn java.lang.reflect.AnnotatedParameterizedType
-dontwarn com.google.auto.value.AutoValue
-dontwarn java.lang.reflect.AnnotatedParameterizedType
-dontwarn java.lang.reflect.AnnotatedType
