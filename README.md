# Xposed-GodMode-Next（上帝模式Next）

![Platform](https://img.shields.io/badge/Android-10%2B%20(API%2029%2B)-3DDC84?logo=android&logoColor=white)
![Xposed](https://img.shields.io/badge/LSPosed-libxposed%20API%20102-00A98F)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Miuix-FF6900)
![Build](https://github.com/Cagent9527/Xposed-GodMode-Next/actions/workflows/android.yml/badge.svg)

基于现代 **libxposed API 102** 与 **Jetpack Compose + Miuix** 全面重构的 Android 界面控件屏蔽与修改模块。无需反编译目标应用，即可在任意已勾选应用中可视化点选并屏蔽广告、移除冗余按钮或修改控件属性。

---

## 主要特性

- **编辑模式直接点选与边框可视化**
  - 进入编辑模式后自动以蓝色细框标出当前界面所有可见组件，支持直接点选层级更深、面积更小的子控件，选中目标以红色高亮。
  - 编辑器悬浮工具条与属性面板重绘为浅色 Miuix 风格，支持屏蔽控件、修改尺寸/位置/透明度/文本/图片以及撤销操作。
- **全新 Miuix 风格界面与高效规则管理**
  - **应用页**：按应用分卡片展示已生效规则，支持应用名/包名搜索、A–Z 侧边字母索引快速定位，默认折叠系统应用并可一键切换筛选。
  - **规则页**：支持跨应用全局搜索、按时间或类型排序、单条规则独立启用/停用开关，长按或点击菜单进入多选模式批量删除、导出 ZIP 备份或复制 JSON 摘要。
  - **规则详情**：支持高清预览图展开/收起、规则类型标识、上一条/下一条快速切换、复制规则信息、跳转目标应用及「去这个界面重新编辑」。
- **悬浮窗（独立窗口）支持**：可屏蔽或修改 Dialog、PopupWindow、系统悬浮窗等独立窗口中的控件，编辑模式下可直接点选悬浮窗内的元素
- **个性化与实用工具**
  - 支持跟随系统深色模式与 Monet 动态取色。
  - 支持自定义编辑器悬浮工具条缩放比例（60%–140%）、透明度（30%–100%）与左右停靠位置，并提供实时预览。
  - 备份恢复前自动读取 `manifest.json` 预览确认，恢复完成后汇总成功/失败数量。
  - 内置「诊断信息」页，可随时查看模块激活状态、服务版本号、规则存储与最近运行日志。

---

## 运行环境

- Android 10 及以上系统（API 29+）
- 支持现代模块接口（**libxposed API 102**）的 Xposed 框架（如对应版本的 LSPosed 分支）

---

## 基本用法

1. 安装最新 APK，在框架管理器中启用 **上帝模式Next**，并勾选需要修改的目标应用（如需修改系统界面，请同时勾选「系统框架」或对应系统应用）。
2. 打开目标应用，在通知栏快捷入口或编辑器入口中开启编辑模式。
3. 直接点选界面中蓝框标出的目标控件，执行屏蔽或修改属性，保存并退出编辑模式后即时生效。

---

## 下载与 GitHub Actions 一键打包

### 方式一：直接下载
前往本仓库的 **[Actions](https://github.com/Cagent9527/Xposed-GodMode-Next/actions)** 或 **[Releases](https://github.com/Cagent9527/Xposed-GodMode-Next/releases)** 页面下载最新构建产物。

### 方式二：GitHub Actions 一键打包
1. Fork 本仓库到自己的 GitHub 账号。
2. 进入仓库的 **Actions** 页面，按提示点击启用 Workflows。
3. 在左侧选择 **「一键打包构建 (Build APK)」**（工作流文件 `.github/workflows/build-release.yml`），点击 **Run workflow**：
   - **Build type**：选择 `debug`（默认调试签名，可直接安装测试）、`release`（发布构建）或 `both`（同时构建）。
   - **Run unit tests**：是否在打包前运行 JVM 单元测试与架构边界检查（默认开启）。
   - **Create GitHub Release**：勾选后构建完成自动发布 Release 并附带 APK。
4. 等待数分钟构建完成，在运行详情页底部的 **Artifacts** 即可直接下载 `GodMode-Next-v*-*.apk`。

---

## 本地编译

环境要求：JDK 17、Android SDK（需安装 `platforms;android-37.2`）。

```bash
# 必须完整克隆，app/build.gradle 依赖 git 提交计数生成 versionCode
git clone https://github.com/Cagent9527/Xposed-GodMode-Next.git
cd Xposed-GodMode-Next

# 构建 Debug APK
./gradlew :app:assembleDebug

# 构建 Release APK
./gradlew :app:assembleRelease
```
---

## 致谢

- [Xposed-GodMode-Pro](https://github.com/firesahc/Xposed-GodMode-Pro)（firesahc）—— 本项目基于该项目二次开发
- [Xposed-GodMode](https://github.com/kaisar945/Xposed-GodMode)（kaisar945）—— 最初的开创者
- [Miuix](https://github.com/compose-miuix-ui/miuix) —— HyperOS 风格 Jetpack Compose 组件库

---

## 许可证

本项目遵循 [GPL-3.0](LICENSE) 开源许可证。
