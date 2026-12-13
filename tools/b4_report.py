#!/usr/bin/env python3
"""B4 の測定結果を集計し、しきい値で比べる（手順書：docs/perf/b4-procedure.md）。

  python3 tools/b4_report.py summarize <測定フォルダ>
      各試行の result.json を読み、fixture ごと・指標ごとに試行の中央値と MAD を出す。
      <測定フォルダ>/summary.json と report.md を書く。
  python3 tools/b4_report.py thresholds <測定フォルダ> <出力.json>
      パイロットの測定から、版付きのしきい値ファイルを作る。
  python3 tools/b4_report.py compare <基準の測定フォルダ> <比べる測定フォルダ> [--thresholds 版付き.json]
      同じ指標どうしで差を出し、しきい値を超えたものを「後退」とする。report を標準出力に出す。

しきい値（設計書 beta4.md「Performance baseline before feature code」）：
  時間の指標（ミリ秒）  idle:  max(0.05 * 基準, 3 * MAD, 0.5 ms)
                        burst: max(0.10 * 基準, 3 * MAD, 2 ms)
  時間でない指標        max(率 * 基準, 3 * MAD)  （絶対値の下限なし。単位はその指標のまま）
  後退 = (比べる値 - 基準) > しきい値
MAD は試行ごとの値の中央値からの絶対偏差の中央値（尺度の補正はしない）。
版付きのしきい値ファイルがあるときは、MAD をパイロットの MAD より小さくしない（たまたま揺れの少なかった
基準で、しきい値が狭くなりすぎないように）。
"""
import json
import math
import os
import re
import shutil
import statistics
import subprocess
import sys
from pathlib import Path

SERVER_P99_INVESTIGATE_MS = 50.0

# 指標の定義：名前 -> (場面, 種類, 単位, 説明)
#   種類: "idle" / "burst"（時間の指標）、"count-idle" / "count-burst"（時間でない指標）、"info"（比べない）、"zero"（0 でなければ失敗）
METRICS = {
    "idle": {
        "mspt_mean": ("idle", "ms", "サーバーの1tickの平均"),
        "mspt_p50": ("idle", "ms", "サーバーの1tick p50"),
        "mspt_p95": ("idle", "ms", "サーバーの1tick p95"),
        "mspt_p99": ("idle", "ms", "サーバーの1tick p99"),
        "be_tick_mean": ("idle", "ms", "Block Entity の tick（1tickあたり平均）"),
        "be_tickers": ("info", "個", "tick する Block Entity の数"),
        "server_alloc_mb_s": ("count-idle", "MB/s", "サーバーのスレッドの割り当て量"),
        "gc_ms_per_min": ("info", "ms/分", "GC の時間"),
        "frame_p50": ("info", "ms", "フレーム時間 p50（上限 60 FPS のため参考）"),
        "frame_p99": ("info", "ms", "フレーム時間 p99（参考）"),
    },
    "render": {
        "frame_p50": ("idle", "ms", "フレーム時間 p50"),
        "frame_p95": ("idle", "ms", "フレーム時間 p95"),
        "frame_p99": ("idle", "ms", "フレーム時間 p99"),
        "fps_info": ("info", "FPS", "FPS（参考。判定には使わない）"),
        "client_alloc_mb_s": ("count-idle", "MB/s", "描画のスレッドの割り当て量"),
        "mspt_mean": ("info", "ms", "サーバーの1tickの平均（参考）"),
        "mspt_p99": ("info", "ms", "サーバーの1tick p99（参考）"),
    },
    "bubble": {
        "mspt_mean": ("idle", "ms", "サーバーの1tickの平均"),
        "mspt_p50": ("idle", "ms", "サーバーの1tick p50"),
        "mspt_p95": ("idle", "ms", "サーバーの1tick p95"),
        "mspt_p99": ("idle", "ms", "サーバーの1tick p99"),
        "item_tick_mean": ("idle", "ms", "512個のアイテムの更新時間（1tickあたりの合計の平均）"),
        "item_tick_p95": ("idle", "ms", "アイテムの更新時間 p95"),
        "frame_p50": ("idle", "ms", "フレーム時間 p50"),
        "frame_p95": ("idle", "ms", "フレーム時間 p95"),
        "frame_p99": ("idle", "ms", "フレーム時間 p99"),
        "rise_per_tick": ("info", "block/tick", "上昇側の1個あたりの実移動"),
        "fall_per_tick": ("info", "block/tick", "下降側の1個あたりの実移動"),
        "force_checks": ("info", "回", "衝突前後の速度の検算数"),
        "force_mismatches": ("zero", "件", "速度の不一致"),
        "incomplete_ticks": ("zero", "tick", "個体数または接触数の不足・過剰"),
    },
    "fire": {
        "mspt_mean": ("idle", "ms", "復元を含むサーバーの1tickの平均"),
        "mspt_p50": ("idle", "ms", "サーバーの1tick p50"),
        "mspt_p95": ("idle", "ms", "サーバーの1tick p95"),
        "mspt_p99": ("idle", "ms", "サーバーの1tick p99"),
        "fire_tick_us": ("info", "µs", "火の scheduled tick 1回の平均（復元を除く）"),
        "intact_tick_us": ("info", "µs", "標的が残った scheduled tick 1回の平均（復元を除く）"),
        "burnout_tick_us": ("info", "µs", "標的が燃えた scheduled tick 1回の平均（復元を除く）"),
        "scheduled_ticks": ("info", "回", "火の scheduled tick の実行数"),
        "single_burns": ("info", "件", "バニラ・単体の燃え尽き"),
        "positive_only": ("info", "件", "正側だけ燃えた"),
        "negative_only": ("info", "件", "負側だけ燃えた"),
        "both_burns": ("info", "件", "両側が燃えた"),
        "removals_per_sec": ("info", "個/s", "1秒あたりに燃えたブロック・ハーフ"),
        "fire_mismatches": ("zero", "件", "残った素材・向き・火の不一致"),
    },
    "save": {
        "save_ms": ("burst", "ms", "強制保存の時間"),
        "join_ms": ("burst", "ms", "読み直し：ワールドに入るまで"),
        "ready_ms": ("burst", "ms", "読み直し：fixture のチャンクが読み込まれ描画が終わるまで"),
        "region_bytes": ("count-burst", "bytes", "region フォルダの大きさ"),
        "state_mismatches": ("zero", "件", "保存の前後での状態の食い違い"),
    },
}


