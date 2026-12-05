# Media3 y Compose traen sus propias reglas. Nada extra por ahora.

# NewPipe Extractor (vivos de YouTube): Rhino se carga por reflexión
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
# Clases de Java de escritorio que Rhino referencia pero en Android no se usan
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
