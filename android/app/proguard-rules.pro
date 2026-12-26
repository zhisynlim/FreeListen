# FreeListen ProGuard / R8 规则（release 与启用压缩的 debug 共用）

# 保留行号与注解信息，便于定位线上/测试问题；构建时仍会压缩类名
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Room：@Database 实现类由 Room 通过反射按类名加载，数据库模块体量很小，整包保留最稳妥
-keep class com.freelist.database.** { *; }

# Hilt / Dagger、Media3、OkHttp、Coil 等官方库均自带 consumer 规则，无需额外保留


# --- ShunSources JS 插件宿主（Rhino + jsoup）---
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn java.awt.**
-dontwarn javax.swing.**
-dontwarn java.beans.**
-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**
