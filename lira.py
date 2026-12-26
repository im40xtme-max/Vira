#!/usr/bin/env python3
"""Turn a Telegram-Android checkout into the offline Lira demo. Usage: lira.py <dir>"""
import re, shutil, sys, pathlib

root = pathlib.Path(sys.argv[1])
PACKAGE = "ir.lira.messenger"
api_id, api_hash = "1", "0" * 32  # offline demo, never used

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
    return t.replace("Telegram", "Lira").replace("تلگرام", "Lira")
for f in RES.glob("values*/strings*.xml"):
    s = f.read_text(encoding="utf-8")
    f.write_text(re.sub(r">([^<>]*)<", lambda m: ">" + brand(m[1]) + "<", s), encoding="utf-8")

# 2) language packs downloaded from the server must be renamed at run time
L = M + "LocaleController.java"
edit(L, "private String getStringV2(String key, @StringRes int stringRes, String fallback) {",
     'private static String liraBrand(String v) {\n'
     '        return v == null ? null : v.replace("Telegram", "Lira").replace("\\u062a\\u0644\\u06af\\u0631\\u0627\\u0645", "Lira");\n'
     '    }\n\n'
     '    private String getStringV2(String key, @StringRes int stringRes, String fallback) {\n'
     '        return liraBrand(getStringRaw(key, stringRes, fallback));\n'
     '    }\n\n'
     '    private String getStringRaw(String key, @StringRes int stringRes, String fallback) {')
edit(L, "value = getInstance().getLocalizedString(key);\n        }\n        return value;",
     "value = getInstance().getLocalizedString(key);\n        }\n        return liraBrand(value);")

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

HERE = pathlib.Path(__file__).resolve().parent
T = "TMessagesProj/src/main/java/org/telegram/"

# 8) no login: a local owner account
edit(M + "UserConfig.java", "            if (currentUser != null) {\n                checkPremiumSelf(null, currentUser);",
     "            if (currentUser == null && currentAccount == 0 && LiraOffline.loggedIn()) {\n                currentUser = LiraOffline.me();\n            }\n"
     "            if (currentUser != null) {\n                checkPremiumSelf(null, currentUser);")
shutil.copy(HERE / "LiraOffline.java", root / (M + "LiraOffline.java"))
shutil.copy(HERE / "LiraLoginActivity.java", root / (M + "LiraLoginActivity.java"))
(root / "TMessagesProj/src/main/assets").mkdir(exist_ok=True)
shutil.copy(HERE / "owner.jpg", root / "TMessagesProj/src/main/assets/lira_owner.jpg")
edit(T + "ui/LaunchActivity.java", "        currentAccount = UserConfig.selectedAccount;\n        if (BuildVars.DEBUG_VERSION",
     "        currentAccount = UserConfig.selectedAccount;\n        org.telegram.messenger.LiraOffline.start();\n        if (BuildVars.DEBUG_VERSION")

# 9) no server: answer locally, never connect
C = T + "tgnet/ConnectionsManager.java"
p = root / C
s = p.read_text(encoding="utf-8")
s, n1 = re.subn(r"private void sendRequestInternal\([^\n]*\{\n", lambda m: m[0] + "        if (org.telegram.messenger.LiraOffline.handle(object, onComplete, onCompleteTimestamp)) return;\n", s)
s, n2 = re.subn(r"public int getConnectionState\(\) \{\n", lambda m: m[0] + "        if (org.telegram.messenger.LiraOffline.OFFLINE) return ConnectionStateConnected;\n", s)
assert n1 == 1 and n2 == 1
p.write_text(s, encoding="utf-8")
edit("TMessagesProj/src/main/AndroidManifest.xml", "</application>",
     '<activity android:name="org.telegram.messenger.LiraLoginActivity" android:exported="false" '
     'android:theme="@android:style/Theme.Material.NoActionBar" android:windowSoftInputMode="adjustResize" />\n    </application>')
edit(C, "enablePushConnection, ApplicationLoader.isNetworkOnline(),", "false, false,")
edit(C, "native_setNetworkAvailable(currentAccount, ApplicationLoader.isNetworkOnline(),", "native_setNetworkAvailable(currentAccount, false,")

# 10) our own splash icon
(RES / "drawable/tg_splash_320.xml").write_text(vector(108, V), encoding="utf-8")

# 11) Persian main texts and right-to-left layout
edit(M + "LocaleController.java", "|| currentLocaleInfo != null && currentLocaleInfo.isRtl;", "|| currentLocaleInfo != null && currentLocaleInfo.isRtl || LiraOffline.OFFLINE;")
FA = dict(line.split("=", 1) for line in (HERE / "fa.txt").read_text(encoding="utf-8").splitlines() if line)
f = RES / "values/strings.xml"
s = f.read_text(encoding="utf-8")
s = re.sub(r">([^<>]*)<", lambda m: ">" + FA.get(m[1].replace("Lira", "Telegram"), m[1]) + "<", s)
f.write_text(s, encoding="utf-8")

