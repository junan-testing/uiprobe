#!/usr/bin/env bash
# UiProbe 统一测试套件（可复用规范入口）
#
#   bash scripts/test_suite.sh              # 全跑：静态六类审查 + 编译 + 全量单测
#   bash scripts/test_suite.sh --quick     # 只跑静态审查与单测
#   bash scripts/test_suite.sh --fetch-deps # 先下载依赖（JUnit / android framework jar）
#   bash scripts/test_suite.sh --json DIR    # 把结果 JSON 写到指定目录
#   bash scripts/test_suite.sh --report PATH  # 指定简洁报告输出路径（默认 docs/构建测试报告.md）
#
# 依赖缓存统一放在 scripts/.cache（已 gitignore），跨会话可复用。
# 环境不具备某项能力时如实标 SKIP/UNVERIFIED，绝不冒充「可安装/可用」。
# 每轮构建/测试结束自动产出简洁报告（模板见 docs/测试规范.md 第 6 节），并打印到终端。
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT" || exit 1
CACHE="$ROOT/scripts/.cache"
OUT="${TMPDIR:-/tmp}/uiprobe-test-$$"
JSON_DIR=""
REPORT="$ROOT/docs/构建测试报告.md"
ARGS=("$@")
QUICK=0
FETCH=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    --quick) QUICK=1; shift ;;
    --fetch-deps) FETCH=1; shift ;;
    --json) JSON_DIR="${2:-}"; shift 2 ;;
    --report) REPORT="${2:-$REPORT}"; shift 2 ;;
    *) shift ;;
  esac
done
mkdir -p "$CACHE" "$OUT"

ANDROID_JAR="${ANDROID_JAR:-$CACHE/android-all.jar}"
JUNIT_JAR="$CACHE/junit-4.13.2.jar"
HAMCREST_JAR="$CACHE/hamcrest-core-1.3.jar"
MAVEN="https://repo1.maven.org/maven2"

if [[ "$FETCH" == 1 ]]; then
  echo "== 下载依赖到 $CACHE =="
  [[ -f "$JUNIT_JAR" ]] || curl -sSL -o "$JUNIT_JAR" "$MAVEN/junit/junit/4.13.2/junit-4.13.2.jar"
  [[ -f "$HAMCREST_JAR" ]] || curl -sSL -o "$HAMCREST_JAR" "$MAVEN/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"
  [[ -f "$ANDROID_JAR" ]] || curl -sSL -o "$ANDROID_JAR" \
    "$MAVEN/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar"
fi

echo "== 环境 =="
echo "java: $(java -version 2>&1 | head -1)"
echo "python: $(python3 --version 2>&1)"
echo "android framework jar: $([[ -f "$ANDROID_JAR" ]] && echo "$ANDROID_JAR" || echo '不可用')"
echo "gradle: $(command -v gradle || echo '不可用')  android sdk: ${ANDROID_HOME:-未设置}"

STATUS_AUDIT="SKIP"; STATUS_COMPILE="SKIP"; STATUS_UNIT="SKIP"
AUDIT_JSON="$OUT/audit.json"
CLASS_COUNT=0; UNIT_COUNT=0

echo
echo "== [1/3] 六类静态审查（UI/功能/兼容性/易用性/性能/安全） =="
if python3 scripts/audit.py --json "$AUDIT_JSON" --strict; then STATUS_AUDIT="PASS"; else STATUS_AUDIT="FAIL"; fi
[[ -n "$JSON_DIR" && -f "$AUDIT_JSON" ]] && cp "$AUDIT_JSON" "$JSON_DIR/audit.json" 2>/dev/null || true

# 生成 R.java stub：从源码提取实际引用，供 javac 编译验证使用。
gen_r_stub() {
python3 - "$OUT/R.java" <<'PY'
import re, sys
from pathlib import Path
src = Path('app/src/main/java')
refs = set()
for f in src.rglob('*.java'):
    refs |= set(re.findall(r'R\.(\w+)\.(\w+)', f.read_text(encoding='utf-8')))
groups = {}
for g, name in refs:
    groups.setdefault(g, []).append(name)
out = ['package com.jobmate.uiprobe;', 'public final class R {']
for g in sorted(groups):
    out.append(f'  public static final class {g} {{')
    for i, n in enumerate(sorted(set(groups[g]))):
        out.append(f'    public static final int {n} = 0x7f{i:04x};')
    out.append('  }')
out.append('}')
Path(sys.argv[1]).write_text('\n'.join(out) + '\n', encoding='utf-8')
PY
}

if [[ "$QUICK" == 0 && -f "$ANDROID_JAR" ]]; then
  echo
  echo "== [2/3] 全量源码编译验证（javac --release 17 + Android framework） =="
  gen_r_stub
  CP="$ANDROID_JAR"
  if javac -nowarn --release 17 -encoding UTF-8 -cp "$CP" -d "$OUT/main" \
      $(find app/src/main/java -name '*.java') "$OUT/R.java" 2>"$OUT/compile.err"; then
    STATUS_COMPILE="PASS"
    CLASS_COUNT=$(find "$OUT/main" -name '*.class' | wc -l)
    echo "编译通过：$CLASS_COUNT 个 class"
  else
    STATUS_COMPILE="FAIL"
    echo "编译失败："; head -40 "$OUT/compile.err"
  fi
