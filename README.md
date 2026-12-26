# UI探针 · UiProbe

**Android 本地 UI 自动化辅助测试工具：看控件、录流程、编排业务、查回放、导出 Appium Python 代码。**

[Gitee 仓库](https://gitee.com/lyh53/uiprobe) · [Releases](https://gitee.com/lyh53/uiprobe/releases) · [更新日志](CHANGELOG.md) · [问题反馈](https://gitee.com/lyh53/uiprobe/issues)

[![Gitee Star](https://gitee.com/lyh53/uiprobe/badge/star.svg?theme=dark)](https://gitee.com/lyh53/uiprobe)
[![Gitee Fork](https://gitee.com/lyh53/uiprobe/badge/fork.svg?theme=dark)](https://gitee.com/lyh53/uiprobe)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)
![Status](https://img.shields.io/badge/status-v2.16.0%20dev-orange)

> UI探针完全在本机运行：没有账号、没有广告和统计 SDK，不申请网络权限。流程、日志和设置只保存在手机里。
> 当前开发版本为 `v2.16.0`，正式安装包以 Gitee Releases 为准；开发分支为 [`feature/brand-splash`](https://gitee.com/lyh53/uiprobe/tree/feature/brand-splash)。

## 目录

- [项目简介](#项目简介)
- [为什么用 UI探针](#为什么用-ui探针)
- [功能一览](#功能一览)
- [界面预览](#界面预览)
- [快速开始](#快速开始)
- [使用路径](#使用路径)
- [代码导出](#代码导出)
- [权限说明](#权限说明)
- [技术架构](#技术架构)
- [构建与测试](#构建与测试)
- [数据与隐私](#数据与隐私)
- [常见问题](#常见问题)
- [参与贡献](#参与贡献)
- [开源许可](#开源许可)

## 项目简介

UI探针是一款面向 Android 测试人员的本地辅助工具。它通过系统无障碍服务读取当前页面，帮助你把手机上的手工操作整理成可编辑、可回放、可导出的自动化资产：

- 用**探查**快速看清控件、属性和可用定位。
- 用**悬浮窗录制**把点击、输入、滑动和返回操作变成流程。
- 用**文件夹和编排**管理页面自动化单元与业务模块。
- 用**回放、定时和悬浮窗**反复执行，并给出失败提示。
- 用**导出**生成 Page Object、pytest 用例和 README 工程说明。

它适合 QA、手工转自动化测试的同学、Android 开发者和需要快速验证页面流程的团队。无需连接电脑，无需注册账号，也不依赖云端服务。

## 为什么用 UI探针

- **零账号、零云端**：所有数据在本机处理，流程和日志保存在应用私有目录。
- **从探查到代码的一条链路**：控件定位 → 录制 → 编辑 → 回放 → Page Object / pytest 导出。
- **为真机手工操作设计**：悬浮球、冻结探查、暂停/停止、失败重试/跳过/停止都能在手机完成。
- **简单优先的步骤编辑**：等待填秒数，点击和输入只填控件文字 / 控件 ID，不再堆叠高级概念。
- **本地工程化**：文件夹批量导出为单个 zip 压缩包、英文代码命名、README 配置说明。
- **定位更稳**：录制默认按 resource-id → 无障碍描述 → 文本，旧流程加载、回放和代码导出统一提升 resource-id。
- **变量复用**：设置 → 变量管理维护 `${变量名}`，输入步骤可引用、预览，缺失或格式错误自动标红。
- **可检验**：六类静态审查、全量 JUnit 单测、Android Lint 和 APK 构建均有命令与报告。

## 功能一览

| 模块 | 能力 |
|---|---|
| 控件探查 | 控件文本、值、描述、resource-id、类名、bounds、可点击/可输入；局部截图；冻结当前页 |
| 定位辅助 | 录制默认 resource-id → 无障碍描述 → 文本；text/textStartsWith/textContains、坐标兜底；复制 Appium Python 定位片段 |
| 流程录制 | 点击、长按、滑动、输入、返回、回车、启动应用；密码占位；草稿自动恢复；录制后命名保存 |
| 流程编辑 | 简单表单编辑、步骤改名/备注/禁用/排序、输入 `${变量}`、引用已有变量、转为变量、步骤更多操作、撤销 |
| 变量管理 | 全局变量增删改、重命名同步流程引用、输入预览、缺失/错误变量名标红提示、回放预填 |
| 文件夹 | 新建、重命名、删除、打开查看、拖拽归档、移动、更多操作中的导出与查看导出文件 |
| 编排 | 将多个流程按顺序引用组合成业务模块，支持排序、回放和定时 |
| 悬浮窗 | 探查 / 录制 / 回放三模块，回放选择与进度，暂停/停止，结束提示，贴边防误触 |
| 回放与定时 | 变量输入、定位重试、失败决策、结果记录、一次性/每天/间隔定时、开机恢复 |
| 代码导出 | 单流程下载两个 `.py`；文件夹导出为包含全部流程、README 的 `.zip` 压缩包 |
| 帮助与隐私 | 应用内「使用说明」动态动画；「数据与隐私」说明本机数据、权限和删除方式 |
| 日志 | 四级日志、关键词搜索、级别筛选、右上角清空、本地上限裁剪 |

## 界面预览

效果图以独立 HTML 保存，下载后可直接用浏览器打开：

- [v2.11 使用说明与数据隐私](docs/效果图/UiProbe-使用说明与数据隐私-v2.11.html)
- [v2.13 变量管理与 ID 优先定位](docs/效果图/UiProbe-变量管理与ID定位-v2.13.html)
- [v2.12 文件夹 ZIP 导出](docs/效果图/UiProbe-文件夹ZIP导出-v2.12.html)
- [v2.10 简化步骤编辑与无 logo 提示](docs/效果图/UiProbe-简化步骤编辑与无logo提示-v2.10.html)
- [v2.9 流程文件夹与悬浮窗回放](docs/效果图/UiProbe-流程文件夹与悬浮窗回放-v2.9.html)

> 应用内路径：设置 → 使用说明。7 个循环动画分别演示权限、探查、录制、编辑、文件夹、回放和导出。
> 这些 HTML 是各版本的设计记录；实际功能以当前版本为准，文件夹导出 zip 见 v2.12 效果图。

## 快速开始

### 环境

- Android 8.0（API 26）及以上
- 手机开启「无障碍」服务
- 手机允许「显示在其他应用上层」（悬浮窗权限）

### 五步上手

1. 从 [Releases](https://gitee.com/lyh53/uiprobe/releases) 安装 APK；当前 `v2.11.0` 为开发测试版本。
2. 打开 **UI探针**，按顶部提示开启无障碍与悬浮窗。
3. 进入「探查」页，点「显示悬浮窗，开始探查」，切到目标 App。
4. 点悬浮球展开面板，选择探查、录制或回放；录制结束后回到主应用命名并保存。
5. 在流程详情编辑步骤，或进「编排」把多个流程组合成业务模块；最后在流程/文件夹导出代码。

> 更多步骤见应用内「设置 → 使用说明」，每张卡片都带循环动画演示。

## 使用路径

| 我想做什么 | 入口 |
|---|---|
| 看当前页面控件 | 探查页 → 显示悬浮窗 → 目标 App → 悬浮球 → 冻结探查 |
| 快速做一条重复流程 | 悬浮球 → 录制 → 停止 → 命名保存 |
| 把流程放到文件夹 | 流程页长按流程卡拖拽手柄；或流程更多操作 → 移动到 |
| 选择录制保存位置 | 录制结束命名弹窗 → 保存到流程页面 / 某文件夹 |
| 修改步骤 | 步骤卡片，或步骤更多操作 → 编辑 |
| 组成业务模块 | 编排页 → 新建编排 → 添加/排序引用的流程 |
| 定时执行 | 流程/编排详情 → 定时 |
| 从悬浮窗回放 | 悬浮球 → 回放 → 选择流程 → 开始回放 |
| 导出代码 | 流程详情 → 导出自动化代码；或文件夹 → 导出 / 查看导出文件 |
| 管理或引用变量 | 设置 → 流程与变量 → 变量管理；步骤编辑的输入内容点变量芯片或写 `${keyword}` |

## 代码导出

导出的工程结构建议：

```text
appium-po-framework/
├─ pages/
│  └─ <flow_slug>_page.py       # 页面对象
├─ testcases/
│  └─ test_<flow_slug>.py       # pytest 用例
├─ config/
│  └─ environment.ini           # 设备、App、Activity、等待时间
└─ README.md                    # 流程与文件映射、配置说明
```

- 页面对象包含定位候选、操作方法和等待逻辑。
- 单条流程的「下载全部」直接下载两个 `.py` 文件，不压缩。
- 文件夹的「导出」生成一个 `.zip` 压缩包：内部包含全部流程的 `pages/`、`testcases/`、`README.md` 对应表和配置说明。
- 「查看导出文件」打开 `Download/UiProbe` 导出目录；压缩包名使用文件夹英文代码名。
- 代码命名按流程名转成英文 snake_case 文件名和 PascalCase 类名；批量导出会处理重名。
- 推荐把**流程**作为页面自动化单元、**编排**作为业务模块；详细分层见 [编排与代码导出方案](docs/编排与代码导出方案.md)。

## 权限说明

| 权限 / 能力 | 用途 | 是否必须 |
|---|---|---|
| 无障碍服务 | 读取当前应用可见控件与截图；执行录制捕获、回放点击、输入和手势 | 核心功能必须 |
| 悬浮窗 | 悬浮球、探查/录制/回放面板、全局提示条 | 录制与悬浮控制需要 |
| 通知 | 定时任务执行结果、未执行原因 | 定时任务需要 |
| 精确闹钟 | 按设定时刻触发定时任务 | 定时任务需要 |
| 开机启动 | 设备重启后恢复已保存的定时任务 | 可选恢复能力 |

应用未申请网络、位置、通讯录、相机、麦克风或外部存储权限。详细说明见应用内「设置 → 数据与隐私」。

## 技术架构

```text
AccessibilityEvent
        │
        ▼
UiProbeService ──► UiSnapshot（控件树 / 截图 / 冻结状态）
        │                   │
        │                   ├─► ProbePage / LocatorSheet
        │                   └─► 探查页与定位代码
        ├─► RecordingSession ──► FlowStore（JSON 本地文件）
        └─► ReplayEngine ─────► dispatchGesture / 节点动作
```

- **运行时**：Android `AccessibilityService` + `WindowManager` + `dispatchGesture`
- **语言**：Java 17，Android Gradle Plugin，minSdk 26 / targetSdk 34
- **界面**：原生 View、Apple HIG 风格 token、Iconsax Free Bulk 图标
- **数据**：应用私有目录 JSON + SharedPreferences；无数据库、无网络依赖
- **导出**：Android `MediaStore.Downloads` 直接写文件；不生成压缩包
- **性能**：探查页局部小图从一张共享的整屏截图裁剪，不为每个控件复制 Bitmap；截图刷新有节流与快照一致性校验
- **测试**：JUnit 4 + `scripts/test_suite.sh` 六类静态审查 + Gradle Lint

主要源码位于 `app/src/main/java/com/jobmate/uiprobe/`，模块职责见 [架构说明](docs/架构说明.md)。

## 构建与测试

环境：OpenJDK 17、Android SDK 34、Build-Tools 34.0.0、Gradle 8.7。

```bash
# 全量六类静态审查 + javac 编译 + JUnit
bash scripts/test_suite.sh

# Android 单测、Lint、APK
./gradlew clean testDebugUnitTest lintDebug assembleDebug

# 输出
# app/build/outputs/apk/debug/app-debug.apk
```

无系统 Gradle 时使用本机 Gradle 8.7：

```bash
/opt/gradle/gradle-8.7/bin/gradle clean testDebugUnitTest lintDebug assembleDebug --no-daemon
```

测试与质量规则见 [测试规范](docs/测试规范.md)，详细历史见 [测试报告](docs/测试报告.md)。每轮构建后生成简洁报告 `docs/构建测试报告.md`。

## 数据与隐私

- 没有账号体系、广告、统计或追踪 SDK；应用本身不申请网络权限。
- 流程、文件夹、编排、变量管理、录制草稿、回放记录、日志和设置保存在应用私有目录。
- 探查读取的控件文字、描述、resource-id、位置和截图用于本机界面；截图不写入磁盘。
- 密码框不记录明文，流程中只保存 `${password}` 占位；密码值只在回放时短暂保存在内存。
- 普通输入框文字会作为流程内容以明文保存在本机，请避免填写不希望落盘的敏感信息。
- 变量管理中的变量名和值保存在应用私有目录，值用于输入预览和回放预填，同样是本机明文数据。
- 导出的文件和分享内容由你主动触发；已经写到下载目录或发送给其他应用的文件需要自行管理。

完整说明见应用内「设置 → 数据与隐私」。

## 常见问题

**Q：为什么需要无障碍服务？**

A：UI探针用它读取当前页面的控件信息，并在回放时执行点击、输入和滑动。没有它，探查与录制不可用。

**Q：为什么需要悬浮窗？**

A：悬浮球和面板用于在目标 App 上方控制探查、录制和回放；全局提示也使用无图标悬浮提示条。

**Q：数据会上传到服务器吗？**

A：不会。应用没有网络权限；只有点击 Gitee 链接时由系统浏览器打开网页。

**Q：为什么流程里会出现系统插件的启动步骤？**

A：旧版本可能把 MIUI 等系统插件窗口误判为前台应用。v2.10.0 起录制会过滤不可启动的系统包；加载旧流程和回放时也会自动清理这类伪步骤。

**Q：支持哪些 Android 版本？**

A：最低 Android 8.0（API 26）。Android 11 以下不提供无障碍截图接口，只能查看控件列表。

## 参与贡献

欢迎提交 Issue、改进测试用例或提交 Pull Request：

1. 先开 Issue 描述场景、Android 版本和复现步骤。
2. 代码改动遵循当前分支和 `AGENTS.md` 的变更隔离规则。
3. 新增/修改行为后运行 `bash scripts/test_suite.sh`、Gradle 单测、Lint 和 APK 构建。
4. 使用 Conventional Commits；更新 `CHANGELOG.md`；UI 改动同步 `docs/效果图/`。
5. 仓库：`https://gitee.com/lyh53/uiprobe`。

## 开源许可

本项目以 [Apache License 2.0](LICENSE) 开源，允许商用、修改与再分发；请保留版权和许可声明。图标采用 Iconsax Free Bulk 风格，许可说明见应用内「关于 → 开源许可」。

如果 UI探针帮你减少了重复点击和定位时间，欢迎在 Gitee 点一个 Star。
