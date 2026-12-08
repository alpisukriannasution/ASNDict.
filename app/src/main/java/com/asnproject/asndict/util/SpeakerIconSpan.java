package com.asnproject.asndict.util;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.style.ImageSpan;

public class SpeakerIconSpan extends ImageSpan {
    public SpeakerIconSpan(Drawable drawable) {
        super(drawable, ALIGN_BOTTOM);
    }

    @Override
    public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                     int top, int y, int bottom, Paint paint) {
        Drawable d = getDrawable();
        canvas.save();
        canvas.translate(x, top + ((bottom - top) - d.getBounds().height()) / 2f);
        d.draw(canvas);
        canvas.restore();
    }
}
