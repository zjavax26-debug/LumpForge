# TinySoundFont calls these native methods by their generated JNI symbols.
# Preserve both the declaring class name and the native member names.
-keep class com.lumpforge.addon.tinysoundfont.TinySoundFontPlayer {
    *;
}

-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
