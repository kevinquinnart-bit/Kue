# v2026.12.29
# What the build's optimiser leaves as it is. It takes out the parts of the libraries that KueSounds never uses and shortens the
# way through the rest, so the app opens sooner and is a smaller download. Names stay, so that a report can be read.
-dontobfuscate
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# KueSounds's own code: what is kept on the phone is written and read by the names in it.
-keep class art.kquinn.kuesounds.** { *; }
-keep class com.google.gson.** { *; }
-keepclassmembers,allowobfuscation class * { @com.google.gson.annotations.SerializedName <fields>; }

# Details written in music files: each kind of tag is found by its letters.
-keep class org.jaudiotagger.** { *; }

# Dropbox, and driving the Spotify app: what they send and are sent is read by name.
-keep class com.dropbox.core.** { *; }
-keep class com.spotify.** { *; }
-keep class com.fasterxml.jackson.** { *; }

# Parts of other systems that the libraries only mention.
-dontwarn **

# What is made by its name alone is made with an empty constructor: Android's own job keeper does so with its list and
# its workers.
-keepclassmembers class * {
    <init>();
}
