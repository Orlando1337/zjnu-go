# ==================== zjnu-go R8 / ProGuard 规则 ====================

# 保留行号与源文件信息，便于排查 Release 崩溃栈
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization 生成的序列化器与注解元数据
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class edu.zjnu.campus.**$$serializer { *; }
-keepclassmembers class edu.zjnu.campus.** {
    *** Companion;
}
-keepclasseswithmembers class edu.zjnu.campus.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class edu.zjnu.campus.** { *; }

# 保留业务 DTO 模型字段，避免反射/序列化边界问题
-keep class edu.zjnu.campus.data.model.** { *; }
-keep class edu.zjnu.campus.core.StoredCookie { *; }

# OkHttp / Okio 可选平台依赖告警抑制
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

# Jsoup 安全规则
-dontwarn org.jsoup.**
-keep class org.jsoup.nodes.** { *; }

# WorkManager / Room (R8 full mode 下 Room 仅保留类名未保留无参构造，会导致 WorkDatabase_Impl.<init> 缺失闪退)
-keep class * extends androidx.room.RoomDatabase {
    public <init>();
}
-keep class androidx.work.impl.WorkDatabase_Impl {
    public <init>();
}

# WorkManager Worker 构造函数保留
-keep class edu.zjnu.campus.worker.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
