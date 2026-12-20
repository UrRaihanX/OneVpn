# ---- OpenVPN engine (ics-openvpn). Profiles are Java-serialized, JNI and
# ---- class-name lookups are used, so it must not be shrunk or renamed.
-keep class de.blinkt.openvpn.** { *; }
-dontwarn de.blinkt.openvpn.**
-dontwarn org.spongycastle.**

# ---- WireGuard GoBackend (JNI bound native methods, Config/Peer/Key models).
-keep class com.wireguard.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-dontwarn com.wireguard.**
-dontwarn javax.annotation.**

# ---- OkHttp / Okio
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*

# ---- kotlinx.serialization
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.urraihanx.onevpn.**$$serializer { *; }
-keepclassmembers class com.urraihanx.onevpn.** {
    *** Companion;
}
-keepclasseswithmembers class com.urraihanx.onevpn.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ---- App entry points referenced from the manifest
-keep class com.urraihanx.onevpn.OneVpnApp { *; }
-keep class com.urraihanx.onevpn.vpn.StatusService { *; }
-keep class com.urraihanx.onevpn.vpn.KillSwitchService { *; }
-keep class com.urraihanx.onevpn.system.BootCompletedReceiver { *; }
-keep class com.urraihanx.onevpn.system.OneVpnTileService { *; }
