# Linphone: classes chamadas pela parte nativa (JNI) não podem ser removidas/renomeadas.
-keep class org.linphone.** { *; }
-dontwarn org.linphone.**
