# 浙师大助手 Android App（`zjnu-campus-app`）

基于 Kotlin + Jetpack Compose + Material 3 + OkHttp + WorkManager 构建的原生 Android 应用，内置：

1. **自动同步课表（正方教务 `jwdd.zjnu.edu.cn/sso/jziotlogin` → `jwglxt`）**
   - 登录后一键/后台定时（`WorkManager` 每 12 小时）拉取最新课表与官方 1–13 节作息时间表（`08:00`–`21:10`）并缓存离线查看；
   - 支持 **周课表网格** 与 **今日课程** 双视图、学期切换、周次切换、自定义第 1 周周一日期、课程详情弹窗；
   - 一键导出标准 **`.ics` 日历文件**（带 15 分钟课前提醒，直接分享导入系统日历）。
2. **统一身份认证 + 交互式二验（`webvpn.zjnu.edu.cn` / `authserver`）**
   - 原生 Kotlin 复刻 WRDVPN `AES-128-CFB` 域名编码、CAS 前端 `AES-128-CBC` 密码加密、`/bfp/info` 设备标识注册与 `checkNeedCaptcha.htl` 预检；
   - 支持企业微信 / 短信 / 邮箱动态码与安全令牌 OTP 的交互式二验、120s 冷却倒计时与「信任此设备」，会话与 `bfp` 持久化在应用私有存储中（绝不落盘明文密码）。
3. **体育场馆看板 & 手动单笔预约 & 我的预约（`tycg.zjnu.edu.cn`）**
   - 全校 7 个场馆实时空闲场地查询与日期切换；
   - 点选空闲场地弹出手动确认单（默认开启 Dry-Run JSON 预览，关闭预览并人工点击确认后才发送单次 `CreateOrder` 请求）；
   - 我的预约记录查询（`api/court/getMyCourt`）。
4. **应用内云更新（GitHub Releases + 镜像加速 + SHA-256 校验）**
   - 启动时静默检查或「账号 → 应用云更新」手动检查新版本；
   - 支持填 `owner/repo`（自动读取 `releases/latest/download/version.json`）或任意 `https://` `version.json` 地址；
   - 支持可选镜像加速前缀（如 `https://ghfast.top/`），镜像异常时自动回退直连；下载后强制校验 SHA-256 再拉起系统安装器覆盖更新（保留 WebVPN 登录态与课表）。

## 构建与安装

```powershell
# 运行单元测试并打包 Debug APK
.\gradlew.bat testDebugUnitTest assembleDebug

# 输出 APK 位置
# app\build\outputs\apk\debug\app-debug.apk
```

将 `app\build\outputs\apk\debug\app-debug.apk` 传到 Android 手机（Android 8.0+）点击安装，或连接 USB 调试后运行 `adb install -r app\build\outputs\apk\debug\app-debug.apk`。

## 云更新一键发版（GitHub Releases）

1. 在 GitHub 上新建一个**公开（Public）**仓库，例如 `YourName/zjnu-campus-app`（本仓库无需上传代码也可直接只用 Releases，且项目不含任何账号密码或 Cookie）。
2. 电脑端登录一次 GitHub CLI（可选，不登也可网页手动拖文件）：
   ```powershell
   gh auth login
   ```
3. 运行本地一键打包发布脚本：
   ```powershell
   # 首次指定仓库（会自动记住到 .release-config.json），生成 dist\v1.1.0\ 下的 APK 与 version.json
   .\scripts\release.ps1 -Repo "Orlando1337/zjnu-go" -Notes "新增云更新" -Upload

   # 后续每次发新版（自动递增 versionCode 与 versionName，编译、算 SHA-256 并上传最新 Release）
   .\scripts\release.ps1 -Bump -VersionName "1.2.0" -Notes "本次更新说明" -Upload
   ```
4. 手机端已默认内置 `Orlando1337/zjnu-go`（也可在「账号 → 应用云更新」修改），以后每次新发 Release 打开 App 即可直接下载更新。