# v4 pilot metrics stay descriptive until a calibrated thresholds file is supplied.
WORK_COUNTS = {
    "random": "grassCalls copperCalls leafCalls spread oxidized decayed callbackNanos",
    "burst": "blockTicks fluidTicks neighbors repeatNeighbors queueMax melted flowed deadCoral",
    "sponge": "visited waterHits overlap drainCalls repeatDrains removed wet absorbNanos",
    "falling": "released carriers peakCarriers landingTicks landed drops lost duplicated",
}
WORK_PERIOD = {"random": 20, "burst": 120, "sponge": 20, "falling": 40}
for scenario, counters in WORK_COUNTS.items():
    metrics = {k: ("info", "ms", k) for k in
               ("mspt_mean", "mspt_p50", "mspt_p95", "mspt_p99", "frame_p50", "frame_p95", "frame_p99")}
    for k in ("waves ticks mismatches " + counters).split():
        metrics[k] = ("info", "ns" if k.endswith("Nanos") else "count", k)
    if scenario == "random":
        metrics["ms_per_1k_callbacks"] = ("info", "ms", "Callback time per 1,000 calls")
        metrics["callbacks_per_sec"] = ("info", "回/s", "Random callbacks")
        metrics["us_per_transition"] = ("info", "µs", "Callback time per changed cell")
    if scenario == "sponge":
        metrics["ms_per_1k_wet"] = ("info", "ms", "Absorption time per 1,000 wet components")
    if scenario == "burst":
        metrics["server_ms"] = ("info", "ms", "Server tick time across waves")
        metrics["ms_per_1k_events"] = ("info", "ms", "Server time per 1,000 dispatches")
    if scenario == "falling":
        metrics["ms_per_1k_landed"] = ("info", "ms", "Server time per 1,000 landed units")
        metrics["ticks_to_land"] = ("info", "tick", "Mean time until the final carrier landed")
    METRICS[scenario] = metrics


