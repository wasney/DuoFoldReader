# Add project specific ProGuard rules here.
# By default, release builds keep minification disabled (isMinifyEnabled = false).
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @kotlinx.serialization.Serializable *;
}
