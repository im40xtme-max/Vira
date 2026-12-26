package org.telegram.messenger;

import android.content.SharedPreferences;

import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.RequestDelegateTimestamp;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Offline demo: a local owner account and canned answers. Nothing leaves the phone. */
public class LiraOffline {
    public static final boolean OFFLINE = true;
    private static final long ID = 888888L;
    private static final long PHOTO = 7000001L;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("lira", 0);
    }

    public static TLRPC.User owner() {
        TLRPC.TL_user u = new TLRPC.TL_user();
        u.id = ID;
        u.first_name = "Onwards Lira";
        u.username = "Lira";
        u.phone = "888888";
        u.self = true;
        u.verified = true;
        u.premium = true;
        u.status = new TLRPC.TL_userStatusOnline();
        u.status.expires = Integer.MAX_VALUE;
        TLRPC.TL_userProfilePhoto p = new TLRPC.TL_userProfilePhoto();
        p.photo_id = PHOTO;
        p.dc_id = 2;
        p.photo_small = new TLRPC.TL_fileLocationToBeDeprecated();
        p.photo_small.volume_id = -PHOTO;
        p.photo_small.local_id = 'a';
        p.photo_big = new TLRPC.TL_fileLocationToBeDeprecated();
        p.photo_big.volume_id = -PHOTO;
        p.photo_big.local_id = 'c';
        u.photo = p;
        // access_hash, first_name, username, phone, photo, status
        u.flags = 1 | 2 | 8 | 16 | 32 | 64;
        return u;
    }

    private static final String[] NAMES = {"علی رضایی", "سارا محمدی", "رضا کریمی", "مریم احمدی", "کاربر آزمایشی"};
    private static final String[] TEXTS = {"سلام، خوبی؟", "فایل‌ها رو دیدی؟", "یه پیشنهاد ویژه دارم", "فردا می‌بینمت", "این یک پیام نمایشی است"};
    private static final long FIRST = 900001L;
    /** Marker icon id for the Major tag, drawn with res/drawable/lira_major. */
    public static final long MAJOR = 777001L;

    private static boolean isDemo(long id) {
        return id >= FIRST && id < FIRST + NAMES.length;
    }

    public static TLRPC.User demo(long id) {
        TLRPC.TL_user u = new TLRPC.TL_user();
        u.id = id;
        u.access_hash = id;
        u.first_name = NAMES[(int) (id - FIRST)];
        u.username = "demo" + (id - FIRST + 1);
        u.status = new TLRPC.TL_userStatusRecently();
        // access_hash, first_name, username, status
        u.flags = 1 | 2 | 8 | 64;
        String tag = prefs().getString("tag_" + id, "");
        u.scam = tag.equals("scam");
        u.fake = tag.equals("fake");
        u.verified = tag.equals("verified");
        if (tag.equals("major")) {
            u.bot_verification_icon = MAJOR;
            u.flags2 |= 1 << 14;
        }
        return u;
    }

    /** Owner only: tag is "scam", "fake", "verified", "major" or "" to clear. */
    public static void setTag(long id, String tag) {
        if (!isDemo(id)) return;
        prefs().edit().putString("tag_" + id, tag).apply();
        TLRPC.User u = demo(id);
        MessagesController.getInstance(0).putUser(u, false);
        java.util.ArrayList<TLRPC.User> users = new java.util.ArrayList<>();
        users.add(u);
        MessagesStorage.getInstance(0).putUsersAndChats(users, null, true, true);
        NotificationCenter.getInstance(0).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
        MessagesController.getInstance(0).loadFullUser(u, 0, true);
    }

    private static void addDemoChats() {
        java.util.ArrayList<TLRPC.User> users = new java.util.ArrayList<>();
        java.util.ArrayList<TLRPC.Update> updates = new java.util.ArrayList<>();
        int now = (int) (System.currentTimeMillis() / 1000);
        int last = prefs().getInt("last_id", 0);
        for (int i = 0; i < NAMES.length; i++) {
            long id = FIRST + i;
            users.add(demo(id));
            TLRPC.TL_message m = new TLRPC.TL_message();
            m.id = ++last;
            m.date = now - (NAMES.length - i) * 60;
            m.message = TEXTS[i];
            m.peer_id = new TLRPC.TL_peerUser();
            m.peer_id.user_id = id;
            m.from_id = new TLRPC.TL_peerUser();
            m.from_id.user_id = id;
            m.dialog_id = id;
            m.flags = 256;
            org.telegram.tgnet.tl.TL_update.TL_updateNewMessage up = new org.telegram.tgnet.tl.TL_update.TL_updateNewMessage();
            up.message = m;
            updates.add(up);
        }
        prefs().edit().putInt("last_id", last).putBoolean("demo_chats", true).apply();
        MessagesController.getInstance(0).putUsers(users, false);
        MessagesStorage.getInstance(0).putUsersAndChats(users, null, true, true);
        Utilities.stageQueue.postRunnable(() -> MessagesController.getInstance(0).processUpdateArray(updates, users, null, false, now));
    }

    /** Called from LaunchActivity: puts the photo in the cache and writes the first saved message. */
    public static void seed() {
        AndroidUtilities.runOnUIThread(() -> {
            try {
                TLRPC.User u = owner();
                copy(FileLoader.getInstance(0).getPathToAttach(u.photo.photo_small, true));
                copy(FileLoader.getInstance(0).getPathToAttach(u.photo.photo_big, true));
                if (!prefs().getBoolean("seeded", false)) {
                    prefs().edit().putBoolean("seeded", true).apply();
                    SendMessagesHelper.getInstance(0).sendMessage(SendMessagesHelper.SendMessageParams.of("به Lira خوش آمدید", ID));
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        }, 1500);
        AndroidUtilities.runOnUIThread(() -> {
            if (!prefs().getBoolean("demo_chats", false)) addDemoChats();
        }, 3500);
    }

    private static void copy(File to) throws Exception {
        if (to.exists()) return;
        try (InputStream in = ApplicationLoader.applicationContext.getAssets().open("lira_owner.jpg");
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
    }

    public static boolean handle(TLObject request, RequestDelegate done, RequestDelegateTimestamp doneAt) {
        TLObject answer = answer(request);
        if (answer != null) {
            Utilities.stageQueue.postRunnable(() -> {
                if (done != null) done.run(answer, null);
                else if (doneAt != null) doneAt.run(answer, null, System.currentTimeMillis());
            }, 200);
        }
        return true;
    }

    private static TLObject answer(TLObject request) {
        if (request instanceof TLRPC.TL_messages_sendMessage) {
            int id = prefs().getInt("last_id", 0) + 1;
            prefs().edit().putInt("last_id", id).apply();
            TLRPC.TL_updateShortSentMessage r = new TLRPC.TL_updateShortSentMessage();
            r.out = true;
            r.id = id;
            r.date = (int) (System.currentTimeMillis() / 1000);
            return r;
        }
        if (request instanceof TLRPC.TL_messages_getDialogs) return new TLRPC.TL_messages_dialogs();
        if (request instanceof TLRPC.TL_messages_getHistory) return new TLRPC.TL_messages_messages();
        if (request instanceof TLRPC.TL_contacts_getContacts) return new TLRPC.TL_contacts_contacts();
        if (request instanceof TL_stars.TL_payments_getStarsStatus && !((TL_stars.TL_payments_getStarsStatus) request).ton) {
            TL_stars.TL_payments_starsStatus r = new TL_stars.TL_payments_starsStatus();
            TL_stars.TL_starsAmount a = new TL_stars.TL_starsAmount();
            a.amount = 4_000_000;
            r.balance = a;
            return r;
        }
        if (request instanceof TLRPC.TL_users_getFullUser && ((TLRPC.TL_users_getFullUser) request).id instanceof TLRPC.TL_inputUserSelf) {
            TLRPC.TL_userFull full = new TLRPC.TL_userFull();
            full.id = ID;
            full.settings = new TLRPC.TL_peerSettings();
            full.notify_settings = new TLRPC.TL_peerNotifySettings();
            full.stars_rating = new TL_stars.Tl_starsRating();
            full.stars_rating.level = 46;
            full.flags2 |= 1 << 17;
            TLRPC.TL_users_userFull r = new TLRPC.TL_users_userFull();
            r.full_user = full;
            r.users.add(owner());
            return r;
        }
        if (request instanceof TLRPC.TL_users_getFullUser && ((TLRPC.TL_users_getFullUser) request).id instanceof TLRPC.TL_inputUser) {
            long id = ((TLRPC.TL_users_getFullUser) request).id.user_id;
            if (isDemo(id)) {
                TLRPC.TL_userFull full = new TLRPC.TL_userFull();
                full.id = id;
                full.settings = new TLRPC.TL_peerSettings();
                full.notify_settings = new TLRPC.TL_peerNotifySettings();
                if (prefs().getString("tag_" + id, "").equals("major")) {
                    org.telegram.tgnet.tl.TL_bots.BotVerification v = new org.telegram.tgnet.tl.TL_bots.BotVerification();
                    v.bot_id = ID;
                    v.icon = MAJOR;
                    v.description = new TLRPC.TL_textWithEntities();
                    v.description.text = "این کاربر از طرف سازمان «Lira Major» تأیید شد.";
                    full.bot_verification = v;
                    full.flags2 |= 1 << 12;
                }
                TLRPC.TL_users_userFull r = new TLRPC.TL_users_userFull();
                r.full_user = full;
                r.users.add(demo(id));
                return r;
            }
        }
        return null;
    }
}