def work_errors(doc):
    scenario = doc["scenario"]
    results = doc.get("results", [])
    if sorted(r.get("fixture", "") for r in results) != ["double", "single", "vanilla"]:
        yield "missing or duplicate v4 fixture"
    yield from (r["error"] for r in results if "error" in r)
    period = WORK_PERIOD[scenario]
    seconds = doc.get("measureSeconds", 0)
    if doc.get("procedureVersion") != 4 or type(seconds) is not int or seconds <= 0:
        yield "invalid v4 measurement window"
        return
    waves = math.ceil(seconds * 20 / period)
    for r in results:
        name = r.get("fixture", "?")
        w = r.get("work", {})
        required = ("waves ticks mismatches " + WORK_COUNTS[scenario]).split()
        if not all(type(w.get(k)) is int and w[k] >= 0 for k in required):
            yield f"{name}: missing or invalid work counters ({r.get('error', 'incomplete')})"
            continue
        cells = waves * 64
        units = cells * (2 if name == "double" else 1)
        samples_ok = all(isinstance(a, list) and a and all(type(v) is int and v >= 0 for v in a) and max(a) > 0
                         for a in (r.get("serverTickMicros"), r.get("frameMicros")))
        valid = (samples_ok and not r.get("error") and r.get("components") == 64
                 and r.get("measuredSeconds", 0) > 0 and w["mismatches"] == 0
                 and w["waves"] == waves and w["ticks"] == len(r.get("serverTickMicros", [])) == waves * period)
        if scenario == "random":
            valid = (valid and w["grassCalls"] == 22 * 16 * waves and w["leafCalls"] == w["decayed"] == 21 * waves
                     and 21 * waves <= w["copperCalls"] <= 21 * 16 * waves and 0 < w["oxidized"] <= 21 * waves
                     and 0 < w["spread"] <= 22 * 8 * waves and w["callbackNanos"] > 0)
        elif scenario == "burst":
            valid = (valid and w["melted"] == w["flowed"] == w["deadCoral"] == cells
                     and w["blockTicks"] >= cells and w["fluidTicks"] >= cells and w["queueMax"] >= 64
                     and w["neighbors"] >= cells and 0 <= w["repeatNeighbors"] <= w["neighbors"])
        elif scenario == "sponge":
            valid = (valid and w["wet"] == units and w["removed"] == w["drainCalls"] == cells * 8
                     and w["waterHits"] == units * 8 and w["overlap"] == (units - cells) * 8
                     and w["visited"] >= w["waterHits"] and w["repeatDrains"] == 0 and w["absorbNanos"] > 0)
        else:
            valid = (valid and w["released"] == w["carriers"] == w["landed"] == units
                     and 0 < w["peakCarriers"] <= units // waves and waves < w["landingTicks"] <= period * waves
                     and w["drops"] == w["lost"] == w["duplicated"] == 0)
        if not valid:
            yield f"{name}: incomplete work or sample window: {w}"
    if scenario == "random" and len(results) == 3:
        # Identical per-wave seeds and starting materials must produce comparable work.
        keys = ("grassCalls", "copperCalls", "leafCalls", "spread", "oxidized", "decayed")
        totals = [tuple(r.get("work", {}).get(k) for k in keys) for r in results]
        if any(total != totals[0] for total in totals[1:]):
            yield "random callback or transition totals differ between matched controls"


def percentile(sorted_values, p):
    if not sorted_values:
        return float("nan")
    # 最も近い順位（nearest-rank）
    k = max(0, min(len(sorted_values) - 1, math.ceil(p * len(sorted_values)) - 1))
    return sorted_values[k]


def trial_metrics(scenario, result):
    """1試行の1つの fixture の結果から、指標の値を出す"""
    m = {}
    if scenario in ("idle", "render", "bubble", "fire") or scenario in WORK_COUNTS:
        ticks = sorted(x / 1000.0 for x in result.get("serverTickMicros", []))
        frames = sorted(x / 1000.0 for x in result.get("frameMicros", []))
        be = result.get("blockEntityTickMicros", [])
        seconds = result.get("measuredSeconds") or float("nan")
        if ticks:
            m["mspt_mean"] = statistics.fmean(ticks)
            m["mspt_p50"] = percentile(ticks, 0.50)
            m["mspt_p95"] = percentile(ticks, 0.95)
            m["mspt_p99"] = percentile(ticks, 0.99)
        if be:
            m["be_tick_mean"] = statistics.fmean(be) / 1000.0
        m["be_tickers"] = result.get("blockEntityTickersMax", 0)
        m["server_alloc_mb_s"] = result.get("serverAllocatedBytes", 0) / 1e6 / seconds
        m["client_alloc_mb_s"] = result.get("clientAllocatedBytes", 0) / 1e6 / seconds
        m["gc_ms_per_min"] = result.get("gcMillis", 0) / seconds * 60
        if frames:
            m["frame_p50"] = percentile(frames, 0.50)
            m["frame_p95"] = percentile(frames, 0.95)
            m["frame_p99"] = percentile(frames, 0.99)
            m["fps_info"] = len(frames) / seconds
        if scenario in WORK_COUNTS:
            w = result["work"]
            m.update(w)
            if scenario == "random":
                calls = w["grassCalls"] + w["copperCalls"] + w["leafCalls"]
                m["callbacks_per_sec"] = calls / seconds
                m["ms_per_1k_callbacks"] = w["callbackNanos"] / 1000 / calls
                m["us_per_transition"] = w["callbackNanos"] / 1000 / (w["spread"] + w["oxidized"] + w["decayed"])
            elif scenario == "burst":
                m["server_ms"] = sum(ticks)
                m["ms_per_1k_events"] = sum(ticks) * 1000 / (w["blockTicks"] + w["fluidTicks"] + w["neighbors"])
            elif scenario == "sponge":
                m["ms_per_1k_wet"] = w["absorbNanos"] / 1000 / w["wet"]
            else:
                m["ms_per_1k_landed"] = sum(ticks) * 1000 / w["landed"]
                m["ticks_to_land"] = w["landingTicks"] / w["waves"]
            return {k: v for k, v in m.items() if k in METRICS[scenario]}
        if scenario == "fire":
            f = result["fire"]
            single, pos, neg, both = (f[k] for k in ("singleBurns", "positiveOnlyBurns", "negativeOnlyBurns", "bothBurns"))
            m.update(fire_tick_us=f["scheduledTickNanos"] / f["scheduledTicks"] / 1000,
                     intact_tick_us=(f["scheduledTickNanos"] - f["burnoutTickNanos"]) / f["unchanged"] / 1000,
                     burnout_tick_us=f["burnoutTickNanos"] / (single + pos + neg + both) / 1000,
                     scheduled_ticks=f["scheduledTicks"], single_burns=single, positive_only=pos,
                     negative_only=neg, both_burns=both, removals_per_sec=(single + pos + neg + 2 * both) / seconds,
                     fire_mismatches=f["mismatches"])
            m = {k: v for k, v in m.items() if k in METRICS["fire"]}
        if scenario == "bubble":
            b = result["bubble"]
            times = sorted(x / 1000.0 for x in b["itemTickMicros"])
            if times:
                m["item_tick_mean"] = statistics.fmean(times)
                m["item_tick_p95"] = percentile(times, .95)
                per_direction = len(times) * b["expectedItems"] / 2
                m["rise_per_tick"] = b["riseBlocks"] / per_direction
                m["fall_per_tick"] = b["fallBlocks"] / per_direction
            m.update(force_checks=b["forceChecks"], force_mismatches=b["forceMismatches"],
                     incomplete_ticks=b["incompleteTicks"])
            m = {k: v for k, v in m.items() if k in METRICS["bubble"]}
    elif scenario == "save":
        for key, name in (("saveMillis", "save_ms"), ("joinMillis", "join_ms"), ("readyMillis", "ready_ms"),
                          ("regionBytes", "region_bytes"), ("stateMismatches", "state_mismatches")):
            if key in result:
                m[name] = result[key]
    return m


