package io.github.nnnnnnn0090.retro2.home;

import android.app.Activity;
import android.app.role.RoleManager;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * ガラケー風のホーム。
 * 待受（時計）→ OK でメニュー（3×4 の枠）→「アプリ一覧」。本体キーだけで操作でき、タッチでも使える。
 */
public final class Home extends Activity implements StandbyView.Listener, MenuView.Listener {
    private static final int STANDBY = 0, MENU = 1, APPS = 2, PICK = 3;

    private int state = STANDBY;
    /** 入れ替え中の枠 */
    private int pickSlot = -1;
    /** アプリ一覧をどこから開いたか（戻る先） */
    private int appsFrom = MENU;

    private StandbyView standby;
    private MenuView menu;
    private FrameLayout overlay;
    private LinearLayout listPanel;
    private TextView listTitle;
    private ListView list;
    private final AppAdapter adapter = new AppAdapter();
    private Slots.Slot[] slots;

    private int accent, onAccent, accentBox, onAccentBox, ripple;
    private float density;

    private final BroadcastReceiver ticker = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            standby.invalidate();
        }
    };

    private final OnBackInvokedCallback back = this::goBack;
    private boolean backRegistered;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        density = getResources().getDisplayMetrics().density;
        loadColors();

        FrameLayout root = new FrameLayout(this);
        standby = new StandbyView(this, accent, onAccent);
        standby.setListener(this);
        root.addView(standby);

        overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xE0101217);
        overlay.setVisibility(View.GONE);
        menu = new MenuView(this, accent, onAccent, accentBox, onAccentBox);
        menu.setListener(this);
        overlay.addView(menu);
        overlay.addView(buildListPanel());
        root.addView(overlay);

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            Insets i = ins.getInsets(WindowInsets.Type.systemBars());
            standby.setBottomInset(i.bottom);
            menu.setInsets(i.top, i.bottom);
            listPanel.setPadding(i.left, i.top, i.right, i.bottom);
            return ins;
        });
        setContentView(root);
        slots = Slots.loadAll(this);
        menu.setSlots(slots);
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(android.app.AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        registerReceiver(ticker, f, Context.RECEIVER_NOT_EXPORTED);
        standby.invalidate();
        // 前の画面のキーボードが残っていたら閉じる（ホームには文字の入力欄が無い）
        getWindow().getInsetsController().hide(WindowInsets.Type.ime());
        // アプリが入った・消えたときのために、枠を読み直す
        slots = Slots.loadAll(this);
        menu.setSlots(slots);
        if (state == APPS || state == PICK) adapter.reload();
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterReceiver(ticker);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // ホームキーで待受に戻る
        setState(STANDBY, true);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // アプリを開いて戻ってきたら待受から（ガラケーと同じ）
        if (state != STANDBY) setState(STANDBY, false);
    }

    // ---------------------------------------------------------------- 色

    private void loadColors() {
        accent = getColor(android.R.color.system_accent1_200);
        onAccent = getColor(android.R.color.system_accent1_800);
        accentBox = getColor(android.R.color.system_accent1_700);
        onAccentBox = getColor(android.R.color.system_accent1_50);
        ripple = 0x33ffffff;
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        standby.invalidate();
        menu.invalidate();
    }

    // ---------------------------------------------------------------- 画面の切り替え

    private void setState(int s, boolean animate) {
        int old = state;
        state = s;
        if (s == STANDBY) {
            if (overlay.getVisibility() == View.VISIBLE) {
                standby.setVisibility(View.VISIBLE);
                if (animate) {
                    overlay.animate().alpha(0).setDuration(120).withEndAction(() -> {
                        if (state == STANDBY) overlay.setVisibility(View.GONE);
                    }).start();
                } else {
                    overlay.setVisibility(View.GONE);
                }
            }
        } else {
            if (old == STANDBY) {
                overlay.animate().cancel();
                overlay.setVisibility(View.VISIBLE);
                overlay.setAlpha(0);
                overlay.setScaleX(1.04f);
                overlay.setScaleY(1.04f);
                overlay.animate().alpha(1).scaleX(1).scaleY(1).setDuration(160).withEndAction(() -> {
                    // メニューの後ろに待受の文字が透けないように
                    if (state != STANDBY) standby.setVisibility(View.INVISIBLE);
                }).start();
            }
            menu.setVisibility(s == MENU ? View.VISIBLE : View.GONE);
            listPanel.setVisibility(s == APPS || s == PICK ? View.VISIBLE : View.GONE);
            if (s == APPS || s == PICK) {
                listTitle.setText(s == APPS ? "アプリ一覧" : "「" + Slots.KEYS[pickSlot] + "」に入れるアプリ");
                adapter.reload();
                list.setSelection(0);
                list.requestFocus();
            }
        }
        updateBack();
    }

    private void updateBack() {
        boolean want = state != STANDBY;
        if (want == backRegistered) return;
        OnBackInvokedDispatcher d = getOnBackInvokedDispatcher();
        if (want) d.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back);
        else d.unregisterOnBackInvokedCallback(back);
        backRegistered = want;
    }

    private void goBack() {
        switch (state) {
            case MENU: setState(STANDBY, true); break;
            case APPS: setState(appsFrom, true); break;
            case PICK: setState(MENU, true); break;
            default: break;
        }
    }

    // ---------------------------------------------------------------- 本体キー

    /** 本体キーの番号（1〜9・＊・0・＃）を枠の番号に。当てはまらなければ -1。 */
    private static int slotOfKey(int k) {
        if (k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_9) return k - KeyEvent.KEYCODE_1;
        if (k == KeyEvent.KEYCODE_STAR) return 9;
        if (k == KeyEvent.KEYCODE_0) return 10;
        if (k == KeyEvent.KEYCODE_POUND) return 11;
        return -1;
    }

    private static boolean isOk(int k) {
        return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        int rep = e.getRepeatCount();
        switch (state) {
            case STANDBY:
                if (rep > 0) return true;
                if (slotOfKey(k) >= 0) {
                    // 数字を押したら、その番号を入れて電話をかける画面へ
                    char ch = k == KeyEvent.KEYCODE_STAR ? '*' : k == KeyEvent.KEYCODE_POUND ? '#' : (char) ('0' + k - KeyEvent.KEYCODE_0);
                    start(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", String.valueOf(ch), null)));
                    return true;
                }
                if (isOk(k)) {
                    // 離したときに開く（押したままメニューに入って、長押し扱いにならないように）
                    e.startTracking();
                    standby.flash(StandbyView.AREA_CENTER);
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                        standby.flash(StandbyView.AREA_LEFT);
                        openCallLog();
                        return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        standby.flash(StandbyView.AREA_RIGHT);
                        openSlot(3);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_UP:
                        openSlot(1);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        expandNotifications();
                        return true;
                    case KeyEvent.KEYCODE_CALL:
                        start(new Intent(Intent.ACTION_CALL_BUTTON));
                        return true;
                }
                break;
            case MENU:
                int s = slotOfKey(k);
                if (s >= 0) {
                    if (rep == 0) {
                        menu.setFocus(s);
                        activate(s);
                    }
                    return true;
                }
                if (isOk(k)) {
                    if (rep == 0) e.startTracking();
                    return true;
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: menu.move(-1, 0); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: menu.move(1, 0); return true;
                    case KeyEvent.KEYCODE_DPAD_UP: menu.move(0, -1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: menu.move(0, 1); return true;
                    case KeyEvent.KEYCODE_DEL:
                        if (rep == 0) goBack();
                        return true;
                }
                break;
            case APPS:
            case PICK:
                if (k == KeyEvent.KEYCODE_DEL) {
                    if (rep == 0) goBack();
                    return true;
                }
                if (isOk(k) && !list.hasFocus()) {
                    list.requestFocus();
                    return true;
                }
                break;
        }
        return super.onKeyDown(k, e);
    }

    @Override
    public boolean onKeyLongPress(int k, KeyEvent e) {
        if (state == MENU && isOk(k)) {
            openPicker(menu.getFocus());
            return true;
        }
        return super.onKeyLongPress(k, e);
    }

    @Override
    public boolean onKeyUp(int k, KeyEvent e) {
        if (state == STANDBY && isOk(k)) {
            if (e.isTracking() && !e.isCanceled()) openMenu();
            return true;
        }
        if (state == MENU && isOk(k)) {
            if ((e.getFlags() & KeyEvent.FLAG_CANCELED_LONG_PRESS) == 0 && e.isTracking()) activate(menu.getFocus());
            return true;
        }
        return super.onKeyUp(k, e);
    }

    // ---------------------------------------------------------------- 待受・メニューの操作

    @Override
    public void onStandbyTap(int area) {
        switch (area) {
            case StandbyView.AREA_LEFT: openCallLog(); break;
            case StandbyView.AREA_CENTER: openMenu(); break;
            case StandbyView.AREA_RIGHT: openSlot(3); break;
            case StandbyView.AREA_CLOCK: openSlot(8); break;
        }
    }

    @Override
    public void onStandbyLongPress() {
        try {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER), "壁紙"));
        } catch (ActivityNotFoundException e) {
            toast("壁紙を変えるアプリがありません");
        }
    }

    private void openMenu() {
        menu.setFocus(4); // 真ん中（5）から
        setState(MENU, true);
    }

    @Override
    public void onSlotTap(int i) {
        activate(i);
    }

    @Override
    public void onSlotLongPress(int i) {
        openPicker(i);
    }

    /** 枠を開く。「アプリ一覧」は一覧へ、空きなら入れるアプリを選ぶ画面へ。 */
    private void activate(int i) {
        Slots.Slot s = slots[i];
        if (i == Slots.ALL_APPS && !s.custom) {
            appsFrom = MENU;
            setState(APPS, true);
        } else if (s.launch == null) {
            openPicker(i);
        } else {
            start(s.launch);
        }
    }

    /** 待受のキーから、メニューの枠の役割（連絡先など）を開く。 */
    private void openSlot(int i) {
        Slots.Slot s = Slots.load(this, i);
        if (s.launch != null) start(s.launch);
        else toast(Slots.defaultLabel(i) + "のアプリが見つかりません");
    }

    private void openCallLog() {
        Intent i = new Intent(Intent.ACTION_VIEW, CallLog.Calls.CONTENT_URI);
        if (i.resolveActivity(getPackageManager()) == null) i = new Intent(Intent.ACTION_CALL_BUTTON);
        start(i);
    }

    private void openPicker(int i) {
        pickSlot = i;
        setState(PICK, true);
    }

    private void expandNotifications() {
        try {
            StatusBarManager sbm = getSystemService(StatusBarManager.class);
            StatusBarManager.class.getMethod("expandNotificationsPanel").invoke(sbm);
        } catch (Exception e) {
            toast("通知を開けませんでした");
        }
    }

    private void start(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            toast("開けませんでした");
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ---------------------------------------------------------------- アプリ一覧

    private View buildListPanel() {
        listPanel = new LinearLayout(this);
        listPanel.setOrientation(LinearLayout.VERTICAL);
        listPanel.setVisibility(View.GONE);
        listTitle = new TextView(this);
        listTitle.setTextSize(24);
        listTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        listTitle.setTextColor(0xffffffff);
        listTitle.setPadding(dp(24), dp(22), dp(24), dp(12));
        listTitle.setSingleLine(true);
        listTitle.setEllipsize(TextUtils.TruncateAt.END);
        listPanel.addView(listTitle);
        list = new ListView(this);
        list.setAdapter(adapter);
        list.setDivider(null);
        list.setPadding(dp(8), 0, dp(8), dp(16));
        list.setClipToPadding(false);
        GradientDrawable sel = new GradientDrawable();
        sel.setColor(accentBox);
        sel.setCornerRadius(dp(18));
        list.setSelector(sel);
        list.setDrawSelectorOnTop(false);
        list.setItemsCanFocus(false);
        list.setOnItemClickListener((p, v, pos, id) -> onListItem(pos));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            AppItem it = adapter.getItem(pos);
            if (it.cn == null) return false;
            start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", it.cn.getPackageName(), null)));
            return true;
        });
        listPanel.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return listPanel;
    }

    private void onListItem(int pos) {
        AppItem it = adapter.getItem(pos);
        if (it.special == AppItem.SET_HOME) {
            requestHomeRole();
            return;
        }
        if (state == APPS) {
            start(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(it.cn));
            return;
        }
        // 入れ替え
        if (it.special == AppItem.RESET) Slots.reset(this, pickSlot);
        else if (it.special == AppItem.CLEAR) Slots.clear(this, pickSlot);
        else Slots.set(this, pickSlot, it.cn);
        slots = Slots.loadAll(this);
        menu.setSlots(slots);
        menu.setFocus(pickSlot);
        setState(MENU, true);
    }

    private boolean isDefaultHome() {
        RoleManager rm = getSystemService(RoleManager.class);
        return rm != null && rm.isRoleHeld(RoleManager.ROLE_HOME);
    }

    private void requestHomeRole() {
        RoleManager rm = getSystemService(RoleManager.class);
        try {
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 1);
                return;
            }
        } catch (ActivityNotFoundException ignored) {
        }
        start(new Intent(Settings.ACTION_HOME_SETTINGS));
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    private static final class AppItem {
        static final int APP = 0, RESET = 1, CLEAR = 2, SET_HOME = 3;
        final int special;
        final String label;
        final ComponentName cn;
        final ResolveInfo ri;

        AppItem(int special, String label, ComponentName cn, ResolveInfo ri) {
            this.special = special;
            this.label = label;
            this.cn = cn;
            this.ri = ri;
        }
    }

    private final class AppAdapter extends BaseAdapter {
        private final List<AppItem> items = new ArrayList<>();
        private final HashMap<ComponentName, Drawable> icons = new HashMap<>();

        void reload() {
            items.clear();
            PackageManager pm = getPackageManager();
            if (!isDefaultHome()) {
                // この ROM は、既定のホームでないアプリにはカメラやブラウザなどの一部のアプリを見せない
                items.add(new AppItem(AppItem.SET_HOME, "ホームに設定（全アプリを表示）", null, null));
            }
            if (state == PICK) {
                items.add(new AppItem(AppItem.RESET, "既定に戻す（" + Slots.defaultLabel(pickSlot) + "）", null, null));
                items.add(new AppItem(AppItem.CLEAR, "空きにする", null, null));
            }
            List<ResolveInfo> ris = pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
            List<AppItem> apps = new ArrayList<>();
            for (ResolveInfo r : ris) {
                if (r.activityInfo.packageName.equals(getPackageName())) continue;
                ComponentName cn = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
                apps.add(new AppItem(AppItem.APP, r.loadLabel(pm).toString(), cn, r));
            }
            Collator col = Collator.getInstance(Locale.JAPANESE);
            apps.sort((a, b) -> col.compare(a.label, b.label));
            items.addAll(apps);
            notifyDataSetChanged();
        }

        @Override
        public int getCount() { return items.size(); }

        @Override
        public AppItem getItem(int p) { return items.get(p); }

        @Override
        public long getItemId(int p) { return p; }

        @Override
        public View getView(int p, View v, ViewGroup parent) {
            LinearLayout row;
            if (v == null) {
                row = new LinearLayout(Home.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(10), dp(16), dp(10));
                row.setMinimumHeight(dp(64));
                ImageView iv = new ImageView(Home.this);
                row.addView(iv, new LinearLayout.LayoutParams(dp(44), dp(44)));
                TextView tv = new TextView(Home.this);
                tv.setTextSize(17);
                tv.setTextColor(0xffffffff);
                tv.setPadding(dp(16), 0, 0, 0);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            } else {
                row = (LinearLayout) v;
            }
            AppItem it = items.get(p);
            ImageView iv = (ImageView) row.getChildAt(0);
            TextView tv = (TextView) row.getChildAt(1);
            tv.setText(it.label);
            if (it.ri != null) {
                Drawable d = icons.get(it.cn);
                if (d == null) {
                    d = it.ri.loadIcon(getPackageManager());
                    icons.put(it.cn, d);
                }
                iv.setImageDrawable(d);
                tv.setTextColor(0xffffffff);
            } else {
                iv.setImageDrawable(new ColorDrawable(0));
                tv.setTextColor(accent);
            }
            return row;
        }
    }
}
