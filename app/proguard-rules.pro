# Retrofit 2 rules
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault
-dontwarn retrofit2.**

# Moshi rules
-keep class com.squareup.moshi.** { *; }
-keep interface com.squareup.moshi.** { *; }
-dontwarn com.squareup.moshi.**

# SLF4J (often pulled in by junrar or other libs)
-dontwarn org.slf4j.**

# Keeping model classes for Moshi (update package as needed if models move)
-keepclassmembers class ** {
    @com.squareup.moshi.Json *;
}