def jfr_tool():
    for candidate in (os.environ.get("JAVA_HOME"), "/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home"):
        for name in ("jfr", "jfr.exe"):
            if candidate and Path(candidate, "bin", name).exists():
                return str(Path(candidate, "bin", name))
    return shutil.which("jfr")


def iso_seconds(text):
    match = re.fullmatch(r"PT(?:(\d+)M)?([\d.]+)S", text or "")
    if not match:
        return 0.0
    return int(match.group(1) or 0) * 60 + float(match.group(2))


def jfr_evidence(recording):
    """JFR の記録から、CPU と GC のまとめを出す（試行全体。慣らしも含む）"""
    tool = jfr_tool()
    if not tool or not Path(recording).exists():
        return None
    try:
        out = subprocess.run([tool, "print", "--json", "--events", "jdk.CPULoad,jdk.GarbageCollection", str(recording)],
                             capture_output=True, text=True, check=True, timeout=300).stdout
        events = json.loads(out)["recording"]["events"]
    except (subprocess.SubprocessError, ValueError, KeyError):
        return None
    cpu = [e["values"] for e in events if e["type"] == "jdk.CPULoad"]
    gcs = [e["values"] for e in events if e["type"] == "jdk.GarbageCollection"]
    return {
        "cpuJvmMean": statistics.fmean(c["jvmUser"] + c["jvmSystem"] for c in cpu) if cpu else None,
        "cpuMachineMean": statistics.fmean(c["machineTotal"] for c in cpu) if cpu else None,
        "gcCount": len(gcs),
        "gcPauseTotalMs": sum(iso_seconds(g.get("sumOfPauses")) for g in gcs) * 1000,
        "gcLongestPauseMs": max((iso_seconds(g.get("longestPause")) for g in gcs), default=0) * 1000,
    }


def bubble_errors(doc):
    results = doc["results"]
    fixtures = sorted(r.get("fixture", "") for r in results)
    if fixtures != ["horizontal", "mixed", "single", "vanilla"]:
        yield f"missing or duplicate fixture: {fixtures}"
    for r in results:
        if "error" in r:
            continue
        b = r.get("bubble", {})
        ticks = len(r.get("serverTickMicros", []))
        if not (ticks and r.get("frameMicros") and len(b.get("itemTickMicros", [])) == ticks
                and b.get("minTickingItems") == b.get("maxTickingItems") == b.get("expectedItems") == 512
                and b.get("forceChecks") == ticks * 512 and b.get("forceMismatches") == 0
                and b.get("incompleteTicks") == 0 and b.get("riseBlocks", 0) > 0 and b.get("fallBlocks", 0) > 0):
            yield f"{r.get('fixture')}: incomplete samples, motion or force mismatch"


