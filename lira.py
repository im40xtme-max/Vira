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

# 6) the owner's own tags (blue tick, scam, fake, Major), read from a Supabase table
shutil.copy(HERE / "LiraTags.java", J / "messenger/LiraTags.java")
MC = J / "messenger/MessagesController.java"
edit(MC, "    public boolean putUser(TLRPC.User user, boolean fromCache, boolean force) {\n",
     "    public void liraApplyTags() {\n"
     "        for (TLRPC.User user : users.values()) {\n"
     "            LiraTags.apply(user);\n"
     "            TLRPC.UserFull full = fullUsers.get(user.id);\n"
     "            if (full != null) LiraTags.apply(full, user);\n"
     "        }\n"
     "        getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, UPDATE_MASK_ALL);\n"
     "    }\n\n"
     "    public boolean putUser(TLRPC.User user, boolean fromCache, boolean force) {\n"
     "        LiraTags.apply(user);\n")
edit(MC, "fullUsers.put(user.id, userFull);", "LiraTags.apply(userFull, user);\n                    fullUsers.put(user.id, userFull);")

(RES / "drawable/lira_major.xml").write_text(
    '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="18dp" android:height="18dp" '
    'android:viewportWidth="24" android:viewportHeight="24"><path android:fillColor="#8E9AA6" android:fillType="evenOdd" '
    'android:pathData="M12,1L15,3.5L19,3.5L20,7.500L23,10L21.500,13.500L22,17.500L18,19L15.500,22.500L12,21L8.500,22.500L6,19L2,17.500L2.500,13.500L1,10L4,7.500L5,3.500L9,3.500ZM7,16L17,16L18,8.500L14.500,11L12,7L9.500,11L6,8.500Z"/></vector>',
    encoding="utf-8")
ICON = "org.telegram.messenger.ApplicationLoader.applicationContext.getResources().getDrawable(org.telegram.messenger.R.drawable.lira_major).mutate()"
MAJOR = "org.telegram.messenger.LiraTags.MAJOR"
PA = J / "ui/ProfileActivity.java"
edit(PA, "        if (icon != 0) {\n            botVerificationDrawable.set(icon, animated);",
     "        if (icon == " + MAJOR + ") {\n            botVerificationDrawable.set(" + ICON + ", animated);\n"
     "        } else if (icon != 0) {\n            botVerificationDrawable.set(icon, animated);")
edit(PA, "leftIcon = getBotVerificationDrawable(user.bot_verification_icon, false);",
     "leftIcon = user.bot_verification_icon == " + MAJOR + " ? " + ICON + " : getBotVerificationDrawable(user.bot_verification_icon, false);")
edit(PA, "sb.setSpan(new AnimatedEmojiSpan(bot_verification.icon, cell.getTextView().getPaint().getFontMetricsInt()),",
     "sb.setSpan(bot_verification.icon == " + MAJOR + " ? new org.telegram.ui.Components.ColoredImageSpan(org.telegram.messenger.R.drawable.lira_major) : new AnimatedEmojiSpan(bot_verification.icon, cell.getTextView().getPaint().getFontMetricsInt()),")
edit(J / "ui/Components/ChatAvatarContainer.java", "        botVerificationDrawable.set(icon, animated);\n",
     "        if (icon == " + MAJOR + ") {\n            botVerificationDrawable.set(" + ICON + ", animated);\n"
     "        } else {\n            botVerificationDrawable.set(icon, animated);\n        }\n")
# the chat list would look the marker up as a server emoji
edit(J / "ui/Cells/DialogCell.java", "!UserObject.isUserSelf(user) && user.bot_verification_icon != 0;",
     "!UserObject.isUserSelf(user) && user.bot_verification_icon != 0 && user.bot_verification_icon != " + MAJOR + ";")

print("Built Lira for the OwpenGram server")
