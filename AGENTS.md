# AGENTS.md — Comfy Workbench（Android 直连 ComfyUI 客户端）

本文件是**项目记忆**：给后续接手这个仓库的人/AI 看的固定惯例与红线。
动手前先读一遍，尤其是「版本与归档惯例」和「数据库红线」两节。

---

## 1. 项目速览

| 项 | 值 |
|---|---|
| 仓库 | 本机 `E:\comfy-workbench-android` / GitHub `Mimikkoro1/comfy-workbench-android` |
| 分支 | `dev`（日常开发线，本地与云端 AI 均往 `dev` 推进）；`main`（正式发布线，仅测稳发版时从 `dev` 合入） |
| applicationId | `com.mie.kreaworkbench.direct`（禁止擅自改包名） |
| namespace | `com.mie.kreaworkbench` |
| minSdk / targetSdk / compileSdk | 26 / 37 / 37 |
| 技术栈 | Kotlin + Jetpack Compose + Room 之外的裸 `SQLiteOpenHelper` + OkHttp |
| 架构 | `KreaApp.container`（`AppContainer`）持有 `SettingsStore` / `GalleryDb` / `ComfyApi` / `CacheManager` / `GenerationEngine` 等单例 |
| 后端 | **直连 ComfyUI**（没有中间服务端；因此**手机端不具备删除远端资源的能力**） |
| 本地日志 | `_grok_logs\` 仅留本地（已由 `.gitignore` 忽略，不入库、不推送） |

## 1.1 安卓 17 局域网权限（r41 起）

- targetSdk 37（安卓 17）起，访问局域网地址（10/8、172.16/12、192.168/16、169.254/16、IPv6 fc00::/7 与 fe80::/10、`.local`、单段主机名）需要 `android.permission.ACCESS_LOCAL_NETWORK`（「附近设备」组）；低版本系统忽略该权限。没权限时 TCP 表现为静默超时。
- 判定与权限工具在 `data/net/LocalNetworkPermission.kt`；说明弹窗/被拒弹窗在 `ui/components/LocalNetworkGuard.kt`。
- 所有会访问**用户填写地址**的入口（测试连接、保存、自动查找、启动时的全局检查）必须经 `guard.ensure(url, runEvenIfDenied) { … }`，页面末尾放一次 `guard.Dialogs()`；以后新增这类功能一律走它，不许直连。

## 2. 构建 / 测试 / 真机

```powershell
# 单测（提交前必过）
.\gradlew.bat :app:testDebugUnitTest --console=plain

# 【归档 / 交付给 owner 真机测试的包】—— 是 RELEASE 构建，不是 debug！
.\gradlew.bat :app:assembleRelease --console=plain
# 产物：app/build/outputs/apk/release/comfy-workbench-release.apk

# 只在需要给 owner 抓崩溃 / 临时调试时才出 debug 包
.\gradlew.bat :app:assembleDebug --console=plain
# 产物：app/build/outputs/apk/debug/comfy-workbench-debug.apk
```

- **本机 JDK 说明**：不要把本机 `org.gradle.java.home` 写进仓库 `gradle.properties`。如本机默认 JDK 版本不兼容，命令行传 `-Dorg.gradle.java.home="E:\Program Files\Android\Android Studio\jbr"` 或写入本机用户目录 `~/.gradle/gradle.properties`。
- **adb 默认不碰**：装 APK、真机测试一律由 owner 自己做，AI 不装包、不跑真机测试。
  只有 owner **当次明确说了要用 adb**（例如抓崩溃日志）才可以用——特殊情况除外，平时开发不用。
- adb **不在 PATH**，用绝对路径：
  `C:\Users\Administrator\AppData\Local\Android\Sdk\platform-tools\adb.exe`
- 常用真机（vivo V2458A / Android 16）：序列号不写入公开仓，需要时在本机查。
- 抓崩溃日志的标准姿势：
  ```powershell
  adb logcat -c                                  # 先清缓冲
  # ……用户在手机上复现……
  adb logcat -b crash -d                         # 拿崩溃堆栈
  adb logcat -b main -d -T "<时间戳>"             # 拿崩溃前后的上下文
  ```
- 验证 WAL 是否生效：`adb shell run-as com.mie.kreaworkbench.direct ls -l databases/`
  （应看到 `krea_gallery.db-wal` 与 `krea_gallery.db-shm`）

## 3. 版本与归档惯例（每次修复开发都要做）

1. **版本号必涨**：每轮在 `dev` 分支的 `app/build.gradle.kts` 里 `versionCode` +1、`versionName` 末位 +1。
   例：`137 / 0.7.6` → `138 / 0.7.7`。**同一次修复只涨一次**，不做「同版本重编」。
   发正式版合入 `main` 时默认直接沿用 `dev` 当前版本号（仅当真机已装同号包且需要覆盖安装时再酌情 +1）。
2. **包归档**统一放 `E:\KreaWorkbench_APK\`。两种命名含义不同，**别搞混**：
   - `ComfyWorkbench_dev_r<N>.apk` —— **是 RELEASE 构建**：`assembleRelease` 产物、release keystore 签名、
     **没有** `application-debuggable`。`<N>` = 本轮 round 号（如 `r74`）。
     做法：`assembleRelease` → 取 `app/build/outputs/apk/release/comfy-workbench-release.apk` → 复制成这个名字。
   - `ComfyWorkbench_v<版本>_release.apk` —— 正式发到 GitHub Release 的那一份（从 `main` 构建，见 §7）。
   - 只有临时给 owner 抓崩溃 / 调试的包才用 `assembleDebug`，**不要往归档目录里放 debug 包**。
   - 校验一个包是 release 还是 debug：
     `aapt2 dump badging <apk> | Select-String debuggable` —— 有输出就是 debug 包。
3. **本轮开发日志**写进本地 `_grok_logs\`（被 `.gitignore` 忽略，不入库），命名 `FEEDBACK_<主题>_r<N>.md` / `PLAN_<主题>_r<N>.md`。
   日志写清：结论速览 / 真机证据（如有）/ 根因 / 改了哪些文件 / 自测结果 / 建议复测步骤。
4. **分支与提交**：
   - 日常开发一律在 **`dev`** 分支推进（云端编码 AI 开分支改完提 PR 合回 `dev`；本地开发在 `dev` 提交）。
   - commit 信息保持清晰，如 `round75: <改了什么> (v0.7.8)`。未获 owner 确认前不要擅自直接推 `main`。

## 4. 数据库红线（`data/db/GalleryDb.kt`）

崩溃史：round18 与 round19 连续两轮的真机闪退都是
`IllegalStateException: Couldn't read row N, col 0 from CursorWindow`。
第一轮只锁「读」，第二轮才发现真正的凶手是**没锁写** + **bump 时机太早**。所以：

