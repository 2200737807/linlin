# 保留应用自身全部代码：Activity / ViewHolder / 数据模型按名字与布局 ID 关联，混淆会导致找不到
-keep class com.huinian.ideacapture.** { *; }

# 保留数据模型（反射/序列化用）
-keep class com.huinian.ideacapture.data.** { *; }
