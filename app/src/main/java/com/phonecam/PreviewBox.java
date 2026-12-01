package com.phonecam;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Контейнер превью, который держит соотношение сторон кадра:
 * на телефоне в портрете кадр 16:9 не растягивается и не обрезается.
 */
public class PreviewBox extends FrameLayout {

    private float ratio = 9f / 16f;

    public PreviewBox(Context c) {
        super(c);
    }

    public void setRatio(float heightPerWidth) {
        if (heightPerWidth <= 0.05f) return;
        if (Math.abs(ratio - heightPerWidth) < 0.001f) return;
        ratio = heightPerWidth;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (w == 0) {
            w = getSuggestedMinimumWidth();
        }
        int h = Math.round(w * ratio);
        super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    @SuppressWarnings("unused")
    void noop() {
        ViewGroup.LayoutParams p = getLayoutParams();
        if (p != null) {
            p.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        }
    }
}
