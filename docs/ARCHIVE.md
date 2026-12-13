# 个人圈 `.pca` 存档格式 v1

`.pca` 是个人圈的完整离线存档。文件使用标准 ZIP 容器，但建议保留 `.pca` 扩展名，便于识别和备份。

## 目录结构

```text
round-trip.pca
├── manifest.json
└── media/
    ├── 1_1/<uuid>.jpg
    ├── 1_2/<uuid>.pdf
    └── 2_3/<uuid>.mp4
```

- `manifest.json`：UTF-8 编码，保存动态、评论、链接、时间、点赞、收藏、置顶和媒体元数据。
- `media/`：原始附件，不经过二次压缩。
- 数据库自增 ID 只用于存档内的路径标识；导入时会重新生成，避免与现有数据冲突。

## manifest.json 示例

```json
{
  "format": "PERSONAL_CIRCLE_ARCHIVE",
  "version": 1,
  "createdAt": 1780000000000,
  "appVersion": "1.1.0",
  "postCount": 1,
  "posts": [
    {
      "text": "年度资料备份",
      "createdAt": 1780000000000,
      "location": "杭州",
      "linkUrl": "https://music.example.com/song/42",
      "linkTitle": "喜欢的歌",
      "sourcePackage": "com.example.music",
      "liked": false,
      "favorite": true,
      "pinned": false,
      "comments": [
        { "text": "以后按文件名查找", "createdAt": 1780000001000 }
      ],
      "media": [
        {
          "archivePath": "media/1_1/example.pdf",
          "originalName": "example.pdf",
          "mimeType": "application/pdf",
          "kind": "FILE",
          "sortOrder": 0
        }
      ]
    }
  ]
}
```

## 导入模式

- **合并导入**：保留当前数据，将存档动态作为新记录追加。重复导入同一个包会产生重复动态。
- **清空并恢复**：先复制并校验新附件，再在数据库事务中替换记录；用于完整迁移。操作前应另行备份当前数据。

## 安全措施

- 仅接受 `format = PERSONAL_CIRCLE_ARCHIVE`、`version = 1`。
- 必须有 `manifest.json`，索引最大 16 MiB。
- 拒绝绝对路径、`..` 路径穿越和非 `media/` 附件路径。
- 每个附件必须真实存在，导入时改用随机文件名。
- 数据库写入使用事务；失败时删除本次新复制的附件，不留下半条动态。

## 边界

- 存档**不加密、不签名**，请保存在可信位置。
- 不把 Android 私有数据库路径写入存档，因此可跨设备恢复。
- v1 不包含 WebDAV 凭据、Wi-Fi 开关或其他应用设置，避免把敏感配置带入分享和云端存档。
- 坚果云同步复用同一格式，不新增 `.pca` 版本；同步策略见 [SYNC.md](SYNC.md)。
