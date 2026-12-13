#!/bin/bash
# B4 の重さの測定（手順書：docs/perf/b4-procedure.md）。本体は tools/b4_run.py（Windows と macOS の両方で動く）。
#
#   tools/b4_run.sh <出力フォルダ> [試行回数=5] [場面="idle render save bubble fire random burst sponge falling"]
#
# macOS では b4_run.py が caffeinate -dims でスリープを止める（蓋を閉じた場合は止められない）。
# 秒数を短くして試すとき：SLABEE_B4_WARMUP_SEC / SLABEE_B4_SETTLE_SEC / SLABEE_B4_MEASURE_SEC を渡す。
exec python3 "$(dirname "$0")/b4_run.py" "$@"
