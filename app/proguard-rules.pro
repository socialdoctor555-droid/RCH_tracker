# --- RCH Register / ANM's Janani Release R8 Rules (AGP 9.4 Full Mode) ---

# 1. Form.kt -> fieldsOf(record: Any) reflects on declaredFields by exact Kotlin property name
#    when loading saved records for editing (PregnantWomanEntity, AncVisitEntity, PncVisitEntity, HbncVisitEntity).
-keep @androidx.room.Entity class org.rch.register.data.db.** {
    <fields>;
}

# 2. Preserve enum names and values()/valueOf() for Room enum converters, SQL literals
#    ('DELIVERED_PNC_HBNC', 'PENDING'), BackupManager JSON, Form.kt options()/pick(), and Kpi.valueOf().
-keep enum org.rch.register.** { *; }

# 3. Room instantiates generated RoomDatabase_Impl subclasses reflectively (AGP 9 strictFullMode requires explicit <init>).
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}

# 4. SQLCipher native JNI entry points invoked from libsqlcipher.so.
-keep class net.zetetic.database.** { *; }

# 5. Keep line numbers so mapping.txt can deobfuscate any local ADB stack trace cleanly.
-keepattributes LineNumberTable

# 6. Keep WorkManager ListenableWorker subclasses instantiated reflectively (Phase 3+ sync workers).
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
