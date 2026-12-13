# 构建与验证报告

## 当前构建

- 版本：1.1.0（versionCode 2）
- 包名：`com.personalcircle.offline`
- 最低系统：Android 8.0 / API 26
- 目标与编译 SDK：API 34
- 构建：JDK 17、Android Gradle Plugin 8.2.2、Gradle 8.2.1
- 最终命令：`./gradlew testDebugUnitTest lintDebug assembleRelease --no-parallel`
- APK 大小：4,256,597 字节（约 4.26 MB）
- APK SHA-256：`2b2ca41cc51f95563455e2bfa8e263ac9c46b8c436e026118f37a7ca59e12fdd`

## 自动化验证

共 **21 项测试，0 失败、0 错误、0 跳过**：

- 链接测试：HTTP(S)、`www`、自定义 App Scheme、SQL LIKE 通配符转义。
- 安全测试：拒绝绝对路径、路径穿越和异常扩展名。
- 存档往返：动态、附件、评论、链接、地点、收藏状态导出后删除，再导入恢复并逐项核对。
- 检索测试：评论、附件文件名、链接、文档分类及收藏筛选。
- 合并导入：保留已有数据并追加存档动态。
- 界面启动：主界面、发布页和搜索设置页 Robolectric 启动测试通过。
- 权限边界：允许网络同步权限，拒绝存储、定位和相机等敏感权限。
- WebDAV：MockWebServer 验证 `PROPFIND`、`HEAD`、`MKCOL`、`PUT`、`GET`、Basic Auth、固定云端路径和错误脱敏。
- 首次同步：坚果云父目录不存在时的 409 按无云端存档处理。
- 同步决策：无云端、双方未变、仅本地变、仅云端变、双方冲突、空本地首次恢复及非空本地首次冲突。
- Android Lint：**0 个错误**；118 个非阻断警告，主要是中文硬编码、依赖升级提示、旧资源及样式建议。

## 真实坚果云验证

使用用户提供的临时测试凭据执行了独立 WebDAV 联机验证，凭据未写入源码、文档、APK 或 Git 提交：

- 根目录 `PROPFIND`：HTTP 207。
- 创建 `PersonalCircle/`：HTTP 201。
- 首次上传 `personal-circle.pca`：HTTP 201。
- 下载存档：HTTP 200，ETag 可用。
- 下载与上传内容 SHA-256 完全一致。
- 往返存档 SHA-256：`de470161f17904644ed236b65e8c492debe587405852c6443f379dc495541828`。
- 云端保留一个 245 字节、0 条动态、格式版本 1 的兼容测试存档。

首次验证还发现：父目录不存在时，坚果云对存档 `HEAD` 返回 409 而不是 404；客户端已适配并添加回归测试。

## APK 验证

- 使用与 1.0.0 相同的 RSA 3072 位本地发布证书，支持覆盖升级。
- 证书 SHA-256：`c9adbdbc1d4bcdbf37b8e65db6fb91e4da284f73cdc4d92da7c2c8061a7c31d8`。
- APK Signature Scheme v2、v3 验证通过。
- zipalign 检查通过。
- `aapt` 核对版本为 1.1.0 / versionCode 2，minSdk 26 / targetSdk 34。
- 权限包括：`INTERNET`、`ACCESS_NETWORK_STATE`，以及 WorkManager 引入的 `WAKE_LOCK`、`RECEIVE_BOOT_COMPLETED`、`FOREGROUND_SERVICE`。
- 未包含存储、定位、通讯录、麦克风或相机权限。
- 签名钥匙和密码不进入源码仓库、APK 内容或交付包。

## 验证边界

当前没有连接 Android 真机或模拟器。真实坚果云验证是直接 WebDAV 服务测试，不等同于 Android 设备端完整验收。以下项目仍需真机确认：

- Wi-Fi 下 WorkManager 的实际延迟、厂商后台限制和开机恢复。
- 移动网络手动确认及不同网络切换。
- 封面阻尼和二次独立上滑手势的触感、可访问性和防误触。
- 相机、各音乐平台链接回跳、不同厂商文件选择器。
- 大附件、接近 500 MB 存档及低存储空间场景。

音乐链接能否回到原 App，取决于原 App 提供的链接及其关联策略。
