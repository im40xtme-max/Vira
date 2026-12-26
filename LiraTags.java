package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_bots;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;

/** Lira's own tags, edited by the owner in a Supabase table. They are visible in Lira only. */
public class LiraTags {
    public static final long MAJOR = 777001L;
    private static final String URL_TAGS = "https://xjjfoaaxujmjfbdebnte.supabase.co/rest/v1/lira_tags?select=username,tag";
    private static final String KEY = "sb_publishable_FD3b6kmHLr0T9VSBPcPFWQ_D7oz8Unx";

    private static volatile Map<String, String> tags;
    private static volatile String lastJson = "[]";

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("lira_tags", Context.MODE_PRIVATE);
    }

    private static Map<String, String> parse(String json) throws Exception {
        Map<String, String> result = new HashMap<>();
        JSONArray rows = new JSONArray(json);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String name = row.getString("username").trim().replace("@", "").toLowerCase(Locale.US);
            result.put(name, row.getString("tag"));
        }
        return result;
    }

    private static synchronized void start() {
        if (tags != null) return;
        try {
            lastJson = prefs().getString("json", "[]");
            tags = parse(lastJson);
        } catch (Exception e) {
            tags = new HashMap<>();
        }
        Thread thread = new Thread(() -> {
            while (true) {
                try {
                    fetch();
                    Thread.sleep(60000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "lira-tags");
        thread.setDaemon(true);
        thread.start();
    }

    private static void fetch() {
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(URL_TAGS).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setRequestProperty("apikey", KEY);
            if (connection.getResponseCode() != 200) return;
            String json;
            try (InputStream in = connection.getInputStream(); Scanner scanner = new Scanner(in, "UTF-8")) {
                json = scanner.useDelimiter("\\A").hasNext() ? scanner.next() : "[]";
            }
            if (json.equals(lastJson)) return;
            tags = parse(json);
            lastJson = json;
            prefs().edit().putString("json", json).apply();
            AndroidUtilities.runOnUIThread(() -> {
                for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    if (UserConfig.getInstance(a).isClientActivated()) {
                        MessagesController.getInstance(a).liraApplyTags();
                    }
                }
            });
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static String tagOf(TLRPC.User user) {
        String name = UserObject.getPublicUsername(user);
        return name == null ? null : tags.get(name.toLowerCase(Locale.US));
    }

    public static void apply(TLRPC.User user) {
        if (user == null) return;
        if (tags == null) start();
        String tag = tagOf(user);
        String id = Long.toString(user.id);
        Set<String> tagged = prefs().getStringSet("tagged", new HashSet<>());
        if (tag == null && !tagged.contains(id)) return;
        user.verified = "تیک آبی".equals(tag);
        user.scam = "کلاهبردار".equals(tag);
        user.fake = "فیک".equals(tag);
        if ("ماجور".equals(tag)) {
            user.bot_verification_icon = MAJOR;
            user.flags2 |= 1 << 14;
        } else {
            user.bot_verification_icon = 0;
            user.flags2 &= ~(1 << 14);
        }
        if (tag != null && !tagged.contains(id)) {
            Set<String> copy = new HashSet<>(tagged);
            copy.add(id);
            prefs().edit().putStringSet("tagged", copy).apply();
        }
    }

    /** The "verified by" line under the profile info of a Major-tagged user. */
    public static void apply(TLRPC.UserFull full, TLRPC.User user) {
        if (full == null || user == null) return;
        apply(user);
        if (user.bot_verification_icon == MAJOR) {
            TL_bots.BotVerification v = new TL_bots.BotVerification();
            v.bot_id = user.id;
            v.icon = MAJOR;
            v.description = new TLRPC.TL_textWithEntities();
            v.description.text = "این حساب توسط سازمان «Lira Major» تأیید شده است.";
            full.bot_verification = v;
            full.flags2 |= 1 << 12;
        }
    }
}
