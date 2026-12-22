# 贡献与开发流程

## 分支模型

| 分支 | 用途 |
|---|---|
| `main` | 可发布、已发布版本；每次发布在此打 annotated tag |
| `develop` | 日常开发集成分支 |
| `feature/<主题>` | 从 `develop` 创建的新功能分支，完成后合并回 `develop` |
| `release/vX.Y.Z` | 从 `develop` 创建，只做发布修复；完成后合并 `main`、打标签并回并 `develop` |
| `hotfix/<问题>` | 从 `main` 创建的紧急修复，合并 `main` 和 `develop` |

当前发布基线为 `v1.2.0`，`main` 与 `develop` 指向同一提交。

## 开发流程

1. 从最新 `develop` 创建功能分支：
   ```bash
   git switch develop
   git pull --ff-only
   git switch -c feature/功能名
   ```
2. 完成代码、资源和必要测试。
3. 本地执行：
   ```bash
   bash scripts/preflight.sh
   ```
4. 同步文档：
   - 用户可感知的变化 → [CHANGELOG.md](CHANGELOG.md)
   - 界面或交互走查 → [docs/测试报告.md](docs/测试报告.md)
   - 架构边界或坐标流程变化 → [docs/架构说明.md](docs/架构说明.md)
5. 提交并推送功能分支，在 Gitee 发起合并请求，合并回 `develop`。
6. 发布时按语义化版本更新 `app/build.gradle.kts`、README 和 CHANGELOG，合并 `main` 后打标签。

## 提交信息规范

使用 Conventional Commits：

```text
feat: 新增控件局部截图裁剪
fix: 修复截图与节点错位
docs: 补充架构说明
refactor: 精简列表行布局
test: 增加裁剪几何单元测试
chore: 更新构建与交付配置
```

一次提交只做一件事；不要在提交信息里放凭据、账号令牌或本机绝对路径。

## 代码约定

- Java 17；不引入不必要的第三方依赖，保持单 Activity + 单无障碍服务结构。
- UI 用 Java 以代码构建，颜色必须同时提供 `values/colors.xml` 和 `values-night/colors.xml`。
- 用户可见文案统一放在 `res/values/strings.xml`，不把 emoji 当作图标。
- 无障碍只处理当前活动窗口，不枚举已安装应用、不主动滚动、不执行手势。
- 局部小图使用共享整屏截图和自定义 View 裁剪，不按行复制 Bitmap。
- 裁剪几何逻辑集中在 `CropMath`，修改后必须补充单元测试。
- 截图逻辑仅在 API 30+ 调用；低版本或受保护页面不能影响文字列表。
- 密码框不读取文本值；不新增网络或存储权限，除非有明确需求和说明。

## 版本与发布

- 版本号遵循 `MAJOR.MINOR.PATCH`：不兼容改动升 MAJOR，新功能升 MINOR，修复升 PATCH。
- `versionCode` 每次对外交付单调递增；`versionName` 与 CHANGELOG 首个版本一致。
- 标签使用 annotated tag：
  ```bash
  git tag -a v1.2.0 -m "UI辅助测试 v1.2.0"
  ```
- 发布前检查项：`testDebugUnitTest`、`lintDebug`、`assembleDebug`、README、CHANGELOG、测试报告、APK 校验哈希。
- Gitee 发行版正文写用户可感知的变化，并附 APK 和源码包。

## Gitee 远端

- 仓库：`https://gitee.com/lyh53/appium-ui-probe`（私有）。
- 推送使用 HTTPS 凭据，凭据只保存在本机凭据存储；不要写进 URL、README 或提交历史。
- 首次发布推送：
  ```bash
  git push -u origin main
  git push -u origin develop
  git push origin v1.2.0
  ```
