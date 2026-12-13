#!/usr/bin/env python3
"""B4 の重さの測定を、決まった手順で繰り返す（手順書：docs/perf/b4-procedure.md）。Windows と macOS の両方で動く。

  python tools/b4_run.py <出力フォルダ> [試行回数=5] [場面="idle render save bubble fire random burst sponge falling"] [--repo <測るチェックアウト>]

--repo を付けると、別の作業フォルダ（例：基準のコミット 45d9a4f9 を git worktree で取り出したもの）の
gradlew runB4 を、このスクリプトと記録・集計の道具で測る。付けなければ、このスクリプトがあるチェックアウトを測る。

1試行ごとに新しい JVM で gradlew runB4 を起動する。場面は試行の中で交互に回し、
時間による変化（温度・バックグラウンドの処理）が特定の場面に偏らないようにする。
測定の間はスリープと画面の消灯を止める（Windows は SetThreadExecutionState、macOS は caffeinate -dims）。
Purin で purin-busy があれば、測定の間「作業中」のリースを保ち、週次再起動や自動スリープを延期させる。
測定の間、tools/b4_monitor.py でマシンの状態を記録し、最後に monitor.md にまとめる。
秒数を短くして試すとき：SLABEE_B4_WARMUP_SEC / SLABEE_B4_SETTLE_SEC / SLABEE_B4_MEASURE_SEC を渡す。
"""
import json
import os
import platform
import shutil
import subprocess
import sys
import time
from datetime import datetime, timezone
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent  # main() で --repo があれば差し替える
WINDOWS = sys.platform == "win32"
MAC = sys.platform == "darwin"
PROCEDURE = "docs/perf/b4-procedure.md v4"


def run(cmd, **kw):
    try:
        return subprocess.run(cmd, capture_output=True, text=True, errors="replace", timeout=120, **kw).stdout.strip()
    except (OSError, subprocess.SubprocessError):
        return ""


def powershell(script):
    return run(["powershell", "-NoProfile", "-NonInteractive", "-Command", script])


def utc_now():
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def keep_awake():
    """測定の間、スリープと画面の消灯を止める。戻り値は終わったときに呼ぶ関数"""
    if WINDOWS:
        import ctypes
        ES_CONTINUOUS, ES_SYSTEM_REQUIRED, ES_DISPLAY_REQUIRED = 0x80000000, 0x00000001, 0x00000002
        ctypes.windll.kernel32.SetThreadExecutionState(ES_CONTINUOUS | ES_SYSTEM_REQUIRED | ES_DISPLAY_REQUIRED)
        return lambda: ctypes.windll.kernel32.SetThreadExecutionState(ES_CONTINUOUS)
    if MAC and shutil.which("caffeinate"):
        p = subprocess.Popen(["caffeinate", "-dims", "-w", str(os.getpid())])
        return p.terminate
    return lambda: None


