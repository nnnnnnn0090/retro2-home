package io.github.nnnnnnn0090.retro2.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.text.TextPaint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

/**
 * メニュー。3 列 × 4 段に 12 個の枠を並べる。上に題、下に操作の案内。
 * 選んでいる枠は色の付いた角丸で囲み、左上に本体キーの番号を出す。
 */
final class MenuView extends View {
    static final int COLS = 3, ROWS = 4;

    interface Listener {
        void onSlotTap(int i);

        void onSlotLongPress(int i);
    }

    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final int accent, onAccent, accentBox, onAccentBox;
    private final GestureDetector gestures;
    private Listener listener;

    private Slots.Slot[] slots = new Slots.Slot[0];
    private int focus;
    private final RectF[] cells = new RectF[Slots.COUNT];
    private int topInset, bottomInset;

    MenuView(Context c, int accent, int onAccent, int accentBox, int onAccentBox) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        this.accent = accent;
        this.onAccent = onAccent;
        this.accentBox = accentBox;
        this.onAccentBox = onAccentBox;
        for (int i = 0; i < cells.length; i++) cells[i] = new RectF();
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                int i = hit(e);
                if (i >= 0 && listener != null) {
                    setFocus(i);
                    listener.onSlotTap(i);
                }
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                int i = hit(e);
                if (i >= 0 && listener != null) {
                    setFocus(i);
                    listener.onSlotLongPress(i);
                }
            }
        });
    }

    void setListener(Listener l) { listener = l; }

    void setSlots(Slots.Slot[] s) {
        slots = s;
        invalidate();
    }

    void setInsets(int top, int bottom) {
        topInset = top;
        bottomInset = bottom;
        invalidate();
    }

    int getFocus() { return focus; }

    void setFocus(int i) {
        focus = Math.max(0, Math.min(Slots.COUNT - 1, i));
        invalidate();
    }

    /** 十字キーで動かす。端では反対側に回る。 */
    void move(int dx, int dy) {
        int col = focus % COLS, row = focus / COLS;
        col = (col + dx + COLS) % COLS;
        row = (row + dy + ROWS) % ROWS;
        setFocus(row * COLS + col);
    }

    private int hit(MotionEvent e) {
        for (int i = 0; i < cells.length; i++) if (cells[i].contains(e.getX(), e.getY())) return i;
        return -1;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float pad = 12 * dp;

        // 題
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        paint.setTextSize(26 * dp);
        paint.setColor(0xffffffff);
        float titleBase = topInset + 52 * dp;
        c.drawText("メニュー", 24 * dp, titleBase, paint);
        // 選んでいる枠の名前（右上）
        if (focus < slots.length) {
            paint.setTextAlign(Paint.Align.RIGHT);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(15 * dp);
            paint.setColor(accent);
            Slots.Slot s = slots[focus];
            String name = !s.isEmpty() ? s.label : s.custom ? "（空き）" : Slots.defaultLabel(focus) + "（なし）";
            c.drawText(TextUtils.ellipsize(name, paint, w / 2, TextUtils.TruncateAt.END).toString(), w - 24 * dp, titleBase, paint);
        }

        // 下の案内
        float guideH = 52 * dp, guideTop = h - bottomInset - guideH;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(13 * dp);
        paint.setColor(0xb3ffffff);
        c.drawText("1〜9・＊・0・＃ ですぐ開く　OK 長押しで入れ替え", w / 2, guideTop + guideH / 2 + 5 * dp, paint);

        // 枠
        float gridTop = titleBase + 20 * dp, gridBottom = guideTop;
        float cw = (w - pad * 2) / COLS, ch = (gridBottom - gridTop) / ROWS;
        float icon = Math.min(56 * dp, ch * 0.5f);
        for (int i = 0; i < Slots.COUNT && i < slots.length; i++) {
            int col = i % COLS, row = i / COLS;
            RectF r = cells[i];
            r.set(pad + col * cw, gridTop + row * ch, pad + (col + 1) * cw, gridTop + (row + 1) * ch);
            boolean on = i == focus;
            RectF box = new RectF(r.left + 4 * dp, r.top + 4 * dp, r.right - 4 * dp, r.bottom - 4 * dp);
            if (on) {
                paint.setColor(accentBox);
                c.drawRoundRect(box, 22 * dp, 22 * dp, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * dp);
                paint.setColor(accent);
                c.drawRoundRect(box, 22 * dp, 22 * dp, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            Slots.Slot s = slots[i];
            float sz = on ? icon * 1.1f : icon;
            float ix = r.centerX() - sz / 2, iy = r.top + (ch - sz - 26 * dp) / 2;
            if (s.icon != null) {
                Drawable d = s.icon;
                d.setBounds((int) ix, (int) iy, (int) (ix + sz), (int) (iy + sz));
                d.setAlpha(255);
                d.draw(c);
            } else {
                // 空き・アプリが無い枠は点線の丸
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.5f * dp);
                paint.setColor(0x80ffffff);
                paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{5 * dp, 4 * dp}, 0));
                c.drawCircle(r.centerX(), iy + sz / 2, sz / 2 - dp, paint);
                paint.setPathEffect(null);
                paint.setStyle(Paint.Style.FILL);
            }
            // 名前
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            paint.setTextSize(13 * dp);
            paint.setColor(on ? onAccentBox : 0xffffffff);
            String label = s.isEmpty() ? (s.custom ? "空き" : Slots.defaultLabel(i)) : s.label;
            label = TextUtils.ellipsize(label, paint, cw - 12 * dp, TextUtils.TruncateAt.END).toString();
            c.drawText(label, r.centerX(), iy + sz + 22 * dp, paint);
            // 番号（左上の丸）
            float bx = box.left + 16 * dp, by = box.top + 16 * dp;
            paint.setColor(on ? accent : 0x33ffffff);
            c.drawCircle(bx, by, 11 * dp, paint);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(12 * dp);
            paint.setColor(on ? onAccent : 0xe6ffffff);
            c.drawText(Slots.KEYS[i], bx, by - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return gestures.onTouchEvent(e) || super.onTouchEvent(e);
    }
}
