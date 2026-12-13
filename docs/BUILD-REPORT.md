# 构建与验证报告

## 构建信息

- 版本：1.0.0（versionCode 1）
- 包名：`com.personalcircle.offline`
- 最低系统：Android 8.0 / API 26
- 目标系统：API 34
- 构建：JDK 17、Android Gradle Plugin 8.2.2、Gradle 8.2.1
- 构建命令：`./gradlew testDebugUnitTest lintDebug assembleRelease`

## 自动化验证

- 9 项测试全部通过。
- 链接测试：HTTP(S)、`www`、自定义 App Scheme、SQL LIKE 通配符转义。
- 安全测试：拒绝绝对路径、路径穿越和异常扩展名。
- 存档往返：动态、附件、评论、链接、地点、收藏状态导出后删除，再导入恢复并逐项核对。
- 检索测试：评论、附件文件名、链接、文档分类及收藏筛选。
- 合并导入：保留已有数据并追加存档动态。
- 界面启动：主界面和发布页 Robolectric 启动测试通过。
- Android Lint：通过，0 个错误；保留国际化、依赖升级提示等非阻断警告。

## APK 验证

- 使用独立 RSA 3072 位本地发布证书签名。
- APK Signature Scheme v2、v3 验证通过。
- `aapt dump permissions` 未显示 `android.permission.INTERNET`，也未显示存储、定位、通讯录、麦克风或相机权限。
- 仅含 AndroidX 自动添加的应用内 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`，该权限不是系统敏感权限。
- 签名钥匙和密码不进入源码仓库或交付包。

## 验证边界

构建环境没有连接 Android 真机或模拟器，因此未进行真实设备上的相机兼容、各音乐平台跳转、不同厂商系统文件选择器和大文件压力验收。音乐链接能否回到原 App，取决于原 App 提供的链接及其关联策略。
