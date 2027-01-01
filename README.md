# 开屏跳过 · AutoSkipAd for Android

在 Android 上打开应用时，自动点击能识别的开屏广告「跳过」按钮。适用于 Android 7.0 及以上，识别在手机本地完成。

[下载正式版 APK](https://github.com/look-book777/AutoSkipAd/releases/latest) · [安装与开启](#安装与开启) · [问题反馈](#问题反馈) · [English](#english) · [iPhone 版](https://github.com/look-book777/AutoSkipAdIOS)

![无障碍服务已开启时的主界面](docs/images/preview-main.png)

## 安装与开启

1. 在 Releases 的附件中下载 `AutoSkipAd.apk`，按手机提示安装。
2. 打开「开屏跳过」，点击「打开无障碍设置」，在系统列表中找到同名服务并开启。
3. 回到应用确认状态显示「无障碍服务：已连接」，保持「自动跳过广告」开启。首次测试时，回桌面后打开一个有开屏广告的应用。

如果 Android 13 及以上提示「受限制的设置」，在系统设置中打开「应用 → 开屏跳过」，查看右上角菜单是否提供「允许受限设置」。各品牌的设置路径可能不同。仅为你信任的安装包开启无障碍权限。

## 无障碍服务经常断开

回到主界面先看状态。若显示「未开启」，在系统无障碍设置中检查开关。若显示「开关已开启，服务未连接」，点击「打开应用详情（后台设置）」。在 ColorOS 中通常可以进入「应用管理 → 开屏跳过 → 电池用量」开启「允许后台活动」，然后回无障碍设置重新开启服务。不同版本的菜单名称可能不同。[OPPO 官方说明](https://support.oppo.com/ma/answer/?aid=neu1280)

反馈时请附上 ColorOS 版本，以及断开前是否锁屏、清理后台或开启了省电模式。新版主界面会区分系统开关和服务连接状态。

## 识别与隐私

- 应用启动时扫描前台窗口。可以识别「跳过｜3 秒」「5 秒后跳过」「Skip ad in 5 seconds」，以及部分广告 SDK 暴露的跳过按钮标识。符合位置条件的高置信度按钮可用触屏手势补点。
- 打开「自动返回广告跳转」后，识别到广告迹象时可尝试从跳转应用返回。从桌面打开应用后 5 秒内，常见购物应用的意外跳转也可以触发返回。服务会确认目标窗口已到前台，近期的手动点击会阻止自动返回。
- 无标签、无按钮标识的纯图片广告仍需手动处理。安卓无障碍服务只能在跳转页面出现后尝试返回，应用内普通页面跳转也可能无法区分。

- 应用使用无障碍服务读取当前窗口、执行点击。清单里没有 `INTERNET` 权限、广告 SDK 或统计 SDK。可随时在应用内关闭自动跳过，或在系统设置里关闭无障碍服务。

## 问题反馈

遇到误点、漏点或服务退出时，请在 [Issues](https://github.com/look-book777/AutoSkipAd/issues/new) 提供手机型号、Android 版本、开屏跳过版本、目标应用及其版本、复现步骤和按钮文案。截图请先遮住通知和个人信息。正式下载包的更新以 Releases 为准。Actions 中的测试 APK 使用临时签名，只适合在没有安装正式版的测试设备或模拟器上试用。

## English

AutoSkipAd presses recognized app launch-ad skip buttons on Android 7.0+. It runs locally through Android Accessibility. Download `AutoSkipAd.apk` from [Releases](https://github.com/look-book777/AutoSkipAd/releases/latest), then enable **开屏跳过** in your phone’s Accessibility settings. Enable the optional redirect recovery only if you need it. When reporting a miss or a false click, include your Android version, the target app version, and the button label.

## 从源码自行编译（Windows）

项目不使用 Gradle，而是通过 [build.ps1](build.ps1) 直接调用 Google 官方命令行构建工具（`aapt2` + `javac` + `d8` + `zipalign` + `apksigner`）。

### 1. 准备工具链目录

准备一个目录（例如 `D:\android-toolchain`），需包含：

- 任意 JDK 目录（脚本会自动递归搜索其中的 `javac.exe`）
- `sdk/platforms/android-34/android.jar`
- `sdk/build-tools/34.0.0/`（含 `aapt2.exe`、`d8.bat`、`zipalign.exe`、`apksigner.bat`）

### 2. 生成签名配置

首次签名用 JDK 的 `keytool` 生成密钥，再创建本地配置文件：

```powershell
keytool -genkeypair -v -keystore my-release.keystore -storepass 你的密码 -keypass 你的密码 -alias mykey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=AutoSkipAd, OU=Dev, O=Dev"
```

在项目根目录新建 `keystore.properties`（该文件已被 `.gitignore` 忽略，不会上传到 Git）：

```properties
storeFile=D:\path\to\my-release.keystore
storePassword=你的密码
keyPassword=你的密码
keyAlias=mykey
```

### 3. 一键构建

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1 -Toolchain "D:\android-toolchain"
```

编译并签名后的 APK 位于 `app\release\AutoSkipAd.apk`。

## 项目结构

```text
app/src/main/
  AndroidManifest.xml                          清单文件（零普通权限声明）
  java/com/autoskip/adskip/MainActivity.java    主界面与开关状态管理
  java/com/autoskip/adskip/SkipAdService.java   无障碍核心：扫描、点击、防摇一摇
  res/                                         图标、布局、文案与无障碍服务配置
docs/images/                                   README 预览图
build.ps1                                      命令行一键编译、对齐与签名脚本
```

## License

基于 [MIT License](LICENSE) 开源。

