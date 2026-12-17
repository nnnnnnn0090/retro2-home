package io.github.nnnnnnn0090.retro2.home;

import android.app.AlarmManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import java.util.Calendar;
import java.util.Locale;

/**
 * 待受画面。壁紙の上に、大きな時計・日付・次のアラームと、下にソフトキーの帯（履歴・メニュー・連絡先）を描く。
 */
final class StandbyView extends View {
    static final int AREA_LEFT = 0, AREA_CENTER = 1, AREA_RIGHT = 2, AREA_CLOCK = 3;

    interface Listener {
        void onStandbyTap(int area);

        void onStandbyLongPress();
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final int accent, onAccent;
    private Listener listener;
    private final GestureDetector gestures;

    private final RectF[] keys = {new RectF(), new RectF(), new RectF()};
    private final RectF clockRect = new RectF();
    private int pressed = -1;
    private int bottomInset;

    StandbyView(Context c, int accent, int onAccent) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        this.accent = accent;
        this.onAccent = onAccent;
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (listener == null) return false;
                for (int i = 0; i < keys.length; i++) {
                    if (keys[i].contains(e.getX(), e.getY())) {
                        listener.onStandbyTap(i);
                        return true;
                    }
                }
                if (clockRect.contains(e.getX(), e.getY())) listener.onStandbyTap(AREA_CLOCK);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                for (RectF k : keys) if (k.contains(e.getX(), e.getY())) return;
                if (listener != null) listener.onStandbyLongPress();
            }
        });
    }

    void setListener(Listener l) { listener = l; }

    void setBottomInset(int px) {
        bottomInset = px;
        invalidate();
    }

    /** 本体キーで押したときに、ソフトキーを一瞬押した見た目にする。 */
    void flash(int area) {
        pressed = area;
        invalidate();
        postDelayed(() -> {
            pressed = -1;
            invalidate();
        }, 150);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        Calendar now = Calendar.getInstance();

        // 文字が壁紙に埋もれないよう、上と下を少し暗くする
        paint.setShader(new LinearGradient(0, 0, 0, h * 0.55f, 0x66000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.55f, paint);
        float barH = 64 * dp, barTop = h - bottomInset - barH;
        paint.setShader(new LinearGradient(0, barTop - 80 * dp, 0, h, 0x00000000, 0xAA000000, Shader.TileMode.CLAMP));
        c.drawRect(0, barTop - 80 * dp, w, h, paint);
        paint.setShader(null);

        // 時計
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setShadowLayer(8 * dp, 0, 2 * dp, 0x99000000);
        paint.setColor(0xffffffff);
        paint.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        paint.setTextSize(92 * dp);
        String time = DateFormat.format(DateFormat.is24HourFormat(getContext()) ? "H:mm" : "h:mm", now).toString();
        float clockBase = h * 0.24f + 92 * dp * 0.36f;
        c.drawText(time, w / 2, clockBase, paint);
        clockRect.set(0, clockBase - 92 * dp, w, clockBase + 70 * dp);

        // 日付（12月17日（木））
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(22 * dp);
        String[] wd = {"日", "月", "火", "水", "木", "金", "土"};
        int dow = now.get(Calendar.DAY_OF_WEEK) - 1;
        String date = String.format(Locale.JAPAN, "%d月%d日（%s）", now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH), wd[dow]);
        c.drawText(date, w / 2, clockBase + 40 * dp, paint);

        // 次のアラーム
        AlarmManager am = getContext().getSystemService(AlarmManager.class);
        AlarmManager.AlarmClockInfo next = am != null ? am.getNextAlarmClock() : null;
        if (next != null) {
            Calendar a = Calendar.getInstance();
            a.setTimeInMillis(next.getTriggerTime());
            boolean today = a.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) && a.get(Calendar.YEAR) == now.get(Calendar.YEAR);
            String s = "⏰ " + DateFormat.format("H:mm", a) + (today ? "" : "（" + wd[a.get(Calendar.DAY_OF_WEEK) - 1] + "）");
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(16 * dp);
            paint.setColor(0xe6ffffff);
            c.drawText(s, w / 2, clockBase + 70 * dp, paint);
        }
        paint.clearShadowLayer();

        drawSoftKeys(c, w, barTop, barH);
    }

    /** 下の帯。左「◀ 履歴」、真ん中「メニュー」（OK キー）、右「連絡先 ▶」。 */
    private void drawSoftKeys(Canvas c, float w, float top, float h) {
        float cy = top + h / 2;
        float pillW = 132 * dp, pillH = 44 * dp;
        keys[AREA_CENTER].set(w / 2 - pillW / 2, cy - pillH / 2, w / 2 + pillW / 2, cy + pillH / 2);
        keys[AREA_LEFT].set(0, top, keys[AREA_CENTER].left, top + h);
        keys[AREA_RIGHT].set(keys[AREA_CENTER].right, top, w, top + h);

        paint.setColor(pressed == AREA_CENTER ? onAccent : accent);
        c.drawRoundRect(keys[AREA_CENTER], pillH / 2, pillH / 2, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        paint.setTextSize(17 * dp);
        paint.setColor(pressed == AREA_CENTER ? accent : onAccent);
        c.drawText("メニュー", w / 2, cy - (paint.ascent() + paint.descent()) / 2, paint);

        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(16 * dp);
        paint.setShadowLayer(6 * dp, 0, 1 * dp, 0x99000000);
        float base = cy - (paint.ascent() + paint.descent()) / 2;
        paint.setColor(pressed == AREA_LEFT ? accent : 0xffffffff);
        c.drawText("◀ 履歴", keys[AREA_LEFT].centerX(), base, paint);
        paint.setColor(pressed == AREA_RIGHT ? accent : 0xffffffff);
        c.drawText("連絡先 ▶", keys[AREA_RIGHT].centerX(), base, paint);
        paint.clearShadowLayer();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return gestures.onTouchEvent(e) || super.onTouchEvent(e);
    }
}
