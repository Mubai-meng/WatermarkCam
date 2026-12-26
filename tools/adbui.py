#!/usr/bin/env python
"""ADB UI 自动化小工具（设备：Windows + adb）。

用法（作为模块 import，或直接命令行）：
  python tools/adbui.py shot <out.png>            截图保存
  python tools/adbui.py dump                      打印当前界面控件树（文本/描述/id/bounds）
  python tools/adbui.py tap-text "文本"            按文字点击（模糊匹配可加 --contains）
  python tools/adbui.py tap-id "id后缀"            按 resource-id 点击
  python tools/adbui.py tap-desc "描述"            按 content-desc 点击
  python tools/adbui.py swipe x1 y1 x2 y2 [ms]     滑动
  python tools/adbui.py key back|home|enter        按键

输出目录一律落在本仓库 ref/device_probe 下（由调用方传绝对路径）。
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


def adb(*args, timeout=40, binary=False):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    if binary:
        return r.stdout
    return r.stdout.decode("utf-8", "replace")


def screencap(path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    data = adb("exec-out", "screencap", "-p", binary=True)
    if len(data) < 1000:
        raise RuntimeError("screencap empty: %r" % data[:200])
    with open(path, "wb") as f:
        f.write(data)
    return path


def dump_xml(retries=5):
    last = ""
    for _ in range(retries):
        out = adb("shell", "uiautomator", "dump", "/sdcard/_ui.xml", timeout=30)
        if "dumped to" in out:
            xml = adb("exec-out", "cat", "/sdcard/_ui.xml", timeout=30)
            if xml.strip().startswith("<?xml"):
                return xml
        last = out
        time.sleep(0.8)
    raise RuntimeError("uiautomator dump failed: " + last[:200])


def parse(xml):
    nodes = []
    try:
        root = ET.fromstring(xml)
    except Exception:
        return nodes
    for n in root.iter("node"):
        a = n.attrib
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", a.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        nodes.append({
            "text": a.get("text", ""),
            "desc": a.get("content-desc", ""),
            "rid": a.get("resource-id", ""),
            "cls": a.get("class", ""),
            "clickable": a.get("clickable") == "true",
            "enabled": a.get("enabled") == "true",
            "checked": a.get("checked") == "true",
            "selected": a.get("selected") == "true",
            "scrollable": a.get("scrollable") == "true",
            "package": a.get("package", ""),
            "x1": x1, "y1": y1, "x2": x2, "y2": y2,
            "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
            "w": x2 - x1, "h": y2 - y1,
        })
    return nodes


def nodes():
    return parse(dump_xml())


def fmt(n):
    return "%s%s%s %s [%d,%d][%d,%d]" % (
        ("t=%r " % n["text"]) if n["text"] else "",
        ("d=%r " % n["desc"]) if n["desc"] else "",
        ("id=%s " % n["rid"].split("/")[-1]) if n["rid"] else "",
        n["cls"].split(".")[-1],
        n["x1"], n["y1"], n["x2"], n["y2"],
    )


def tap(x, y):
    adb("shell", "input", "tap", str(int(x)), str(int(y)))


def swipe(x1, y1, x2, y2, ms=300):
    adb("shell", "input", "swipe", str(int(x1)), str(int(y1)), str(int(x2)), str(int(y2)), str(int(ms)))


def find(ns, text=None, desc=None, rid=None, contains=False, clickable_only=False):
    out = []
    for n in ns:
        if clickable_only and not n["clickable"]:
            continue
        if text is not None:
            if contains:
                if text not in (n["text"] or ""):
                    continue
            elif (n["text"] or "") != text:
                continue
        if desc is not None:
            if contains:
                if desc not in (n["desc"] or ""):
                    continue
            elif (n["desc"] or "") != desc:
                continue
        if rid is not None and not n["rid"].endswith(rid):
            continue
        out.append(n)
    return out


def wait_for_text(text, timeout=12.0, contains=False, interval=0.7):
    end = time.time() + timeout
    while time.time() < end:
        try:
            ns = nodes()
        except Exception:
            time.sleep(interval)
            continue
        hits = find(ns, text=text, contains=contains)
        if hits:
            return hits[0], ns
        time.sleep(interval)
    return None, []


def launch(pkg, activity=None):
    if activity:
        adb("shell", "am", "start", "-n", "%s/%s" % (pkg, activity))
    else:
        adb("shell", "monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1")


def _main(argv):
    if len(argv) < 2:
        print(__doc__)
        return
    cmd = argv[1]
    if cmd == "shot":
        print(screencap(argv[2]))
    elif cmd == "dump":
        ns = nodes()
        for n in ns:
            if n["text"] or n["desc"] or n["clickable"]:
                print(fmt(n))
    elif cmd == "tap-text":
        contains = "--contains" in argv
        target = [a for a in argv[2:] if not a.startswith("--")][0]
        ns = nodes()
        hits = find(ns, text=target, contains=contains) or find(ns, desc=target, contains=contains)
        if not hits:
            print("NOT FOUND:", target)
            sys.exit(2)
        h = hits[0]
        tap(h["cx"], h["cy"])
        print("tapped", fmt(h))
    elif cmd == "tap-id":
        target = argv[2]
        ns = nodes()
        hits = find(ns, rid=target)
        if not hits:
            print("NOT FOUND id:", target)
            sys.exit(2)
        h = hits[0]
        tap(h["cx"], h["cy"])
        print("tapped", fmt(h))
    elif cmd == "tap-desc":
        target = argv[2]
        ns = nodes()
        hits = find(ns, desc=target, contains=True)
        if not hits:
            print("NOT FOUND desc:", target)
            sys.exit(2)
        h = hits[0]
        tap(h["cx"], h["cy"])
        print("tapped", fmt(h))
    elif cmd == "swipe":
        swipe(*map(int, argv[2:6]), *( [int(argv[6])] if len(argv) > 6 else [] ))
    elif cmd == "key":
        adb("shell", "input", "keyevent", {"back": "KEYCODE_BACK", "home": "KEYCODE_HOME", "enter": "KEYCODE_ENTER"}[argv[2]])
    else:
        print("unknown:", cmd)


if __name__ == "__main__":
    _main(sys.argv)
