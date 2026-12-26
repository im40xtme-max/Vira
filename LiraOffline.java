package org.telegram.messenger;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.RequestDelegateTimestamp;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Lira has no Telegram server: requests are answered here, backed by a Supabase project. */
public class LiraOffline {
    /** The Telegram network layer stays switched off. */
    public static final boolean OFFLINE = true;
    public static final long MAJOR = 777001L;
    private static final long OWNER = 888888L;
    private static final long PHOTO = 7000001L;
    private static final String URL_BASE = "https://xjjfoaaxujmjfbdebnte.supabase.co";
    /** Publishable key: safe to ship, row level security protects the data. */
    private static final String KEY = "sb_publishable_FD3b6kmHLr0T9VSBPcPFWQ_D7oz8Unx";

    /** One thread for all networking, so sending and polling never race. */
    private static final ScheduledExecutorService net = Executors.newSingleThreadScheduledExecutor();
    private static boolean polling;
    private static int tick;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("lira", 0);
    }

    public static boolean loggedIn() {
        return prefs().getLong("num", 0) != 0;
    }

    private static long myId() {
        return prefs().getLong("num", 0);
    }

    // ---------------------------------------------------------------- http

    private static String http(String method, String path, String body, String token) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(URL_BASE + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setRequestProperty("apikey", KEY);
        if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Prefer", "return=representation");
            try (OutputStream o = c.getOutputStream()) {
                o.write(body.getBytes("UTF-8"));
            }
        }
        int code = c.getResponseCode();
        InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (in != null) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            in.close();
        }
        String text = out.toString("UTF-8");
        if (code >= 400) throw new IOException(code + " " + text);
        return text;
    }

    /** A call as the signed-in user; renews the token once if it expired. */
    private static String api(String method, String path, String body) throws Exception {
        try {
            return http(method, path, body, prefs().getString("access", null));
        } catch (IOException e) {
            if (e.getMessage() == null || !e.getMessage().startsWith("401")) throw e;
            JSONObject req = new JSONObject().put("refresh_token", prefs().getString("refresh", ""));
            saveTokens(new JSONObject(http("POST", "/auth/v1/token?grant_type=refresh_token", req.toString(), null)));
            return http(method, path, body, prefs().getString("access", null));
        }
    }

    private static void saveTokens(JSONObject s) throws Exception {
        prefs().edit().putString("access", s.getString("access_token")).putString("refresh", s.getString("refresh_token")).commit();
    }

    // ---------------------------------------------------------------- sign in

    public static final String NEW = "new";

    public interface AuthResult {
        void done(String error);
    }

    private static String problem(Exception e) {
        FileLog.e(e);
        String m = String.valueOf(e.getMessage());
        if (m.contains("otp_expired") || m.contains("invalid or has expired")) return "کد اشتباه است یا منقضی شده.";
        if (m.startsWith("429")) return "درخواست زیاد بود؛ کمی بعد دوباره امتحان کنید.";
        if (m.contains("username_taken")) return "این نام کاربری گرفته شده.";
        if (m.contains("bad_username")) return "نام کاربری: حداقل ۴ حرف انگلیسی، عدد یا _";
        if (m.contains("email_address_not_authorized") || m.contains("Error sending")) return "سرور نتوانست ایمیل بفرستد. تنظیم SMTP را بررسی کنید.";
        if (m.startsWith("4") || m.startsWith("5")) return "خطای سرور: " + m;
        return "اتصال به سرور برقرار نشد. اینترنت یا VPN را بررسی کنید.";
    }

    private static void finish(AuthResult result, String value) {
        AndroidUtilities.runOnUIThread(() -> result.done(value));
    }

    /** Emails a one-time code. Result is null on success, otherwise a message. */
    public static void sendCode(String email, AuthResult result) {
        net.execute(() -> {
            try {
                http("POST", "/auth/v1/otp", new JSONObject().put("email", email).put("create_user", true).toString(), null);
                finish(result, null);
            } catch (Exception e) {
                finish(result, problem(e));
            }
        });
    }

    /** Checks the code. Result is null when signed in, NEW when the profile still needs a name. */
    public static void verify(String email, String code, AuthResult result) {
        net.execute(() -> {
            try {
                JSONObject req = new JSONObject().put("type", "email").put("email", email).put("token", code);
                JSONObject s = new JSONObject(http("POST", "/auth/v1/verify", req.toString(), null));
                saveTokens(s);
                String uid = s.getJSONObject("user").getString("id");
                JSONObject me = new JSONArray(api("GET", "/rest/v1/profiles?select=*&id=eq." + uid, null)).getJSONObject(0);
                boolean fresh = !me.getBoolean("is_owner") && me.getString("username").startsWith("user")
                        && me.getString("name").equals(me.getString("username"));
                SharedPreferences.Editor edit = prefs().edit().putString("name", me.getString("name")).putString("username", me.getString("username"));
                edit.putLong(fresh ? "pending" : "num", me.getLong("num")).commit();
                finish(result, fresh ? NEW : null);
            } catch (Exception e) {
                finish(result, problem(e));
            }
        });
    }

    public static void setProfile(String name, String username, AuthResult result) {
        net.execute(() -> {
            try {
                api("POST", "/rest/v1/rpc/set_profile", new JSONObject().put("new_name", name).put("new_username", username).toString());
                prefs().edit().putString("name", name).putString("username", username).putLong("num", prefs().getLong("pending", 0)).commit();
                finish(result, null);
            } catch (Exception e) {
                finish(result, problem(e));
            }
        });
    }

    /** Wipes the session and all local data; Android closes the app. */
    public static void logout() {
        ((ActivityManager) ApplicationLoader.applicationContext.getSystemService(Context.ACTIVITY_SERVICE)).clearApplicationUserData();
    }

    // ---------------------------------------------------------------- users

    private static boolean known(long id) {
        return id == myId() || prefs().contains("u_" + id);
    }

    public static TLRPC.User me() {
        return person(myId());
    }

    private static TLRPC.User person(long id) {
        JSONObject p;
        try {
            if (id == myId()) {
                p = new JSONObject().put("name", prefs().getString("name", "Lira")).put("username", prefs().getString("username", "lira"));
            } else {
                p = new JSONObject(prefs().getString("u_" + id, "{}"));
            }
        } catch (Exception e) {
            p = new JSONObject();
        }
        TLRPC.TL_user u = new TLRPC.TL_user();
        u.id = id;
        u.access_hash = id;
        u.first_name = p.optString("name", "Lira");
        u.username = p.optString("username", "");
        u.self = id == myId();
        u.status = new TLRPC.TL_userStatusRecently();
        // access_hash, first_name, username, status
        u.flags = 1 | 2 | 8 | 64;
        if (u.self) {
            u.phone = String.valueOf(id);
            u.flags |= 16;
        }
        if (id == OWNER) {
            u.first_name = "Onwards Lira";
            u.username = "Lira";
            u.verified = true;
            u.premium = true;
            TLRPC.TL_userProfilePhoto photo = new TLRPC.TL_userProfilePhoto();
            photo.photo_id = PHOTO;
            photo.dc_id = 2;
            photo.photo_small = new TLRPC.TL_fileLocationToBeDeprecated();
            photo.photo_small.volume_id = -PHOTO;
            photo.photo_small.local_id = 'a';
            photo.photo_big = new TLRPC.TL_fileLocationToBeDeprecated();
            photo.photo_big.volume_id = -PHOTO;
            photo.photo_big.local_id = 'c';
            u.photo = photo;
            u.flags |= 32;
            return u;
        }
        String tag = p.optString("tag", "");
        u.scam = tag.equals("scam");
        u.fake = tag.equals("fake");
        u.verified = tag.equals("verified");
        if (tag.equals("major")) {
            u.bot_verification_icon = MAJOR;
            u.flags2 |= 1 << 14;
        }
        return u;
    }

    private static void publish(ArrayList<TLRPC.User> users) {
        MessagesStorage.getInstance(0).putUsersAndChats(users, null, true, true);
        AndroidUtilities.runOnUIThread(() -> {
            MessagesController.getInstance(0).putUsers(users, false);
            NotificationCenter.getInstance(0).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
        });
    }

    /** Downloads the user list and applies name and tag changes. */
    private static void loadProfiles() throws Exception {
        JSONArray a = new JSONArray(api("GET", "/rest/v1/profiles?select=num,username,name,tag&limit=500", null));
        ArrayList<TLRPC.User> changed = new ArrayList<>();
        ArrayList<Long> retagged = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.getJSONObject(i);
            long id = p.getLong("num");
            if (id == myId()) continue;
            String old = prefs().getString("u_" + id, null);
            if (p.toString().equals(old)) continue;
            if (old != null && !new JSONObject(old).optString("tag").equals(p.optString("tag"))) retagged.add(id);
            prefs().edit().putString("u_" + id, p.toString()).commit();
            changed.add(person(id));
        }
        if (changed.isEmpty()) return;
        publish(changed);
        for (long id : retagged) {
            AndroidUtilities.runOnUIThread(() -> MessagesController.getInstance(0).loadFullUser(person(id), 0, true));
        }
    }

    /** Owner only (the server enforces it): "scam", "fake", "verified", "major" or "". */
    public static void setTag(long id, String tag) {
        net.execute(() -> {
            try {
                api("POST", "/rest/v1/rpc/set_tag", new JSONObject().put("target", id).put("new_tag", tag).toString());
                loadProfiles();
            } catch (Exception e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> Toast.makeText(ApplicationLoader.applicationContext, "تگ ذخیره نشد", Toast.LENGTH_SHORT).show());
            }
        });
    }

    // ---------------------------------------------------------------- messages

    private static int seconds(String iso) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return (int) (f.parse(iso.substring(0, 19)).getTime() / 1000);
        } catch (Exception e) {
            return (int) (System.currentTimeMillis() / 1000);
        }
    }

    private static TLRPC.TL_peerUser peer(long id) {
        TLRPC.TL_peerUser p = new TLRPC.TL_peerUser();
        p.user_id = id;
        return p;
    }

    private static void poll() throws Exception {
        if (tick++ % 5 == 0) loadProfiles();
        long last = prefs().getLong("last", 0);
        JSONArray a = new JSONArray(api("GET", "/rest/v1/messages?select=*&order=id&limit=200&id=gt." + last, null));
        if (a.length() == 0) return;
        Set<String> mine = new HashSet<>(prefs().getStringSet("mine", new HashSet<>()));
        ArrayList<TLRPC.Update> updates = new ArrayList<>();
        ArrayList<TLRPC.User> users = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject j = a.getJSONObject(i);
            last = j.getLong("id");
            if (mine.contains(String.valueOf(last))) continue;
            long from = j.getLong("sender");
            long to = j.getLong("recipient");
            long other = from == myId() ? to : from;
            if (!known(other)) loadProfiles();
            TLRPC.TL_message m = new TLRPC.TL_message();
            m.id = (int) last;
            m.date = seconds(j.getString("created_at"));
            m.message = j.getString("text");
            m.out = from == myId();
            m.peer_id = peer(other);
            m.from_id = peer(from);
            m.dialog_id = other;
            m.flags = m.out ? 2 | 256 : 256;
            org.telegram.tgnet.tl.TL_update.TL_updateNewMessage up = new org.telegram.tgnet.tl.TL_update.TL_updateNewMessage();
            up.message = m;
            updates.add(up);
            users.add(person(other));
        }
        if (!updates.isEmpty()) {
            publish(users);
            int now = (int) (System.currentTimeMillis() / 1000);
            Utilities.stageQueue.postRunnable(() -> MessagesController.getInstance(0).processUpdateArray(updates, users, null, false, now));
        }
        prefs().edit().putLong("last", last).commit();
    }

    /** Called from LaunchActivity: shows the sign-in screen or starts syncing. */
    public static void start() {
        if (!loggedIn()) {
            AndroidUtilities.runOnUIThread(() -> ApplicationLoader.applicationContext.startActivity(
                    new Intent(ApplicationLoader.applicationContext, LiraLoginActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)));
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            try {
                TLRPC.User owner = person(OWNER);
                copy(FileLoader.getInstance(0).getPathToAttach(owner.photo.photo_small, true));
                copy(FileLoader.getInstance(0).getPathToAttach(owner.photo.photo_big, true));
            } catch (Exception e) {
                FileLog.e(e);
            }
        }, 1000);
        if (polling) return;
        polling = true;
        net.scheduleWithFixedDelay(() -> {
            try {
                poll();
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }, 3, 3, TimeUnit.SECONDS);
    }

    private static void copy(File to) throws Exception {
        if (to.exists()) return;
        try (InputStream in = ApplicationLoader.applicationContext.getAssets().open("lira_owner.jpg");
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
    }

    // ---------------------------------------------------------------- requests from the app

    private static void reply(RequestDelegate done, RequestDelegateTimestamp doneAt, TLObject answer, TLRPC.TL_error error) {
        Utilities.stageQueue.postRunnable(() -> {
            if (done != null) done.run(answer, error);
            else if (doneAt != null) doneAt.run(answer, error, System.currentTimeMillis());
        }, 100);
    }

    private static TLRPC.TL_error error(String text) {
        TLRPC.TL_error e = new TLRPC.TL_error();
        e.code = 400;
        e.text = text;
        return e;
    }

    public static boolean handle(TLObject request, RequestDelegate done, RequestDelegateTimestamp doneAt) {
        if (!loggedIn()) return true;
        if (request instanceof TLRPC.TL_messages_sendMessage) {
            TLRPC.TL_messages_sendMessage r = (TLRPC.TL_messages_sendMessage) request;
            long to = r.peer instanceof TLRPC.TL_inputPeerSelf ? myId() : r.peer.user_id;
            net.execute(() -> {
                try {
                    JSONObject body = new JSONObject().put("sender", myId()).put("recipient", to).put("text", r.message);
                    JSONObject row = new JSONArray(api("POST", "/rest/v1/messages", body.toString())).getJSONObject(0);
                    Set<String> mine = new HashSet<>(prefs().getStringSet("mine", new HashSet<>()));
                    mine.add(String.valueOf(row.getLong("id")));
                    prefs().edit().putStringSet("mine", mine).commit();
                    TLRPC.TL_updateShortSentMessage sent = new TLRPC.TL_updateShortSentMessage();
                    sent.out = true;
                    sent.id = (int) row.getLong("id");
                    sent.date = seconds(row.getString("created_at"));
                    reply(done, doneAt, sent, null);
                } catch (Exception e) {
                    FileLog.e(e);
                    reply(done, doneAt, null, error("LIRA_NOT_SENT"));
                }
            });
            return true;
        }
        if (request instanceof TLRPC.TL_contacts_search) {
            String q = ((TLRPC.TL_contacts_search) request).q.toLowerCase(Locale.ROOT).replace("@", "").trim();
            net.execute(() -> {
                TLRPC.TL_contacts_found found = new TLRPC.TL_contacts_found();
                try {
                    loadProfiles();
                } catch (Exception e) {
                    FileLog.e(e);
                }
                for (String key : prefs().getAll().keySet()) {
                    if (!key.startsWith("u_") || q.isEmpty()) continue;
                    TLRPC.User u = person(Long.parseLong(key.substring(2)));
                    if ((u.username + " " + u.first_name).toLowerCase(Locale.ROOT).contains(q)) {
                        found.results.add(peer(u.id));
                        found.users.add(u);
                    }
                }
                reply(done, doneAt, found, null);
            });
            return true;
        }
        if (request instanceof TLRPC.TL_contacts_resolveUsername) {
            String name = ((TLRPC.TL_contacts_resolveUsername) request).username;
            net.execute(() -> {
                try {
                    loadProfiles();
                } catch (Exception e) {
                    FileLog.e(e);
                }
                for (String key : prefs().getAll().keySet()) {
                    if (!key.startsWith("u_")) continue;
                    TLRPC.User u = person(Long.parseLong(key.substring(2)));
                    if (u.username.equalsIgnoreCase(name)) {
                        TLRPC.TL_contacts_resolvedPeer found = new TLRPC.TL_contacts_resolvedPeer();
                        found.peer = peer(u.id);
                        found.users.add(u);
                        reply(done, doneAt, found, null);
                        return;
                    }
                }
                reply(done, doneAt, null, error("USERNAME_NOT_OCCUPIED"));
            });
            return true;
        }
        TLObject answer = answer(request);
        if (answer != null) reply(done, doneAt, answer, null);
        return true;
    }

    private static TLObject answer(TLObject request) {
        if (request instanceof TLRPC.TL_messages_getDialogs) return new TLRPC.TL_messages_dialogs();
        if (request instanceof TLRPC.TL_messages_getHistory) return new TLRPC.TL_messages_messages();
        if (request instanceof TLRPC.TL_contacts_getContacts) return new TLRPC.TL_contacts_contacts();
        if (request instanceof TL_stars.TL_payments_getStarsStatus && !((TL_stars.TL_payments_getStarsStatus) request).ton) {
            TL_stars.TL_payments_starsStatus r = new TL_stars.TL_payments_starsStatus();
            TL_stars.TL_starsAmount a = new TL_stars.TL_starsAmount();
            a.amount = myId() == OWNER ? 4_000_000 : 0;
            r.balance = a;
            return r;
        }
        if (request instanceof TLRPC.TL_users_getFullUser) {
            TLRPC.InputUser in = ((TLRPC.TL_users_getFullUser) request).id;
            long id = in instanceof TLRPC.TL_inputUserSelf ? myId() : in.user_id;
            if (!known(id)) return null;
            TLRPC.TL_userFull full = new TLRPC.TL_userFull();
            full.id = id;
            full.settings = new TLRPC.TL_peerSettings();
            full.notify_settings = new TLRPC.TL_peerNotifySettings();
            if (id == OWNER) {
                full.stars_rating = new TL_stars.Tl_starsRating();
                full.stars_rating.level = 46;
                full.flags2 |= 1 << 17;
            }
            TLRPC.User u = person(id);
            if (u.bot_verification_icon == MAJOR) {
                org.telegram.tgnet.tl.TL_bots.BotVerification v = new org.telegram.tgnet.tl.TL_bots.BotVerification();
                v.bot_id = OWNER;
                v.icon = MAJOR;
                v.description = new TLRPC.TL_textWithEntities();
                v.description.text = "این کاربر از طرف سازمان «Lira Major» تأیید شد.";
                full.bot_verification = v;
                full.flags2 |= 1 << 12;
            }
            TLRPC.TL_users_userFull r = new TLRPC.TL_users_userFull();
            r.full_user = full;
            r.users.add(u);
            return r;
        }
        return null;
    }
}
