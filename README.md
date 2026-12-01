# FlymeHelper (Flyme 12+ / Modern libxposed API 101–102)

全新重构的 Flyme 系统增强 Xposed 模块，基于 **Jetpack Compose (Material 3)**、**`libxposed:api/service 102.0.0`** 与 **`DexKit 2.3.1`** 构建，针对 **Flyme 12.7.0.0A (Android 16)** 真机反编译适配。

## 核心架构特性

- **纯现代 libxposed API 101 / 102**：
  - 使用 `META-INF/xposed/`（`module.prop`、`java_init.list`、`scope.list`）与 `XposedModule` 拦截器链。
  - 原生支持 **API 102 模块热重载**（`autoHotReload=true`）与 **`RemotePreferences`** 跨进程实时配置同步，无需 `XSharedPreferences` / `PreferencesProvider`。
  - 全部功能均采用纯方法 Hook（不依赖已被 API 100+ 移除的资源 Hook）。
- **DexKit 2.3 动态特征查找 + 版本指纹缓存**：
  - 强混淆目标（天气、浏览器、系统更新、主题中心广告模块、包安装器兜底）首次加载时自动执行 DexKit 字节码特征搜索，按目标 APK 指纹缓存于 `code_cache/flyme_helper_dexkit/`，后续启动零开销。
- **Jetpack Compose + Material You (MD3)**：
  - 动态取色与深色模式自适应，内置作用域一键申请、API 102 运行进程热重载、Root 快捷重启组件与系统应用冻结管理。

## 已适配功能模块（基于 Flyme 12.7.0.0A 实测）

1. **SystemUI (`com.android.systemui`)**
   - 状态栏图标精细隐藏（已剔除闹钟/HD/无卡/震动/实时网速等 Flyme 12.7 原生自带项，保留蓝牙/定位/热点/VPN/USB 调试/流量监控/SIM1/SIM2/Wi-Fi/时钟/电池/通知应用图标）
   - 状态栏时钟格式定制（秒数继承与刷新、星期、中文时段、AM/PM、英文星期、`SimpleDateFormat` 自定义）
   - 自定义运营商名称、隐藏开发者选项风险警告、禁用全屏充电动画（保留拔线亮屏）、自定义侧滑返回震动时长、电量百分比追加 `%`
2. **Flyme 桌面 (`com.meizu.flyme.launcher` 13.0.0)**
   - 隐藏桌面图标及文件夹标签文字（同步处理 Flyme 13 蓝点/推送自绘标题）
   - 桌面网格布局覆盖（`4×5` / `5×5` / `5×6` / `5×7` / `6×6`，超 6 行自动缩放 `FlymeDeviceProfile` 行高防止越界）
   - 无损不删库隐藏应用（抽屉 + 小部件 + 主屏/文件夹/Hotseat/侧滑检索全覆盖，取消隐藏后原位恢复）
3. **应用安装器与系统更新 (`com.android.packageinstaller` / `com.meizu.flyme.update`)**
   - 启用 Android 原生应用安装界面（精准作用域于 `InstallStart#onCreate`，不影响卸载提示与通知）
   - 拦截系统更新检测/消除设置小红点/屏蔽更新通知与夜间自动升级倒计时（不卡“检查更新”转圈，不拦截手动本地刷机）
   - 捕获 OTA 固件更新包版本、大小、校验摘要与下载地址至 Xposed 日志
4. **广告屏蔽与界面净化 (`com.android.browser` / `com.meizu.flyme.weather` / `com.meizu.customizecenter`)**
   - 跨 App 通用拦截魅族原生广告底座、聚合广告 SDK 与 WebView `mzAd` 桥接
   - Flyme 浏览器（`12.10.0`）：开屏、自建插屏、搜索直达/结果页广告、菜单/导航/下载推荐页与信息流广告屏蔽
   - Flyme 天气（`54.3.60`）：开屏、资讯流、首页预测卡片与详情页广告屏蔽（安全处理 `CountDownLatch` 防卡顿）
   - 个性化主题中心（`12.5.0`）：仅屏蔽开屏、插屏与信息流广告

## 本地构建与正式签名

环境要求：JDK 21、Android SDK (`platforms;android-37.0`, `build-tools;37.0.0`)。

```bash
./gradlew assembleRelease
```

产物输出：`app/build/outputs/apk/release/app-release.apk`

- **本地正式签名**：在仓库根目录创建未跟踪的 `keystore.properties`（已被 `.gitignore` 排除），配置 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`；未配置时自动回退至 `debug` 签名以便本地调试。
- **GitHub Actions 自动发版**：推送 `v*` 标签（如 `git tag v1.0.3 && git push --tags`）即可通过 [.github/workflows/release.yml](.github/workflows/release.yml) 使用仓库 Secrets 中的正式密钥自动编译、校验签名并发布 GitHub Release。
