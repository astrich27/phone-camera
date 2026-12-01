package com.phonecam;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Иконки рисуются на Canvas — без PNG и векторных ресурсов,
 * поэтому одинаково чёткие на любом экране.
 */
public class IconView extends View {

    public static final int CAMERA = 0;
    public static final int PLAY = 1;
    public static final int STOP = 2;
    public static final int FLIP = 3;
    public static final int BOLT = 4;
    public static final int LINK = 5;
    public static final int SLIDERS = 6;
    public static final int COPY = 7;
    public static final int WIFI = 8;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final int glyph;

    public IconView(Context c, int glyph) {
        super(c);
        this.glyph = glyph;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(Ui.TEXT_DIM);
    }

    public void setColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    public void setFilled(boolean filled) {
        paint.setStyle(filled ? Paint.Style.FILL : Paint.Style.STROKE);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float s = Math.min(w, h);
        float left = (w - s) / 2f;
        float top = (h - s) / 2f;

        float stroke = s * 0.075f;
        paint.setStrokeWidth(stroke);
        paint.setStyle(Paint.Style.STROKE);

        switch (glyph) {
            case CAMERA: {
                float bw = s * 0.86f;
                float bh = s * 0.62f;
                rect.set(left + s * 0.07f, top + s * 0.28f, left + s * 0.07f + bw, top + s * 0.28f + bh);
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawRoundRect(rect, s * 0.14f, s * 0.14f, paint);
                path.reset();
                path.moveTo(left + s * 0.3f, top + s * 0.28f);
                path.lineTo(left + s * 0.37f, top + s * 0.16f);
                path.lineTo(left + s * 0.63f, top + s * 0.16f);
                path.lineTo(left + s * 0.7f, top + s * 0.28f);
                canvas.drawPath(path, paint);
                canvas.drawCircle(left + s * 0.5f, top + s * 0.59f, s * 0.15f, paint);
                break;
            }
            case PLAY: {
                path.reset();
                float cx = left + s * 0.5f;
                path.moveTo(cx - s * 0.16f, top + s * 0.26f);
                path.lineTo(cx + s * 0.24f, top + s * 0.5f);
                path.lineTo(cx - s * 0.16f, top + s * 0.74f);
                path.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(path, paint);
                break;
            }
            case STOP: {
                paint.setStyle(Paint.Style.FILL);
                rect.set(left + s * 0.28f, top + s * 0.28f, left + s * 0.72f, top + s * 0.72f);
                canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, paint);
                break;
            }
            case FLIP: {
                rect.set(left + s * 0.18f, top + s * 0.22f, left + s * 0.82f, top + s * 0.78f);
                canvas.drawArc(rect, 200f, 250f, false, paint);
                path.reset();
                path.moveTo(left + s * 0.44f, top + s * 0.14f);
                path.lineTo(left + s * 0.24f, top + s * 0.13f);
                path.lineTo(left + s * 0.3f, top + s * 0.31f);
                canvas.drawPath(path, paint);
                break;
            }
            case BOLT: {
                path.reset();
                path.moveTo(left + s * 0.56f, top + s * 0.14f);
                path.lineTo(left + s * 0.3f, top + s * 0.55f);
                path.lineTo(left + s * 0.48f, top + s * 0.55f);
                path.lineTo(left + s * 0.42f, top + s * 0.86f);
                path.lineTo(left + s * 0.7f, top + s * 0.44f);
                path.lineTo(left + s * 0.52f, top + s * 0.44f);
                path.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(path, paint);
                break;
            }
            case LINK: {
                rect.set(left + s * 0.12f, top + s * 0.34f, left + s * 0.6f, top + s * 0.66f);
                canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, paint);
                rect.set(left + s * 0.4f, top + s * 0.34f, left + s * 0.88f, top + s * 0.66f);
                canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, paint);
                break;
            }
            case SLIDERS: {
                for (int i = 0; i < 3; i++) {
                    float y = top + s * (0.26f + i * 0.24f);
                    float knobX = left + s * (i == 0 ? 0.34f : (i == 1 ? 0.66f : 0.44f));
                    canvas.drawLine(left + s * 0.16f, y, left + s * 0.84f, y, paint);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(knobX, y, s * 0.075f, paint);
                    paint.setStyle(Paint.Style.STROKE);
                }
                break;
            }
            case COPY: {
                rect.set(left + s * 0.34f, top + s * 0.16f, left + s * 0.84f, top + s * 0.66f);
                canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, paint);
                rect.set(left + s * 0.16f, top + s * 0.34f, left + s * 0.66f, top + s * 0.84f);
                canvas.drawRoundRect(rect, s * 0.1f, s * 0.1f, paint);
                break;
            }
            case WIFI:
            default: {
                for (int i = 0; i < 3; i++) {
                    float r = s * (0.16f + i * 0.14f);
                    rect.set(left + s * 0.5f - r, top + s * 0.52f - r,
                            left + s * 0.5f + r, top + s * 0.52f + r);
                    canvas.drawArc(rect, 200f, 140f, false, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(left + s * 0.5f, top + s * 0.72f, s * 0.06f, paint);
                break;
            }
        }
    }
}
