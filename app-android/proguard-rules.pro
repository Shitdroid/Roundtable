# Keep wire DTOs and persisted snapshots that kotlinx.serialization reads and writes.
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature
-keep class com.shitdroid.roundtable.protocol.** { *; }
-keep class com.shitdroid.roundtable.server.*Snapshot { *; }

# Ktor and coroutines may mention optional desktop or JDK classes that are not on Android.
-dontwarn org.slf4j.**
-dontwarn kotlinx.coroutines.debug.**
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
