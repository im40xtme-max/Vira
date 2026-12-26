#!/usr/bin/env python3
"""Turn an OwpenGram Android client checkout (GPL) into Lira. Usage: lira.py <dir>"""
import re, shutil, sys, pathlib

root = pathlib.Path(sys.argv[1])
HERE = pathlib.Path(__file__).resolve().parent
PACKAGE = "ir.lira.messenger"
MAIN = root / "TMessagesProj/src/main"
RES = MAIN / "res"
J = MAIN / "java/org/telegram"

def edit(path, old, new, regex=False):
    s = path.read_text(encoding="utf-8")
    s2, n = re.subn(old if regex else re.escape(old), lambda m: new, s)
    if not n:
        sys.exit(f"ERROR: '{old}' not found in {path}")
    path.write_text(s2, encoding="utf-8")

def brand(t):
    return t.replace("OwpenGram", "Lira").replace("Telegram", "Lira").replace("تلگرام", "Lira")

# 1) Persian as the built-in language, from the official language pack shipped with the server
ENTRY = re.compile(r'^"([^"]+)" = "((?:[^"\\]|\\.)*)";\s*$', re.M)
FA = dict(ENTRY.findall((HERE / "fa.strings").read_text(encoding="utf-8")))

def android_string(v):
    # pack values are already backslash-escaped; make them safe for strings.xml
    v = v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    v = re.sub(r"\\.|'|\"", lambda m: m[0] if len(m[0]) == 2 else "\\" + m[0], v)
    return "\\" + v if v[:1] in ("@", "?") else v

def formats(v):
    return sorted(re.findall(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z]", v))

f = RES / "values/strings.xml"
used = 0
def translate(m):
    global used
    name, attrs, text = m[2], m[3], m[4]
    fa = FA.get(name)
    if fa is None or formats(fa) != formats(text):
        return m[0]
    used += 1
    return f"{m[1]}{name}\"{attrs}>{android_string(fa)}</string>"
s = re.sub(r'(<string name=")([^"]+)"([^>]*)>([^<]*)</string>', translate, f.read_text(encoding="utf-8"))
f.write_text(s, encoding="utf-8")
assert used > 5000, used
print("Persian strings:", used)

for f in RES.glob("values*/strings*.xml"):
    s = f.read_text(encoding="utf-8")
    f.write_text(re.sub(r">([^<>]*)<", lambda m: ">" + brand(m[1]) + "<", s), encoding="utf-8")

L = J / "messenger/LocaleController.java"
edit(L, "|| currentLocaleInfo != null && currentLocaleInfo.isRtl;", "|| currentLocaleInfo != null && currentLocaleInfo.isRtl || true;")
# the server's English pack must not replace the built-in Persian
edit(J / "messenger/BuildVars.java", "USE_CLOUD_STRINGS = true;", "USE_CLOUD_STRINGS = false;")

# 2) name written directly in the code
for f in (MAIN / "java/org").rglob("*.java"):
    s = f.read_text(encoding="utf-8", errors="surrogateescape")
    s2 = re.sub(r'"(?:[^"\\\n]|\\.)*"', lambda m: m[0].replace("OwpenGram", "Lira"), s)
    if s2 != s:
        f.write_text(s2, encoding="utf-8", errors="surrogateescape")

# 3) one server, joined automatically; its own name must not override "Lira"
S = J / "owpengram/OwpengramServers.java"
edit(S, "        applyBuiltinIdentity(s);\n        return s;", "        return s;")
P = J / "ui/ServerSelectFragment.java"
edit(P, "        servers.addAll(OwpengramServers.listServers());", "        servers.add(OwpengramServers.owpengramServer());")
edit(P, "        resumedOnce = true;\n",
     "        resumedOnce = true;\n"
     "        if (!autoJoined) {\n"
     "            autoJoined = true;\n"
     "            uiHandler.postDelayed(() -> {\n"
     "                if (!destroyed) joinServer(OwpengramServers.owpengramServer());\n"
     "            }, 400);\n"
     "        }\n")
edit(P, "public class ServerSelectFragment extends BaseFragment {\n", "public class ServerSelectFragment extends BaseFragment {\n    private boolean autoJoined;\n")

# 4) app id, no upstream update checks, no official-app-only features
edit(root / "gradle.properties", r"APP_PACKAGE=.*", "APP_PACKAGE=" + PACKAGE, regex=True)
B = J / "messenger/BuildVars.java"
for flag in ("SUPPORTS_PASSKEYS", "SUPPORTS_FPNV", "CHECK_UPDATES"):
    edit(B, flag + " = true;", flag + " = false;")
edit(J / "messenger/ContactsController.java", '"org.telegram.messenger"', f'"{PACKAGE}"')
for name in ("auth.xml", "sync_contacts.xml", "auth_menu.xml"):
    edit(RES / "xml" / name, '"org.telegram.messenger"', f'"{PACKAGE}"')
edit(root / "TMessagesProj_App/build.gradle",
     r'(?<=afat \{\n            ndk \{\n                )abiFilters [^\n]*', 'abiFilters "arm64-v8a", "armeabi-v7a"', regex=True)

# 5) Lira icon and logo
def vector(size, path, bg=""):
    return ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    android:width="{size}dp" android:height="{size}dp" android:viewportWidth="108" android:viewportHeight="108">\n'
            f'{bg}    <path android:fillColor="#FFFFFF" android:pathData="{path}"/>\n</vector>\n')
V = "M40,32h12v34h22v11h-34z"
(RES / "drawable/lira_fg.xml").write_text(vector(108, V), encoding="utf-8")
(RES / "mipmap-anydpi").mkdir(exist_ok=True)
circle = '    <path android:fillColor="#2488DF" android:pathData="M54,8a46,46 0,1 0,0.1 0z"/>\n'
adaptive = ('<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@color/lira_blue"/>\n    <foreground android:drawable="@drawable/lira_fg"/>\n'
            '    <monochrome android:drawable="@drawable/lira_fg"/>\n</adaptive-icon>\n')
(RES / "values/lira_colors.xml").write_text('<resources><color name="lira_blue">#2488DF</color></resources>\n', encoding="utf-8")
for name in ("ic_launcher", "ic_launcher_round"):
    (RES / f"mipmap-anydpi/{name}.xml").write_text(vector(48, V, circle), encoding="utf-8")
    (RES / f"mipmap-anydpi-v26/{name}.xml").write_text(adaptive, encoding="utf-8")
shutil.copy(HERE / "logo.png", RES / "drawable-nodpi/server_owpengram.png")

print("Built Lira for the OwpenGram server")
