package com.asnproject.asndict.util;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;

import androidx.core.content.res.ResourcesCompat;

import com.asnproject.asndict.R;

public final class ResultFormatter {
    private static final char BOLD_START = '\uE000';
    private static final char BOLD_END = '\uE001';

    private static Typeface sStrong;

    private ResultFormatter() {}

    public static CharSequence format(Context context, String text) {
        if (text == null) return "";
        if (text.indexOf(BOLD_START) < 0) return text;

        Typeface bold = strong(context);
        SpannableStringBuilder out = new SpannableStringBuilder();
        int boldFrom = -1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == BOLD_START) {
                boldFrom = out.length();
            } else if (c == BOLD_END) {
                if (boldFrom >= 0 && out.length() > boldFrom) {
                    out.setSpan(new CustomTypefaceSpan(bold), boldFrom, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                boldFrom = -1;
            } else {
                out.append(c);
            }
        }
        return out;
    }

    private static Typeface strong(Context context) {
        if (sStrong == null) {
            Typeface t = ResourcesCompat.getFont(context.getApplicationContext(), R.font.poppins_semibold);
            sStrong = t != null ? t : Typeface.DEFAULT_BOLD;
        }
        return sStrong;
    }
}
