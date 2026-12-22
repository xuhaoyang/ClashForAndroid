# Clash Ultra

基于 [mihomo](https://github.com/MetaCubeX/mihomo) 内核、使用 Miuix Compose 构建的 Android 代理客户端（`com.kira.clash`）。

## 功能

- **概览**：连接状态、运行时长、实时上下行速率与累计流量、当前出口 IP/地区、Rule / Global / Direct 模式切换、核心/TUN 强制重启。
- **配置文件**：订阅链接导入、本地 YAML 导入；导入时由 mihomo 完整校验，语法或规则错误会直接显示在导入窗口，不会覆盖当前配置；校验通过后自动设为当前配置并启动核心，代理页会立即刷新；支持订阅更新（含 `subscription-userinfo` 流量信息）、编辑名称/URL、查看并直接编辑配置、删除。
- **地理数据**：内置来自 [MetaCubeX/meta-rules-dat](https://github.com/MetaCubeX/meta-rules-dat) 的 `geoip.metadb` 与 `GeoSite.dat`，启动核心时自动安装到核心目录，`GEOIP`/`GEOSITE` 规则无需先联网下载即可解析；若核心仍需要下载其他地理数据，会在响应体完整读取后才取消请求，并先写入临时文件，避免出现 `context canceled` 或残缺数据库。
- **代理**：按代理组切换节点、URL 延迟测试、延迟质量显示、选择结果持久化。重启后打开代理页会自动启动核心并等待当前配置加载；切换代理组时列表回到顶部。手动延迟测试使用标准 `https://www.gstatic.com/generate_204` 探测地址，并启用 `unified-delay` 以第二个请求的 RTT 计时，扣除 TCP/TLS 建连耗时，避免把握手时间误当作节点延迟。
- **日志**：实时接收 mihomo 日志，本地保存最近 200 条，支持清空；断线重连后自动重新订阅日志通道。
- **自定义 Hosts**：逐行校验标准 hosts 语法（IP + 一个或多个域名、IPv6、通配符域名、注释），保存后立即重载当前核心配置生效。
- **VPN 与访问控制**：VPN / 仅代理双模式、IPv6、绕过私有网络、全局/白名单/黑名单应用访问控制。
- **系统集成**：启动时自动连接（可选）、快捷设置磁贴、前台通知、开机自启（可选）、VPN 权限申请流程。
- **外观**：Miuix **0.9.5-rc06** 与 `miuix-glass`：所有页面使用 `GlassTopAppBar`、顶部栏 `GlassIconButton`、悬浮 `GlassNavigationBar`，主操作使用基于 `glassPanel` 的悬浮玻璃按钮。所有页面共享取景层并按滚动内容渐隐顶栏；主操作按钮与底部导航栏左右边缘对齐。全应用不再使用 Material3 图标或控件：顶栏、底栏与列表图标统一为 Miuix variable symbols；设置项使用 `ArrowPreference` / `SwitchPreference`，单选与复选列表使用 `RadioButtonPreference` / `CheckboxPreference`，文本输入、进度指示、下拉菜单与页面文本均使用 Miuix 组件。支持跟随系统/浅色/深色主题，以及跟随系统/简体中文/English 语言切换。

> 关闭 VPN 会真正停止核心并释放监听；更换 IPv6、私有网络或访问控制设置后，将在下次建立 VPN 时生效。

## 环境要求

- Android 7.0+（`minSdk 24`，`arm64-v8a` / `x86_64`）
- **JDK 21**
- Android SDK Platform **37.2**（API 37 minor 2）与 Build-Tools 36
- Android NDK **28.2.13676358**、CMake **3.22.1**
- Go 1.21+（已在 Go 1.26.4 验证）
- 首次构建需要网络下载 Gradle/Maven/Go 依赖；代理相关网络请按本机环境自行配置

> `miuix-glass` 依赖 `miuix-blur`（其 AAR 声明 minSdk 33）。应用仍保留 `minSdk 24`，并在 Manifest 使用 `tools:overrideLibrary="top.yukonga.miuix.kmp.blur"`；API 33 以下会自动走组件自带的纯色回退，不会采样背景。

## 本地构建

1. 初始化/配置 Android SDK 与 NDK：在项目根目录创建不纳入 Git 的 `local.properties`：

   ```properties
   sdk.dir=C:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
   ndk.dir=C:\\Users\\<you>\\AppData\\Local\\Android\\Sdk\\ndk\\28.2.13676358
   ```

2. 原生核心：`core/src/main/golang/Clash.Meta/` 已随仓库提供 mihomo 源码。构建时 Gradle 的 `GolangBuildTask` 会为 `arm64-v8a` / `x86_64` 生成 `libclash.so`，不需要额外拉取已失效的旧 submodule。

3. 构建 Debug：

   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```

4. 配置 Release 签名（`keystore.properties` 已被 `.gitignore` 忽略，**不要提交**）：

   ```properties
   storeFile=D:/path/to/your-release.jks
   storePassword=******
   keyAlias=your-alias
   keyPassword=******
   ```

   未提供 `keystore.properties` 时 Release 仍可构建，但产物未签名，无法直接安装；请自行配置。

5. 构建 Release：

   ```powershell
   .\gradlew.bat :app:assembleRelease
   ```

   输出位于 `app/build/outputs/apk/release/`。

## 技术栈

| 组件 | 版本 |
| --- | --- |
| Kotlin / Compose Compiler | 2.5.0 |
| Android Gradle Plugin / Gradle | 9.5.3 / 9.9.3 |
| Jetpack Compose BOM | 2026.12.00 |
| Miuix (`miuix-ui-android` + `miuix-glass-android`) | 0.9.5-rc06 |
| Room | 2.8.5 |
| mihomo 核心 | 随仓库提供的 Clash.Meta 源码 |

## 许可

项目沿用上游的 GPL-3.0 许可；第三方组件许可见 [NOTICE](./NOTICE) 与 [LICENSE](./LICENSE)。
