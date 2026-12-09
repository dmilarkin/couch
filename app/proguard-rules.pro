# Couch release build: shrink and optimize, but keep every name as it is, so stack traces in
# problem reports stay readable.
-dontobfuscate

# Couch's own code is small; keep all of it as written. Some of it is reached by name
# (the manifest, Room's generated database, enum names sent to the phone).
-keep class app.couch.tv.** { *; }

# The phone remote's web server.
-keep class fi.iki.elonen.** { *; }

# Optional pieces that libraries mention but Couch doesn't use.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn kotlinx.coroutines.debug.**
-dontwarn java.lang.management.**
-ignorewarnings