def purin_busy():
    """Purin の作業リース（purin-busy）があれば使う。戻り値は (リースの名前 or None, 片付ける関数)"""
    if not WINDOWS:
        return None, lambda: None
    tool = shutil.which("purin-busy.cmd") or shutil.which("purin-busy")
    if not tool:
        return None, lambda: None
    name = f"slabee-b4-{os.getpid()}"
    p = subprocess.Popen([tool, "--name", name, "--for", "24h", "--hold", "--reason", "Slabee B4 measurement"],
                         stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def done():
        run([tool, "--name", name, "--done"])
        try:
            p.wait(timeout=30)
        except subprocess.TimeoutExpired:
            p.terminate()
    return name, done


def notify(title, message):
    try:
        if WINDOWS:
            script = (
                "[Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime] > $null;"
                "$x = [Windows.UI.Notifications.ToastNotificationManager]::GetTemplateContent([Windows.UI.Notifications.ToastTemplateType]::ToastText02);"
                "$t = $x.GetElementsByTagName('text');"
                f"$t.Item(0).AppendChild($x.CreateTextNode('{title}')) > $null;"
                f"$t.Item(1).AppendChild($x.CreateTextNode('{message}')) > $null;"
                "[Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier('Slabee B4').Show([Windows.UI.Notifications.ToastNotification]::new($x))")
            powershell(script)
        elif MAC:
            run(["osascript", "-e", f'display notification "{message}" with title "{title}"'])
    except Exception:
        pass


def git(*args):
    return run(["git", *args], cwd=ROOT)


def git_at(where, *args):
    return run(["git", *args], cwd=where)


def machine_lines():
    if WINDOWS:
        return [powershell(
            "$c = Get-CimInstance Win32_Processor | Select-Object -First 1;"
            "$o = Get-CimInstance Win32_OperatingSystem; $s = Get-CimInstance Win32_ComputerSystem;"
            "$g = Get-CimInstance Win32_VideoController | Where-Object { $_.Name -notmatch 'Basic|Remote|Virtual' };"
            "'cpu: ' + $c.Name.Trim() + ' (' + $c.NumberOfCores + ' cores, ' + $c.NumberOfLogicalProcessors + ' threads, base ' + $c.MaxClockSpeed + ' MHz)';"
            "'memory: ' + [math]::Round($s.TotalPhysicalMemory / 1GB, 1) + ' GB';"
            "'os: ' + $o.Caption + ' ' + $o.Version + ' build ' + $o.BuildNumber;"
            "foreach ($x in $g) { 'gpu: ' + $x.Name + ' driver ' + $x.DriverVersion + ' ' + $x.CurrentHorizontalResolution + 'x' + $x.CurrentVerticalResolution + ' ' + $x.CurrentRefreshRate + 'Hz' }"
            "'host: ' + $env:COMPUTERNAME")]
    if MAC:
        return [run(["sysctl", "-n", "hw.model", "machdep.cpu.brand_string", "hw.ncpu", "hw.memsize"]), run(["sw_vers"])]
    return [platform.platform()]


def power_lines():
    if WINDOWS:
        lines = [run(["powercfg", "/getactivescheme"])]
        mode = shutil.which("purin-mode.cmd") or shutil.which("purin-mode")
        if mode:
            try:
                status = subprocess.run([mode, "status"], capture_output=True, timeout=60).stdout.decode("utf-8", "replace")
            except (OSError, subprocess.SubprocessError):
                status = ""
            lines.append("purin-mode: " + " / ".join(l.strip() for l in status.splitlines() if l.strip()))
        lines.append(powershell("$b = Get-CimInstance Win32_Battery; if ($b) { 'battery: ' + $b.BatteryStatus } else { 'battery: none (AC)' }"))
        return lines
    if MAC:
        pm = run(["pmset", "-g"])
        return [l for l in pm.splitlines() if any(k in l for k in ("lowpowermode", "powermode", "sleep", "displaysleep"))] + [run(["pmset", "-g", "batt"])]
    return []


def record_environment(out, trials, scenarios, lease):
    lines = [
        f"startedAt: {utc_now()}",
        f"procedure: {PROCEDURE}",
        f"runner: tools/b4_run.py ({platform.system()}) from {git_at(TOOLS, 'rev-parse', '--short', 'HEAD')}",
        f"measuredCheckout: {ROOT}",
        f"slabeeCommit: {git('rev-parse', 'HEAD')}",
        f"slabeeBranch: {git('rev-parse', '--abbrev-ref', 'HEAD')}",
        f"workingTreeDirty: {'yes' if git('status', '--porcelain', '--untracked-files=no') else 'no'}",
        f"trials: {trials}",
        f"scenarios: {' '.join(scenarios)}",
        f"warmupSec: {os.environ.get('SLABEE_B4_WARMUP_SEC', '600')}",
        f"settleSec: {os.environ.get('SLABEE_B4_SETTLE_SEC', '30')}",
        f"measureSec: {os.environ.get('SLABEE_B4_MEASURE_SEC', 'default (idle 300, render/bubble/fire/random/burst/sponge/falling 180, save n/a)')}",
        f"keepAwake: {'SetThreadExecutionState(system+display)' if WINDOWS else 'caffeinate -dims' if MAC else 'none'}",
        f"purinLease: {lease or 'none'}",
        "--- machine", *machine_lines(),
        "--- power", *power_lines(),
        "--- java", java_version(),
        "--- gradle.properties",
        *[l for l in (ROOT / "gradle.properties").read_text(encoding="utf-8").splitlines()
          if l.split("=")[0].strip() in ("minecraft_version", "yarn_mappings", "loader_version", "fabric_version", "mod_version")],
    ]
    (out / "environment.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")


def java_version():
    try:
        return subprocess.run(["java", "-version"], capture_output=True, text=True, errors="replace").stderr.strip()
    except OSError:
        return "java not found"


def append(path, text):
    with open(path, "a", encoding="utf-8") as f:
        f.write(text + "\n")


def event(out, **fields):
    append(out / "events.jsonl", json.dumps({"t": round(time.time(), 3), **fields}))


def progress(out, text):
    line = f"{datetime.now():%H:%M:%S} {text}"
    print(line, flush=True)
    append(out / "progress.txt", line)


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        print(__doc__)
        return 2
    global ROOT
    if "--repo" in argv:
        i = argv.index("--repo")
        ROOT = Path(argv[i + 1]).resolve()
        argv = argv[:i] + argv[i + 2:]
    out = Path(argv[0]).expanduser()
    trials = int(argv[1]) if len(argv) > 1 else 5
    scenarios = (argv[2] if len(argv) > 2 else "idle render save bubble fire random burst sponge falling").split()
    out.mkdir(parents=True, exist_ok=True)
    out = out.resolve()
    if (out / "environment.txt").exists():
        print(f"Existing run: {out}; choose a fresh output directory", file=sys.stderr)
        return 1
    os.chdir(ROOT)
    env = dict(os.environ, PYTHONUTF8="1", PYTHONIOENCODING="utf-8")
    gradlew = [str(ROOT / "gradlew.bat")] if WINDOWS else ["./gradlew"]

    release_awake = keep_awake()
    lease, release_lease = purin_busy()
    monitor = None
    failures = 0
    try:
        record_environment(out, trials, scenarios, lease)
        if subprocess.call([*gradlew, "compileDevclientJava", "--console=plain", "-q"], env=env) != 0:
            append(out / "environment.txt", "compile failed")
            return 1
        monitor = subprocess.Popen([sys.executable, str(TOOLS / "b4_monitor.py"), "record", str(out)],
                                   env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        event(out, event="run-start", scenarios=scenarios, trials=trials)
        for trial in range(1, trials + 1):
            for scenario in scenarios:
                d = out / scenario / f"trial-{trial}"
                d.mkdir(parents=True, exist_ok=True)
                shutil.rmtree(ROOT / "build" / "b4run" / "b4", ignore_errors=True)
                (ROOT / "build" / "b4run" / "recording.jfr").unlink(missing_ok=True)
                progress(out, f"{scenario} trial {trial}")
                event(out, event="trial-start", scenario=scenario, trial=trial)
                with open(d / "console.log", "w", encoding="utf-8", errors="replace") as log:
                    status = subprocess.call([*gradlew, "runB4", "--console=plain"], stdout=log, stderr=subprocess.STDOUT,
                                             env=dict(env, SLABEE_B4_SCENARIO=scenario, SLABEE_B4_TRIAL=str(trial)))
                event(out, event="trial-end", scenario=scenario, trial=trial, status=status)
                b4 = ROOT / "build" / "b4run"
                for src, dst, move in ((b4 / "b4" / "result.json", d / "result.json", False),
                                       (b4 / "recording.jfr", d / "recording.jfr", True),
                                       (b4 / "logs" / "latest.log", d / "latest.log", False)):
                    if src.exists():
                        (shutil.move if move else shutil.copy2)(str(src), str(dst))
                if status != 0 or not (d / "result.json").exists():
                    failures += 1
                    progress(out, f"  failed (exit {status})")
        event(out, event="run-end")
    finally:
        if monitor:
            (out / "monitor").mkdir(exist_ok=True)
            (out / "monitor" / "stop").touch()
            try:
                monitor.wait(timeout=60)
            except subprocess.TimeoutExpired:
                monitor.terminate()
        release_lease()
        release_awake()

    append(out / "environment.txt", f"finishedAt: {utc_now()}")
    with open(out / "summary.log", "w", encoding="utf-8") as log:
        if subprocess.call([sys.executable, str(TOOLS / "b4_monitor.py"), "summarize", str(out)],
                           stdout=log, stderr=subprocess.STDOUT, env=env) != 0:
            failures += 1
        if subprocess.call([sys.executable, str(TOOLS / "b4_report.py"), "summarize", str(out)],
                           stdout=log, stderr=subprocess.STDOUT, env=env) != 0:
            failures += 1
    append(out / "environment.txt", f"failures: {failures}")
    progress(out, f"done ({failures} failures)")
    notify("Slabee B4 の測定が終わりました", f"失敗 {failures} 件")
    return failures


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
