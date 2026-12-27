# 开屏跳过（AutoSkipAd）

极简、零权限、无广告的 Android 开屏广告自动跳过工具，基于系统**无障碍服务（AccessibilityService）**实现，内置“摇一摇”跳转拦截。

- 包名：`com.autoskip.adskip`
- 大小：约 37 KB（纯 Java 编写，无任何第三方库、无 Gradle 依赖）
- 兼容：Android 7.0（API 24）及以上
- 姊妹项目（iOS 版）：[look-book777/AutoSkipAdIOS](https://github.com/look-book777/AutoSkipAdIOS)

## 功能特性

- **自动跳过开屏广告**：打开非系统应用后的 8 秒内，扫描界面中的“跳过 / 跳過 / skip”及小型“关闭 / close / ×”按钮并点击；匹配成功后自动把剩余扫描窗口缩短到 1.5 秒，减少耗电和误点。
- **拦截“摇一摇”误跳转**：防止开屏广告摇一摇跳转到电商或浏览器应用，自动执行返回键回到原应用。
- **防误触与日常使用保护**：
  - 用户手动点击后的 1.5 秒内发生跳转，视为正常操作，不触发防跳返回。
  - 系统应用、权限授权弹窗、应用安装器一律不按返回。
  - 息屏或锁屏状态下停止一切点击与返回行为。
  - 排除了“跳过片头 / 片尾 / 教程 / 引导”等非开屏广告文案；单次启动最多点击 4 次。
- **独立开关**：应用内可分别开关“自动跳过广告”和“拦截摇一摇误跳转”。

## 隐私与安全

- **零普通权限**：`AndroidManifest.xml` 中没有申请任何普通权限，**没有联网权限（INTERNET）**，不收集、不上传任何数据。
- 唯一的敏感能力是**无障碍服务**（用于读取屏幕按钮文字并模拟点击，这是所有同类工具的原理），完全在本地运行。

## 下载与安装（普通用户）

1. 到本仓库右侧 [**Releases**](https://github.com/look-book777/AutoSkipAd/releases) 页面下载 `AutoSkipAd.apk`。
2. 把 APK 传到手机并点击安装（需在系统弹窗中允许“安装未知来源应用”）。
3. 打开「开屏跳过」，点击“开启无障碍服务”，在系统无障碍列表中找到「开屏跳过」并打开。
4. **Android 13 及以上提示“受限制的设置”**：先进入 **系统设置 → 应用 → 开屏跳过**，点右上角菜单选择 **允许受限制的设置**（部分国产系统菜单文字略有差异），再返回开启无障碍服务。
5. 开启后确认应用内显示“无障碍服务：已开启”。部分国产 ROM（小米/红米、OPPO、vivo、华为等）还需在系统设置里允许该应用**后台自启动 / 忽略电池优化**，防止系统杀后台导致失效。

## 从源码自行编译（Windows）

项目不使用 Gradle，而是通过 [build.ps1](build.ps1) 直接调用 Google 官方命令行构建工具（`aapt2` + `javac` + `d8` + `zipalign` + `apksigner`）。

### 准备工具链目录

准备一个目录（例如 `D:\android-toolchain`），目录结构需包含：

- `jdk-17`（或任意包含 `javac.exe` 的 JDK 目录，脚本会自动搜索）
- `sdk/platforms/android-34/android.jar`
- `sdk/build-tools/34.0.0/`（含 `aapt2.exe`、`d8.bat`、`zipalign.exe`、`apksigner.bat`）

### 生成签名配置（仅本地保存，已被 .gitignore 忽略）

首次签名可以用 JDK 的 `keytool` 生成密钥，再创建 `keystore.properties`：

```powershell
keytool -genkeypair -v -keystore my-release.keystore -storepass 你的密码 -keypass 你的密码 -alias mykey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=AutoSkipAd, OU=Dev, O=Dev"
```

在项目根目录新建 `keystore.properties`（该文件已在 `.gitignore` 中忽略，不会被上传）：

```properties
storeFile=D:\path\to\my-release.keystore
storePassword=你的密码
keyPassword=你的密码
keyAlias=mykey
```

### 一键构建

在项目根目录用 PowerShell 执行：

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1 -Toolchain "D:\android-toolchain"
```

构建产物输出在 `app\release\AutoSkipAd.apk`。

## 项目结构

```text
app/src/main/
  AndroidManifest.xml                          清单文件（零普通权限声明）
  java/com/autoskip/adskip/MainActivity.java    主界面与开关状态管理
  java/com/autoskip/adskip/SkipAdService.java   无障碍服务核心逻辑（扫描、点击、防摇一摇）
  res/                                         图标、布局、字符串与无障碍服务配置
build.ps1                                      命令行一键编译、对齐与签名脚本
```

## License

本项目基于 [MIT License](LICENSE) 开源。
