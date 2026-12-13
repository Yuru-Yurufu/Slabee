#!/usr/bin/env python3
"""B4 の測定中に、マシンの状態を数秒おきに記録し、測定の窓ごとにまとめる（手順書：docs/perf/b4-procedure.md）。

  python3 tools/b4_monitor.py record <測定フォルダ> [--interval 5]
      <測定フォルダ>/monitor/ に記録する。止めるまで（または <測定フォルダ>/monitor/stop ができるまで）続ける。
      tools/b4_run.py が測定の間だけ自動で動かす。
  python3 tools/b4_monitor.py summarize <測定フォルダ>
      各試行の latest.log から fixture ごとの測定の窓（"Measuring fixture" から "Measured" まで）を読み、
      窓ごとに、ほかのプロセスの CPU、CPU の速さと制限、空きメモリをまとめる。
      <測定フォルダ>/monitor.json と monitor.md を書く。

記録するもの
  processes.jsonl  1行1サンプル。プロセスを4つに分けた CPU 使用率（マシン全体を 100%）と、重いプロセスの上位。
                   game    = 測定中の Minecraft（コマンドラインに -Dslabee.b4=true がある java）
                   gradle  = Gradle のデーモンとラッパー
                   monitor = この記録のためのプロセス
                   others  = それ以外すべて（OS のアイドルは除く）
  counters.csv     CPU の速さ（% Processor Performance、Processor Frequency）、性能の制限（% Performance Limit、
                   温度ゾーンの Passive Limit と Throttle Reasons）、温度ゾーンの温度、空きメモリ、ディスクの使用率。
                   Windows は typeperf、macOS は pmset -g therm と vm_stat。

判定（窓ごと。値はマシン全体に対する割合）
  others が 5% 以上（Purin の 20 スレッドでは約1スレッド分）のサンプルを「ほかの処理が重い」と数える。
  その秒数が窓の 10% を超える、または others の最大が 25% 以上なら「要確認」。
  % Performance Limit や Passive Limit が 100 未満、Throttle Reasons が 0 以外なら「制限あり」。
  空きメモリが 2 GB 未満なら「メモリ不足」。
  判定は測定を無効にしない。報告で、該当する窓の値を比べるときの注意として使う。
"""
import csv
import json
import os
import platform
import re
import signal
import subprocess
import sys
import time
from datetime import datetime, timedelta
from pathlib import Path

BUSY_PCT = 5.0
HEAVY_PCT = 25.0
BUSY_SHARE = 0.10
LOW_MEMORY_MB = 2048

WINDOWS_COUNTERS = [
    r"\Processor Information(_Total)\% Processor Time",
    r"\Processor Information(_Total)\% Processor Utility",
    r"\Processor Information(_Total)\% Processor Performance",
    r"\Processor Information(_Total)\% Performance Limit",
    r"\Processor Information(_Total)\Processor Frequency",
    r"\Thermal Zone Information(*)\Temperature",
    r"\Thermal Zone Information(*)\% Passive Limit",
    r"\Thermal Zone Information(*)\Throttle Reasons",
    r"\Memory\Available MBytes",
    r"\PhysicalDisk(_Total)\% Disk Time",
]

