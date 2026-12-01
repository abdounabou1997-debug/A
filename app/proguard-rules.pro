# Sarah release (R8) rules. Library consumer rules (Firebase, Room, Retrofit, Moshi codegen,
# kotlinx.serialization, ML Kit, CameraX, WorkManager) are applied automatically; only app-specific
# reflection needs rules here.

-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod

# Firestore maps documents to these classes by reflection (toObject / set), so their names,
# fields and no-arg constructors must survive shrinking and renaming.
-keep class com.example.data.cloud.Cloud*Doc { *; }

# Reflection-based Moshi fallback (KotlinJsonAdapterFactory in GitHubService) reads Kotlin metadata.
-keep class kotlin.Metadata { *; }

# Keep readable stack traces (map them back with mapping.txt, uploaded by CI).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