1. **所有数据库访问只能走 `read {}` / `write {}` 两个入口**（内部同一把 `dbLock`）。
   `readableDatabase` / `writableDatabase` 这两个取连接的调用**只允许出现在这两个入口里**，
   其余地方一律不许直接碰——`DeleteAccountingGuardTest` 有源码级守卫盯着这条。
2. **WAL 必须开着**：`SQLiteOpenHelper` 的 `init` 里 `setWriteAheadLoggingEnabled(true)`，
   且必须在第一次取连接之前。不开 WAL 时读写共用一条连接、`CursorWindow` 按连接共享，
   一个全表游标会被并发的写操作顶掉窗口。
3. **删行必须留墓碑**：一律走 `tombstoneAndDelete`。删行不留墓碑会让 `needsWork` 的
   「`done > 图片数 + 墓碑数`」永远为真 → 任务永远算「还有产物没拿全」→ 每次冷启动重下
   刚被删的文件（历史症状：「重启后 App 变慢」）。
4. **批量删除：整批删完才 bump 一次 `revision`**。
   曾经的写法是「删第 1 张就 bump」，结果 bump 把两个观察者的全表读叫起来之后，
   第 2~5 张还在写库 → 读游标与写事务并发 → 崩。**单张删除不崩、多选必崩**就是这个时序。
5. **`revision` 收集器必须兜底**：`viewModelScope` 没有 `CoroutineExceptionHandler`，
   `revision.collect { reload() }` 里任何异常都会**直接终结进程**（不是页面崩，是整个 App 死）。
   两个收集器（`GalleryScreen.GalleryModel`、`CustomModel`）都走 `safeReload()`。

## 5. 交互红线

- **删除弹窗只做一次确认**，并说明本次删几个文件（`gallery_delete_body` 带 `%1$d`）。
  不许再出现「同时删除服务器上的文件」这类选项——手机端没有这个能力。
- 字符串资源有 **两套**：`res/values/strings.xml`（英文，默认）与 `res/values-zh/strings.xml`（中文）。
  **改文案必须两边同步**。

## 6. 其他习惯

- 单测里有一族**源码级守卫测试**（`DeleteAccountingGuardTest`）：不跑 Android 运行时，
  直接读源码断言「不许无墓碑删行」「必须开 WAL」「所有 DB 访问必须走加锁入口」等。
  **改动删除/数据库路径时，先看这些守卫会不会被打破；该更新守卫就更新，别把它删了。**
- 真机验证优先于单测结论：崩溃类问题一律以 `adb logcat` 的真实堆栈为准。
- 版本号、归档、日志三件事**每轮修复都要做**，别攒着。

## 7. 发布流程（单仓 `dev` → `main`）

### 7.1 公开仓隐私红线（每次提交/发版都守住）

