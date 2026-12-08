package com.asnproject.asndict.util;

import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;

/**
 * Menerapkan typeface tertentu pada potongan teks. Spasi antarkarakter (letter spacing)
 * dikembalikan ke nol agar teks tebal (mis. sub-entry) tampil normal, tidak terlihat renggang.
 */
public class CustomTypefaceSpan extends MetricAffectingSpan {
    private final Typeface mTypeface;

    public CustomTypefaceSpan(Typeface typeface) {
        mTypeface = typeface;
    }

    @Override
    public void updateDrawState(TextPaint paint) {
        apply(paint);
    }

    @Override
    public void updateMeasureState(TextPaint paint) {
        apply(paint);
    }

    private void apply(TextPaint paint) {
        paint.setTypeface(mTypeface);
        paint.setLetterSpacing(0f);
        paint.setFakeBoldText(false);
    }
}
