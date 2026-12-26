[1mdiff --git a/settings.gradle.kts b/settings.gradle.kts[m
[1mindex f77cb5b..66c744b 100644[m
[1m--- a/settings.gradle.kts[m
[1m+++ b/settings.gradle.kts[m
[36m@@ -17,6 +17,7 @@[m [mdependencyResolutionManagement {[m
     repositories {[m
         google()[m
         mavenCentral()[m
[32m+[m[32m        maven { url = uri("https://jitpack.io") }[m
     }[m
 }[m
 [m
