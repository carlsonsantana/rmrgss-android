# R8 rules for :app:unusedCode (ADR 0050). R8 only reports here: the APK is
# built without it. What isn't reachable from a -keep rule is unused code.
-dontobfuscate
-dontoptimize
-keepattributes *

# Entry points: what Android starts by name (AndroidManifest.xml).
-keep class br.com.carlsonsantana.gamedev.rmrgss.GameActivity { <init>(); }
-keep class br.com.carlsonsantana.gamedev.rmrgss.AboutActivity { <init>(); }

# Annotated code is used by whoever reads the annotation. Source-only
# annotations (@Override, @SuppressWarnings) aren't in the class files,
# so they don't count.
-keep @** class *
-keepclassmembers class * { @** *; }

# The compiler adds valueOf to every enum, used or not: it can't be removed.
-keepclassmembers enum * { public static ** valueOf(java.lang.String); }
