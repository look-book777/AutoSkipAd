# 开屏跳过 · AutoSkipAd for Android

在 Android 上打开应用时，自动点击能识别的开屏广告「跳过」按钮。适用于 Android 7.0 及以上，识别在手机本地完成。

[下载正式版 APK](https://github.com/look-book777/AutoSkipAd/releases/latest) · [安装与开启](#安装与开启) · [问题反馈](#问题反馈) · [English](#english) · [iPhone 版](https://github.com/look-book777/AutoSkipAdIOS)

![无障碍服务已开启时的主界面](docs/images/preview-main.png)

## 安装与开启

1. 在 Releases 的附件中下载 `AutoSkipAd.apk`，按手机提示安装。
2. 打开「开屏跳过」，点击「开启无障碍服务」，在系统列表中找到同名服务并开启。
3. 回到应用确认状态，保持「自动跳过广告」开启。首次测试时，回桌面后打开一个有开屏广告的应用。

如果 Android 13 及以上提示「受限制的设置」，在系统设置中打开「应用 → 开屏跳过」，查看右上角菜单是否提供「允许受限设置」。各品牌的设置路径可能不同。仅为你信任的安装包开启无障碍权限。

## 识别与隐私

- 只在应用刚切到前台时扫描当前窗口。新版优先识别「跳过广告」「Skip ad」等明确标签。单独的「跳过」「Skip」和带倒计时的同类按钮需要位于窗口角落。
- 服务依赖应用提供的无障碍标签和点击动作。没有标签的图片按钮、通用「关闭」、以及未暴露点击动作的按钮可能需要手动处理。
- 「尝试返回广告误跳转」属于实验功能。新版在首次设置时默认关闭，已有设置会沿用。只有会话内识别到跳过控件后才尝试返回。
- 应用使用无障碍服务读取当前窗口、执行点击。清单里没有 `INTERNET` 权限、广告 SDK 或统计 SDK。可随时在应用内关闭自动跳过，或在系统设置里关闭无障碍服务。

## 问题反馈

遇到误点、漏点或服务退出时，请在 [Issues](https://github.com/look-book777/AutoSkipAd/issues/new) 提供手机型号、Android 版本、开屏跳过版本、目标应用及其版本、复现步骤和按钮文案。截图请先遮住通知和个人信息。正式下载包的更新以 Releases 为准。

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

