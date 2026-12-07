# 微光 · glimmer-andriod

**深夜里，总有一点光是留给你的。** —— AI 情感陪伴应用的安卓客户端，OLED 纯黑视觉 + 暖微光强调色，为「一个人、深夜、被认真倾听」的场景而做。

后端仓库：[glimmer-server](https://gitee.com/winterFly/glimmer)（Spring Boot 4 + Spring AI，双端同步开发）

## 功能

| 页面 | 能力 |
|---|---|
| 登录/注册 | 邮箱验证码注册、密码登录、401 自动 refresh 重放、忘记密码（验证码重置，重置后其他设备下线） |
| 聊天 | 三人格切换（知晚·倾听 / 予澈·分析 / 雨停·陪伴）、SSE 流式双气泡、图片理解（本地图压缩上传）、表情包气泡（服务端 `[[sticker:url]]` 标记渲染，GIF 原生动图）、会话列表多线程 |
| 语音通话 | WebSocket 实时对话：流式字幕 + 24kHz PCM 音频边说边播、「🛑 打断」随时插话（barge-in） |
| 创造角色 | 人格栏「＋」新建自定义角色：模板一键预填 + emoji 头像 + 名字/介绍/人设设定；长按自建角色可编辑（回显）或删除 |
| 它记得的事 | 长期记忆列表/语义搜索（相似度角标）、长按钉住与删除 |
| 设置 | 默认人格、主动关怀开关、免打扰时段、每日关怀上限、退出登录 |
| 用量账单 | 近 30 天模型调用统计（次数 / tokens / 按天×供应商明细） |

## 技术要点

- **纯 Java**（无 Kotlin）：minSdk 28 / Java 11 sourceCompat，View 体系 Activity，无 Compose。
- 网络：Retrofit + Gson；聊天 SSE 走 okhttp-sse；语音走 okhttp WebSocket（`VoiceWsClient`）。
- 本地：Room 增量同步消息与会话；令牌与敏感数据存 EncryptedSharedPreferences（`SessionStore`）。
- 语音下行协议 v1：文本帧 `meta/delta/sentence/audio_begin/done/error` + 二进制帧 PCM16 mono 24000，`AudioTrack` MODE_STREAM 阻塞写自然节流。
- 表情包：assistant 消息内 `[[sticker:url]]` 标记由 `ChatAdapter` 摘出渲染独立气泡；`NetImage` 用 `ImageDecoder + AnimatedImageDrawable` 播 GIF（API 28 原生，零图片库依赖）；流式半截标记隐藏，Room 存原文标记。
- 网络安全：debug 仅对模拟器/本机放行明文（`network_security_config`），生产强制 HTTPS。

## 构建与运行

```powershell
# 环境：JDK 17+、Android SDK（local.properties 里 sdk.dir，勿提交）
.\gradlew :app:assembleDebug
# 安装到模拟器/真机
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

- 模拟器访问宿主机后端：`BuildConfig.API_BASE = http://10.0.2.2:8080/`（debug），后端起在 8080 即可联调。
- 真机联调：把 `app/build.gradle` debug 的 `API_BASE` 改成局域网地址，并在 `network_security_config.xml` 放行该 host。

## 目录速览

```
app/src/main/java/cn/yzfy/glimmer/
  core/    SessionStore（加密令牌）
  net/     ApiClient · GlimmerApi · ChatStreamClient(SSE) · VoiceWsClient(WS)
  data/    Room(GlimmerDb/Dao) · ChatRepository（全部业务网络入口）
  model/   Models（DTO/VO 对齐服务端 R<T> 信封）
  ui/      Login · ResetPassword · Chat · Conversations · Memories · Settings · Billing · Voice
```

## 约定

- 接口契约以服务端为准：`R<T>` 信封（`code=0` 成功），分页裸 `PageResult`；实体不出层，UI 只消费 VO。
- 新增页面：Activity + layout 成对提交，注册进 `AndroidManifest`（portrait）。
- 深色主题统一 `glimmer_bg=#000` + 强调 `#D9A05B`；弹窗类控件注意继承深色主题（PopupMenu 用 Material3 Dark overlay）。