# Windows のプロセスの記録。Get-Process の CPU 時間の差から使用率を出す。java のコマンドラインは 30 秒ごとに読み直す。
WINDOWS_PROCESS_SCRIPT = r"""
$ErrorActionPreference = 'SilentlyContinue'
$interval = [double]$args[0]; $out = $args[1]; $stop = $args[2]; $monitorPids = @($args[3] -split ',' | % { [int]$_ }) + $PID
$logical = [Environment]::ProcessorCount
$prev = @{}; $kind = @{}; $seen = @{}; $kindAt = [datetime]::MinValue; $prevAt = $null
while (-not (Test-Path $stop)) {
  $now = [datetime]::UtcNow
  $newJava = @(Get-Process -Name java, javaw | Where-Object { -not $seen.ContainsKey($_.Id) })
  if ($newJava.Count -gt 0 -or ($now - $kindAt).TotalSeconds -ge 30) {
    $kind = @{}
    Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='javaw.exe'" | % {
      $c = [string]$_.CommandLine
      if ($c -match 'slabee\.b4=true') { $kind[[int]$_.ProcessId] = 'game' }
      elseif ($c -match 'GradleDaemon|GradleWrapperMain|gradle-launcher') { $kind[[int]$_.ProcessId] = 'gradle' }
      $seen[[int]$_.ProcessId] = $true
    }
    $kindAt = $now
  }
  $cur = @{}; $rows = @()
  foreach ($p in Get-Process) {
    if ($p.Id -eq 0) { continue }
    $cpu = 0.0; try { $cpu = $p.TotalProcessorTime.TotalSeconds } catch {}
    $cur[$p.Id] = $cpu
    if ($prevAt -ne $null -and $prev.ContainsKey($p.Id)) {
      $rows += ,@($p.Id, $p.ProcessName, ($cpu - $prev[$p.Id]), [math]::Round($p.WorkingSet64 / 1MB))
    }
  }
  if ($prevAt -ne $null) {
    $elapsed = ($now - $prevAt).TotalSeconds * $logical
    $sum = @{ game = 0.0; gradle = 0.0; monitor = 0.0; others = 0.0 }
    $top = @()
    foreach ($r in $rows) {
      $pct = 100.0 * $r[2] / $elapsed
      $k = 'others'
      if ($kind.ContainsKey($r[0])) { $k = $kind[$r[0]] }
      elseif ($monitorPids -contains $r[0] -or $r[1] -eq 'typeperf') { $k = 'monitor' }
      $sum[$k] += $pct
      if ($pct -ge 0.5) { $top += [pscustomobject]@{ name = $r[1]; pid = $r[0]; kind = $k; cpu = [math]::Round($pct, 2); mb = $r[3] } }
    }
    $line = [pscustomobject]@{
      t = [math]::Round(([datetimeoffset]$now).ToUnixTimeMilliseconds() / 1000.0, 3)
      game = [math]::Round($sum.game, 2); gradle = [math]::Round($sum.gradle, 2)
      monitor = [math]::Round($sum.monitor, 2); others = [math]::Round($sum.others, 2)
      top = @($top | Sort-Object cpu -Descending | Select-Object -First 8)
    } | ConvertTo-Json -Compress -Depth 4
    [IO.File]::AppendAllText($out, $line + "`n")
  }
  $prev = $cur; $prevAt = $now
  Start-Sleep -Milliseconds ([int]($interval * 1000))
}
"""


def record(run_dir, interval):
    out = Path(run_dir, "monitor")
    out.mkdir(parents=True, exist_ok=True)
    stop = out / "stop"
    stop.unlink(missing_ok=True)
    info = {"platform": platform.platform(), "interval": interval, "logicalCpus": os.cpu_count(),
            "startedAt": time.time(), "busyPct": BUSY_PCT, "heavyPct": HEAVY_PCT}
    (out / "monitor-info.json").write_text(json.dumps(info, indent=1), encoding="utf-8")
    running = {"on": True}
    signal.signal(signal.SIGTERM, lambda *_: running.update(on=False))
    if sys.platform == "win32":
        record_windows(out, stop, interval, running)
    else:
        record_posix(out, stop, interval, running)


