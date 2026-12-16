# JNI and serializable schemas are covered by the runtimes' consumer rules.
# Preserve Retrofit's generic interfaces after full-mode shrinking.
-keepattributes Signature,InnerClasses,EnclosingMethod
-keep interface com.autokeyboard.engine.Api { *; }
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.autokeyboard.app.ClipExpiry { public <init>(...); }
