#!/usr/bin/env python3
"""Static check for visual-only 1.1.5 changes, separate from wire protocol tests."""
from pathlib import Path
import xml.etree.ElementTree as ET
ROOT=Path(__file__).resolve().parents[2]
D=ROOT/"android/app/src/main/res/drawable"
S=(ROOT/"android/app/src/main/java/com/quantstrato/quantumlink/MainActivity.java").read_text()
GRADLE=(ROOT/"android/app/build.gradle").read_text()
MANIFEST=ET.parse(ROOT/"android/app/src/main/AndroidManifest.xml").getroot()
A="{http://schemas.android.com/apk/res/android}"
def paths(name):
    v=ET.parse(D/(name+".xml")).getroot()
    assert v.tag=="vector"
    return [p.attrib[A+"pathData"] for p in v.findall("path")]
def check(test,info):
    assert test,info
    print("PASS",info)
check("setIcon(R.drawable.ic_round_watch)" in S and "setIcon(R.drawable.ic_settings_gear)" in S,"distinct circular device and gear dock resources")
check("ic_menu_manage" not in S and "ic_menu_preferences" not in S,"old duplicate Android icons removed")
check(any("a7.85,7.85" in p for p in paths("ic_round_watch")),"device icon round face")
check(any("a3.9,3.9" in p for p in paths("ic_settings_gear")),"gear icon distinct central circle")
check(any("a18,18" in p for p in paths("ic_quantumlink")) and not any("M75,35h16a5" in p for p in paths("ic_quantumlink")),"launcher round watch replaces old rectangular face")
app=MANIFEST.find("application")
check(app.attrib[A+"icon"]==app.attrib[A+"roundIcon"]=="@drawable/ic_quantumlink","manifest regular and round launcher both use new vector")
check("githubProject.setIconResource(R.drawable.ic_github)" in S and "githubProject.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START)" in S and paths("ic_github"),"GitHub button icon immediately before label")
check(S.index("devicePage.addView(connect);")<S.index("连接时请打开手表应用的同步页面，并保持该页面常亮显示。")<S.index('connection = label("手表未连接"'),"device helper below connection action")
check(S.index("settingsPage.addView(autoSpeed);")<S.index("仅适配支持测速的应用；如应用不支持，可能会拖慢连接速度。")<S.index('speedStatus = label("当前连接尚未测速"'),"speed warning below automatic speed switch")
check('hint=label(text,12)' in S,"muted helper text uses 12sp")
check("versionCode 15" in GRADLE and "versionName '1.3.0-dlc-test.1'" in GRADLE and 'GithubUpdate.fetch("1.3.0")' in S,"version identity and update check agree")