def record_windows(out, stop, interval, running):
    script = out / "processes.ps1"
    script.write_text(WINDOWS_PROCESS_SCRIPT, encoding="utf-8-sig")
    counters = subprocess.Popen(["typeperf", *WINDOWS_COUNTERS, "-si", str(int(interval)), "-f", "CSV",
                                 "-o", str(out / "counters.csv"), "-y"],
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    pids = f"{os.getpid()},{counters.pid}"
    procs = subprocess.Popen(["powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                              "-File", str(script), str(interval), str(out / "processes.jsonl"), str(stop), pids],
                             stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        while running["on"] and not stop.exists() and procs.poll() is None:
            time.sleep(1)
    finally:
        stop.touch()
        for p in (procs, counters):
            try:
                p.wait(timeout=interval + 10)
            except subprocess.TimeoutExpired:
                p.terminate()


def posix_processes():
    out = subprocess.run(["ps", "-A", "-o", "pid=,pcpu=,rss=,command="], capture_output=True, text=True).stdout
    for line in out.splitlines():
        parts = line.split(None, 3)
        if len(parts) == 4:
            yield int(parts[0]), float(parts[1]), int(parts[2]) // 1024, parts[3]


def record_posix(out, stop, interval, running):
    """macOS（参考）。ps の %CPU は1コア＝100% なので、論理 CPU 数で割ってマシン全体の割合にする"""
    logical = os.cpu_count() or 1
    me = os.getpid()
    with open(out / "counters.csv", "w", newline="", encoding="utf-8") as cf, \
            open(out / "processes.jsonl", "a", encoding="utf-8") as pf:
        writer = csv.writer(cf)
        writer.writerow(["t", "cpuSpeedLimit", "freeMB", "load1"])
        while running["on"] and not stop.exists():
            now = time.time()
            sums = {"game": 0.0, "gradle": 0.0, "monitor": 0.0, "others": 0.0}
            top = []
            for pid, pcpu, mb, command in posix_processes():
                pct = pcpu / logical
                kind = ("game" if "slabee.b4=true" in command else
                        "gradle" if re.search(r"GradleDaemon|GradleWrapperMain|gradle-launcher", command) else
                        "monitor" if pid == me or command.startswith("ps ") else "others")
                sums[kind] += pct
                if pct >= 0.5:
                    top.append({"name": Path(command.split()[0]).name, "pid": pid, "kind": kind,
                                "cpu": round(pct, 2), "mb": mb})
            top.sort(key=lambda r: -r["cpu"])
            pf.write(json.dumps({"t": round(now, 3), **{k: round(v, 2) for k, v in sums.items()},
                                 "top": top[:8]}, ensure_ascii=False) + "\n")
            pf.flush()
            therm = subprocess.run(["pmset", "-g", "therm"], capture_output=True, text=True).stdout
            limit = re.search(r"CPU_Speed_Limit\s*=\s*(\d+)", therm)
            vm = subprocess.run(["vm_stat"], capture_output=True, text=True).stdout
            page = re.search(r"page size of (\d+)", vm)
            free = re.search(r"Pages free:\s+(\d+)", vm)
            load = os.getloadavg()[0] if hasattr(os, "getloadavg") else ""
            writer.writerow([round(now, 3), limit.group(1) if limit else "",
                             int(free.group(1)) * int(page.group(1)) // 2**20 if free and page else "", load])
            cf.flush()
            time.sleep(max(0.0, interval - (time.time() - now)))


# ---------------------------------------------------------------- 集計

def read_processes(mon):
    rows = []
    path = mon / "processes.jsonl"
    if path.exists():
        for line in path.read_text(encoding="utf-8-sig").splitlines():
            try:
                rows.append(json.loads(line))
            except ValueError:
                pass
    return rows


def number(text):
    try:
        return float(text)
    except (TypeError, ValueError):
        return None


def read_counters(mon):
    """[{t, perf, limit, freq, util, availMB, disk, tempC, passive, throttle, cpuSpeedLimit}]"""
    path = mon / "counters.csv"
    if not path.exists():
        return []
    rows = list(csv.reader(path.read_text(encoding="utf-8-sig", errors="replace").splitlines()))
    if not rows:
        return []
    head, body = rows[0], rows[1:]
    out = []
    if head and head[0] == "t":  # macOS
        for r in body:
            out.append({"t": number(r[0]), "cpuSpeedLimit": number(r[1]), "availMB": number(r[2])})
        return out
    def cols(pattern):
        return [i for i, h in enumerate(head) if re.search(pattern, h)]
    pick = {"perf": cols(r"% Processor Performance$"), "limit": cols(r"% Performance Limit$"),
            "freq": cols(r"Processor Frequency$"), "util": cols(r"% Processor Utility$"),
            "availMB": cols(r"Available MBytes$"), "disk": cols(r"% Disk Time$"),
            "tempK": cols(r"Thermal Zone.*\\Temperature$"), "passive": cols(r"% Passive Limit$"),
            "throttle": cols(r"Throttle Reasons$")}
    for r in body:
        if not r or len(r) < len(head):
            continue
        try:
            # typeperf の時刻はローカル時刻（MM/DD/YYYY HH:MM:SS.fff）
            t = datetime.strptime(r[0], "%m/%d/%Y %H:%M:%S.%f").timestamp()
        except ValueError:
            continue
        row = {"t": t}
        for key, idx in pick.items():
            values = [v for v in (number(r[i]) for i in idx) if v is not None]
            if not values:
                row[key] = None
            elif key in ("limit", "passive"):
                row[key] = min(values)
            elif key in ("tempK", "throttle"):
                row[key] = max(values)
            else:
                row[key] = values[0]
        row["tempC"] = None if row.get("tempK") is None else round(row["tempK"] - 273.15, 1)
        out.append(row)
    return out


LOG_TIME = re.compile(r"^\[(\d\d):(\d\d):(\d\d)\]")


def windows_from_log(log_path, start_epoch):
    """latest.log から [(fixture, 開始epoch, 終了epoch)]。ログの時刻は時分秒だけなので、試行の開始日時から日付を補う"""
    if not log_path.exists():
        return []
    base = datetime.fromtimestamp(start_epoch)
    day = base.replace(hour=0, minute=0, second=0, microsecond=0)
    last = None
    opened = {}
    result = []
    for line in log_path.read_text(encoding="utf-8", errors="replace").splitlines():
        m = LOG_TIME.match(line)
        if not m:
            continue
        t = day + timedelta(hours=int(m.group(1)), minutes=int(m.group(2)), seconds=int(m.group(3)))
        if t < base - timedelta(minutes=5):
            t += timedelta(days=1)  # 日付をまたいだ
        if last and t < last - timedelta(hours=1):
            day += timedelta(days=1)
            t += timedelta(days=1)
        last = t
        if (s := re.search(r"Measuring fixture (\S+)", line)):
            opened[s.group(1)] = t.timestamp()
        elif (s := re.search(r"Measured (\S+?):", line)) and s.group(1) in opened:
            result.append((s.group(1), opened.pop(s.group(1)), t.timestamp()))
        elif (s := re.search(r"Save/reload (\S+?):", line)):
            result.append((s.group(1), t.timestamp() - 1, t.timestamp()))
    return result


def trial_spans(run_dir):
    """events.jsonl（b4_run.py が書く）から {(scenario, trial): (開始, 終了)}"""
    spans = {}
    path = Path(run_dir, "events.jsonl")
    if not path.exists():
        return spans
    for line in path.read_text(encoding="utf-8").splitlines():
        try:
            e = json.loads(line)
        except ValueError:
            continue
        key = (e.get("scenario"), e.get("trial"))
        if e.get("event") == "trial-start":
            spans[key] = [e["t"], None]
        elif e.get("event") == "trial-end" and key in spans:
            spans[key][1] = e["t"]
    return {k: tuple(v) for k, v in spans.items()}


def window_stats(samples, counters, start, end, interval):
    inside = [s for s in samples if start <= s["t"] <= end + interval]
    cinside = [c for c in counters if start <= c["t"] <= end + interval]
    others = [s["others"] for s in inside]
    busy = sum(1 for v in others if v >= BUSY_PCT)
    tops = {}
    for s in inside:
        for p in s.get("top", []):
            if p.get("kind") == "others":
                tops[p["name"]] = tops.get(p["name"], 0.0) + p["cpu"] * interval
    def vals(key):
        return [c[key] for c in cinside if c.get(key) is not None]
    st = {
        "samples": len(inside),
        "othersMeanPct": round(sum(others) / len(others), 2) if others else None,
        "othersMaxPct": max(others) if others else None,
        "busySeconds": busy * interval,
        "gameMeanPct": round(sum(s["game"] for s in inside) / len(inside), 2) if inside else None,
        "topOthers": [f"{n} {round(v / max(interval, end - start, len(inside) * interval), 1)}%" for n, v in
                      sorted(tops.items(), key=lambda kv: -kv[1])[:3]],
        "perfMin": min(vals("perf"), default=None), "perfMean": round(sum(vals("perf")) / len(vals("perf")), 1) if vals("perf") else None,
        "limitMin": min(vals("limit"), default=None), "passiveMin": min(vals("passive"), default=None),
        "throttleMax": max(vals("throttle"), default=None), "tempMaxC": max(vals("tempC"), default=None),
        "availMinMB": min(vals("availMB"), default=None), "cpuSpeedLimitMin": min(vals("cpuSpeedLimit"), default=None),
    }
    flags = []
    if not inside:
        flags.append("記録なし")
    elif busy * interval > BUSY_SHARE * (end - start) or (st["othersMaxPct"] or 0) >= HEAVY_PCT:
        flags.append("要確認")
    if any(v is not None and v < 100 for v in (st["limitMin"], st["passiveMin"], st["cpuSpeedLimitMin"])) \
            or (st["throttleMax"] or 0) > 0:
        flags.append("制限あり")
    if st["availMinMB"] is not None and st["availMinMB"] < LOW_MEMORY_MB:
        flags.append("メモリ不足")
    st["flags"] = flags
    return st


def summarize(run_dir):
    run_dir = Path(run_dir)
    mon = run_dir / "monitor"
    samples = read_processes(mon)
    counters = read_counters(mon)
    info = {}
    if (mon / "monitor-info.json").exists():
        info = json.loads((mon / "monitor-info.json").read_text(encoding="utf-8"))
    interval = info.get("interval", 5)
    spans = trial_spans(run_dir)
    windows = []
    for (scenario, trial), (start, end) in sorted(spans.items(), key=lambda kv: kv[1][0]):
        log = run_dir / str(scenario) / f"trial-{trial}" / "latest.log"
        found = windows_from_log(log, start)
        if not found and end:
            found = [("(試行全体)", start, end)]
        for fixture, ws, we in found:
            st = window_stats(samples, counters, ws, we, interval)
            windows.append({"scenario": scenario, "trial": trial, "fixture": fixture,
                            "start": datetime.fromtimestamp(ws).strftime("%Y-%m-%d %H:%M:%S"),
                            "seconds": round(we - ws), **st})
    # 測定の外も含めた、ほかの処理が重かった時間帯（連続するサンプルをまとめる）
    episodes = []
    for s in samples:
        if s["others"] < BUSY_PCT:
            continue
        top = next((p["name"] for p in s.get("top", []) if p.get("kind") == "others"), "?")
        if episodes and s["t"] - episodes[-1]["end"] <= interval * 2.5:
            e = episodes[-1]
            e["end"] = s["t"]
            e["max"] = max(e["max"], s["others"])
            e["names"][top] = e["names"].get(top, 0) + 1
        else:
            episodes.append({"start": s["t"], "end": s["t"], "max": s["others"], "names": {top: 1}})
    ep_out = [{"start": datetime.fromtimestamp(e["start"]).strftime("%Y-%m-%d %H:%M:%S"),
               "seconds": round(e["end"] - e["start"] + interval),
               "othersMaxPct": e["max"],
               "mostly": max(e["names"], key=e["names"].get)} for e in episodes]
    doc = {"info": info, "rule": {"busyPct": BUSY_PCT, "heavyPct": HEAVY_PCT, "busyShare": BUSY_SHARE,
                                  "lowMemoryMB": LOW_MEMORY_MB},
           "samples": len(samples), "counterRows": len(counters), "windows": windows, "busyEpisodes": ep_out}
    (run_dir / "monitor.json").write_text(json.dumps(doc, ensure_ascii=False, indent=1), encoding="utf-8")
    md = render(doc)
    (run_dir / "monitor.md").write_text(md, encoding="utf-8")
    return doc


def fmt(v, suffix=""):
    return "-" if v is None else f"{v:g}{suffix}"


def render(doc):
    lines = ["# 測定中のマシンの状態", "",
             f"- サンプル {doc['samples']} 個（{doc['info'].get('interval', '?')} 秒おき）、カウンタ {doc['counterRows']} 行",
             f"- 判定：ほかのプロセスの CPU（マシン全体を 100%）が {BUSY_PCT:g}% 以上の時間が窓の {BUSY_SHARE:.0%} を超える、"
             f"または最大 {HEAVY_PCT:g}% 以上 →「要確認」。性能の制限が 100 未満 →「制限あり」。空きメモリ {LOW_MEMORY_MB} MB 未満 →「メモリ不足」",
             ""]
    flagged = [w for w in doc["windows"] if w["flags"]]
    lines.append(f"- 測定の窓 {len(doc['windows'])} 個のうち、注意のある窓 {len(flagged)} 個")
    lines.append("")
    lines.append("## 測定の窓ごと")
    lines.append("")
    lines.append("| 場面 | 試行 | fixture | 開始 | 秒 | ほか 平均/最大 | 重い秒 | 上位 | CPU速さ 平均/最小 | 制限 最小 | 温度 最大 | 空きメモリ 最小 | 判定 |")
    lines.append("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |")
    for w in doc["windows"]:
        limit = min((v for v in (w["limitMin"], w["passiveMin"], w["cpuSpeedLimitMin"]) if v is not None), default=None)
        lines.append(f"| {w['scenario']} | {w['trial']} | {w['fixture']} | {w['start'][5:]} | {w['seconds']} | "
                     f"{fmt(w['othersMeanPct'], '%')} / {fmt(w['othersMaxPct'], '%')} | {w['busySeconds']:g} | "
                     f"{'、'.join(w['topOthers']) or '-'} | {fmt(w['perfMean'], '%')} / {fmt(w['perfMin'], '%')} | {fmt(limit)} | "
                     f"{fmt(w['tempMaxC'], '℃')} | {fmt(w['availMinMB'], ' MB')} | {'、'.join(w['flags']) or 'なし'} |")
    lines.append("")
    lines.append("## ほかの処理が重かった時間帯（測定の外も含む）")
    lines.append("")
    if not doc["busyEpisodes"]:
        lines.append("なし")
    else:
        lines.append("| 開始 | 秒 | 最大 | 主なプロセス |")
        lines.append("| --- | --- | --- | --- |")
        for e in doc["busyEpisodes"]:
            lines.append(f"| {e['start']} | {e['seconds']} | {e['othersMaxPct']:g}% | {e['mostly']} |")
    lines.append("")
    lines.append("CPU速さは % Processor Performance（定格に対する実際の速さ。ターボで 100% を超える）。温度は ACPI の温度ゾーンで、"
                 "CPU のコアの温度ではない。macOS では CPU速さと温度は記録せず、制限に pmset の CPU_Speed_Limit を使う。")
    return "\n".join(lines) + "\n"


def main(argv):
    if len(argv) >= 2 and argv[0] == "record":
        interval = float(argv[argv.index("--interval") + 1]) if "--interval" in argv else 5.0
        record(argv[1], interval)
        return 0
    if len(argv) >= 2 and argv[0] == "summarize":
        doc = summarize(argv[1])
        print(f"monitor: {len(doc['windows'])} windows, {sum(1 for w in doc['windows'] if w['flags'])} flagged")
        return 0
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
