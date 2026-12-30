# R8 rules for this app, written from what the code actually does - not copied from a template.
#
# What was looked for before a rule was written, at 2e4eedc5:
#  - Reflection: no Class.forName, no newInstance, no getDeclared* anywhere under app/src/main/java. The one
#    "newInstance" hit is ImageReader.newInstance, which is a platform factory and not reflection.
#  - Serialisation: no Gson, no Moshi, no kotlinx.serialization. Every stored document is read and written with
#    org.json by hand, so no field name is resolved by reflection and no class has to keep its members.
#  - Names read from a document: step fallbacks, effects and statuses are matched with `when` over strings, not
#    with Class.forName or valueOf over a class name, so nothing has to keep a name to stay readable.
#  - Manifest components (application, activities, services, provider) are instantiated by the system from the
#    manifest. AGP generates keep rules for those itself; they are listed here anyway, because the accessibility
#    service being stripped is the one failure that would look like the app not working at all.

# Readable crash reports: the app writes its own crash text, and a stack trace without line numbers is a class
# name and a guess.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# The components Android instantiates by name from the manifest.
-keep class com.fishbot.FishApp { *; }
-keep class com.fishbot.ui.LauncherActivity { *; }
-keep class com.fishbot.ui.HomeActivity { *; }
-keep class com.fishbot.ui.GalleryActivity { *; }
-keep class com.fishbot.ui.CrashActivity { *; }
-keep class com.fishbot.capture.FishAccessibilityService { *; }
-keep class com.fishbot.capture.CaptureService { *; }
-keep class com.fishbot.record.LedgerProvider { *; }

# Views and services named in the manifest or inflated from XML are constructed by the platform.
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Kotlin metadata is read by nothing at runtime here, and keeping it costs size for no behaviour.
-dontwarn kotlin.Metadata

# No @Keep rules: androidx.annotation is not a dependency of this project and nothing in the tree carries the
# annotation, so a rule that targets it protects nothing - it only reads as protection. The classes that must
# survive R8 are named explicitly above, which is the rule this file follows: something names them, not an
# annotation nothing carries. A class that needs to survive later gets a -keep line with its own name here.
