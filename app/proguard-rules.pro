# Keep rules for AGP 9.1.1 R8 full mode (strictFullModeForKeepRules = true)

# Preserve RoomDatabase no-arg constructors used internally by WorkManager (WorkDatabase_Impl)
-keep class * extends androidx.room.RoomDatabase {
    void <init>();
}

# Preserve WorkManager ListenableWorker constructors invoked via reflection
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Manifest entry points are preserved by AGP aapt_rules.txt; explicitly keep only
# reflection-instantiated constructors so R8 can still inline and shrink internal helpers.
-keep class com.example.worker.DailyWallpaperWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.example.data.ApkStreamProvider {
    public <init>();
}

# Keep source file and line numbers for readable stack traces
-keepattributes SourceFile,LineNumberTable

# OkHttp / Okio optional annotation warnings
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
