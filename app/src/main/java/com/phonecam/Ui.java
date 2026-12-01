package com.phonecam;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Мини-дизайн-система: токены цвета, скругления, карточки, чипы, слайдеры.
 * Весь интерфейс собирается кодом — никаких ресурсов, поэтому APK собирается
 * тем же aapt2-вызовом, что и раньше.
 */
public final class Ui {

    public static final int BG = 0xFF080B10;
    public static final int BG_GRADIENT_END = 0xFF0D131C;
    public static final int SURFACE = 0xFF121821;
    public static final int SURFACE_2 = 0xFF1A222D;
    public static final int SURFACE_3 = 0xFF222C39;
    public static final int STROKE = 0xFF232E3B;
    public static final int TEXT = 0xFFEDF2F8;
    public static final int TEXT_DIM = 0xFF97A4B5;
    public static final int TEXT_FAINT = 0xFF6C7A8C;
    public static final int ACCENT = 0xFF3DE3B0;
    public static final int ACCENT_SOFT = 0xFF123A31;
    public static final int ACCENT_PRESSED = 0xFF2FC79A;
    public static final int WARN = 0xFFFFB547;
    public static final int WARN_SOFT = 0xFF3B2C12;
    public static final int DANGER = 0xFFFF6B6B;
    public static final int DANGER_SOFT = 0xFF3D1B1B;

    public static final String FONT = "sans-serif";
    public static final String FONT_MEDIUM = "sans-serif-medium";
    public static final String FONT_LIGHT = "sans-serif-light";
    public static final String FONT_MONO = "monospace";

    private Ui() { }

    public static int dp(Context c, float value) {
        return (int) (value * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static int px(Context c, float dp) {
        return dp(c, dp);
    }

    public static GradientDrawable round(int fill, Context c, float radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (Color.alpha(strokeColor) != 0) {
            g.setStroke(Math.max(1, dp(c, 1f)), strokeColor);
        }
        return g;
    }

    public static GradientDrawable round(int fill, Context c, float radiusDp) {
        return round(fill, c, radiusDp, 0);
    }

    public static GradientDrawable gradient(int top, int bottom, Context c, float radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, bottom});
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(dp(c, radiusDp));
        if (Color.alpha(strokeColor) != 0) {
            g.setStroke(Math.max(1, dp(c, 1f)), strokeColor);
        }
        return g;
    }

