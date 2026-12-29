# Project-specific R8 rules. kotlinx.serialization, Hilt and Room ship consumer rules.

# ML Kit discovers its components from class names in manifest <meta-data>
# (MlKitComponentDiscoveryService) and instantiates them reflectively. R8 full mode does not treat
# those strings as references and strips the no-arg constructors, so BarcodeScanning.getClient()
# crashed with a NullPointerException in release builds when the Scan code tab opened.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