def fire_errors(doc):
    results = doc.get("results", [])
    names = sorted(r.get("fixture", "") for r in results)
    if names != ["horizontal", "single", "single_vertical", "vanilla", "vertical"]:
        yield f"missing or duplicate fire fixture: {names}"
    if doc.get("environment", {}).get("gameRules", {}).get("doFireTick") != "true":
        yield "fire ticks disabled or unrecorded"
    for r in results:
        if "error" in r:
            yield r["error"]
            continue
        name = r.get("fixture", "?")
        f = r.get("fire", {})
        ticks = len(r.get("serverTickMicros", []))
        counts = [f.get(k) for k in ("singleBurns", "positiveOnlyBurns", "negativeOnlyBurns", "bothBurns")]
        if not all(isinstance(n, int) and n >= 0 for n in counts):
            yield f"{name}: missing or invalid burnout counts"
            continue
        single, pos, neg, both = counts
        if name == "horizontal":
            covered = single == 0 and min(pos, neg, both) > 0
        elif name == "vertical":
            covered = neg > 0 and single == pos == both == 0
        else:
            covered = single > 0 and pos == neg == both == 0
        # Vanilla schedules the next visit 30–39 ticks later. Every lane must
        # run, and the number of visits must fit the measured server window.
        visits = f.get("scheduledTicks", 0)
        lo, hi = f.get("minVisits", 0), f.get("maxVisits", 0)
        if not (ticks and r.get("measuredSeconds", 0) > 0 and covered and f.get("mismatches") == 0
                and f.get("sources") == 256 and max(1, ticks // 40) <= lo <= hi <= math.ceil(ticks / 30) + 1
                and lo * 256 <= visits <= hi * 256 and f.get("unchanged", 0) > 0
                and sum(counts) + f["unchanged"] == visits
                and 0 < f.get("burnoutTickNanos", 0) < f.get("scheduledTickNanos", 0)):
            yield f"{name}: incomplete scheduled ticks, timing or invalid burn outcomes"


def load_run(run_dir):
    """{場面: {fixture: {指標: [試行ごとの値]}}} と、試行の情報を返す"""
    run_dir = Path(run_dir)
    data = {}
    trials = []
    for result_file in sorted(run_dir.glob("*/trial-*/result.json")):
        doc = json.loads(result_file.read_text(encoding="utf-8"))
        scenario = doc["scenario"]
        trials.append({"scenario": scenario, "trial": doc["trial"], "file": str(result_file.relative_to(run_dir)),
                       "procedureVersion": doc.get("procedureVersion", 1), "trialSeconds": doc.get("trialSeconds"), "environment": doc.get("environment"),
                       "jfr": jfr_evidence(result_file.parent / "recording.jfr")})
        if scenario in WORK_COUNTS:
            trials[-1]["window"] = [doc.get(k) for k in ("warmupSeconds", "settleSeconds", "measureSeconds")]
            trials[-1]["errors"] = list(work_errors(doc))
            if result_file.parent.parent.name != scenario or result_file.parent.name != f"trial-{doc['trial']}":
                trials[-1]["errors"].append("scenario or trial does not match output directory")
            if trials[-1]["errors"]:
                continue
        if scenario == "bubble":
            trials[-1]["errors"] = list(bubble_errors(doc))
        if scenario == "fire":
            trials[-1]["errors"] = list(fire_errors(doc))
            if trials[-1]["errors"]:
                continue
        for result in doc.get("results", []):
            if "fixture" not in result or "error" in result:
                trials[-1].setdefault("errors", []).append(result.get("error", "unknown"))
                continue
            if scenario == "bubble" and not result.get("bubble"):
                continue
            fixture_metrics = data.setdefault(scenario, {}).setdefault(result["fixture"], {})
            for name, value in trial_metrics(scenario, result).items():
                fixture_metrics.setdefault(name, []).append(value)
    # A crashed JVM can leave no JSON. Recover the intended v4 run matrix from the runner log.
    events = run_dir / "events.jsonl"
    if events.exists():
        observed = {(t["scenario"], t["trial"]) for t in trials}
        for line in events.read_text(encoding="utf-8").splitlines():
            event = json.loads(line)
            if event["event"] == "run-start":
                for scenario in set(event["scenarios"]).intersection(WORK_COUNTS):
                    for trial in range(1, event["trials"] + 1):
                        if (scenario, trial) not in observed:
                            trials.append({"scenario": scenario, "trial": trial, "procedureVersion": 4,
                                           "errors": ["missing result.json"]})
            if event["event"] == "trial-end" and event["scenario"] in WORK_COUNTS and event["status"] != 0:
                for t in trials:
                    if (t["scenario"], t["trial"]) == (event["scenario"], event["trial"]):
                        t.setdefault("errors", []).append(f"JVM exit {event['status']}")
    return data, trials


def mad(values):
    if not values:
        return float("nan")
    med = statistics.median(values)
    return statistics.median(abs(v - med) for v in values)


def stats(values):
    return {
        "n": len(values),
        "median": statistics.median(values) if values else float("nan"),
        "mad": mad(values),
        "min": min(values) if values else float("nan"),
        "max": max(values) if values else float("nan"),
        "values": values,
    }


def threshold(kind, baseline, mad_value):
    if kind == "idle":
        return max(0.05 * baseline, 3 * mad_value, 0.5)
    if kind == "burst":
        return max(0.10 * baseline, 3 * mad_value, 2.0)
    if kind == "count-idle":
        return max(0.05 * baseline, 3 * mad_value)
    if kind == "count-burst":
        return max(0.10 * baseline, 3 * mad_value)
    return None


def summarize(run_dir):
    data, trials = load_run(run_dir)
    summary = {"run": str(run_dir), "trials": trials, "scenarios": {}}
    for scenario, fixtures in data.items():
        out = summary["scenarios"].setdefault(scenario, {})
        for fixture, metrics in fixtures.items():
            out[fixture] = {name: stats(values) for name, values in metrics.items()}
    Path(run_dir, "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    report = render_summary(summary) + render_monitor(run_dir)
    Path(run_dir, "report.md").write_text(report, encoding="utf-8")
    print(report)
    return summary


def render_monitor(run_dir):
    """tools/b4_monitor.py の monitor.json があれば、注意のある測定の窓だけを載せる"""
    path = Path(run_dir, "monitor.json")
    if not path.exists():
        return ""
    doc = json.loads(path.read_text(encoding="utf-8"))
    flagged = [w for w in doc.get("windows", []) if w.get("flags")]
    lines = ["", "## 測定中のマシンの状態", "",
             f"測定の窓 {len(doc.get('windows', []))} 個のうち、注意のある窓 {len(flagged)} 個。詳細は `monitor.md`。", ""]
    if flagged:
        lines.append("| 場面 | 試行 | fixture | 開始 | ほかのプロセス 平均/最大 | 重い秒 | 上位 | 判定 |")
        lines.append("| --- | --- | --- | --- | --- | --- | --- | --- |")
        for w in flagged:
            lines.append(f"| {w['scenario']} | {w['trial']} | {w['fixture']} | {w['start']} | "
                         f"{w.get('othersMeanPct')}% / {w.get('othersMaxPct')}% | {w.get('busySeconds')} | "
                         f"{'、'.join(w.get('topOthers', [])) or '-'} | {'、'.join(w['flags'])} |")
        lines.append("")
        lines.append("注意のある窓の値は、その場面・fixture の他の試行と比べてから使う。")
    return "\n".join(lines) + "\n"


def fmt(v, unit=""):
    if v is None or (isinstance(v, float) and math.isnan(v)):
        return "-"
    if unit == "bytes":
        return f"{v / 1e6:.2f} MB"
    if isinstance(v, int) or (isinstance(v, float) and v.is_integer() and abs(v) >= 100):
        return f"{v:,.0f}"
    return f"{v:.3f}"


def render_summary(summary):
    lines = [f"# B4 測定の集計", "", f"- 測定フォルダ：`{summary['run']}`"]
    errors = [t for t in summary["trials"] if t.get("errors")]
    by_scenario = {}
    for t in summary["trials"]:
        by_scenario.setdefault(t["scenario"], 0)
        by_scenario[t["scenario"]] += 1
    lines.append("- 試行数：" + "、".join(f"{s} {n}回" for s, n in by_scenario.items()))
    if errors:
        lines.append("- **途中で失敗した試行あり**：" + "、".join(f"{t['scenario']} {t['trial']}（{t['errors']}）" for t in errors))
    lines.append("")
    lines.append("## JFR（試行全体。慣らしを含む）")
    lines.append("")
    lines.append("| 場面 | 試行 | JVM の CPU | マシン全体の CPU | GC 回数 | GC 停止の合計 | 最長の停止 |")
    lines.append("| --- | --- | --- | --- | --- | --- | --- |")
    for t in summary["trials"]:
        j = t.get("jfr") or {}
        pct = lambda v: "-" if v is None else f"{v * 100:.1f}%"
        lines.append(f"| {t['scenario']} | {t['trial']} | {pct(j.get('cpuJvmMean'))} | {pct(j.get('cpuMachineMean'))} | "
                     f"{j.get('gcCount', '-')} | {fmt(j.get('gcPauseTotalMs'))} ms | {fmt(j.get('gcLongestPauseMs'))} ms |")
    lines.append("")
    for scenario, fixtures in summary["scenarios"].items():
        lines.append(f"## {scenario}")
        lines.append("")
        lines.append("値は試行の中央値（MAD）。")
        lines.append("")
        names = list(METRICS.get(scenario, {}).keys())
        if scenario in WORK_COUNTS:
            controls = ("vanilla", "single", "double")
            lines.extend(["| 指標 | vanilla | single | double |", "| --- | --- | --- | --- |"])
            for n in names:
                unit = METRICS[scenario][n][1]
                cells = []
                for control in controls:
                    stat = fixtures[control][n]
                    cells.append(f"{fmt(stat['median'], unit)}（{fmt(stat['mad'], unit)}）")
                lines.append(f"| {n}（{unit}） | " + " | ".join(cells) + " |")
        else:
            header = "| fixture | " + " | ".join(f"{n}（{METRICS[scenario][n][1]}）" for n in names) + " |"
            lines.append(header)
            lines.append("|" + " --- |" * (len(names) + 1))
            for fixture, metrics in fixtures.items():
                cells = []
                for n in names:
                    s = metrics.get(n)
                    unit = METRICS[scenario][n][1]
                    cells.append("-" if s is None else f"{fmt(s['median'], unit)}（{fmt(s['mad'], unit)}）")
                lines.append(f"| {fixture} | " + " | ".join(cells) + " |")
        lines.append("")
        # 1,000個あたりの増分（何も置いていない場所との差）
        empty = fixtures.get("empty")
        per_k = []
        for fixture, metrics in fixtures.items():
            if fixture == "empty" or empty is None:
                continue
            count = 10000 if fixture.endswith("10k") else 1000 if fixture.endswith("1k") else None
            key = "mspt_mean" if scenario == "idle" else "frame_p50" if scenario == "render" else "save_ms"
            if count and key in metrics and key in empty:
                delta = metrics[key]["median"] - empty[key]["median"]
                per_k.append(f"{fixture}: {delta / (count / 1000):+.4f} ms / 1,000個（{key}）")
        if per_k:
            lines.append("何も置いていない場所との差（1,000個あたり）：")
            lines.extend(f"- {p}" for p in per_k)
            lines.append("")
        for fixture, metrics in fixtures.items():
            p99 = metrics.get("mspt_p99")
            if p99 and p99["max"] > SERVER_P99_INVESTIGATE_MS:
                lines.append(f"- **要調査**：{scenario}/{fixture} のサーバー p99 が {p99['max']:.1f} ms（50 ms 超）")
            mismatches = metrics.get("state_mismatches")
            if mismatches and mismatches["max"] > 0:
                lines.append(f"- **失敗**：{scenario}/{fixture} で保存の前後の食い違い {mismatches['max']:.0f} 件")
    return "\n".join(lines) + "\n"


def write_thresholds(run_dir, out_file):
    summary = summarize(run_dir)
    versions = {t["procedureVersion"] for t in summary["trials"]}
    if len(versions) != 1 or any(t.get("errors") for t in summary["trials"]):
        raise ValueError("Thresholds require valid trials from one procedure version")
    version = versions.pop()
    if version != 1 and Path(out_file).name == "b4-thresholds-v1.json":
        raise ValueError(f"Use a separate threshold file for version {version}")
    if version >= 4 and Path(out_file).name == "b4-thresholds-v3.json":
        raise ValueError("Use a separate threshold file for version 4")
    pilot = [t for t in summary["trials"] if t["scenario"] in WORK_COUNTS]
    if pilot:
        for scenario in WORK_COUNTS:
            group = [t for t in pilot if t["scenario"] == scenario]
            if sorted(t["trial"] for t in group) != list(range(1, 6)) or any(t["window"] != [600, 30, 180] for t in group):
                raise ValueError("v4 calibration requires all four scenarios, five full trials each")
    if version >= 3 and Path(out_file).name == "b4-thresholds-v2.json":
        raise ValueError(f"Use a separate threshold file for version {version}")
    doc = {
        "version": version,
        "procedure": f"docs/perf/b4-procedure.md v{version}",
        "pilot": str(run_dir),
        "rule": "idle: max(0.05*baseline, 3*MAD, 0.5 ms); burst: max(0.10*baseline, 3*MAD, 2 ms); "
                "non-time: max(rate*baseline, 3*MAD). MAD is floored at the pilot MAD below.",
        "metrics": {},
    }
    for scenario, fixtures in summary["scenarios"].items():
        for fixture, metrics in fixtures.items():
            for name, s in metrics.items():
                kind, unit, _ = METRICS.get(scenario, {}).get(name, ("info", "", ""))
                if scenario in WORK_COUNTS and name.startswith(("mspt_", "frame_p")):
                    kind = "burst"
                if kind in ("info",):
                    continue
                entry = {"kind": kind, "unit": unit, "pilotMedian": s["median"], "pilotMad": s["mad"]}
                t = threshold(kind, s["median"], s["mad"])
                if t is not None:
                    entry["pilotThreshold"] = t
                doc["metrics"][f"{scenario}/{fixture}/{name}"] = entry
    Path(out_file).write_text(json.dumps(doc, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(f"wrote {out_file}")


def compare(baseline_dir, candidate_dir, thresholds_file=None):
    base, baseline_trials = load_run(baseline_dir)
    cand, candidate_trials = load_run(candidate_dir)
    if any(t.get("errors") for t in baseline_trials + candidate_trials if t["scenario"] == "bubble"):
        raise ValueError("Invalid bubble trial; see report.md")
    if any(t.get("errors") for t in baseline_trials + candidate_trials if t["scenario"] == "fire"):
        raise ValueError("Invalid fire trial; see report.md")
    if "fire" in base and "fire" not in cand:
        raise ValueError("Missing candidate fire scenario")
    if "bubble" in base and "bubble" not in cand:
        raise ValueError("Missing candidate bubble scenario")
    for t in baseline_trials + candidate_trials:
        if t["scenario"] in WORK_COUNTS and t.get("errors"):
            raise ValueError(f"Invalid {t['scenario']} trial; see report.md")
    for scenario in WORK_COUNTS:
        if scenario not in base:
            if scenario in cand:
                raise ValueError(f"Missing baseline {scenario} scenario")
            continue
        if scenario not in cand:
            raise ValueError(f"Missing candidate {scenario} scenario")
        windows = {tuple(t["window"]) for t in baseline_trials + candidate_trials if t["scenario"] == scenario}
        if len(windows) != 1:
            raise ValueError(f"Incompatible {scenario} measurement windows")
    versioned = {}
    if thresholds_file:
        thresholds = json.loads(Path(thresholds_file).read_text(encoding="utf-8"))
        if "bubble" in base and thresholds["version"] < 2:
            raise ValueError("Bubble comparisons require v2 thresholds")
        if "fire" in base and thresholds["version"] < 3:
            raise ValueError("Fire comparisons require v3 thresholds")
        if set(base).intersection(WORK_COUNTS) and thresholds["version"] < 4:
            raise ValueError("Stage 14 scenario comparisons require v4 thresholds")
        versioned = thresholds["metrics"]
    lines = [f"# B4 比較", "", f"- 基準：`{baseline_dir}`", f"- 比べる：`{candidate_dir}`",
             f"- しきい値：{thresholds_file or 'この基準の MAD から計算（版付きファイルなし）'}", "",
             "| 指標 | 基準 | 比べる | 差 | しきい値 | 判定 |", "| --- | --- | --- | --- | --- | --- |"]
    regressions = 0
    for scenario, fixtures in base.items():
        for fixture, metrics in fixtures.items():
            for name, values in metrics.items():
                kind, unit, _ = METRICS.get(scenario, {}).get(name, ("info", "", ""))
                other = cand.get(scenario, {}).get(fixture, {}).get(name)
                if not other:
                    continue
                b = statistics.median(values)
                c = statistics.median(other)
                delta = c - b
                key = f"{scenario}/{fixture}/{name}"
                if scenario in WORK_COUNTS and thresholds_file and name.startswith(("mspt_", "frame_p")):
                    if key not in versioned:
                        raise ValueError(f"Missing calibrated v4 threshold for {key}")
                    kind = versioned[key]["kind"]
                if kind == "info":
                    verdict, t = "参考", None
                elif kind == "zero":
                    t = 0
                    verdict = "失敗" if max(other) > 0 else "OK"
                    regressions += verdict == "失敗"
                else:
                    m = mad(values)
                    if key in versioned:
                        m = max(m, versioned[key].get("pilotMad", 0))
                    t = threshold(kind, b, m)
                    verdict = "**後退**" if delta > t else "OK"
                    regressions += delta > t
                if name == "mspt_p99" and max(other) > SERVER_P99_INVESTIGATE_MS:
                    verdict += "（p99 50 ms 超：要調査）"
                lines.append(f"| {key} | {fmt(b, unit)} | {fmt(c, unit)} | {fmt(delta, unit)} | {fmt(t, unit)} | {verdict} |")
    lines.append("")
    lines.append(f"後退・失敗：{regressions} 件")
    if not thresholds_file and set(base).intersection(WORK_COUNTS):
        lines.append("新しい4場面の時間は参考値。性能判定には Purin の v4 しきい値を使う。")
    print("\n".join(lines))
    return regressions


def main(argv):
    if len(argv) >= 2 and argv[0] == "summarize":
        summary = summarize(argv[1])
        return int(any(t.get("errors") for t in summary["trials"] if t["scenario"] in ("bubble", "fire") or t["scenario"] in WORK_COUNTS))
    if len(argv) >= 3 and argv[0] == "thresholds":
        write_thresholds(argv[1], argv[2])
        return 0
    if len(argv) >= 3 and argv[0] == "compare":
        tf = None
        if "--thresholds" in argv:
            tf = argv[argv.index("--thresholds") + 1]
        return 1 if compare(argv[1], argv[2], tf) else 0
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
