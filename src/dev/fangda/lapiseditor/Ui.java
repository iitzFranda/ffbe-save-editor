package dev.fangda.lapiseditor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.NumberFormat;
import java.util.Locale;

final class Ui {
    static final int BG = 0xff101116, PANEL = 0xff1b1d24, BORDER = 0xff2d303a,
            INK = 0xfff7f7fa, DIM = 0xffa7abba, PINK = 0xffffacca, DEEP = 0xff351c2a,
            BLUE = 0xff80c8ff, MINT = 0xff8edac4, GOLD = 0xffffd58b;
    static final int OPEN = 4, SAVE = 5, SEARCH = 6, CLOSE = 7, EDIT = 8, RESET = 9, INFO = 10;
    private final Context context;
    private final float density;
    private final NumberFormat numbers = NumberFormat.getIntegerInstance(Locale.US);

    Ui(Context context) {
        this.context = context;
        density = context.getResources().getDisplayMetrics().density;
    }

    int dp(float px) { return Math.round(px * density); }
    String number(int value) { return numbers.format(value); }

    LinearLayout box(boolean vertical) {
        LinearLayout v = new LinearLayout(context);
        v.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        if (!vertical) v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    void pad(View v, int h, int y) { v.setPadding(dp(h), dp(y), dp(h), dp(y)); }

    void put(LinearLayout parent, View child, int w, int h) {
        parent.addView(child, new LinearLayout.LayoutParams(w < 0 ? w : dp(w), h < 0 ? h : dp(h)));
    }

    void flex(LinearLayout parent, View child) {
        boolean vertical = parent.getOrientation() == LinearLayout.VERTICAL;
        parent.addView(child, new LinearLayout.LayoutParams(vertical ? -1 : 0, vertical ? 0 : -1, 1));
    }

    void space(LinearLayout parent, int size) { put(parent, new View(context), size, size); }

    TextView text(String value, float size, int color, boolean strong) {
        TextView t = new TextView(context);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(false);
        if (strong) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    TextView line(String value, float size, int color, boolean strong) {
        TextView t = text(value, size, color, strong);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    void surface(View v, int color, int radius, int stroke) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff),
                shape(color, radius, stroke), shape(INK, radius, 0)));
    }

    TextView button(String caption, int color, int fill, Runnable action) {
        TextView v = line(caption, 14, color, true);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(44));
        pad(v, 12, 0);
        surface(v, fill, 12, 0);
        v.setOnClickListener(view -> action.run());
        return v;
    }

    Glyph icon(int type, int color, int size) { return new Glyph(context, type, color, dp(size)); }

    static final class Glyph extends View {
        final int type, side;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();

        Glyph(Context c, int type, int color, int side) {
            super(c);
            this.type = type;
            this.side = side;
            paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(1.8f);
            paint.setStyle(Paint.Style.STROKE);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void tint(int color) { paint.setColor(color); invalidate(); }

        private void lines(Canvas c, float... points) {
            path.reset();
            path.moveTo(points[0], points[1]);
            for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
            c.drawPath(path, paint);
        }

        @Override protected void onDraw(Canvas c) {
            float s = Math.min(Math.min(getWidth(), getHeight()), side) / 24f;
            c.translate((getWidth() - s * 24) / 2, (getHeight() - s * 24) / 2);
            c.scale(s, s);
            switch (type) {
                case 0:
                    c.drawCircle(12, 8, 4, paint);
                    c.drawArc(4, 14, 20, 26, 180, 180, false, paint);
                    break;
                case 1:
                    c.drawRoundRect(4, 6, 20, 21, 4, 4, paint);
                    c.drawRoundRect(7, 13, 17, 18, 1.5f, 1.5f, paint);
                    c.drawArc(9, 2, 15, 10, 180, 180, false, paint);
                    c.drawLine(9, 10, 15, 10, paint);
                    break;
                case 2:
                    lines(c, 7,14, 17,4, 21,3, 20,7, 10,17);
                    lines(c, 5,12, 12,19);
                    lines(c, 8,16, 4,20);
                    lines(c, 3,19, 5,21);
                    break;
                case 3:
                    c.drawCircle(9, 8, 3.5f, paint);
                    c.drawArc(2, 14, 16, 25, 180, 180, false, paint);
                    c.drawArc(12, 4.5f, 19, 11.5f, -75, 150, false, paint);
                    c.drawArc(11, 14, 22, 25, -82, 82, false, paint);
                    break;
                case OPEN:
                    lines(c, 3,18, 3,5, 9,5, 11,8, 20,8, 20,10);
                    lines(c, 3,19, 6,11, 22,11, 19,19, 3,19);
                    break;
                case SAVE:
                    lines(c, 12,3, 12,15, 8,11);
                    lines(c, 12,15, 16,11);
                    lines(c, 4,15, 4,20, 20,20, 20,15);
                    break;
                case SEARCH:
                    c.drawCircle(10, 10, 7, paint);
                    lines(c, 15,15, 21,21);
                    break;
                case CLOSE:
                    lines(c, 6,6, 18,18);
                    lines(c, 18,6, 6,18);
                    break;
                case EDIT:
                    lines(c, 4,20, 5,15, 17,3, 21,7, 9,19, 4,20);
                    lines(c, 14,6, 18,10);
                    break;
                case RESET:
                    lines(c, 4,4, 4,10, 10,10);
                    c.drawArc(4, 4, 20, 20, 202, 288, false, paint);
                    break;
                case INFO:
                    c.drawCircle(12, 12, 9, paint);
                    c.drawPoint(12, 8, paint);
                    lines(c, 12,12, 12,16);
                    break;
            }
        }
    }
}
