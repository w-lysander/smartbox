# 保留依赖库的混淆规则即可，本项目未使用反射
-keepattributes *Annotation*

# 端侧推理通过 JNI 按类名/方法名查找，不能混淆
-keep class com.smartwardrobe.app.data.LlamaNative { *; }
-keep interface com.smartwardrobe.app.data.TokenSink { *; }
