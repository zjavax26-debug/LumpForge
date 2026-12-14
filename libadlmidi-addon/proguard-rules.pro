# JNI method names are part of the native symbol names and must remain unchanged.
-keep class com.lumpforge.addon.libadlmidi.LibAdlMidiPlayer { *; }
-keep class com.lumpforge.addon.libadlmidi.LibAdlMidiEngineService { *; }
-keep class com.lumpforge.addon.libadlmidi.EngineWakeActivity { *; }

-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
