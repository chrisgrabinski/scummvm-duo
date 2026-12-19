-dontobfuscate

# ScummVM Duo: methods only the native side calls (JNI::create looks them up and
# aborts when one is missing)
-keepclassmembers class org.scummvm.scummvm.ScummVM {
    *** duoMenu*(...);
    *** duoInterface*(...);
}
-keepclassmembers class * extends org.scummvm.scummvm.ScummVM {
    *** duoMenu*(...);
    *** duoInterface*(...);
}
