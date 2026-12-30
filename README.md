# CSU Guanjia · 中南管家

[![Windows v5.1.0](https://img.shields.io/badge/Windows-v5.2.0-0078D4)](https://github.com/kausio/CSU-guanjia/releases/tag/v5.2.0)
[![macOS v5.1.0](https://img.shields.io/badge/macOS-v5.2.0-24292f)](https://github.com/kausio/CSU-guanjia/releases/tag/v5.2.0)
[![Android v4.31.0](https://img.shields.io/badge/Android-v4.33.0-3DDC84)](https://github.com/kausio/CSU-guanjia/releases/tag/v4.33.0)
[![iPhone 随身版](https://img.shields.io/badge/iPhone-随身网页版-111827)](#iphone-随身版)
[![Java 17](https://img.shields.io/badge/Java-17-EA2D2E)](#编译与打包)

中南管家是面向中南大学学生的非官方校园工具集，提供 **Windows 电脑版**、**macOS 桌面版**、**Android 手机版** 与 **iPhone 随身版（内置于电脑端）**。除多账号与定时打卡外，还集成周视图课表、考试安排、畅课作业与课件批量下载、大物实验课表与分项成绩、体测成绩查询（CSU 课外体育）、校园卡、空教室、邮箱、图书借阅与 AI 校园助手。

**[Windows 电脑版 5.2.0](https://github.com/kausio/CSU-guanjia/releases/download/v5.2.0/ZhongnanGuanjia-windows-5.2.0.exe)** · **[macOS 桌面版 5.2.0](https://github.com/kausio/CSU-guanjia/releases/download/v5.2.0/ZhongnanGuanjia-macOS-x64-5.2.0.dmg)** · **[Android 手机版 4.33.0](https://github.com/kausio/CSU-guanjia/releases/download/v4.33.0/ZhongnanGuanjia-android-4.33.0.apk)** · [iPhone 随身版](#iphone-随身版) · [所有版本](https://github.com/kausio/CSU-guanjia/releases)

[快速上手](#快速上手) · [功能清单](#功能清单) · [iPhone 随身版](#iphone-随身版) · [日常排查](#日常排查) · [项目架构](#项目架构) · [编译与打包](#编译与打包) · [数据与隐私](#数据与隐私)

> 请仅使用本人账号并遵守学校相关规定。**「立即打卡」会向智慧学工发起真实提交，不是连接测试。** 设备关机、休眠、断网或认证失效均可能影响定时任务，请以学校官方系统记录为准。

---

## 快速上手

### 发布文件

| 发布文件 | 平台 | 说明 | SHA-256（前 16 位） |
| --- | --- | --- | --- |
| [ZhongnanGuanjia-windows-5.2.0.exe](https://github.com/kausio/CSU-guanjia/releases/download/v5.2.0/ZhongnanGuanjia-windows-5.2.0.exe) | Windows x64 | 单文件免安装，内置精简 JRE（29.7 MB） | `695b549fb5eb131f` |
| [ZhongnanGuanjia-macOS-x64-5.2.0.dmg](https://github.com/kausio/CSU-guanjia/releases/download/v5.2.0/ZhongnanGuanjia-macOS-x64-5.2.0.dmg) | macOS（Intel / Apple Silicon Rosetta 2） | 磁盘映像，内置精简 JRE 17（32.4 MB） | `ed3a9ff57dd25413` |
| [ZhongnanGuanjia-android-4.33.0.apk](https://github.com/kausio/CSU-guanjia/releases/download/v4.33.0/ZhongnanGuanjia-android-4.33.0.apk) | Android 7.0+ | 零第三方依赖原生 APK（692 KB） | `491d609e319df468` |

- **Windows 安装**：下载后直接双击运行，无需额外安装 Java。如弹出 SmartScreen「已保护你的电脑」，点击 **「更多信息」→「仍要运行」**。可使用 `Get-FileHash .\ZhongnanGuanjia-windows-5.2.0.exe` 核对校验值。
- **macOS 安装**：打开 `.dmg` 将 **ZhongnanGuanjia** 拖入「应用程序」后启动。因未经过 Apple 开发者公证，首次打开若提示无法验证开发者，请在 **「系统设置 → 隐私与安全性」** 中点击「仍要打开」；Apple Silicon（M1–M4）Mac 首次运行时如提示安装 Rosetta 2，按系统引导确认即可。
- **Android 安装**：下载 APK 点击安装，首次自签名安装允许「未知来源应用」即可；后续新版可直接覆盖升级，不丢失本地数据。
- **自动更新**：电脑版与安卓版每次启动均会静默检查 `version.json`，发现新版时弹窗提醒，支持一键下载替换。

### 第一次使用

1. **保存统一身份认证**：打开软件后在首页点击 **「一键登录 / 重新同步」**（或进入「设置 → 账号与安全」），输入学号与统一身份认证密码。
2. **同步校园数据**：一键同步会自动拉取打卡状态、校园卡余额、畅课作业待办与长沙校区实时天气；课表、考试、大物实验、邮箱、图书首次在对应页面点击登录按钮完成一次浏览器会话捕获，之后自动保留。
3. **开启定时打卡（可选）**：进入「打卡」页，勾选「启用定时打卡」并填写 24 小时制时间点（如 `21:30,22:00`）。关闭主窗口时电脑版会自动最小化到右下角系统托盘后台运行。

---

## 功能清单

| 模块 | 主要能力 |
| --- | --- |
| **周视图课表** | 打开即定位当前教学周；支持教务导入、手动增删改、冲突课程并排分列、导出 `.ics` 日历文件 |
| **打卡与定时** | 多账号状态查询与批量打卡、多时间点定时自动触发、系统托盘常驻与单实例防多开；Android 端启动自动申请忽略电池优化，并提供各厂商自启动/后台管理入口 |
| **大物实验** | 浏览器登录拉取全部教学周实验课表与每次实验总成绩/分项成绩（预习、操作、报告），一键合并导入主课表 |
| **体测成绩** | 学号直连 CSU 课外体育平台（run.csu.edu.cn）：体测总评、各项成绩等级与得分、体测明细、课外锻炼计划成绩（摸底测试等）与跑步证书 |
| **畅课与课件** | 统一身份认证静默拉取畅课待办；支持按课程批量下载课件到本地文件夹 |
| **考试与学习平台** | 教务考试时间、考场、座位号与倒计时；内置学习通、智慧树、提醒事项与空教室查询 |
| **校园生活** | 校园卡余额（自动续期）、长沙校区实时天气与带伞提醒、校园邮箱收件箱、图书借阅 |
| **AI 校园助手** | 支持 DeepSeek / 通义千问 / 智谱 GLM / Kimi / 硅基流动等 OpenAI 兼容接口，自动注入课表、考试、作业与天气上下文 |

---

## iPhone 随身版

电脑版内置基于 JDK 17 `jdk.httpserver` 的本地 Web 服务（默认端口 `18920`），带 **6 位随机安全口令保护**。电脑开着时，iPhone 可通过 Safari 访问并「添加到主屏幕」作为全屏伴侣应用使用。

```text
iPhone Safari（同 Wi-Fi 或 Tailscale 5G）
    │  6 位安全口令鉴权（未授权返回 401）
    ↓
电脑版内置服务（0.0.0.0:18920）
    ├─ 读取本地同步缓存 → 首页 / 本周周课表 / 作业与考试 / 大物实验成绩
    ├─ 课表增删改同步  → 点空白格加课、编辑/删除，实时写回电脑端课表
    └─ 远程执行能力    → 触发电脑端打卡、数据同步、AI 校园助手问答
```

### 连接步骤

1. **电脑端开启**：点击电脑版右上角 **「iPhone 随身版」→「开启随身服务」**（开启后重启软件自动保持开启）。
2. **首次放行防火墙**：点击弹窗中的 **「复制防火墙放行命令」**，在 Windows 管理员终端粘贴执行一次放行 `18920` 端口。
3. **手机打开**：
   - **同一 Wi-Fi / 热点**：复制弹窗里的局域网直达链接，用 iPhone **Safari** 打开。
   - **外出 5G 流量连宿舍电脑**：电脑与 iPhone 登录同一免费 [Tailscale](https://tailscale.com/download) 账号，弹窗会自动识别电脑的 `100.x.y.z` 永久固定地址，复制 5G 直达链接用 Safari 打开即可。
4. **添加到主屏幕**：在 Safari 点底部 **「分享 → 添加到主屏幕」**，以后点桌面图标全屏直达。

---

## 日常排查

| 现象 | 处理方法 |
| --- | --- |
| iPhone 打开随身版一直转圈 / 连不上 | 依次确认：① 电脑顶栏显示 `● iPhone 已开启`；② 已执行防火墙放行 `18920` 端口；③ 远程访问时确认使用 `http://100.x.y.z:18920` 且不要在微信内置浏览器打开。 |
| 电脑开着 Clash 等代理时 Tailscale 很慢或连不上 | 在代理软件的 TUN 路由排除中加入 `100.64.0.0/10`，并将 `tailscaled.exe`、`tailscale.exe`、`tailscale.com` 设为 `DIRECT` 直连。 |
| 定时打卡到点未执行 | 确认电脑未进入休眠（电源设置「接通电源时睡眠」改为「从不」）、中南管家在右下角托盘运行且已保存账号密码。 |
| 浏览器辅助登录未自动捕获 | 登录完成进入目标系统首页后，点击弹窗里的「我已登录完成」手动触发读取。 |
| 想要彻底退出或清除数据 | 右键托盘图标点「退出」可彻底终止后台；右上角头像点「一键退出登录」会清除全部本地密码、Cookie 与缓存。 |

---

## 项目架构

| 目录 / 模块 | 职责 |
| --- | --- |
| `app/src/main/java/com/csu/dk/core/` | 统一身份认证（CAS）、HTTP 会话、打卡核心流程、登录保护、体测成绩查询（TiceClient） |
| `app/src/main/java/com/csu/dk/schedule/` | 课表数据模型、周次计算、节次时间与冲突分列布局 |
| `app/src/main/java/com/csu/dk/lms/`、`lab/`、`exam/` | 畅课待办与课件解析、大物实验课表与分项成绩、考试安排 |
| `app/src/main/java/com/csu/dk/ecard/`、`mail/`、`library/`、`classroom/`、`weather/`、`ai/` | 校园卡、邮箱、图书、空教室、天气与 AI 模型配置 |
| `desktop/src/com/csu/dk/desktop/` | Windows Swing 桌面端界面、托盘常驻、单实例锁与自动更新（含体测成绩页 TicePage） |
| `desktop/.../MobileWebServer.java`、`MobileWebUi.java` | 内置 iPhone 随身版 HTTP API 与 6 标签移动端界面 |
| `tools/build_desktop.ps1`、`tools/build_apk.ps1` | Windows 单文件 EXE（含 jlink 运行时）与 Android 签名 APK 构建脚本 |

---

## 编译与打包

需要 **JDK 17**（构建 Android APK 另需 **Android SDK API 34**）。

```powershell
# 构建 Windows 电脑版（自动运行 --selftest 并封装单文件 EXE）
powershell -ExecutionPolicy Bypass -File tools\build_desktop.ps1

# 运行完整自动化校验
java -jar desktop\build\dist\ZhongnanGuanjia\app\zhongnan-guanjia.jar --selftest
java -jar desktop\build\dist\ZhongnanGuanjia\app\zhongnan-guanjia.jar --mobilecheck
java -jar desktop\build\dist\ZhongnanGuanjia\app\zhongnan-guanjia.jar --uicheck
java -jar desktop\build\dist\ZhongnanGuanjia\app\zhongnan-guanjia.jar --sizecheck

# 构建 Android 签名版 Release APK
powershell -ExecutionPolicy Bypass -File tools\build_apk.ps1
```

---

## 数据与隐私

| 平台 | 本地存储位置 | 敏感凭据保护 |
| --- | --- | --- |
| Windows | `%USERPROFILE%\.csu-dk\` | 账号密码、Cookie 与 API Key 经本地加密存储，不上传第三方 |
| Android | 应用私有目录 `SharedPreferences` | 令牌与敏感字段经 `AndroidKeyStore` 加密存储 |

- 软件仅直连中南大学相关业务站点、用户自行配置的 AI 接口以及 GitHub 更新清单，无任何统计埋点或第三方中转服务器。
- 打卡底层协议参考自 [barkure/csu_dk_cli](https://github.com/barkure/csu_dk_cli)。本项目与中南大学官方无关，仅供个人学习与校园效率提升使用。
