package io.github.nnnnnnn0090.retro2.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;

import java.util.List;

/**
 * メニューの 12 個の枠（1〜9・＊・0・＃）。
 * 既定は「電話」「メッセージ」…のように役割で決め、その役割のアプリを端末から探す。
 * 長押しで好きなアプリに入れ替えられる（設定に保存）。
 */
final class Slots {
    static final int COUNT = 12;
    /** 枠の番号に対応する本体キーの表示 */
    static final String[] KEYS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "＊", "0", "＃"};
    /** 「アプリ一覧」の枠（このアプリの中の画面を開く） */
    static final int ALL_APPS = 11;

    private static final String[] LABELS = {
            "電話", "メッセージ", "メール", "連絡先", "ブラウザ", "カメラ",
            "アルバム", "音楽", "時計", "カレンダー", "設定", "アプリ一覧",
    };

    private static final String PREF = "slot_";
    /** 枠を空にしたときの保存値 */
    private static final String EMPTY = "-";

    static final class Slot {
        final int index;
        final String label;
        final Drawable icon;
        /** 開く Intent。空の枠・「アプリ一覧」は null。 */
        final Intent launch;
        final boolean custom;

        Slot(int index, String label, Drawable icon, Intent launch, boolean custom) {
            this.index = index;
            this.label = label;
            this.icon = icon;
            this.launch = launch;
            this.custom = custom;
        }

        boolean isEmpty() {
            return launch == null && index != ALL_APPS;
        }
    }

    private Slots() {
    }

    /** 役割ごとに、そのアプリを探すための Intent（前のものほど優先）。 */
    private static Intent[] roleIntents(int i) {
        switch (i) {
            case 0: return new Intent[]{new Intent(Intent.ACTION_DIAL)};
            case 1: return new Intent[]{main(Intent.CATEGORY_APP_MESSAGING), new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))};
            case 2: return new Intent[]{main(Intent.CATEGORY_APP_EMAIL), new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))};
            case 3: return new Intent[]{main(Intent.CATEGORY_APP_CONTACTS), new Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)};
            case 4: return new Intent[]{main(Intent.CATEGORY_APP_BROWSER), new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))};
            case 5: return new Intent[]{new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)};
            case 6: return new Intent[]{main(Intent.CATEGORY_APP_GALLERY),
                    new Intent(Intent.ACTION_VIEW).setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")};
            case 7: return new Intent[]{main(Intent.CATEGORY_APP_MUSIC),
                    new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("file:///x.mp3"), "audio/*")};
            case 8: return new Intent[]{new Intent(AlarmClock.ACTION_SHOW_ALARMS)};
            case 9: return new Intent[]{main(Intent.CATEGORY_APP_CALENDAR),
                    new Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time"))};
            case 10: return new Intent[]{new Intent(Settings.ACTION_SETTINGS)};
            default: return new Intent[0];
        }
    }

    private static Intent main(String category) {
        return new Intent(Intent.ACTION_MAIN).addCategory(category);
    }

    /** 役割のアプリのパッケージ名。見つからなければ null。 */
    static String rolePackage(Context c, int i) {
        PackageManager pm = c.getPackageManager();
        for (Intent in : roleIntents(i)) {
            // 既定のアプリが決まっていればそれ。決まっていなければ（選択画面になるなら）候補の最初
            ResolveInfo def = pm.resolveActivity(in, PackageManager.MATCH_DEFAULT_ONLY);
            if (def != null && def.activityInfo != null && !"android".equals(def.activityInfo.packageName)
                    && pm.getLaunchIntentForPackage(def.activityInfo.packageName) != null) {
                return def.activityInfo.packageName;
            }
            List<ResolveInfo> all = pm.queryIntentActivities(in, 0);
            for (ResolveInfo r : all) {
                String p = r.activityInfo.packageName;
                if (!p.equals(c.getPackageName()) && pm.getLaunchIntentForPackage(p) != null) return p;
            }
        }
        return null;
    }

    static Slot load(Context c, int i) {
        PackageManager pm = c.getPackageManager();
        SharedPreferences prefs = prefs(c);
        String saved = prefs.getString(PREF + i, null);
        if (EMPTY.equals(saved)) return new Slot(i, "", null, null, true);
        if (saved != null) {
            ComponentName cn = ComponentName.unflattenFromString(saved);
            if (cn != null) {
                try {
                    ActivityInfo ai = pm.getActivityInfo(cn, 0);
                    Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn);
                    return new Slot(i, ai.loadLabel(pm).toString(), ai.loadIcon(pm), launch, true);
                } catch (PackageManager.NameNotFoundException ignored) {
                    // アンインストールされていたら既定に戻す
                }
            }
        }
        if (i == ALL_APPS) return new Slot(i, LABELS[i], c.getDrawable(R.drawable.ic_apps), null, false);
        String pkg = rolePackage(c, i);
        if (pkg == null) return new Slot(i, LABELS[i], null, null, false);
        Drawable icon;
        try {
            icon = pm.getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            icon = null;
        }
        return new Slot(i, LABELS[i], icon, pm.getLaunchIntentForPackage(pkg), false);
    }

    static Slot[] loadAll(Context c) {
        Slot[] s = new Slot[COUNT];
        for (int i = 0; i < COUNT; i++) s[i] = load(c, i);
        return s;
    }

    static void set(Context c, int i, ComponentName cn) {
        prefs(c).edit().putString(PREF + i, cn.flattenToString()).apply();
    }

    static void reset(Context c, int i) {
        prefs(c).edit().remove(PREF + i).apply();
    }

    static void clear(Context c, int i) {
        prefs(c).edit().putString(PREF + i, EMPTY).apply();
    }

    static String defaultLabel(int i) {
        return LABELS[i];
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("home", Context.MODE_PRIVATE);
    }
}
