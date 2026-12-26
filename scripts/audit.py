#!/usr/bin/env python3
"""UiProbe 六类静态审查器（可复用测试套件的一部分）。

用法:
    python3 scripts/audit.py                # 人读摘要
    python3 scripts/audit.py --json out.json
    python3 scripts/audit.py --strict       # 存在 FAIL 时退出码 1

六类: UI / 功能 / 兼容性 / 易用性 / 性能 / 安全。
新增功能时在 RULES 里加一条规则即可纳入后续所有会话的回归。
规则只做「证据存在性」判定，不替代单元测试与真机验证；
已验证 / 未验证必须分开写，见 docs/测试规范.md。
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/java/com/jobmate/uiprobe"
RES = ROOT / "app/src/main/res"
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"
TESTS = ROOT / "app/src/test/java/com/jobmate/uiprobe"


def read(rel: str) -> str:
    path = ROOT / rel
    if not path.exists():
        return ""
    return path.read_text(encoding="utf-8", errors="replace")


def glob_text(pattern: str) -> str:
    return "\n".join(
        p.read_text(encoding="utf-8", errors="replace")
        for p in ROOT.glob(pattern)
        if p.is_file()
    )


JAVA = glob_text("app/src/main/java/com/jobmate/uiprobe/*.java")
ALL_DRAWABLE = glob_text("app/src/main/res/drawable/*.xml")

# ---- VectorDrawable pathData 严格语法校验（Android PathParser 同规则） ----
# v2.4.1 崩因：Iconsax Bulk 原样导出的压缩 pathData（如 `a4.26 4.26 0 003.54 6.61`）
# 把弧命令的 flag 与坐标粘在一起，Android 按浮点读取时参数个数错位，
# 加载图标抛 Resources$NotFoundException 杀死主线程及同进程无障碍服务。
_PATH_ARITY = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "S": 4, "Q": 4, "T": 2, "A": 7, "Z": 0}
_PATH_CMDS = set(_PATH_ARITY) | {c.lower() for c in _PATH_ARITY}


class PathSyntaxError(ValueError):
    pass


class _PathScanner:
    def __init__(self, s: str):
        self.s, self.i, self.n = s, 0, len(s)

    def skip(self):
        while self.i < self.n and (self.s[self.i].isspace() or self.s[self.i] == ","):
            self.i += 1

    def peek(self):
        self.skip()
        return self.s[self.i] if self.i < self.n else ""

    def number(self) -> str:
        self.skip()
        start, s, n = self.i, self.s, self.n
        if self.i < n and s[self.i] in "+-":
            self.i += 1
        digits = 0
        while self.i < n and s[self.i].isdigit():
            self.i += 1
            digits += 1
        if self.i < n and s[self.i] == ".":
            self.i += 1
            while self.i < n and s[self.i].isdigit():
                self.i += 1
                digits += 1
        if digits == 0:
            raise PathSyntaxError(f"位置 {start} 处应为数字：{s[start:start + 16]!r}")
        if self.i < n and s[self.i] in "eE":
            j = self.i + 1
            if j < n and s[j] in "+-":
                j += 1
            d = 0
            while j < n and s[j].isdigit():
                j += 1
                d += 1
            if d == 0:
                raise PathSyntaxError(f"位置 {self.i} 处指数格式非法")
            self.i = j
        return s[start:self.i]

    def flag(self) -> str:
        # Android VectorDrawable 解析弧命令时把 7 个参数一律按完整浮点读取：
        # flag 必须单独成为 "0"/"1" 一个 token，粘写（如 003.54、01）会让参数计数错位。
        self.skip()
        start = self.i
        token = self.number()
        if token not in ("0", "1"):
            raise PathSyntaxError(f"位置 {start} 处弧标记必须为独立的 0/1：{token!r}")
        return token

    def starts_number(self) -> bool:
        self.skip()
        return self.i < self.n and (self.s[self.i].isdigit() or self.s[self.i] in "+-.")

    def group(self, cmd: str) -> list:
        if cmd.upper() == "A":
            return [self.number(), self.number(), self.number(),
                    self.flag(), self.flag(), self.number(), self.number()]
        return [self.number() for _ in range(_PATH_ARITY[cmd.upper()])]

    def parse(self) -> int:
        groups = 0
        if not self.peek():
            return 0
        while self.peek():
            if self.peek() not in _PATH_CMDS:
                raise PathSyntaxError(f"位置 {self.i} 处应为命令：{self.s[self.i:self.i + 16]!r}")
            cmd = self.peek()
            self.i += 1
            if cmd.upper() == "Z":
                groups += 1
                continue
            count = 0
            while True:
                self.skip()
                if self.i >= self.n or self.s[self.i] in _PATH_CMDS:
                    break
                if not self.starts_number():
                    raise PathSyntaxError(f"命令 {cmd} 位置 {self.i} 出现非法字符 {self.s[self.i]!r}")
                self.group(cmd)
                count += 1
                groups += 1
                if cmd == "M":
                    cmd = "L"
                elif cmd == "m":
                    cmd = "l"
            if count == 0:
                raise PathSyntaxError(f"命令 {cmd} 缺少参数")
        return groups


def check_vector_paths():
    """校验 res/drawable/*.xml 全部 android:pathData；返回 (总数, 问题列表)。"""
    total = 0
    problems = []
    for f in sorted((RES / "drawable").glob("*.xml")):
        text = f.read_text(encoding="utf-8", errors="replace")
        for m in re.finditer(r'android:pathData="([^"]*)"', text):
            total += 1
            try:
                _PathScanner(m.group(1)).parse()
            except PathSyntaxError as e:
                problems.append(f"{f.name}: {e}")
    return total, problems


# 每个作用域只读取一次，避免规则数量增加后重复 IO
SCOPES = {
    "java": JAVA,
    "main": read("app/src/main/java/com/jobmate/uiprobe/MainActivity.java"),
    "service": read("app/src/main/java/com/jobmate/uiprobe/UiProbeService.java"),
    "overlay": read("app/src/main/java/com/jobmate/uiprobe/OverlayController.java"),
    "feedback": read("app/src/main/java/com/jobmate/uiprobe/Feedback.java"),
    "probe_page": read("app/src/main/java/com/jobmate/uiprobe/ProbePage.java"),
    "replay_logic": read("app/src/main/java/com/jobmate/uiprobe/ReplayLogic.java"),
    "engine": read("app/src/main/java/com/jobmate/uiprobe/ReplayEngine.java"),
    "settings": read("app/src/main/java/com/jobmate/uiprobe/AppSettings.java"),
    "settings_page": read("app/src/main/java/com/jobmate/uiprobe/SettingsPage.java"),
    "flow_page": read("app/src/main/java/com/jobmate/uiprobe/FlowPage.java"),
    "exporter": read("app/src/main/java/com/jobmate/uiprobe/PageObjectExporter.java"),
    "manifest": MANIFEST.read_text(encoding="utf-8", errors="replace"),
    "a11y": read("app/src/main/res/xml/accessibility_service.xml"),
    "res": glob_text("app/src/main/res/values*/*.xml") + glob_text("app/src/main/res/xml/*.xml"),
    "drawable": ALL_DRAWABLE,
    "tests": glob_text("app/src/test/java/com/jobmate/uiprobe/*.java"),
    "docs": read("AGENTS.md") + read("README.md") + read("docs/架构说明.md"),
    "gradle": read("app/build.gradle.kts") + read("gradle/wrapper/gradle-wrapper.properties"),
}


def rule(cat, rid, desc, scope, pattern, mode="contains", count=1, severity="error"):
    return dict(cat=cat, id=rid, desc=desc, scope=scope,
                pattern=pattern, mode=mode, count=count, severity=severity)


RULES = [
    # ---------------- UI / 视觉规范 ----------------
    rule("UI", "UI-01", "底部导航图标在上文字在下、单行不换行", "main",
         r"setSingleLine\(true\)[\s\S]{0,200}setMaxLines\(1\)"),
    rule("UI", "UI-02", "导航标签走 OverlayLogic.tabLabel 单行保护", "main",
         r"OverlayLogic\.tabLabel\("),
    rule("UI", "UI-03", "底部悬浮胶囊标签栏（999 圆角 + 玻璃底 + 单层阴影）", "main",
         r"GradientDrawable bg = ui\.round\(barBg, 999\)[\s\S]{0,500}tabBar\.setElevation"),
    rule("UI", "UI-04", "A 浅色 token bg #F4F6FB 存在", "settings", r"0xFFF4F6FB"),
    rule("UI", "UI-05", "C 深色 token bg #0B0E14 存在", "settings", r"0xFF0B0E14"),
    rule("UI", "UI-06", "卡片圆角 14（IosCard）", "settings",
         r"cardRadius = 14[\s\S]{0,1500}cardRadius = 14"),
    rule("UI", "UI-07", "按钮圆角 14（IosButton，非全胶囊）", "settings",
         r"btnRadius = 14[\s\S]{0,1500}btnRadius = 14"),
    rule("UI", "UI-08", "主按钮高度约 50dp", "java", r"dp\(50\)"),
    rule("UI", "UI-09", "主页面标题字号 22 中等", "java",
         r", 22, R\.color\.ui_text, (?:a\.)?WEIGHT_MEDIUM"),
    rule("UI", "UI-10", "无障碍横幅警告图标呼吸动画（周期 2.8s）", "main",
         r"a11yBreath = ValueAnimator\.ofFloat[\s\S]{0,300}setDuration\(2800\)"),
    rule("UI", "UI-11", "悬浮球 46dp + 状态色光晕", "overlay", r"haloDrawable\(accent\(\)\)[\s\S]{0,400}dp\(46\)"),
    rule("UI", "UI-12", "悬浮球呼吸 ValueAnimator", "overlay", r"ValueAnimator\.ofFloat\(0f, 1f\)"),
    rule("UI", "UI-13", "状态色：录制红 / 回放绿 / 暂停灰", "overlay",
         r"color = danger\(\)[\s\S]{0,250}palette\(\)\.secondary[\s\S]{0,250}palette\(\)\.green"),
    rule("UI", "UI-14", "气泡与面板不透明度分别真实生效", "overlay",
         r"ball\.setAlpha\([\s\S]{0,180}bubbleOpacity / 100f[\s\S]{0,500}panel\.setAlpha\([\s\S]{0,180}panelOpacity / 100f"),
    rule("UI", "UI-15", "Iconsax Bulk 双色矢量（fillAlpha .4 层次）", "drawable",
         r'fillAlpha="\.4"', mode="mincount", count=34),
    rule("UI", "UI-16", "图标不混用 emoji 或位图", "java", r"[\U0001F300-\U0001FAFF]", mode="absent"),
    rule("UI", "UI-17", "浅/深两套颜色资源齐备", "res", r"ui_bg"),
    rule("UI", "UI-18", "无障碍提示条固定在应用壳，所有页面共用", "main",
         r"shell\.addView\(a11yBanner"),
    rule("UI", "UI-19", "页面不再重复挂载无障碍提示条", "java",
         r"mountBanner", mode="absent"),
    rule("UI", "UI-20", "卡片更多按钮改为 40dp 浅底方块", "main",
         r"new LinearLayout\.LayoutParams\(ui\.dp\(40\), ui\.dp\(40\)\)"),
    rule("UI", "UI-21", "定位抽屉在 show 后重新应用全宽底部窗口布局", "java",
         r"void applyWindowLayout\(\)[\s\S]{0,1000}window\.setLayout\(WindowManager\.LayoutParams\.MATCH_PARENT"),
    rule("UI", "UI-22", "探查控件名单行显示，过长以省略号结尾", "main",
         r"title\.setSingleLine\(true\);[\s\S]{0,120}title\.setEllipsize\(TextUtils\.TruncateAt\.END\)"),
    rule("UI", "UI-23", "设置行左右各 16dp 内边距", "settings_page",
         r"item\.setPadding\(a\.ui\.dp\(16\), a\.ui\.dp\(10\), a\.ui\.dp\(16\), a\.ui\.dp\(10\)\)"),
    rule("UI", "UI-24", "主题页提供面板不透明度预览", "settings_page",
         r"sectionLabel\(\"面板不透明度\"\)[\s\S]{0,3000}panelPreviewView\(\)"),
    rule("UI", "UI-25", "气泡预览使用新的猫猫品牌图标", "settings_page",
         r"private FrameLayout bubblePreview\(\)[\s\S]{0,1000}R\.drawable\.ic_brand_ball"),
    rule("UI", "UI-26", "主题页不再显示图标风格设置", "settings_page",
         r"图标风格", mode="absent"),
    rule("UI", "UI-27", "启动动画 3 秒且任意位置点击可跳过", "java",
         r"DURATION_MS = 3000[\s\S]{0,6000}setOnClickListener\(v -> skip\(\)\)"),
    rule("UI", "UI-28", "所有子页面共用隐藏底部导航判断", "java",
         r"void updateBottomBar\(\)[\s\S]{0,600}flowPage\.isSubpage\(\)"
         r"[\s\S]{0,200}workflowPage\.isSubpage\(\)"
         r"[\s\S]{0,200}settingsPage\.isSubpage\(\)"),

    # ---------------- 功能 / 需求映射 ----------------
    rule("功能", "FN-01", "五种定位模式常量齐备", "java",
         r"LOC_TEXT_STARTS[\s\S]{0,200}LOC_TEXT_CONTAINS[\s\S]{0,200}LOC_DESCRIPTION[\s\S]{0,200}LOC_RESOURCE_ID"),
    rule("功能", "FN-02", "五种定位匹配逻辑", "java", r"case FlowStep\.LOC_RESOURCE_ID:"),
    rule("功能", "FN-03", "录制事件类型覆盖点击/长按/滚动/文本/窗口", "a11y",
         r"typeViewClicked\|typeViewLongClicked\|typeViewScrolled"),
    rule("功能", "FN-04", "返回键录制只记录不消费", "service", r"KEYCODE_BACK[\s\S]{0,500}return super\.onKeyEvent"),
    rule("功能", "FN-05", "密码输入只存变量占位", "java", r'PASSWORD_PLACEHOLDER = "\$\{password\}"'),
    rule("功能", "FN-06", "录制草稿每步自动保存与恢复", "java",
         r"FlowStore\.saveDraft\(context, draft\)"),
    rule("功能", "FN-07", "录制结束自动弹命名保存（预填默认名）", "main",
         r"maybeShowSaveRecordingDialog[\s\S]{0,900}defaultName"),
    rule("功能", "FN-08", "放弃录制二次确认", "main", r"放弃这次录制？"),
    rule("功能", "FN-09", "探查冻结状态与双处清除", "java",
         r"freezeNow\(\)[\s\S]{0,900}clearProbe\(\)"),
    rule("功能", "FN-10", "工作流引用展开（改源自动同步）", "java", r"static Expanded expand\("),
    rule("功能", "FN-11", "删除被引用流程拦截并列出引用方", "java", r"referencing[\s\S]{0,900}不能删除这个流程"),
    rule("功能", "FN-12", "工作流循环检测", "java", r"wouldCycle\("),
    rule("功能", "FN-13", "定时三种模式 + 下次触发计算", "java",
         r"MODE_ONCE[\s\S]{0,200}MODE_DAILY[\s\S]{0,200}MODE_INTERVAL[\s\S]{0,4000}nextTriggerAt"),
    rule("功能", "FN-14", "开机恢复调度", "java", r"ACTION_BOOT_COMPLETED[\s\S]{0,400}rescheduleAll"),
    rule("功能", "FN-15", "未执行原因必须通知，不静默失败", "java",
         r"定时任务未执行[\s\S]{0,500}无障碍服务未开启"),
    rule("功能", "FN-16", "回放节点动作优先、坐标手势兜底", "engine",
         r"performAction\(action\)[\s\S]{0,700}gestureTap"),
    rule("功能", "FN-17", "回放失败暂停：重试/跳过/停止", "engine", r"interface Decision[\s\S]{0,500}void skip\(\)"),
    rule("功能", "FN-18", "密码/变量回放前掩码输入不落盘", "java",
         r"TYPE_TEXT_VARIATION_PASSWORD[\s\S]{0,900}不会保存|只用于本次回放"),
    rule("功能", "FN-19", "回放步骤超时", "java", r"STEP_TIMEOUT_MS = 8000"),
    rule("功能", "FN-20", "操作日志四级 + 关键词查找 + 上限裁剪", "java",
         r"ERROR = 0[\s\S]{0,300}MAX_ENTRIES = 500[\s\S]{0,4000}static List<Entry> filter"),
    rule("功能", "FN-21", "主题三模式 + 五种主题色 + 不透明度", "settings",
         r"MODE_SYSTEM[\s\S]{0,200}MODE_LIGHT[\s\S]{0,200}MODE_DARK[\s\S]{0,600}ACCENTS"),
    rule("功能", "FN-22", "设置-关于含 Star / Gitee / 许可 / 开发者", "java",
         r"gitee\.com/lyh53[\s\S]{0,900}JunAn|给工具点 Star"),
    rule("功能", "FN-23", "流程 JSON 带 format version 便于迁移", "java", r"FORMAT_VERSION = \d+"),
    rule("功能", "FN-24", "手动插入非点击步骤", "java", r"showAddStepDialog"),
    rule("功能", "FN-25", "步骤简化编辑（文字/控件ID/等待/滑动/启动）", "java",
         r"showSimpleStepEditor"),
    rule("功能", "FN-26", "预览可回放一遍（工作流/流程回放入口）", "java", r"startReplay\("),
    rule("功能", "FN-27", "录制中断草稿可恢复/丢弃", "java", r"FlowStore\.loadDraft\("),
    rule("功能", "FN-28", "完整无障碍树生成 XPath / UiSelector 候选（唯一性与祖先上下文）", "java",
         r"class LocatorBuilder[\s\S]{0,4000}xpathStable"),
    rule("功能", "FN-29", "开始新录制时重置前台包，避免漏录启动应用步骤", "service",
         r"recordingForeground\.reset\(packageOf\("),
    rule("功能", "FN-30", "定位抽屉含最简候选、单属性与 Python 三页签", "java",
         r"class LocatorSheet[\s\S]{0,22000}LocatorPython\.uiSelector"),
    rule("功能", "FN-31", "输入步骤默认定位不复用当前输入值（资源 ID / 描述优先）", "java",
         r"ACTION_INPUT\.equals\(action\)[\s\S]{0,400}defaultInputLocator\("),
    rule("功能", "FN-32", "普通点击继续走全节点查找（不复用输入框的可编辑过滤）", "engine",
         r"private void click\(FlowStep step, boolean longClick\)\s*\{\s*AccessibilityNodeInfo node = findClickNode\(step\);"),
    rule("功能", "FN-33", "流程可导出 Page Object 与 pytest 代码", "exporter",
         r"class PageObjectExporter[\s\S]{0,3000}testCode[\s\S]{0,3000}configSnippet"),
    rule("功能", "FN-34", "流程详情保留 JSON 并新增自动化代码入口", "flow_page",
         r"showExportOptions[\s\S]{0,700}导出 JSON 备份[\s\S]{0,700}导出自动化代码"),
    rule("功能", "FN-35", "无定位图标点击除滚动伪影外不静默丢失", "java",
         r"RecorderLogic\.shouldDropClick\("),
    rule("功能", "FN-36", "录制自动收集多候选、锚点与应用窗口比例", "service",
         r"populateCandidates[\s\S]{0,2500}captureCoordinateRatio[\s\S]{0,2500}captureAnchor"),
    rule("功能", "FN-37", "回放按候选链、锚点、窗口比例解析并执行点击后校验", "engine",
         r"completeAction\([\s\S]{0,2500}fallbackPoint\([\s\S]{0,4000}effectiveCandidates\(\)"),
    rule("功能", "FN-38", "流程 JSON v2 保存多候选、锚点、窗口比例与校验字段", "java",
         r"appendCandidates\([\s\S]{0,2500}coordinateXRatio[\s\S]{0,2500}validateValue"),
    rule("易用性", "EU-15", "步骤排序/删除有撤销栈", "java", r"class History"),
    rule("性能", "PF-15", "局部小图从共享截图绘制（文档约束）", "docs", r"共享的整屏截图"),

    # ---------------- 兼容性 ----------------
    rule("兼容性", "CP-01", "minSdk 26 / targetSdk 34 / Java 17", "gradle",
         r"minSdk = 26[\s\S]{0,200}targetSdk = 34[\s\S]{0,400}VERSION_17"),
    rule("兼容性", "CP-02", "VERSION_17 在 app/build.gradle.kts", "gradle", r"JavaVersion\.VERSION_17"),
    rule("兼容性", "CP-03", "无障碍截图仅 API 30+ 并 @TargetApi", "service",
         r"SDK_INT >= Build\.VERSION_CODES\.R[\s\S]{0,9000}@TargetApi\(Build\.VERSION_CODES\.R\)"),
    rule("兼容性", "CP-04", "滚动增量仅 API 28+", "service", r"SDK_INT >= Build\.VERSION_CODES\.P"),
    rule("兼容性", "CP-05", "精确闹钟 Android 12+ 授权判定", "java", r"VERSION_CODES\.S[\s\S]{0,300}canScheduleExactAlarms"),
    rule("兼容性", "CP-06", "通知渠道 Android 8+", "java", r"SDK_INT >= Build\.VERSION_CODES\.O"),
    rule("兼容性", "CP-07", "PendingIntent FLAG_IMMUTABLE", "java", r"PendingIntent\.FLAG_IMMUTABLE"),
    rule("兼容性", "CP-08", "悬浮窗权限 API 23+ 判定", "overlay",
         r"SDK_INT < Build\.VERSION_CODES\.M[\s\S]{0,200}canDrawOverlays"),
    rule("兼容性", "CP-09", "TYPE_APPLICATION_OVERLAY + 外部触摸只监听不拦截", "overlay",
         r"TYPE_APPLICATION_OVERLAY[\s\S]{0,400}FLAG_WATCH_OUTSIDE_TOUCH[\s\S]{0,20000}ACTION_OUTSIDE[\s\S]{0,400}return false"),
    rule("兼容性", "CP-10", "allowBackup=false 与备份排除规则", "manifest",
         r'allowBackup="false"[\s\S]{0,300}dataExtractionRules'),
    rule("兼容性", "CP-11", "服务仅 BIND_ACCESSIBILITY_SERVICE 且不导出", "manifest",
         r'android:name=".UiProbeService"[\s\S]{0,200}android:exported="false"[\s\S]{0,300}BIND_ACCESSIBILITY_SERVICE'),
    rule("兼容性", "CP-12", "不申请 INTERNET 权限", "manifest", r"android.permission.INTERNET", mode="absent"),
    rule("兼容性", "CP-13", "usesCleartextTraffic=false", "manifest", r'usesCleartextTraffic="false"'),
    rule("兼容性", "CP-14", "Gradle wrapper 版本 8.7", "gradle", r"gradle-8\.7"),
    rule("兼容性", "CP-15", "全部 VectorDrawable pathData 符合 Android PathParser（参数分隔 / 弧标记独立 0/1）",
         "drawable", "", mode="vector_path", severity="error"),
    rule("兼容性", "CP-16", "图标加载异常兜底（不因单个坏 drawable 崩主线程与无障碍服务）",
         "java", r"图标资源加载失败", mode="mincount", count=2),
    rule("兼容性", "CP-17", "Android 11+ 包可见性可查询其他启动器应用（回放启动应用）", "manifest",
         r"<queries>[\s\S]{0,800}android\.intent\.category\.LAUNCHER[\s\S]{0,80}</queries>"),

    # ---------------- 易用性 ----------------
    rule("易用性", "EU-01", "全局统一反馈入口 Feedback.toast", "java", r"class Feedback[\s\S]{0,600}static void toast"),
    rule("易用性", "EU-02", "反馈调用点覆盖足够（>=60 处）", "java", r"Feedback\.toast|toast\(", mode="mincount", count=60),
    rule("易用性", "EU-03", "删除类操作二次确认", "java", r"删除流程？"),
    rule("易用性", "EU-04", "删除/排序提供撤销", "java", r"showUndoBar\("),
    rule("易用性", "EU-05", "流程卡有可见「…」菜单按钮", "main", r"moreButton\("),
    rule("易用性", "EU-06", "操作表（非仅长按）", "main", r"showActionSheet\("),
    rule("易用性", "EU-07", "情境化权限引导（点到才引导、回来自动检测）", "main",
         r"checkPendingPermission\(\)[\s\S]{0,9000}ensureAccessibility\("),
    rule("易用性", "EU-08", "无分步向导", "java", r"分步向导|步骤 1/3|Step 1", mode="absent"),
    rule("易用性", "EU-09", "悬浮窗首次一次性气泡提示", "overlay", r"overlay_tip_done"),
    rule("易用性", "EU-10", "横幅整条可点直达系统设置", "main",
         r"a11yBanner[\s\S]{0,200}setOnClickListener|banner\.setOnClickListener[\s\S]{0,300}ACTION_ACCESSIBILITY_SETTINGS"),
    rule("易用性", "EU-11", "空状态/无权限/无包名独立文案", "res", r"empty_names[\s\S]{0,300}empty_page"),
    rule("易用性", "EU-12", "关键操作写入操作日志（可查）", "java",
         r"OpLog\.info|OpLog\.warn|OpLog\.error", mode="mincount", count=12),
    rule("易用性", "EU-13", "贴边收起不中断录制/回放/定时", "overlay",
         r"shouldDock\(System\.currentTimeMillis\(\)[\s\S]{0,300}promptActive, replaying\)"),
    rule("易用性", "EU-14", "提示显示中不自动收起面板", "overlay", r"promptActive = true"),
    rule("易用性", "EU-16", "开始/停止录制后悬浮窗立即贴边收起", "overlay",
         r"callback\.onStartRecording\(\)[\s\S]{0,300}dock\(\);[\s\S]{0,3000}callback\.onStopRecording\(\)[\s\S]{0,300}dock\(\);"),
    rule("易用性", "EU-17", "系统返回键逐级返回流程/工作流/设置子页", "main",
         r"onBackPressed\(\)[\s\S]{0,500}flowPage\.handleBack\(\)[\s\S]{0,300}workflowPage\.handleBack\(\)[\s\S]{0,300}settingsPage\.handleBack\(\)"),

    # ---------------- 性能 ----------------
    rule("性能", "PF-01", "节点遍历上限 600 / 深度 40", "service", r"MAX_NODES = 600[\s\S]{0,100}MAX_DEPTH = 40"),
    rule("性能", "PF-02", "无障碍事件 150ms 合并触发", "service", r"postDelayed\(captureTask, 150\)"),
    rule("性能", "PF-03", "截图 1.1s 节流与 1080px 上限", "service",
         r"SCREENSHOT_INTERVAL_MS = 1100[\s\S]{0,200}MAX_SHOT_WIDTH = 1080"),
    rule("性能", "PF-04", "截图队列去重（在飞/失败/排队 key）", "service",
         r"shotKeyInFlight[\s\S]{0,400}queuedShotKey[\s\S]{0,400}failedShotKey"),
    rule("性能", "PF-05", "截图 Bitmap 缩放后回收", "service", r"copy\.recycle\(\)"),
    rule("性能", "PF-06", "共享单张截图，不为每控件复制 Bitmap", "java",
         r"private static Bitmap screenshot;"),
    rule("性能", "PF-07", "日志上限裁剪", "java", r"trim\(entries, MAX_ENTRIES\)"),
    rule("性能", "PF-08", "文件读取上限 4MB", "java", r"4 \* 1024 \* 1024"),
    rule("性能", "PF-09", "服务销毁/中断清理 Handler 回调", "service",
         r"removeCallbacks\(captureTask\)[\s\S]{0,300}removeCallbacks\(shotTask\)"),
    rule("性能", "PF-10", "悬浮窗定时刷新可停止", "overlay", r"handler\.removeCallbacks\(ticker\)"),
    rule("性能", "PF-11", "跨线程状态用锁保护", "java", r"synchronized \(LOCK\)|synchronized void"),
    rule("性能", "PF-12", "录制事件合并去重", "java", r"CLICK_DEDUPE_MS[\s\S]{0,300}SCROLL_MERGE_MS"),
    rule("性能", "PF-13", "回放超时与重试间隔受限", "engine", r"postDelayed\(this::runCurrent, 600\)"),
    rule("性能", "PF-14", "写文件用临时文件 + renameTo", "java", r'getName\(\) \+ "\.tmp"[\s\S]{0,400}renameTo'),

    # ---------------- 安全 ----------------
    rule("安全", "SC-01", "不申请 INTERNET（全本地不联网）", "manifest", r"android.permission.INTERNET", mode="absent"),
    rule("安全", "SC-02", "allowBackup=false", "manifest", r'allowBackup="false"'),
    rule("安全", "SC-03", "密码框不读取内容", "service", r"node\.isPassword\(\) \? null : node\.getText\(\)"),
    rule("安全", "SC-04", "录制密码只写变量占位", "service", r"FlowStep\.recordedInput\(\s*password"),
    rule("安全", "SC-05", "回放密码值只进内存不落盘", "engine", r"variables\.put\(name, entered\)"),
    rule("安全", "SC-06", "操作日志声明不记录密码", "java", r"绝不记录密码"),
    rule("安全", "SC-07", "私有偏好 + 私有文件目录存储", "java",
         r"(?s)(?=.*MODE_PRIVATE)(?=.*new File\(context\.getFilesDir\(\))"),
    rule("安全", "SC-08", "服务/定时接收器不导出", "manifest",
         r'android:name=".ScheduleReceiver"[\s\S]{0,120}android:exported="false"'),
    rule("安全", "SC-09", "PendingIntent 使用不可变标记", "java", r"PendingIntent\.FLAG_IMMUTABLE"),
    rule("安全", "SC-10", "明文流量关闭", "manifest", r'usesCleartextTraffic="false"'),
    rule("安全", "SC-11", "外链仅 https（Star / Gitee）", "java",
         r'"https://gitee\.com|https://"', mode="contains"),
    rule("安全", "SC-12", "代码中无硬编码凭证/签名串", "java",
         r"AKID[A-Za-z0-9]{8,}|q-sign-algorithm|password\s*=\s*\"[^\"]{6,}\"", mode="absent"),
    rule("安全", "SC-13", "云备份/设备迁移排除全部域", "res", r"<exclude|domain=", mode="contains"),
    rule("安全", "SC-14", "启动应用使用系统 Launch Intent 而非任意组件", "service",
         r"getLaunchIntentForPackage"),
    rule("安全", "SC-15", "截图与节点以 screenKey 校验一致性（防错位）", "java",
         r"isCurrentKey\(key\)[\s\S]{0,20000}publishScreenshot"),

    # ---------------- v2.9 文件夹 / 下载 / 回放模块 ----------------
    rule("UI", "UI-29", "文件夹区块固定在流程卡片上方", "flow_page",
         r"folderHead[\s\S]*buildFlowCard\(flow, !folders\.isEmpty\(\)\)"),
    rule("UI", "UI-30", "操作日志清空按钮在头部且使用透明线性搜索图标", "settings_page",
         r"subpageHeader\(\"操作日志\", 0, clear\)[\s\S]*ic_search_line"),
    rule("功能", "FN-39", "流程文件夹增删改查与拖拽归档", "flow_page",
         r"(?s)(?=.*handleFolderDrag)(?=.*void createFolder\(\))(?=.*void showFolderMenu\()"),
    rule("功能", "FN-40", "代码下载与文件夹批量导出均调用下载器且不打包", "flow_page",
         r"(?s)(?=.*下载全部)(?=.*CodeDownloader\.saveFiles)(?=.*void exportFolder\()"),
    rule("功能", "FN-41", "悬浮窗回放模块有选择列表与开始回放回调", "overlay",
         r"(?s)(?=.*segmentButton\(\"回放\")(?=.*buildReplayListBody)"
         r"(?=.*onStartReplay\(selectedReplayFlowId\))(?=.*showNotice)"),

    # ---------------- v2.10 简化步骤编辑 / 无 logo 提示 / 录制启动治理 ----------------
    rule("UI", "UI-31", "统一提示条不显示品牌 logo", "feedback",
         r"(?s)(?=.*showPrompt\()(?=.*TYPE_APPLICATION_OVERLAY)(?!.*R\.drawable\.ic_brand)"),
    rule("UI", "UI-32", "步骤简化编辑且界面不再显示无障碍 ID", "flow_page",
         r"(?s)(?=.*showSimpleStepEditor)(?=.*等待时间)(?=.*控件 ID（可选）)"
         r"(?!.*无障碍\s*ID)"),
    rule("UI", "UI-33", "悬浮窗出现后探查按钮置灰并禁用", "probe_page",
         r"(?s)(?=.*updateOverlayButtonState)(?=.*setEnabled\(!shown\))"
         r"(?=.*setAlpha\(shown \? 0\.45f : 1f\))"),
    rule("功能", "FN-42", "录制和回放忽略系统 UI 插件伪启动", "replay_logic",
         r"(?s)(?=.*isSystemOverlayPackage)(?=.*overlayTransition)(?=.*miui\.systemui\.plugin)"),
    rule("功能", "FN-43", "批量导出提供查看导出文件入口", "flow_page",
         r"(?s)(?=.*查看导出文件)(?=.*openExportDirectory)"),
    rule("功能", "FN-44", "窗口变化只在可启动包上记录启动步骤", "service",
         r"(?s)(?=.*isLaunchableApp)(?=.*recordingForeground\.onForeground)"),

    # ---------------- v2.11 使用说明 / 数据与隐私 / 应用改名 ----------------
    rule("UI", "UI-34", "设置提供使用说明与数据与隐私入口", "settings_page",
         r"(?s)(?=.*使用说明)(?=.*数据与隐私)(?=.*buildGuidePage)"
         r"(?=.*buildDataPrivacyPage)"),
    rule("UI", "UI-35", "应用名称统一为 UI探针", "res",
         r'<string name="app_name">UI探针</string>'),
    rule("功能", "FN-45", "使用说明提供循环绘制的步骤动画", "java",
         r"(?s)(?=.*GuideAnimationView)(?=.*ValueAnimator\.INFINITE)"
         r"(?=.*MODE_PERMISSION)(?=.*MODE_EXPORT)"),

    # ---------------- v2.12 文件夹 zip 导出 ----------------
    rule("UI", "UI-36", "文件夹更多操作包含导出与查看导出文件", "flow_page",
         r'"导出", "查看导出文件", "重命名", "删除"'),
    rule("功能", "FN-46", "批量导出生成 zip 并按扩展名设置 MIME", "java",
         r"(?s)(?=.*saveZip\()(?=.*ZipOutputStream)(?=.*text/x-python)"
         r"(?=.*application/zip)"),

    # ---------------- v2.13 资源 ID 优先 / 变量管理 ----------------
    rule("UI", "UI-37", "设置按小标题分类并含变量管理入口", "settings_page",
         r'(?s)(?=.*sectionLabel\("应用"\))(?=.*sectionLabel\("流程与变量"\))'
         r"(?=.*变量管理)"),
    rule("功能", "FN-47", "录制默认定位按 resource-id → 描述 → 文本", "java",
         r"static String\[\] defaultLocator\([^)]*\)[\s\S]{0,1200}"
         r"if \(!r\.isEmpty\(\)\)[\s\S]{0,260}if \(!d\.isEmpty\(\)\)"),
    rule("功能", "FN-48", "变量管理、引用预览与缺失变量标红", "java",
         r"(?s)(?=.*class VariableLogic)(?=.*class FlowVariable)"
         r"(?=.*FlowStore\.loadVariables)(?=.*new VariableSpan)"),

    # ---------------- v2.13.1 拖拽后延后重建（防同步移除子视图闪崩） ----------------
    rule("性能", "PF-16", "拖拽/手势回调异步重建流程页", "flow_page",
         r"(?s)(?=.*void rebuildFlowViewAfterGesture\(\))(?=.*contentFrame\.post\()"
         r"(?=.*getActionMasked\(\))(?=.*ACTION_CANCEL)"),
    rule("性能", "PF-17", "编排拖拽回调异步重建并处理取消", "java",
         r"(?s)(?=.*void rebuildWorkflowViewAfterGesture\(\))(?=.*contentFrame\.post\()"
         r"(?=.*case MotionEvent\.ACTION_CANCEL)"),

    # ---------------- v2.14 拖拽预览 / 命名唯一 / 回放收起 / 定位降级 ----------------
    rule("UI", "UI-38", "拖拽排序显示虚线占位与附近卡片让位", "java",
         r"(?s)(?=.*class DragPreview)(?=.*placeholderDrawable\()"
         r"(?=.*shiftFor\()(?=.*松开后放在这里)"),
    rule("性能", "PF-18", "拖拽重建恢复滚动位置且取消不提交", "flow_page",
         r"(?s)(?=.*void restoreScroll\()(?=.*OnGlobalLayoutListener)"
         r"(?=.*rebuildFlowViewAfterGesture)(?=.*ACTION_CANCEL)"),
    rule("功能", "FN-49", "导出定位链把 XPath 排在文本之前", "exporter",
         r"candidateConsts\.addAll\(xpathConsts\);\s*candidateConsts\.addAll\(textConsts\)"),
    rule("功能", "FN-50", "流程/文件夹/工作流默认名与同名拦截", "java",
         r"(?s)(?=.*class NameLogic)(?=.*NameLogic\.defaultName)"
         r"(?=.*NameLogic\.contains)(?=.*NameLogic\.unique)"),
    rule("功能", "FN-51", "回放结束自动收起面板且不显示完成提示", "java",
         r"(?s)(?=.*void finishReplay\(\))"
         r"(?=.*overlay\.finishReplay\(\))"),
    rule("功能", "FN-52", "编排新建弹窗恢复工作流名称与时间戳默认名", "java",
         r'a\.promptText\("工作流名称", initial' ),

    # ---------------- v2.15 回放列表滚动 / 组件补全 / 单流程 zip 导出 ----------------
    rule("UI", "UI-39", "悬浮窗回放列表超过两条启用滚动条", "overlay",
         r"(?s)(?=.*flows\.size\(\) > 2)(?=.*setScrollbarFadingEnabled\(false\))"),
    rule("UI", "UI-40", "步骤动作类型使用彩色圆角标签", "flow_page",
         r"(?s)(?=.*stepTag\()(?=.*actionTagColor\()"),
    rule("功能", "FN-53", "单流程自动化代码导出为 zip", "flow_page",
         r"(?s)(?=.*void exportSingleFlowZip\()(?=.*CodeDownloader\.saveZip)"),
    rule("功能", "FN-54", "动作目录驱动添加步骤列表", "java",
         r"(?s)(?=.*class ActionCatalog)(?=.*ActionCatalog\.actionsIn\()"),
    rule("功能", "FN-55", "动作参数随流程 JSON 持久化", "java",
         r"(?s)(?=.*void setParam\()(?=.*appendParams\()"),
    rule("功能", "FN-56", "编辑坐标后保留字段并可清除位置数据", "flow_page",
         r"(?s)(?=.*boolean showCoordinates = isClick)(?=.*referenceOrientation = \"\")"),
    rule("功能", "FN-57", "扩展动作回放覆盖", "engine",
         r"(?s)(?=.*ACTION_DOUBLE_CLICK)(?=.*ACTION_SWIPE_FIND)"
         r"(?=.*ACTION_WAIT_APPEAR)"),
    rule("功能", "FN-58", "回放结束清空悬浮窗完成提示", "overlay",
         r"(?s)(?=.*void finishReplay\(\))(?=.*statusNotice = \"\")"),
]

CATS = ["UI", "功能", "兼容性", "易用性", "性能", "安全"]


def evaluate(r):
    if r["mode"] == "vector_path":
        total, problems = check_vector_paths()
        ok = total > 0 and not problems
        if problems:
            evidence = f"{total} 条 pathData，{len(problems)} 条非法：{'；'.join(problems[:3])}"
        else:
            evidence = f"{total} 条 pathData 全部通过严格语法校验"
        return ok, evidence
    text = SCOPES[r["scope"]]
    pattern = re.compile(r["pattern"], re.DOTALL)
    if r["mode"] == "absent":
        hits = len(pattern.findall(text))
        ok = hits == 0
        return ok, f"命中 {hits} 处（期望 0）"
    if r["mode"] == "mincount":
        hits = len(pattern.findall(text))
        return hits >= r["count"], f"命中 {hits} 处（要求 >= {r['count']}）"
    ok = pattern.search(text) is not None
    return ok, "证据已找到" if ok else "未找到证据"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--json", dest="json_out")
    ap.add_argument("--strict", action="store_true")
    args = ap.parse_args()

    results = []
    for r in RULES:
        ok, evidence = evaluate(r)
        results.append(dict(category=r["cat"], id=r["id"], desc=r["desc"],
                             status="PASS" if ok else ("FAIL" if r["severity"] == "error" else "WARN"),
                             evidence=evidence))

    summary = {}
    for cat in CATS:
        items = [x for x in results if x["category"] == cat]
        summary[cat] = dict(total=len(items),
                           passed=sum(1 for x in items if x["status"] == "PASS"),
                           failed=sum(1 for x in items if x["status"] == "FAIL"),
                           warned=sum(1 for x in items if x["status"] == "WARN"))
    payload = dict(summary=summary, results=results,
                   total=len(results), passed=sum(1 for x in results if x["status"] == "PASS"),
                   failed=sum(1 for x in results if x["status"] == "FAIL"))

    if args.json_out:
        Path(args.json_out).write_text(json.dumps(payload, ensure_ascii=False, indent=2),
                                       encoding="utf-8")
    for cat in CATS:
        s = summary[cat]
        print(f"[{cat}] {s['passed']}/{s['total']} 通过，{s['failed']} 失败，{s['warned']} 警告")
    bad = [x for x in results if x["status"] != "PASS"]
    for x in bad:
        print(f"  {x['status']} {x['id']} {x['desc']} — {x['evidence']}")
    print(f"总计 {payload['passed']}/{payload['total']} 通过，{payload['failed']} 失败")
    return 1 if (args.strict and payload["failed"]) else 0


if __name__ == "__main__":
    sys.exit(main())
