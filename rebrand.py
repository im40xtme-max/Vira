#!/usr/bin/env python3
"""Turn a Telegram-Android checkout into Vira. Usage: rebrand.py <dir>
Needs env TELEGRAM_API_ID and TELEGRAM_API_HASH (from https://my.telegram.org)."""
import os, re, sys, pathlib

root = pathlib.Path(sys.argv[1])
PACKAGE = "ir.vira.messenger"
api_id = os.environ.get("TELEGRAM_API_ID", "").strip()
api_hash = os.environ.get("TELEGRAM_API_HASH", "").strip()
if not api_id.isdigit() or not re.fullmatch(r"[0-9a-f]{32}", api_hash):
    sys.exit("ERROR: set the TELEGRAM_API_ID and TELEGRAM_API_HASH secrets")

def edit(path, old, new, regex=False):
    p = root / path
    s = p.read_text(encoding="utf-8")
    s2, n = re.subn(old if regex else re.escape(old), lambda m: new, s)
    if not n:
        sys.exit(f"ERROR: '{old}' not found in {path}")
    p.write_text(s2, encoding="utf-8")

M = "TMessagesProj/src/main/java/org/telegram/messenger/"
RES = root / "TMessagesProj/src/main/res"

# 1) built-in texts: only the text between tags, never the resource names
def brand(t):
    return t.replace("Telegram", "Vira").replace("تلگرام", "Vira")
for f in RES.glob("values*/strings*.xml"):
    s = f.read_text(encoding="utf-8")
    f.write_text(re.sub(r">([^<>]*)<", lambda m: ">" + brand(m[1]) + "<", s), encoding="utf-8")

# 2) language packs downloaded from the server must be renamed at run time
L = M + "LocaleController.java"
edit(L, "private String getStringV2(String key, @StringRes int stringRes, String fallback) {",
     'private static String viraBrand(String v) {\n'
     '        return v == null ? null : v.replace("Telegram", "Vira").replace("\\u062a\\u0644\\u06af\\u0631\\u0627\\u0645", "Vira");\n'
     '    }\n\n'
     '    private String getStringV2(String key, @StringRes int stringRes, String fallback) {\n'
     '        return viraBrand(getStringRaw(key, stringRes, fallback));\n'
     '    }\n\n'
     '    private String getStringRaw(String key, @StringRes int stringRes, String fallback) {')
edit(L, "value = getInstance().getLocalizedString(key);\n        }\n        return value;",
     "value = getInstance().getLocalizedString(key);\n        }\n        return viraBrand(value);")

# 3) app id, API keys, features that only work in the official app
edit("gradle.properties", r"APP_PACKAGE=.*", "APP_PACKAGE=" + PACKAGE, regex=True)
B = M + "BuildVars.java"
edit(B, r"APP_ID = \d+;", f"APP_ID = {api_id};", regex=True)
edit(B, r'APP_HASH = "\w*";', f'APP_HASH = "{api_hash}";', regex=True)
for flag in ("SUPPORTS_PASSKEYS", "SUPPORTS_FPNV", "CHECK_UPDATES"):
    edit(B, flag + " = true;", flag + " = false;")

# 4) placeholder Firebase config (push notifications need your own Firebase project)
edit("TMessagesProj_App/google-services.json", "org.telegram.messenger", PACKAGE)

# 5) separate Android contacts account, so it can live next to Telegram
edit(M + "ContactsController.java", '"org.telegram.messenger"', f'"{PACKAGE}"')
for name in ("auth.xml", "sync_contacts.xml", "auth_menu.xml"):
    edit(f"TMessagesProj/src/main/res/xml/{name}", '"org.telegram.messenger"', f'"{PACKAGE}"')

# 6) both ARM variants: some Samsung phones run 32-bit Android even on 64-bit chips
edit("TMessagesProj_App/build.gradle",
     r'(?<=afat \{\n            ndk \{\n                )abiFilters [^\n]*', 'abiFilters "arm64-v8a", "armeabi-v7a"', regex=True)

# 7) own "V" launcher icon (the Telegram logo may not be reused)
def vector(size, path, bg=""):
    return ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    android:width="{size}dp" android:height="{size}dp" android:viewportWidth="108" android:viewportHeight="108">\n'
            f'{bg}    <path android:fillColor="#FFFFFF" android:pathData="{path}"/>\n</vector>\n')
V = "M33,35h12l9,27l9,-27h12l-15,40h-12z"
(RES / "drawable/vira_fg.xml").write_text(vector(108, V), encoding="utf-8")
(RES / "mipmap-anydpi").mkdir(exist_ok=True)
circle = '    <path android:fillColor="#2488DF" android:pathData="M54,8a46,46 0,1 0,0.1 0z"/>\n'
adaptive = ('<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@color/vira_blue"/>\n    <foreground android:drawable="@drawable/vira_fg"/>\n'
            '    <monochrome android:drawable="@drawable/vira_fg"/>\n</adaptive-icon>\n')
(RES / "values/vira_colors.xml").write_text('<resources><color name="vira_blue">#2488DF</color></resources>\n', encoding="utf-8")
for name in ("ic_launcher", "ic_launcher_round"):
    (RES / f"mipmap-anydpi/{name}.xml").write_text(vector(48, V, circle), encoding="utf-8")
    (RES / f"mipmap-anydpi-v26/{name}.xml").write_text(adaptive, encoding="utf-8")

print("Rebranded to Vira")
