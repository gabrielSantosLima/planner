# Keep kotlinx.serialization generated serializers if minification is enabled later.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class **$$serializer { *; }