# 12) never log out: with no server auth key the native layer asks for a logout on every restart
edit(C, "public static void onLogout(final int currentAccount) {\n",
     "public static void onLogout(final int currentAccount) {\n        if (org.telegram.messenger.LiraOffline.OFFLINE) return;\n")
edit(M + "MessagesController.java", "public void performLogout(int type) {\n",
     "public void performLogout(int type) {\n        if (LiraOffline.OFFLINE) {\n            if (type == 1) LiraOffline.logout();\n            return;\n        }\n")

# 13) owner can tag other users from their profile menu
PA = T + "ui/ProfileActivity.java"
edit(PA, "                if (user.bot && user.bot_can_edit) {\n                    editItemVisible = true;",
     "                if (getUserConfig().getClientUserId() == 888888L) {\n"
     "                    otherItem.addSubItem(9901, R.drawable.msg_report, \"تگ کلاهبردار\");\n"
     "                    otherItem.addSubItem(9902, R.drawable.msg_block, \"تگ فیک\");\n"
     "                    otherItem.addSubItem(9903, R.drawable.msg_addcontact, \"تگ مجاز\");\n"
     "                    otherItem.addSubItem(9905, R.drawable.msg_addcontact, \"تگ ماجور\");\n"
     "                    otherItem.addSubItem(9904, R.drawable.msg_delete, \"حذف تگ\");\n"
     "                }\n"
     "                if (user.bot && user.bot_can_edit) {\n                    editItemVisible = true;")
p = root / PA
s = p.read_text(encoding="utf-8")
s, n = re.subn(r"actionBar\.setActionBarMenuOnItemClick\(new ActionBar\.ActionBarMenuOnItemClick\(\) \{\s*@Override\s*public void onItemClick\((?:final )?int id\) \{\n",
    lambda m: m[0] + """                if (id >= 9901 && id <= 9905) {
                    org.telegram.messenger.LiraOffline.setTag(userId, new String[]{"scam", "fake", "verified", "", "major"}[id - 9901]);
                    return;
                }
""", s, count=1) if False else re.subn(r"(?<!simpleActionBar)(?<=actionBar)\.setActionBarMenuOnItemClick\(new ActionBar\.ActionBarMenuOnItemClick\(\) \{\s*@Override\s*public void onItemClick\((?:final )?int id\) \{\n",
    lambda m: m[0] + """                if (id >= 9901 && id <= 9905) {
                    org.telegram.messenger.LiraOffline.setTag(userId, new String[]{"scam", "fake", "verified", "", "major"}[id - 9901]);
                    return;
                }
""", s)
assert n == 1, n
p.write_text(s, encoding="utf-8")

# 14) "Major" tag: a grey crown seal beside the name and a line under the profile info
# seal with the crown cut out, so it stays readable when the app tints it
(RES / "drawable/lira_major.xml").write_text(
    '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="18dp" android:height="18dp" '
    'android:viewportWidth="24" android:viewportHeight="24"><path android:fillColor="#8E9AA6" android:fillType="evenOdd" '
    'android:pathData="M12,1L15,3.5L19,3.5L20,7.500L23,10L21.500,13.500L22,17.500L18,19L15.500,22.500L12,21L8.500,22.500L6,19L2,17.500L2.500,13.500L1,10L4,7.500L5,3.500L9,3.500ZM7,16L17,16L18,8.500L14.500,11L12,7L9.500,11L6,8.500Z"/></vector>',
    encoding="utf-8")
ICON = "ApplicationLoader.applicationContext.getResources().getDrawable(org.telegram.messenger.R.drawable.lira_major).mutate()"
ICON = "org.telegram.messenger." + ICON
edit(PA, "        if (icon != 0) {\n            botVerificationDrawable.set(icon, animated);",
     "        if (icon == org.telegram.messenger.LiraOffline.MAJOR) {\n"
     "            botVerificationDrawable.set(" + ICON + ", animated);\n"
     "        } else if (icon != 0) {\n            botVerificationDrawable.set(icon, animated);")
edit(T + "ui/Components/ChatAvatarContainer.java", "        botVerificationDrawable.set(icon, animated);\n",
     "        if (icon == org.telegram.messenger.LiraOffline.MAJOR) {\n"
     "            botVerificationDrawable.set(" + ICON + ", animated);\n"
     "        } else {\n            botVerificationDrawable.set(icon, animated);\n        }\n")
edit(PA, "sb.setSpan(new AnimatedEmojiSpan(bot_verification.icon, cell.getTextView().getPaint().getFontMetricsInt()),",
     "sb.setSpan(bot_verification.icon == org.telegram.messenger.LiraOffline.MAJOR ? new org.telegram.ui.Components.ColoredImageSpan(org.telegram.messenger.R.drawable.lira_major) : new AnimatedEmojiSpan(bot_verification.icon, cell.getTextView().getPaint().getFontMetricsInt()),")
# the chat list would look the marker up as a server emoji
edit(T + "ui/Cells/DialogCell.java", "!UserObject.isUserSelf(user) && user.bot_verification_icon != 0;",
     "!UserObject.isUserSelf(user) && user.bot_verification_icon != 0 && user.bot_verification_icon != org.telegram.messenger.LiraOffline.MAJOR;")

print("Built Lira offline")