- `Presets.kt` 的 `DEFAULT_URL` **永远保持通用示例 `http://192.168.1.100:8188`**，绝不把私人内网 IP 写进代码或文档。
- 真机序列号、签名 keystore、密码、token、`local.properties`、`keystore.properties`、`_grok_logs\` 绝不入库。
- `README.md`、`docs/`（示例工作流与截图）以仓库当前内容为准，发版时按新功能增量更新，不要用旧版覆盖。

### 7.2 发版步骤

1. **owner 真机验证通过**之后才开始发版（未通过不动 `main`）。
2. 将 `dev` 合并进 `main`（通过 GitHub PR 或本地 fast-forward / merge），确认 `main` 上单测全过。
3. 按需更新 `README.md` 与 `docs/screenshots/`，写更新说明 `RELEASE-NOTES-v<版本>.md` 放进 `E:\comfy-workbench-release-materials`（覆盖上次发布以来的全部轮次）。
4. 本地跑 `assembleRelease` 打**签名包**，归档到 `E:\KreaWorkbench_APK\ComfyWorkbench_v<版本>_release.apk`（保留 `archivesName=comfy-workbench`）。
5. 推送 `origin main`，打 tag `v<版本>` 并建 GitHub Release，挂上 APK 与更新说明。

- GitHub 访问如遇直连超时走本机代理，细节见 **§9**（别装 gh，用 git 命令 + API）。
  凭证用 git 已存的（`credential.helper = manager`，账号 `Mimikkoro1`）。
  **绝不把 token 写进仓库、写进日志或打印出来。**
- tag 必须等于发布包的 `versionName`：App 内更新检查是拿 `releases/latest` 的 tag 去掉 `v`
  再和 `versionName` 比大小的，tag 写错更新提示就失效。

## 8. 协作规则与产品原则

### 8.1 协作

- **先说清原因和要改的文件，owner 点头再动手**；改动不可逆时（覆盖、删除、重置）尤其要先问。
- **一次只干一件事**，不擅自扩散范围。
- 分工：owner 负责装 APK 和真机测试；AI 负责改代码、跑现有单测。
- `TEST-CHECKLIST.md` 由 owner 在真机/模拟器上跑，AI 不跑。
  清单换基线时：**先备份为 `TEST-CHECKLIST.md.bak-<基线>`**，状态列清空为空白，
  旧结论与证据在备注里加 `[<基线>]` 前缀保留——**不删历史**。

### 8.2 产品原则

- **保持轻量**：工作流只映射成**开关和参数**，不做节点、连线或复杂编辑器。
- **图片只缓存在 App 内图库**，不自动存进系统相册（保存到相册必须是用户的显式操作）。
- 直连 ComfyUI，没有中间服务端；凡是「需要服务端配合」的能力（如远端删文件）一律不做。

## 9. 网络与代理（本机环境）

- **本机访问 GitHub 建议显式走代理**：`github.com` 直连可能被 reset，`api.github.com` 也不稳定。本机代理软件是 **Clash Verge**：
  - 程序路径：`F:\Program Files\Clash Verge\clash-verge.exe`
  - 监听端口：**`127.0.0.1:7897`**（HTTP）
- **代理没开时自己开，别干等**（owner 已授权）：先探测
  `Test-NetConnection -ComputerName 127.0.0.1 -Port 7897`，失败就
  `Start-Process "F:\Program Files\Clash Verge\clash-verge.exe"`，
  然后**轮询等端口就绪**（通常几秒，最多给 30s）再操作 —— 别启动完立刻重试，
  会一头撞上连接超时干等二十秒。
- **系统代理不可靠，一律显式指定**：
  - Windows 系统代理可能是关的（`ProxyEnable = 0`），**而且 git 根本不读 Windows 系统代理**。
  - git：`git -c http.proxy=http://127.0.0.1:7897 -c https.proxy=http://127.0.0.1:7897 push ...`
    —— 用临时 `-c`，**不要**改全局或仓库配置。
  - PowerShell：`Invoke-RestMethod ... -Proxy "http://127.0.0.1:7897"`。
- GitHub 凭据用 git 已存的（`credential.helper = manager`，账号 `Mimikkoro1`），
  **绝不把 token 打印出来、写进仓库或写进日志**。
- 上传 Release 附件时，`upload_url` 里的 `{?name,label}` 别用 PowerShell `-replace` 去处理（容易踩正则坑），
  直接手工拼 `https://uploads.github.com/repos/<owner>/<repo>/releases/<id>/assets?name=<文件名>`。

## 界面文案规矩（2026-10-17 用户定）
- 界面只告诉用户「这是干嘛的、怎么用」，不写内部运行逻辑。开发备注写代码注释或 FEEDBACK，不挂到界面上。
- 控件默认只放标签，不配解释性小字。
- 非写不可时用极短提示，约 8~10 字以内，参照生成胶囊副行「点按队列，长按取消」。
- 反例（禁止）：「已关闭：提交时强度设为 0」「提示词从这里抽。出图仍走上面的 ComfyUI」「每条抽到的词各排 1 张，用上面的分辨率…」。

## 打包归档规矩
本地每轮做完、版本号提交以后，跑 `.\gradlew.bat :app:assembleRelease --console=plain`，然后把 `app/build/outputs/apk/release/comfy-workbench-release.apk` 复制到 `E:\KreaWorkbench_APK\ComfyWorkbench_dev_r<轮次>.apk`（例如 r74 就是 `ComfyWorkbench_dev_r74.apk`，同名直接覆盖），最后在回复里写上包的路径和版本号。不跑 adb、不装机；推送 `dev` 需经 owner 确认（云端 AI 走 PR 合回 `dev`）。