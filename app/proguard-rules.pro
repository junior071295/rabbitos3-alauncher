# Keep LiteRT-LM JNI native bridge classes intact under R8
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
