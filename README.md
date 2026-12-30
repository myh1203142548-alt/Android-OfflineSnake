# 贪吃蛇 (OfflineSnake)

[![Platform](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--35)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Offline](https://img.shields.io/badge/Offline-100%25%20No%20Internet-0F766E)](#纯离线与零权限说明)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

一款手感顺滑、**零网络权限、纯离线运行**的 Android 原生贪吃蛇游戏（Kotlin + Jetpack Compose）。内置经典/穿墙/障碍三大模式、2 步方向输入缓冲、**残局自动存档与续玩**、本地实时合成音效、三套视觉主题，并提供完整的**卸载重装留存与换机迁移**对战数据保存方案。

**[下载 Android 安装包（APK，约 10.3 MB）](https://github.com/myh1203142548-alt/Android-OfflineSnake/releases/download/v1.1.0/OfflineSnake-1.1.0.apk)**

支持 Android 7.0 及以上设备，无需登录 GitHub 即可下载。

---

## 界面预览

| 首页与开始遮罩 | 霓虹暗夜对局 | 复古掌机 · 障碍模式 |
| :---: | :---: | :---: |
| ![首页与开始遮罩](docs/screenshots/home_ready.png) | ![霓虹暗夜对局](docs/screenshots/game_playing.png) | ![复古掌机与障碍模式](docs/screenshots/theme_retro.png) |

| 清新果园 · 穿墙模式 | 游戏设置面板 | 数据备份与换机迁移 |
| :---: | :---: | :---: |
| ![清新果园与穿墙模式](docs/screenshots/theme_fresh.png) | ![游戏设置面板](docs/screenshots/settings.png) | ![数据备份与换机迁移](docs/screenshots/backup_migration.png) |

---

## 核心特性

### 1. 纯本地贪吃蛇引擎与多样玩法
- **三种游戏模式**：
  - **经典模式**：撞墙或撞到自身即结束。
  - **穿墙模式**：棋盘四边互通，穿墙从对面平滑出现（跨边不拉线）。
  - **障碍模式**：对称 L 型与内墙障碍，BFS 验证所有空闲格单连通且出生点前方无障碍。
- **三档速度难度与动态提速**：慢速、标准、极速三档基础速度，每吃 5 个苹果自动提速并钳制在最低间隔。
- **扎实操作判定**：18×18 网格、**2 步方向输入缓冲**（快速连按不丢指令）、拦截 180° 反向输入、未增长时允许紧贴追尾。
- **限时金果与完美通关**：每吃 5 个普通苹果刷新 **限时金果（+30 分）**，配备顶部倒计时条与棋盘环形进度弧；遍历空闲格生成食物杜绝死循环，填满棋盘触发 **完美通关**。

### 2. 残局自动存档与续玩
- **自动存档检查点**：对局中每吃苹果 / 金果立即保存，未进食时每 3 秒落盘一次；暂停、切后台（同步写入）与退出应用时同样保存完整残局（蛇身、朝向、普通食物与限时金果剩余时间、障碍物、分数、已吃数量、速度间隔、已用时长与局内纪录状态）。
- **重启自动恢复**：重新打开应用自动载入上次残局并停在「未完残局」暂停界面，展示模式/难度、分数、长度、当前朝向与保存时间；开始遮罩同时提供「继续上次残局（模式 · N 分）」快捷入口。
- **3-2-1 倒计时继续**：点击「继续残局」后进入 3·2·1 倒计时浮层并提示当前朝向，期间可用方向键预选转向，倒计时结束自动恢复对局。
- **开新局防误删**：仅开始新局、重开或对局结束时清除残局；切换模式或难度浏览不会静默删除已有残局。
- **残局随备份迁移**：残局以 `savedGame` 字段纳入备份快照与 SHA-256 校验，自动备份、JSON 导出/导入、一键分享与 `SNAKE1:` 迁移口令均可携带；智能合并按保存时间取较新残局，完全覆盖以导入包为准，并兼容不含残局的 v1 旧备份。

### 3. 顺滑操控与离线视听体验
- **60fps 流畅渲染**：蛇身段间平滑插值移动、头部随方向转动并支持吐信动画、食物脉冲发光、吃果粒子爆发。
- **多方式操控**：底部十字方向键**按下即响应**（零抬手延迟，可一键关闭切换纯手势模式）、棋盘任意处连续滑动转向，并支持外接键盘方向键 / `WASD` / `Space` / `P` / `Enter`。
- **三套视觉主题**：**霓虹暗夜**、**复古掌机**（像素方块风）、**清新果园**，状态栏与导航栏图标明暗随主题自动适配。
- **纯本地合成音效**：启动时实时合成 16-bit 单声道 PCM WAV 音效（吃果、金果、转向、结束、通关）并通过 `SoundPool` 播放，无需任何外置音频资源。
- **贴心细节**：切后台与打开设置/备份面板自动暂停并自动保存残局，实时检测并高亮「新纪录」状态。

### 4. 四重离线对战数据保存与换机迁移
确保玩家在**卸载重装**或**更换新手机**时完整保留对战数据（9 组模式/难度最高分、全局最高分、累计局数/吃果/金果/通关次数、最长蛇身、最近 50 场对局明细、未完残局及个性化设置）：
1. **下载目录自动备份（Android 10+ 免权限）**：每局结束后通过 `MediaStore.Downloads` 自动更新 `Download/SnakeOffline/snake_auto_backup.json`，应用卸载后副本仍保留在公共下载目录。
2. **文件导出 / 导入（SAF）**：使用系统文件选择器免权限导出/导入 `.json` 存档文件。
3. **一键分享给新手机（FileProvider）**：直接拉起系统分享面板，通过微信、QQ、蓝牙或快传发送到新手机。
4. **离线迁移口令（`SNAKE1:`）**：使用 GZIP + Base64URL 编码为纯文本口令（兼容聊天软件换行/空格），复制到新机粘贴即可恢复。
5. **系统级自动备份与直连换机规则**：已配置 `backup_rules.xml` 与 `data_extraction_rules.xml`，支持 Android 系统云备份与换机直连传输（`<device-transfer>`）。
6. **SHA-256 校验与幂等智能合并**：恢复前校验数据完整性并弹出预览确认框，支持 **智能合并（推荐，按对局 ID 自动去重、取更高纪录、空设备恢复保留超过 50 局的历史总数）** 与 **完全覆盖**。

---

## 纯离线与零权限说明

贪吃蛇（OfflineSnake）不申请 `INTERNET`、`ACCESS_NETWORK_STATE` 或任何运行时存储/震动权限。所有游戏逻辑、音效合成、战绩记录与备份恢复均完全在设备本地完成，不收集或上传任何用户数据。

---

## 下载与安装

点击 [下载 OfflineSnake-1.1.0.apk](https://github.com/myh1203142548-alt/Android-OfflineSnake/releases/download/v1.1.0/OfflineSnake-1.1.0.apk)，支持 Android 7.0 / API 24 及以上设备，直接安装即可，下载过程无需登录 GitHub。也可以前往 [v1.1.0 Release 发布页](https://github.com/myh1203142548-alt/Android-OfflineSnake/releases/tag/v1.1.0) 下载。  
如需验证文件完整性，可比对 Release 附带的 [SHA256SUMS.txt](https://github.com/myh1203142548-alt/Android-OfflineSnake/releases/download/v1.1.0/SHA256SUMS.txt)：

```bash
shasum -a 256 OfflineSnake-1.1.0.apk
```

---

## 项目结构

```text
.
├── app/
│   ├── build.gradle.kts              # 模块构建与可选 Release 签名配置
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # 零网络权限 + 系统备份规则 + FileProvider
│       │   ├── java/com/offline/snake/
│       │   │   ├── MainActivity.kt
│       │   │   ├── model/            # SnakeModels, BackupModels
│       │   │   ├── engine/           # SnakeEngine
│       │   │   ├── data/             # LocalStorage, BackupCodec, BackupMerger, BackupManager
│       │   │   ├── audio/            # SoundEngine（本地 PCM WAV 合成）
│       │   │   ├── viewmodel/        # SnakeUiState, SnakeViewModel
│       │   │   └── ui/               # theme/, components/, SnakeApp.kt
│       │   └── res/                  # 图标、主题、backup_rules.xml、data_extraction_rules.xml、file_provider_paths.xml
│       └── test/java/com/offline/snake/
│           ├── engine/SnakeEngineTest.kt
│           └── data/BackupCodecAndMergerTest.kt
├── docs/screenshots/                 # 应用运行截图
├── gradle/wrapper/
├── keystore.properties.example       # 正式签名配置模板
├── CHANGELOG.md
├── LICENSE
├── build.gradle.kts
└── settings.gradle.kts
```

---

## 本地构建与测试

### 环境要求
- JDK 17
- Android SDK（`compileSdk 35`、`minSdk 24`、`targetSdk 35`）
- Gradle 8.11.1（仓库已内置 `gradlew` Wrapper）

### 常用命令

```bash
# 运行全部 JVM 单元测试（共 29 项）
./gradlew testDebugUnitTest

# 构建 Debug 安装包
./gradlew assembleDebug

# 构建 Release 安装包（未配置 keystore.properties 时自动使用默认签名）
./gradlew assembleRelease
```

### 使用自定义正式密钥签名

1. 将 `keystore.properties.example` 复制为 `keystore.properties`（已被 `.gitignore` 忽略）。
2. 填入你的密钥文件路径、别名与密码：
   ```properties
   storeFile=release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=YOUR_KEY_ALIAS
   keyPassword=YOUR_KEY_PASSWORD
   ```
3. 执行 `./gradlew assembleRelease`，输出产物位于 `app/build/outputs/apk/release/app-release.apk`。

---

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
