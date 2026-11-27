# 作业哨兵 · cxwatch

> 把学习通的作业截止时间变成**一直看得见**的东西：常驻通知 + 桌面小组件 + 圆环倒计时，越接近截止提醒得越勤。

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![minSdk](https://img.shields.io/badge/minSdk-26-blue)
![targetSdk](https://img.shields.io/badge/targetSdk-34-blue)
![version](https://img.shields.io/badge/version-1.1-orange)
![deps](https://img.shields.io/badge/third--party%20deps-0-brightgreen)

单文件纯 Java 实现，不依赖 AndroidX、Kotlin 或任何第三方库。整套 UI（圆环、卡片、进度条、波纹、音效）都是手写资源和自绘 View。

<p align="center">
  <img src="docs/images/screenshot-main.png" width="300" alt="主界面：圆环倒计时与未交作业清单">
  <img src="docs/images/screenshot-feedback.png" width="300" alt="点击反馈：悬浮回执与按钮忙碌态">
</p>

<p align="center">
  <sub>左：主界面 —— 圆环里是剩余时间与已用百分比，下面是未交清单　·　右：点“立即刷新”之后的回执 —— 按钮改成“正在同步…”并变淡，屏幕上方弹出悬浮提示条，即使列表滚到底部也看得见</sub>
</p>

---

## 目录

- [为什么做这个](#为什么做这个)
- [它长什么样](#它长什么样)
- [功能特性](#功能特性)
- [安装](#安装)
- [按钮说明书](#按钮说明书)
- [提醒阶梯](#提醒阶梯)
- [工作原理](#工作原理)
- [构建与打包](#构建与打包)
- [目录结构](#目录结构)
- [参数速查](#参数速查)
- [常见问题](#常见问题)
- [已知限制](#已知限制)
- [更新记录](#更新记录)
- [隐私与免责](#隐私与免责)

---

## 为什么做这个

学习通自带的作业提醒有三个问题：

1. **只提醒一次**——提前一天在下拉通知栏弹一下，看完就没了，没有第二次机会；
2. **没有"还剩多久"**——只告诉你"明天截止"，你没法判断现在要不要马上去做；
3. **通知可点、可划走**——手一滑它就消失，而且不会再来。

所以真正要解决的不是"多弹几次通知"，而是三件事：

- 知道每一门作业的**真实截止时间**；
- **一直看得见**还剩多少时间，而不是看一眼就消失；
- 越接近截止，**提醒越勤、越显眼**。

作业哨兵就是干这三件事的。

---

## 它长什么样

三个地方同时展示同一份数据：

| 位置 | 形态 | 说明 |
| --- | --- | --- |
| 下拉通知栏 | 常驻通知 | 写着最近一门作业还剩多久，展开可看最多 4 门清单；除非主动停掉哨兵，否则不会消失 |
| 桌面小组件 | 4×2 圆角深色卡片 | 显示剩余时间、作业名、课程名 + 一条"时间已过去多少"的进度条；点卡片刷新，点标题开 App |
| App 主界面 | 暖橙色 + 大圆环 | 圆环内写"还剩 3天19h / 已用 23%"，外层橙色弧就是已用百分比 |

三处共用一份本地数据，任一处刷新，另外两处跟着变。

<details>
<summary>早期配色方案稿（方案 C · 朝气暖色）</summary>

<img src="docs/images/design-idea.png" width="280" alt="配色方案稿">

</details>

---

## 功能特性

- **阶梯式提醒**：按"还剩多久"分十档，每跨一档提醒一次，同一档只提醒一次（重启、被杀重拉都不会重复轰炸）。
- **多门合并**：同时跨档的多门作业合并成一条通知，不刷屏。
- **紧急度分级**：≤2h 带震动响铃 + 🚨；≤12h ⏰；≤24h 🔔；更早 📌。
- **五层保活**：前台服务 / `START_STICKY` / 心跳闹钟 / 桌面组件唤醒 / 免电池优化白名单。
- **扫码登录**：走学习通官方扫码登录拿 Cookie，会话统一由 `CookieJar` 管理；二维码 5 分钟有效，失效自动换新。
- **Cookie 兜底绑定**：扫码走不通时，可直接粘贴浏览器 Cookie。
- **点击必有回执（v1.1）**：音效 + 按压回弹 + 悬浮提示条 + 按钮改字忙碌态 + 触感，五种反馈同时给。
- **零第三方依赖**：不用 AndroidX、不用 Kotlin、不联网统计、无广告 SDK，APK 约 119 KB。

---

## 安装

- **直接装（推荐）**：仓库里放了编好的安装包 —— [`release/作业哨兵-1.1.apk`](release/%E4%BD%9C%E4%B8%9A%E5%93%A8%E5%85%B5-1.1.apk)（约 119 KB）。手机上点开下载，允许「未知来源安装」即可，需要 Android 8.0 以上。
- **自己构建**：见下文 [构建与打包](#构建与打包)，需要 Android SDK 与 JDK 11+，不需要 Android Studio 和 Gradle。

装好后打开 App，点「扫码绑定学习通」，用**你自己的**学习通账号扫一下，就会开始抓你自己账号下的作业。包里不含任何账号数据，谁装谁绑。

> 安装包装的是本机 `build/keystore.jks` 签的名。要自己发版就得留着这把钥匙，换了签名的新包必须先卸载旧版才能装（卸载会清掉已保存的登录态）。

## 按钮说明书

| 按钮 | 作用 | 什么时候用 |
| --- | --- | --- |
| **立即刷新** | 马上向学习通重新拉一次作业列表 | 刚交完作业想让它消失；怀疑数据不准 |
| **启动哨兵** | 启动前台服务：挂常驻通知、每 20 分钟抓取、按阶梯提醒 | 首次使用点一次；点了"停止"或重启后没动静时重新拉起 |
| **免清理设置** | 申请免电池优化；已授权则弹出小米手机上还需手动做的三件事 | 发现清后台后倒计时不动 |
| **扫码绑定学习通 / 重新扫码登录** | 向学习通要登录二维码，扫描确认后自动检测登录成功并抓取 | 首次使用；收到"登录过期"通知后 |
| **粘贴 COOKIE 绑定** | 备用绑定通道，直接贴浏览器里的 Cookie 串 | 扫码失败、或想在模拟器里先用起来 |
| **退出登录** | 删除本地 Cookie 与作业数据 | 换账号、不想让这台手机记着 |

界面上的 `● 已绑定 / ● 未绑定` 和 `小组件 已装 1 / 未装` 只是状态指示灯，不可点击。

### 点击反馈的五种回执

v1.1 修的就是"点了像没点上"这件事——原来只有一行提示，而且它会被滚出屏幕。现在每次点击同时给五种反馈，任一被感知到就算成功：

| 通道 | 内容 |
| --- | --- |
| 听 | 点按"嗒"一声；成功是上行双音，失败是低沉双音（内置 wav，走媒体声道，不受系统"触摸音效"开关影响） |
| 看 | 按下缩小 5%、变淡、微微抬起，松手回弹 + 一圈橙色波纹扩散 |
| 看 | 悬浮提示条固定在屏幕上方、盖在内容之上，不随列表滚动，滑入带弹跳，2.8 秒淡出 |
| 看 | 干活的按钮立刻改字（"立即刷新"→"正在同步…"）并变淡禁点，做完变回来 |
| 摸 | 按下一次轻微振动 |

失败时额外：按钮左右抖一下 + 红色 ⚠ 回执停留 3.6 秒。

---

## 提醒阶梯

| 档位 | 7天 | 3天 | 2天 | 24h | 12h | 6h | 3h | 2h | 1h | 30min |
| --- | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: |
| 图标 | 📌 | 📌 | 📌 | 🔔 | ⏰ | ⏰ | ⏰ | 🚨 | 🚨 | 🚨 |
| 震动响铃 | — | — | — | — | — | — | — | ✅ | ✅ | ✅ |

举例，一门布置到截止共 5 天的作业：

```
剩 5 天        不在任何档位内，不提醒
剩 72h         跨过 7天 与 3天 两档 → 合并弹一次
剩 48h         2天 → 一次
剩 24h         → 一次
剩 12h / 6h / 3h / 2h / 1h / 30min   各一次
```

关键：档位一次性。服务被杀重拉、手机重启，都不会把已提醒过的档位再弹一遍（档位记录存在 `fired` 里）。

---

## 工作原理

### 数据从哪来

不监听通知，而是直接问服务器"我有哪些作业、什么时候截止"——通知可以关可以漏，接口数据永远在。

| 用途 | 接口 |
| --- | --- |
| 课程/班级列表 | `https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json` |
| 单个课程的作业列表 | `https://mobilelearn.chaoxing.com/v2/apis/active/student/activelist?fid=&classId=&courseId=` |

其中的 `fid` 是学校/单位 id，**按账号自动取**：优先课程数据里的 `fid`，其次登录 Cookie 里的 `fid`，都取不到才回落到默认值。写死一个 fid 会导致其他学校的账号拉不到作业。

活动字段里用到的是 `activeType`、`nameOne`、`startTime`、`endTime`、`status`。

只挑作业类活动：`activeType` 为 **35 / 42 / 43 / 45 / 77**；签到、选人等不算作业，直接排除。`status == 2` 已完成、`endTime` 已过的也过滤掉——界面上永远只留"需要你动手"的东西。

已用百分比：

```
已用% = (now - startTime) / (endTime - startTime) × 100%
```

这就是圆环外弧和桌面组件进度条的来源。

### 登录

1. 向 `passport2.chaoxing.com/login` 要二维码，拿到 `uuid` + `enc`，同时服务端种下 `JSESSIONID`；
2. 用学习通 App 扫码并确认；
3. 轮询 `getauthstatus`（带 `enc`、`uuid`、同一个 `JSESSIONID`）；
4. 返回 `status: true` 后，服务端下发含 `_uid` 的完整 Cookie，本地存起来，后续请求都带上。

**踩过的坑：二维码图片必须用同一个会话去取。** 换一个没有该 `JSESSIONID` 的会话去请求 `createqr`，服务端会认为"这个 uuid 不属于你这个会话"，判定二维码失效，于是永远登不进去。所以代码里单独抽了 `CookieJar`，保证"要二维码 → 取图片 → 轮询状态"三步共用同一个 Cookie 罐子。

### 数据怎么存

不用数据库，三个键存在 `SharedPreferences`（App 私有目录，别的 App 读不到）：

| 键 | 内容 |
| --- | --- |
| `cookies` | 学习通登录凭证 |
| `items` | 作业清单（JSON：课程名、作业名、起止时间、是否完成） |
| `fired` | 已提醒过的档位，防重复 |

### 怎么保证一直活着

| 层 | 手段 | 作用 |
| --- | --- | --- |
| 1 | 前台服务 | 必须挂常驻通知，系统不敢随便杀；那条倒计时通知就是它的"门面" |
| 2 | `START_STICKY` | 被杀后请系统尽量重拉 |
| 3 | 心跳闹钟（10 分钟） | `setAndAllowWhileIdle`，打盹模式也能唤醒，醒来第一件事是把自己拉起来 |
| 4 | 桌面组件唤醒 | 系统每 30 分钟刷新组件，顺手检查服务是否还活着 |
| 5 | 免清理设置 | 用户把 App 加进省电白名单（系统级权限，只能手动点） |

极端情况仍可能被杀（手动划掉、内存极度紧张），但数据在本地，下次心跳或打开 App 就回来了。

### 桌面组件怎么画的

AppWidget 跑在桌面进程里，只能用 `RemoteViews` 遥控改文字和进度，不能塞自定义逻辑。所以：

- 圆角卡片是 `shape` drawable（`corners radius=22dp` + 纯色填充）；
- 进度条是 `layer-list`（底槽 + 进度两层）；
- 点击也是"遥控"的：标题 → `PendingIntent.getActivity` 打开 App，其他区域 → `PendingIntent.getBroadcast` 触发后台刷新。

### 圆环怎么画的

`RingView` 是自绘 View，不是图片：

1. 算出圆的外接方框，留出线宽一半避免被裁；
2. 先画整圈浅色底环；
3. 从 -90° 开始按百分比画橙色弧；
4. 最后画文字：内圈可用宽度 = 直径 − 2×线宽，文字上限取内圈 86%，字号从内圈的 34% 起量，超宽就逐级缩小，所以"12小时30分"这类长串也不会压到环上。

### 为什么不做成插件

最初的版本是宿主 App（DSH）的插件，问题很直接：插件跑在宿主进程里，宿主一被清后台，提醒就断了。改成独立 App 后，它有自己的进程、前台服务、闹钟，跟宿主用不用、开不开完全无关。

---

## 构建与打包

不使用 Android Studio 与 Gradle，直接走 SDK 命令行工具链，一条脚本出签名 APK。

**依赖**：`aapt2`、`javac`（Java 11+）、`d8`、`zipalign`、`apksigner`，以及 `android-34/android.jar`。

```bash
# 1. 改 build/env.sh 里的路径，指向你的 SDK
cat build/env.sh
#   export SDK=/path/to/sdk
#   export ANDROID_JAR=$SDK/android-34/android.jar
#   export BT=$SDK/build-tools/34.0.0

# 2. 一键构建（会生成 keystore，若不存在）
bash build/build.sh
# 产物：build/apk/cxwatch.apk
```

脚本六步：

```
[1/6] aapt2 compile --dir res          → res.zip
[2/6] aapt2 link --java gen            → R.java + base.apk
[3/6] javac --release 11               → *.class
[4/6] d8 --min-api 26                  → classes.dex
[5/6] zip + zipalign                   → aligned.apk
[6/6] keytool + apksigner              → cxwatch.apk（签名并打印证书指纹）
```

> `build/keystore.jks` 与所有 `*.jks` 已在 `.gitignore` 里，别提交上去。

安装：

```bash
adb install -r build/apk/cxwatch.apk
```

---

## 目录结构

```
cxwatch/
├── AndroidManifest.xml          权限、Activity/Service/Receiver/Widget 声明
├── build/
│   ├── build.sh                 六步构建脚本（aapt2 → javac → d8 → 签名）
│   └── env.sh                   SDK / build-tools 路径
├── res/
│   ├── drawable/                卡片、波纹按钮、横幅、进度条等 shape/ripple
│   ├── layout/
│   │   ├── activity_main.xml    主界面（ScrollView + 悬浮回执层）
│   │   └── widget.xml           4×2 桌面组件
│   ├── raw/                     点按 / 成功 / 失败三个音效 wav
│   ├── values/                  colors、strings、ids
│   └── xml/widget_info.xml      组件元数据（尺寸、刷新周期）
├── src/com/cxwatch/
│   ├── App.java                 全局崩溃捕获，堆栈写到私有目录 + 界面
│   ├── MainActivity.java        主界面、扫码登录、Cookie 绑定、按钮回执
│   ├── RingView.java            圆环自绘 View（弧 + 动态字号文字）
│   ├── Repo.java                接口抓取、JSON 解析、本地存储、时间格式化
│   ├── WatchService.java        前台服务：常驻通知、定时抓取、阶梯提醒
│   ├── WidgetProvider.java      桌面组件渲染与点击
│   ├── BootReceiver.java        开机自启
│   ├── HeartbeatReceiver.java   10 分钟心跳，把服务重新拉起来
│   ├── CookieJar.java           扫码登录的会话 Cookie 管理
│   └── Feedback.java            音效池、按压手感、悬浮回执、失败抖动
├── docs/images/                 README 用图
├── prototypes/                  早期配色方案稿与生成脚本
└── .gitignore
```

---

## 参数速查

| 项目 | 值 |
| --- | --- |
| 提醒档位 | 7天 / 3天 / 2天 / 24h / 12h / 6h / 3h / 2h / 1h / 30min |
| 自动抓取间隔 | 20 分钟 |
| 通知文字刷新 | 1 分钟（纯本地计算，不联网） |
| 心跳闹钟 | 10 分钟 |
| 桌面组件刷新 | 30 分钟（系统调度） |
| 二维码有效期 | 5 分钟（失效自动换新） |
| 登录过期提示 | 最多每 6 小时一次 |
| 回执停留 | 成功 2.8 秒 / 失败 3.6 秒（悬浮，不随滚动） |
| 保活层数 | 5 层 |
| 包名 | `com.cxwatch` |
| 最低 / 目标版本 | Android 8.0（API 26） / Android 14（API 34） |

权限清单：`INTERNET`、`ACCESS_NETWORK_STATE`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`POST_NOTIFICATIONS`、`RECEIVE_BOOT_COMPLETED`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`、`WAKE_LOCK`、`SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM`。

---

## 常见问题

<details>
<summary><b>清后台之后倒计时还在吗？</b></summary>

做完"免清理设置"里那三步之后在。没做的话大概率会被杀，但下一次心跳（10 分钟内）或打开一次 App 就会回来。
</details>

<details>
<summary><b>手机关机重启后还要重新设置吗？</b></summary>

不用。注册了 `BOOT_COMPLETED`，开机会自动拉起服务并重排闹钟；"加锁""自启动"是系统持久设置。
</details>

<details>
<summary><b>学习通那边会显示我在用第三方工具吗？</b></summary>

作业哨兵只做读取：读课程列表、读作业列表。不签到、不交作业、不改任何数据，行为等同于你用浏览器打开学习通看作业。
</details>

<details>
<summary><b>会不会很耗电？</b></summary>

大部分时间在睡觉。每 20 分钟抓一次（一次请求几百毫秒），每分钟只是把通知文字重算一遍（纯本地计算），组件按系统节奏 30 分钟刷新。实测待机耗电可忽略。
</details>

<details>
<summary><b>多久要重新登录一次？</b></summary>

看学习通心情，通常几周到一个月。过期会收到一条"登录过期"通知，回 App 点"重新扫码登录"即可，作业数据不丢。
</details>

<details>
<summary><b>能看历史作业吗？</b></summary>

不能。只关心"还没交的、还没过期的"，已交、已过期会被过滤，本地提醒记录也跟着清理，不会无限增长。
</details>

<details>
<summary><b>桌面组件怎么搜不到？</b></summary>

入口别走错：长按桌面空白处 → 底部"小部件" → 顶部"全部应用" → 按应用名找到"作业哨兵" → 选"作业倒计时 · 4x2"。

不要从"智能助理 → 添加小部件 → 搜索"进——那是主题商店的组件市场，只收录上架的主题组件，搜不到自己装的 App。
</details>

---

## 已知限制

- **时间格式不统一**：常驻通知标题用 `3.8天`，圆环和列表用 `3天19h`。两套格式化函数（`Repo.human` / `Repo.humanShort`）并存，尚未统一。
- **接口非公开**：学习通随时可能改接口或加风控，届时需要跟着改 `Repo`。
- **`fid` 依赖 Cookie**：`backclazzdata` 返回的课程数据里没有 `fid` 字段，实际取值来自登录 Cookie。若某个账号的 Cookie 里也没有 `fid`，会回落到默认值，此时那台机器需要用「粘贴 COOKIE 绑定」把带 `fid` 的整串 Cookie 存进去。
- **仅 Android**：无 iOS / Web 端。
- **`exact alarm` 权限**：Android 14 起部分机型需要用户在系统里手动允许，否则心跳间隔会被拉长。

---

## 更新记录

### v1.1 · 2026-11-27

- **修**：按钮点了"像没反应"——原提示条在页面顶部，滚到底部按按钮时看不见，用户以为没点上会连点。
- 加：点按音效（内置 wav，媒体声道，不受系统触摸音开关限制；播放器未就绪时退化到 `ToneGenerator`）。
- 加：按压缩小 + 抬起阴影 + 松手回弹 + 波纹。
- 加：悬浮回执条（固定屏幕上方、盖在内容之上、滑入回弹、自动淡出），并加系统 Toast 兜底。
- 加：按钮忙碌态改字 + 变淡禁点，完成后还原。
- 加：失败抖动、红色回执、双响音。
- 修：免清理说明里"两件事"实际列了三件。
- 版本号升至 1.1 / versionCode 2。

### v1.0 · 2026-11-27

- 首个版本：常驻通知、4×2 桌面组件、圆环主界面、十档阶梯提醒、扫码登录与 Cookie 兜底绑定、五层保活。

---

## 隐私与免责

**拿了什么**：只有学习通登录 Cookie 和你自己的作业列表。不读通讯录、短信、相册、位置。

**存在哪**：App 私有目录（`/data/data/com.cxwatch/`），其他 App 无权访问。

**发给谁**：只发给 `chaoxing.com` 域名下的接口。没有第三方服务器、没有统计 SDK、没有广告。

**怎么用**：个人学习用途的自用工具。所用接口并非学习通公开 API，可能随时变化或失效；本项目不提供任何绕过风控、代签到、代交作业的功能。使用产生的后果由使用者自负。