    public static TextView text(Context c, CharSequence s, float sp, int color) {
        return text(c, s, sp, color, FONT);
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, String font) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(font, Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(c, 2), 1f);
        return t;
    }

    public static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    public static LinearLayout column(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.VERTICAL);
        return r;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) p).setMargins(l, t, r, b);
        } else if (p instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) p).setMargins(l, t, r, b);
        }
        v.setLayoutParams(p);
    }

    /** Статусная «пилюля» в шапке: точка + текст, цвет меняется по состоянию. */
    public static final class Pill {
        public final TextView view;
        private final Context ctx;

        Pill(Context c) {
            ctx = c;
            view = text(c, "", 12f, TEXT, FONT_MEDIUM);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(c, 11), dp(c, 6), dp(c, 12), dp(c, 6));
            set("Покой", TEXT_FAINT, SURFACE_2, STROKE);
        }

        public void set(String label, int dotColor, int fill, int stroke) {
            android.text.SpannableString s = new android.text.SpannableString("● " + label);
            s.setSpan(new android.text.style.ForegroundColorSpan(dotColor), 0, 1,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            view.setText(s);
            view.setBackground(round(fill, ctx, 999, stroke));
        }
    }

    public static Pill pill(Context c) {
        return new Pill(c);
    }

    /** Чип-переключатель (сегмент): сам хранит выбранное состояние. */
    public static final class Chip {
        public final TextView view;
        private final Context ctx;
        private final Runnable onClick;
        private boolean selected;

        Chip(Context c, String label, Runnable onClick) {
            ctx = c;
            this.onClick = onClick;
            view = text(c, label, 13f, TEXT_DIM, FONT_MEDIUM);
            view.setGravity(Gravity.CENTER);
            view.setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9));
            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Chip.this.onClick != null) Chip.this.onClick.run();
                }
            });
            select(false);
        }

        public void select(boolean on) {
            selected = on;
            view.setTextColor(on ? ACCENT : TEXT_DIM);
            view.setBackground(round(on ? ACCENT_SOFT : SURFACE_2, ctx, 999,
                    on ? 0xFF1F5C4C : STROKE));
        }

        public boolean isSelected() {
            return selected;
        }
    }

    public static Chip chip(Context c, String label, Runnable onClick) {
        return new Chip(c, label, onClick);
    }

    /** Горизонтальная прокрутка для рядов, которые не влезают в узкий экран. */
    public static android.widget.HorizontalScrollView hScroll(Context c, View child) {
        android.widget.HorizontalScrollView s = new android.widget.HorizontalScrollView(c);
        s.setHorizontalScrollBarEnabled(false);
        s.setFillViewport(false);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.setClipToPadding(false);
        s.addView(child, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return s;
    }

    /** Ряд чипов с горизонтальным скроллом, если не влезают. */
    public static LinearLayout chipRow(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    public static void addChip(LinearLayout row, Chip chip, boolean first) {
        if (!first) {
            LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            p.setMarginStart(dp(chip.view.getContext(), 8));
            chip.view.setLayoutParams(p);
        }
        row.addView(chip.view);
    }

    /** Карточка: заголовок с иконкой, опциональная подпись и тело. */
    public static final class Card {
        public final LinearLayout root;
        public final LinearLayout body;
        public final TextView header;
        private final Context ctx;

        Card(Context c, String title, String subtitle, int icon, boolean accentIcon) {
            ctx = c;
            root = column(c);
            root.setBackground(gradient(SURFACE, 0xFF0F151D, c, 20, STROKE));
            int pad = dp(c, 16);
            root.setPadding(pad, dp(c, 14), pad, dp(c, 16));

            LinearLayout head = row(c);
            IconView ic = new IconView(c, icon);
            ic.setColor(accentIcon ? ACCENT : TEXT_DIM);
            LinearLayout.LayoutParams icp = lp(dp(c, 18), dp(c, 18));
            icp.setMarginEnd(dp(c, 10));
            ic.setLayoutParams(icp);
            head.addView(ic);

            LinearLayout titles = column(c);
            header = text(c, title, 14f, TEXT, FONT_MEDIUM);
            titles.addView(header);
            if (subtitle != null && !subtitle.isEmpty()) {
                TextView sub = text(c, subtitle, 11.5f, TEXT_FAINT);
                LinearLayout.LayoutParams sp = matchWrap();
                sp.topMargin = dp(c, 3);
                sub.setLayoutParams(sp);
                titles.addView(sub);
            }
            head.addView(titles, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            root.addView(head, matchWrap());

            body = column(c);
            LinearLayout.LayoutParams bp = matchWrap();
            bp.topMargin = dp(c, 14);
            root.addView(body, bp);
        }

        public void addLabel(String s) {
            TextView t = text(ctx, s, 12f, TEXT_DIM);
            LinearLayout.LayoutParams p = matchWrap();
            p.topMargin = dp(ctx, 12);
            t.setLayoutParams(p);
            body.addView(t);
        }

        public void addHint(String s) {
            TextView t = text(ctx, s, 12f, TEXT_FAINT);
            LinearLayout.LayoutParams p = matchWrap();
            p.topMargin = dp(ctx, 10);
            t.setLayoutParams(p);
            body.addView(t);
        }

        public void add(View v) {
            body.addView(v, matchWrap());
        }
    }

    public static Card card(Context c, String title, String subtitle, int icon, boolean accentIcon) {
        return new Card(c, title, subtitle, icon, accentIcon);
    }

    /** Адаптер для SeekBar, чтобы не писать пустые методы каждый раз. */
    public abstract static class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onStartTrackingTouch(SeekBar seekBar) { }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) { }
    }

    /** Слайдер с подписью, значением и (опционально) чипом «Авто». */
    public static final class Slider {
        public final LinearLayout root;
        public final SeekBar bar;
        public final TextView value;
        public final Chip auto;

        Slider(Context c, String label, int max, int start, boolean withAuto) {
            root = column(c);
            LinearLayout head = row(c);

            TextView name = text(c, label, 12.5f, TEXT_DIM);
            head.addView(name, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (withAuto) {
                auto = chip(c, "Авто", null);
                auto.select(true);
                LinearLayout.LayoutParams ap = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                ap.setMarginEnd(dp(c, 10));
                auto.view.setLayoutParams(ap);
                auto.view.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
                auto.view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                head.addView(auto.view);
            } else {
                auto = null;
            }

            value = text(c, "", 12.5f, ACCENT, FONT_MONO);
            value.setGravity(Gravity.END);
            head.addView(value, lp(dp(c, 92), ViewGroup.LayoutParams.WRAP_CONTENT));

            root.addView(head, matchWrap());

            bar = new SeekBar(c);
            bar.setMax(Math.max(1, max));
            bar.setProgress(Math.max(0, Math.min(max, start)));
            bar.setPadding(dp(c, 2), dp(c, 4), dp(c, 2), dp(c, 4));
            bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(SURFACE_3));
            bar.setThumbTintList(ColorStateList.valueOf(ACCENT));
            bar.setSplitTrack(false);
            LinearLayout.LayoutParams bp = matchWrap();
            bp.topMargin = dp(c, 2);
            root.addView(bar, bp);
        }
    }

    public static Slider slider(Context c, String label, int max, int start, boolean withAuto) {
        return new Slider(c, label, max, start, withAuto);
    }

    /** Главная кнопка действия: большая, скруглённая, с градиентом. */
    public static final class Action {
        public final TextView view;
        private final Context ctx;

        Action(Context c) {
            ctx = c;
            view = text(c, "", 16f, 0xFF04140F, FONT_MEDIUM);
            view.setGravity(Gravity.CENTER);
            view.setPadding(0, dp(c, 17), 0, dp(c, 17));
        }

        public void set(String label, boolean streaming) {
            view.setText(label);
            if (streaming) {
                view.setTextColor(Color.WHITE);
                view.setBackground(gradient(0xFFF0524F, 0xFFB8322F, ctx, 18, 0));
            } else {
                view.setTextColor(0xFF04140F);
                view.setBackground(gradient(ACCENT, 0xFF22B98C, ctx, 18, 0));
            }
        }
    }

    public static Action action(Context c) {
        return new Action(c);
    }

    /** Простая кнопка-«призрак» для вторичных действий. */
    public static TextView ghostButton(Context c, String label) {
        TextView t = text(c, label, 13f, TEXT, FONT_MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 11), dp(c, 14), dp(c, 11));
        t.setBackground(round(SURFACE_2, c, 14, STROKE));
        return t;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(STROKE);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(c, 1))));
        return v;
    }
}
