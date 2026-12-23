package com.asnproject.asndict.util;

import android.content.Context;
import android.provider.Settings;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.animation.AnimationUtils;

import com.asnproject.asndict.R;

/** Gerak ringan: memudar lembut dan masked reveal. Nonaktif bila animasi perangkat dimatikan. */
public final class Motion {
    private static final long FADE_MS = 220;
    private static final long REVEAL_MS = 520;

    private Motion() {}

    private static boolean enabled(Context context) {
        return Settings.Global.getFloat(context.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
    }

    public static void fadeIn(View view, float from) {
        view.animate().cancel();
        view.setAlpha(from);
        view.animate().alpha(1f).setDuration(FADE_MS).start();
    }

    /** Konten terbuka dari tengah layar lewat topeng lingkaran. */
    public static void reveal(View view) {
        if (!enabled(view.getContext())) return;
        view.setAlpha(0f);
        view.post(() -> {
            view.setAlpha(1f);
            if (!view.isAttachedToWindow()) return;
            int x = view.getWidth() / 2;
            int y = view.getHeight() / 2;
            android.animation.Animator a = ViewAnimationUtils.createCircularReveal(
                    view, x, y, 0f, (float) Math.hypot(x, y));
            a.setDuration(REVEAL_MS);
            a.setInterpolator(AnimationUtils.loadInterpolator(view.getContext(), R.interpolator.asn_ease_soft));
            a.start();
        });
    }
}
