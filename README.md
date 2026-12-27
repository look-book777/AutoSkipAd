<div align="center">

# 开屏跳过（AutoSkipAd）

**37 KB 极简安装包，零联网权限，把每一秒开屏广告都省下来。**

[![最新版本](https://img.shields.io/github/v/release/look-book777/AutoSkipAd?label=%E6%9C%80%E6%96%B0%E7%89%88%E6%9C%AC&color=2F6BFF)](https://github.com/look-book777/AutoSkipAd/releases/latest)
[![安卓版本](https://img.shields.io/badge/Android-7.0%2B-brightgreen)](https://github.com/look-book777/AutoSkipAd/releases)
[![联网权限](https://img.shields.io/badge/%E8%81%94%E7%BD%91%E6%9D%83%E9%99%90-0%20%C2%B7%20%E7%BA%AF%E6%9C%AC%E5%9C%B0-success)](https://github.com/look-book777/AutoSkipAd/blob/main/app/src/main/AndroidManifest.xml)
[![License](https://img.shields.io/badge/License-MIT-blue)](LICENSE)

[**立即下载 APK 直接安装**](https://github.com/look-book777/AutoSkipAd/releases/latest/download/AutoSkipAd.apk) · [使用说明](#安装与开启教程) · [常见问题](#常见问题) · [自行编译](#从源码自行编译)

</div>

> 打开 App 先看 5 秒广告？刚坐下手一抖来个“摇一摇”跳转电商？  
> **开屏跳过**只用约 37 KB 的体积、不靠服务器、不收集任何隐私，在你看不见的几秒里悄悄点掉“跳过”，并顺手把误跳转拦回来。

![工作原理图](docs/images/how-it-works.png)

## 为什么值得装？

| 特性 | 开屏跳过 | 普通跳广告工具常见痛点 |
|---|---|---|
| **包体与依赖** | **约 37 KB**，纯 Java 手写，零第三方库、不用 Gradle | 动辄几十 MB，内置统计 SDK 拖慢启动 |
| **权限干净程度** | **零普通权限，连 INTERNET 都没有** | 要求联网、悬浮窗、后台弹出等一堆权限 |
| **防“摇一摇”跳转** | 内置自动返回拦截，支持独立开关 | 只能点按钮，跳走之后还得手动切回来 |
| **防误伤日常操作** | 手动点击后 1.5 秒豁免、权限弹窗豁免、锁屏不工作 | 容易把你正常想点的弹窗、授权框误关掉 |
| **省电克制** | 识别成功 1.5 秒后停止扫描，会话结束立即清理延迟任务 | 常驻高频扫描界面节点，后台耗电发热 |

### 细节保护（不让好工具变成“捣乱工具”）
- **不乱点弹窗**：排除了“跳过片头 / 片尾 / 教程 / 引导”等文案；“关闭”和小图标按钮有尺寸限制，不会误点全宽按钮。
- **不打断授权**：系统权限授权框、安装器界面一律不干扰。
- **不多点乱点**：每次启动最多点击 4 次，回到桌面立即停止。

## 界面预览

<div align="center">

<img src="docs/images/preview-main.png" width="320" alt="开屏跳过主界面预览">

*界面预览（开启无障碍服务后的主界面状态）*

</div>

## 安装与开启教程

1. **下载安装**：点击上方 [**立即下载 APK**](https://github.com/look-book777/AutoSkipAd/releases/latest/download/AutoSkipAd.apk)，传到手机后点击安装（按系统提示允许一次“安装未知来源应用”）。
2. **开启无障碍**：打开「开屏跳过」App，点击蓝色按钮 **开启无障碍服务**，在系统无障碍列表中找到 **开屏跳过** 并打开。
3. **允许后台运行（国产 ROM 强烈建议）**：小米 / 红米、OPPO、一加、vivo、华为、荣耀等机型，建议在系统设置里允许本应用 **自启动** 并 **关闭电池优化 / 允许后台活动**，否则系统可能在清理后台后暂停服务。
4. 回到 App，看到绿色的 **“无障碍服务：已开启”** 就大功告成了。

> **Android 13+ 提示“受限制的设置”怎么办？**  
> 这是因为你是通过侧载方式安装的 APK，谷歌限制直接开启无障碍。解决办法：  
> **系统设置 → 应用 → 开屏跳过 → 右上角菜单（⋮）→ 允许受限制的设置**。之后再回无障碍列表开启即可。

## 常见问题

**Q：它需要联网吗？会把屏幕内容传出去吗？**  
A：完全不需要联网。你可以去 `app/src/main/AndroidManifest.xml` 里查证——代码里没有声明 `INTERNET` 权限，物理上无法发起网络请求。所有识别都在手机本地完成。

**Q：为什么有些 App 还是跳不过？**  
A：目前采用的是通用关键字匹配（“跳过 / 跳過 / skip”等），个别把跳过按钮做成纯图片且无文字描述的广告可能识别不到。为保证不误点正常界面，我们刻意没有开放任意坐标盲点功能。

**Q：iPhone 能用吗？**  
A：iOS 沙盒机制不允许普通 App 这样做。如果你有未越狱的 iPhone，可以看看我做的姊妹项目 [AutoSkipAdIOS（清爽助手）](https://github.com/look-book777/AutoSkipAdIOS)（Safari 网页广告过滤 + 链接净化）。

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

基于 [MIT License](LICENSE) 开源。觉得好用的话，欢迎点右上角一颗 Star。
