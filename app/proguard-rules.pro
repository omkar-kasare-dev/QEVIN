# Readable crash reports
-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*

# Firestore builds these classes by field name
-keep class com.example.qevin.data.remote.model.** { *; }

# WebRTC is called from native code
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Tink
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}
-dontwarn com.google.errorprone.annotations.**