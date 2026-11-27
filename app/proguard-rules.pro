# ML Kit builds its components from manifest-listed registrars via reflection (getDeclaredConstructor().newInstance()).
# firebase-components ships "-keep class * implements ComponentRegistrar" without members; R8 full mode (AGP 9 default)
# then strips the no-arg constructor and BarcodeScanning.getClient() crashes with an NPE in release builds.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