else
  echo
  echo "== [2/3] 编译验证 SKIP（缺 android framework jar 或 --quick） =="
fi

echo
echo "== [3/3] 全量单元测试（JUnit 4，不只跑新增） =="
if [[ -f "$JUNIT_JAR" && -f "$HAMCREST_JAR" && "$STATUS_COMPILE" == "PASS" ]]; then
  CP="$ANDROID_JAR:$JUNIT_JAR:$HAMCREST_JAR:$OUT/main"
  if javac -nowarn --release 17 -encoding UTF-8 -cp "$CP" -d "$OUT/test" \
      $(find app/src/test -name '*.java') 2>"$OUT/test-compile.err"; then
    CLASSES=$(cd "$OUT/test" && find . -name '*Test.class' | sed 's#^\./##; s#\.class$##; s#/#.#g' | tr '\n' ' ')
    if java -cp "$CP:$OUT/test" org.junit.runner.JUnitCore $CLASSES >"$OUT/unit.out" 2>&1; then
      STATUS_UNIT="PASS"
    else
      STATUS_UNIT="FAIL"
    fi
    UNIT_COUNT=$(grep -oE 'OK \([0-9]+ tests?\)|Tests run: [0-9]+' "$OUT/unit.out" | grep -oE '[0-9]+' | head -1)
    UNIT_COUNT=${UNIT_COUNT:-0}
    tail -6 "$OUT/unit.out"
  else
    STATUS_UNIT="FAIL"
    echo "测试代码编译失败："; head -40 "$OUT/test-compile.err"
  fi
else
  echo "单测 SKIP（依赖或主源码编译未就绪）"
fi

echo
echo "================ 汇总 ================"
echo "六类静态审查 : $STATUS_AUDIT"
echo "源码编译验证 : $STATUS_COMPILE"
echo "全量单元测试 : $STATUS_UNIT"
echo "Gradle/AGP/Lint/真机 : UNVERIFIED（本套件不覆盖，见 docs/测试规范.md）"
echo "结果 JSON: $AUDIT_JSON"

# ---- 简洁报告（每次构建/测试结束必产出，模板见 docs/测试规范.md 第 6 节） ----
mkdir -p "$(dirname "$REPORT")"
python3 - "$REPORT" "$STATUS_AUDIT" "$STATUS_COMPILE" "$STATUS_UNIT" \
        "$CLASS_COUNT" "$UNIT_COUNT" "$AUDIT_JSON" "${ARGS[*]:-}" <<'PY'
import json, sys, subprocess
from datetime import datetime, timezone, timedelta
from pathlib import Path

out, audit, comp, unit, ncls, ntest, audit_json, args = sys.argv[1:9]
now = datetime.now(timezone(timedelta(hours=8))).strftime('%Y-%m-%d %H:%M')
def git(*a):
    try: return subprocess.check_output(['git', *a], text=True, stderr=subprocess.DEVNULL).strip()
    except Exception: return '未知'
branch, sha = git('branch', '--show-current'), git('rev-parse', '--short', 'HEAD')
version = '2.3.0'
try:
    import re
    m = re.search(r'versionName\s*=\s*"([^"]+)"', Path('app/build.gradle.kts').read_text(encoding='utf-8'))
    if m: version = m.group(1)
except Exception: pass
total = passed = 0
try:
    d = json.loads(Path(audit_json).read_text(encoding='utf-8'))
    total, passed = d.get('total', 0), d.get('passed', 0)
except Exception: pass
verdict = 'FAIL' if 'FAIL' in (audit, comp, unit) else ('PASS（部分 SKIP）' if 'SKIP' in (audit, comp, unit) else 'PASS')
cmd = 'bash scripts/test_suite.sh' + ((' ' + args) if args else '')
lines = [
    '# 构建与测试简洁报告', '',
    f'- 时间：{now}（Asia/Shanghai）',
    f'- 对象：`{branch}` @ `{sha}`，v{version}（未发版）',
    f'- 命令：`{cmd}`',
    f'- 结论：**{verdict}**', '',
    '| 项 | 结果 |', '|---|---|',
    f'| 六类审查 | {passed}/{total} PASS |',
    f'| 源码编译 | {comp} · {ncls} class |',
    f'| 全量单测 | {unit} · {ntest} tests |',
    '| Gradle/AGP/Lint/真机/APK | UNVERIFIED |', '',
]
if verdict.startswith('FAIL'):
    lines += [f'> 需处理：审查 {audit} / 编译 {comp} / 单测 {unit}，详见终端输出与 `docs/测试报告.md`。', '']
lines += ['> 详细存档：`docs/测试报告.md`。已验证与未验证严格分开；UNVERIFIED 不等于通过，签名校验不等于可安装可用。', '']
Path(out).write_text('\n'.join(lines), encoding='utf-8')
PY
echo
echo "================ 简洁报告：$REPORT ================"
cat "$REPORT"

[[ "$STATUS_AUDIT" == "PASS" && "$STATUS_COMPILE" != "FAIL" && "$STATUS_UNIT" != "FAIL" ]] && exit 0 || exit 1
