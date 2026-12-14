# Keep the Kotlin/JVM bridge package used by FluidSynth KMP intact.
# Its public/native entry points may be resolved from the packaged native runtime.
-keep class dev.kotlinds.fluidsynthkmp.** { *; }

# Preserve JNI method and declaring-class names for native implementations.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
