#!/bin/bash
# B4 の重さの測定を、決まった手順で繰り返す（手順書：docs/perf/b4-procedure.md）。
#
#   tools/b4_run.sh <出力フォルダ> [試行回数=5] [場面="idle render save bubble"]
#
# 1試行ごとに新しい JVM で ./gradlew runB4 を起動する。場面は試行の中で交互に回し、
# 時間による変化（温度・バックグラウンドの処理）が特定の場面に偏らないようにする。
# 測定中は caffeinate でスリープを止める（蓋を閉じた場合は止められない）。
# 秒数を短くして試すとき：SLABEE_B4_WARMUP_SEC / SLABEE_B4_SETTLE_SEC / SLABEE_B4_MEASURE_SEC を渡す。
set -u

OUT=${1:?出力フォルダを指定してください}
TRIALS=${2:-5}
SCENARIOS=${3:-"idle render save bubble"}
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT" || exit 1
mkdir -p "$OUT"
OUT=$(cd "$OUT" && pwd)

# スリープを止めたまま、このスクリプト自身を動かし直す
if [ -z "${SLABEE_B4_CAFFEINATED:-}" ] && command -v caffeinate >/dev/null; then
    export SLABEE_B4_CAFFEINATED=1
    exec caffeinate -dims "$0" "$@"
fi

record_environment() {
    {
        echo "startedAt: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
        echo "procedure: docs/perf/b4-procedure.md v2"
        echo "slabeeCommit: $(git rev-parse HEAD)"
        echo "slabeeBranch: $(git rev-parse --abbrev-ref HEAD)"
        echo "workingTreeDirty: $( [ -n "$(git status --porcelain --untracked-files=no)" ] && echo yes || echo no)"
        echo "trials: $TRIALS"
        echo "scenarios: $SCENARIOS"
        echo "warmupSec: ${SLABEE_B4_WARMUP_SEC:-600}"
        echo "settleSec: ${SLABEE_B4_SETTLE_SEC:-30}"
        echo "measureSec: ${SLABEE_B4_MEASURE_SEC:-default (idle 300, render/bubble 180, save n/a)}"
        echo "--- machine"
        sysctl -n hw.model machdep.cpu.brand_string hw.ncpu hw.memsize 2>/dev/null
        sw_vers 2>/dev/null
        echo "--- power"
        pmset -g 2>/dev/null | grep -E 'lowpowermode|powermode|sleep|displaysleep'
        pmset -g batt 2>/dev/null
        echo "--- java"
        java -version 2>&1
        echo "--- gradle.properties"
        grep -E 'minecraft_version|yarn_mappings|loader_version|fabric_version|mod_version' gradle.properties
    } > "$OUT/environment.txt"
}

if [[ " $SCENARIOS " == *" bubble "* && -f "$OUT/environment.txt" ]]; then
    echo "Existing run: $OUT; choose a fresh output directory" >&2
    exit 1
fi
record_environment
./gradlew compileDevclientJava --console=plain -q || { echo "compile failed" >> "$OUT/environment.txt"; exit 1; }

failures=0
for trial in $(seq 1 "$TRIALS"); do
    for scenario in $SCENARIOS; do
        dir="$OUT/$scenario/trial-$trial"
        mkdir -p "$dir"
        rm -rf build/b4run/b4 build/b4run/recording.jfr
        echo "$(date '+%H:%M:%S') $scenario trial $trial" | tee -a "$OUT/progress.txt"
        SLABEE_B4_SCENARIO=$scenario SLABEE_B4_TRIAL=$trial \
            ./gradlew runB4 --console=plain > "$dir/console.log" 2>&1
        status=$?
        cp build/b4run/b4/result.json "$dir/" 2>/dev/null
        mv build/b4run/recording.jfr "$dir/" 2>/dev/null
        cp build/b4run/logs/latest.log "$dir/latest.log" 2>/dev/null
        if [ $status -ne 0 ] || [ ! -f "$dir/result.json" ]; then
            failures=$((failures + 1))
            echo "  failed (exit $status)" | tee -a "$OUT/progress.txt"
        fi
    done
done

echo "finishedAt: $(date -u +%Y-%m-%dT%H:%M:%SZ)" >> "$OUT/environment.txt"
python3 tools/b4_report.py summarize "$OUT" > "$OUT/summary.log" 2>&1 || failures=$((failures + 1))
echo "failures: $failures" >> "$OUT/environment.txt"
echo "$(date '+%H:%M:%S') done ($failures failures)" | tee -a "$OUT/progress.txt"
osascript -e "display notification \"失敗 $failures 件\" with title \"Slabee B4 の測定が終わりました\"" 2>/dev/null
exit $failures
