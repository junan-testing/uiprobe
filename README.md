# UI辅助测试（UiProbe）v2.0.0

[Gitee 仓库](https://gitee.com/lyh53/appium-ui-probe)

Android 无障碍测试工具：探查当前应用控件并生成 Appium 定位信息；悬浮窗录制全部动作生成可编辑流程，保存在流程库中。

## 使用

1. 安装 `UI辅助测试-v1.2.0.apk`。
2. 打开应用，点「去开启」。
3. 在系统「无障碍 → 已安装的服务」中开启「UI辅助测试」。
4. 切到目标应用并停留约一秒，让工具采集控件和截图。
5. 回到「UI辅助测试」，查看包名和控件列表；每行上方是该控件的局部小图。
6. 点某一行会复制该控件的完整定位信息，点「复制全部」会复制全部控件信息。

## 流程录制（v2.0.0 第一期）

1. 底部页签切到「流程」，点「开始录制」（需无障碍 + 悬浮窗两个权限，首次有三步引导）。
2. 切到目标应用正常操作：点击、长按、滑动、输入、返回都会被记录；密码输入不记明文，存 `${password}` 变量占位。
3. 悬浮窗可暂停/继续、撤销上一步；点「停止」结束，流程自动存入流程库。
4. 点开流程可编辑每步定位方式（文本/文本开头/文本包含/描述/资源 ID）、改名、备注、禁用、拖拽排序、手动插入步骤、导出 JSON。
5. 录制中断（被系统杀掉等）后草稿自动保存，回来可继续录制或丢弃。

回放执行与引用组合为第二期；Markdown 规范代码生成（pytest+PO / KDT）暂缓。

## 局部小图

- 每行上方显示控件及其附近区域，目标控件用蓝色框标出，其余区域轻微压暗。
- 小图从一张共享的整屏截图裁出，不为每个控件复制 Bitmap。
- 截取逻辑保留控件周围上下文：留白不少于约 22dp，并参考控件尺寸扩大裁剪范围。
- 占据屏幕面积超过 55% 的大容器不生成小图，避免又变回整屏图。
- 没有可用截图（Android 10 及以下、受保护页面或截图失败）时不显示图区，而不是放空白占位。
- 截图宽度上限 1080 像素，保证局部图清晰度。
- 节点变化后旧截图会被丢弃；只有同一快照的截图才会显示，避免图文错位。
- 截图刷新有约 1.1 秒节流，输入值变化会重新采集。

## 输出内容

每个控件输出：

```text
name=登录按钮 | value=登录 | desc=登录按钮 | id=com.demo:id/btn_login | class=android.widget.Button | bounds=[10,20][110,70] | clickable=true
```

- `name`：无障碍名称，优先取 `content-desc`，其次取输入框提示或文本。
- `value`：控件当前文本；密码框不读取内容。
- `id` / `class`：资源 ID 和完整类名。
- `bounds`：屏幕坐标，格式与 Appium 的 bounds 一致。
- `clickable`：是否可点击。

## 界面风格

按 Apple 设计规范重构，配色和排版 token 对齐求职助手的 apple-design-skill 实现：

- 背景 `#F4F6FB`，白色 16dp 圆角分组卡片，大标题 30sp，正文 14–15sp。
- 主按钮 `#0071EC` 白字，次按钮浅蓝底蓝字；按钮高度 44dp，带按压缩放反馈。
- 列表行有轻微圆角局部图、内缩分隔线、名称/值/id 三层信息。
- 跟随系统深浅色模式，深色使用 `#0B0E14` 背景、`#171B24` 卡片和 `#0A84FF` 强调色。
- 探查只读取当前屏幕；流程与录制草稿保存在应用私有目录，不联网、不上传。

## 代码结构

```
app/src/main/java/com/jobmate/uiprobe/
  MainActivity.java       探查/流程双页签、流程库、步骤编辑、权限引导
  UiProbeService.java     无障碍事件、控件采集、截图、录制事件捕获
  OverlayController.java  录制悬浮窗（胶囊/面板、拖动贴边）
  RecordingSession.java   录制会话状态与草稿自动保存
  RecorderLogic.java      输入合并、滚动合并、重复点击去重（可单测）
  Flow.java / FlowStep.java  流程与步骤模型、排序与撤销（可单测）
  FlowJson.java           流程 JSON 序列化（无第三方库，可单测）
  FlowStore.java          流程与草稿本地持久化
  UiSnapshot.java         服务到界面的内存快照
  UiNode.java             控件名称/值/定位信息
  NodeCropView.java       局部截图的裁剪和绘制
  CropMath.java           裁剪几何计算（可单测）
  NameSet.java            文本清理与去重
```

## 构建

环境：OpenJDK 17、Android SDK 34、Build-Tools 34.0.0、Gradle 8.7。

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

也可以执行统一检查脚本：

```bash
bash scripts/preflight.sh
```

本机已有系统 Gradle 时：

```bash
/opt/gradle/gradle-8.7/bin/gradle :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。

## 已知限制

- 无障碍树由目标应用决定，部分自绘控件可能没有名称或资源 ID。
- Android 11 以下的系统不提供无障碍截图接口，只能查看控件列表。
- 受保护页面（FLAG_SECURE）无法截图；快速切换页面时，截图和控件可能晚一拍。
- 本版未做真机验证；录制事件识别、悬浮窗交互需真机确认。

## 文档

- [架构说明](docs/架构说明.md)
- [测试报告](docs/测试报告.md)
- [更新日志](CHANGELOG.md)
- [贡献与开发流程](CONTRIBUTING.md)

## 版本

- v2.0.0（2026-12-24）：悬浮窗录制全部动作、流程库与定位编辑、拖拽排序、草稿恢复。
- v1.2.0（2026-12-22）：移除整屏预览；每行显示局部截图；按 Apple 风格重做界面并支持深色模式。
- v1.1.0（2026-12-22）：新增控件值、Appium 定位信息和截图。
- v1.0.0（2026-12-22）：首个本地无障碍控件提取版本。
