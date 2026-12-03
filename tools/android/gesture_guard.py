#!/usr/bin/env python3
"""Start/stop the optional navigation guard on an explicitly selected rooted device."""
import argparse
from pathlib import Path
import re
import shlex
import subprocess
import time

PACKAGE = "com.dps.droidpadmacos"
PROCESS = "DroidPadGestureGuard"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="ADB serial from adb devices")
    parser.add_argument("--stop", action="store_true", help="Stop the helper and restore navigation")
    parser.add_argument("--helper-dex", type=Path, help="Use a locally built helper DEX without reinstalling DroidPad")
    args = parser.parse_args()
    if args.helper_dex and not args.helper_dex.is_file():
        parser.error("--helper-dex must name an existing local DEX file")
    adb = ["adb", "-s", args.serial]

    def shell(*command):
        return subprocess.run(adb + ["shell", *command], check=True, capture_output=True, text=True, timeout=20).stdout.strip()

    def root(command):
        return shell("su", "0", "sh", "-c", shlex.quote(command))

    if "uid=0(" not in root("id"):
        raise SystemExit("This optional helper requires a rooted/debug device with su 0 support.")
    stopped = root("pidof " + PROCESS + " || true")
    for pid in stopped.split():
        if not pid.isdecimal():
            raise SystemExit("Unexpected helper process ID")
        root("kill " + pid)
    if args.stop:
        print("Gesture guard stopped; its system navigation restrictions are released.")
        print("Disable gesture protection in the app to prevent automatic reactivation.")
        return

    package = shell("cmd", "package", "list", "packages", "-U", PACKAGE)
    match = re.search(r"^package:" + re.escape(PACKAGE) + r" uid:(\d+)$", package, re.MULTILINE)
    if not match:
        raise SystemExit("Install DroidPad before starting the helper.")
    uid = match.group(1)
    directory = "/data/user/" + str(int(uid) // 100000) + "/" + PACKAGE + "/files/gesture-guard"
    prepare = "mkdir -p " + shlex.quote(directory) + " && touch " + shlex.quote(directory + "/singleton")
    root("su " + uid + " sh -c " + shlex.quote(prepare))
    paths = shell("pm", "path", PACKAGE).splitlines()
    apk = next((path.removeprefix("package:") for path in paths if path.endswith("/base.apk")), None)
    if not apk:
        raise SystemExit("Installed base APK not found")
    classpath = apk
    if args.helper_dex:
        classpath = "/data/local/tmp/droidpad-gesture-guard.dex"
        subprocess.run(adb + ["push", str(args.helper_dex), classpath], check=True, capture_output=True, timeout=20)
    command = (
        "CLASSPATH=" + shlex.quote(classpath) + " nohup app_process /system/bin --nice-name=" + PROCESS
        + " " + PACKAGE + ".system.GestureGuardServer " + uid
        + " >/data/local/tmp/droidpad-gesture-guard.log 2>&1 </dev/null &"
    )
    root(command)
    for _ in range(20):
        log = root("cat /data/local/tmp/droidpad-gesture-guard.log")
        if "READY uid=" + uid in log:
            break
        if "Exception" in log or "Error" in log:
            raise SystemExit("Helper could not start:\n" + log)
        time.sleep(0.1)
    else:
        raise SystemExit("Helper did not become ready; inspect /data/local/tmp/droidpad-gesture-guard.log")
    print("Helper started. Open the touch surface; either volume key restores the menu and system gestures.")
    print("Rooted Android 8–10 can also activate from the app. Use --stop to remove the running helper.")


if __name__ == "__main__":
    main()
