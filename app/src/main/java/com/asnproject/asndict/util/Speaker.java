package com.asnproject.asndict.util;

import android.content.Context;
import android.speech.tts.TextToSpeech;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Pembungkus TextToSpeech yang dibuat agar tombol suara terasa instan:
 * <ul>
 *   <li>mesin TTS dibuat sedini mungkin (saat Activity dibuat) dan bahasa awal sudah dipasang;</li>
 *   <li>{@code setLanguage} (panggilan IPC yang lambat) hanya dipanggil saat bahasa benar-benar berganti,
 *       hasil dukungan bahasa di-cache;</li>
 *   <li>ketukan sebelum mesin siap tidak hilang: permintaan terakhir diucapkan begitu mesin siap.</li>
 * </ul>
 * Semua metode dipanggil dari thread utama.
 */
public class Speaker implements TextToSpeech.OnInitListener {
    private static final String UTTERANCE_ID = "asndict-word";

    private TextToSpeech mTTS;
    private boolean mReady = false;

    /** Bahasa yang sedang aktif di mesin TTS. */
    private Locale mActive;
    /** Bahasa yang diminta -> bahasa yang benar-benar dipakai (dengan fallback ke US). */
    private final Map<Locale, Locale> mResolved = new HashMap<Locale, Locale>();

    private Locale mWantedLocale;
    private String mPendingText;
    private Locale mPendingLocale;

    public Speaker(Context context, Locale initialLocale) {
        mWantedLocale = initialLocale;
        mTTS = new TextToSpeech(context.getApplicationContext(), this);
    }

    @Override
    public void onInit(int status) {
        if (mTTS == null) return;
        mReady = (status == TextToSpeech.SUCCESS);
        if (!mReady) return;
        if (mPendingText != null) {
            String text = mPendingText;
            Locale locale = mPendingLocale;
            mPendingText = null;
            mPendingLocale = null;
            speakNow(text, locale);
        } else if (mWantedLocale != null) {
            activate(mWantedLocale);
        }
    }

    /** Memasang bahasa lebih awal agar ketukan berikutnya tidak perlu menunggu. */
    public void prepare(Locale locale) {
        mWantedLocale = locale;
        if (mReady && mTTS != null) activate(locale);
    }

    public void speak(String text, Locale locale) {
        if (mTTS == null || text == null || text.length() == 0) return;
        if (!mReady) {
            mPendingText = text;
            mPendingLocale = locale;
            return;
        }
        speakNow(text, locale);
    }

    private void speakNow(String text, Locale locale) {
        activate(locale);
        mTTS.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID);
    }

    private void activate(Locale wanted) {
        Locale target = mResolved.get(wanted);
        if (target == null) {
            int result = mTTS.setLanguage(wanted);
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                target = Locale.US;
                mTTS.setLanguage(target);
            } else {
                target = wanted;
            }
            mResolved.put(wanted, target);
            mActive = target;
            return;
        }
        if (!target.equals(mActive)) {
            mTTS.setLanguage(target);
            mActive = target;
        }
    }

    public void close() {
        mReady = false;
        mPendingText = null;
        if (mTTS != null) {
            mTTS.stop();
            mTTS.shutdown();
            mTTS = null;
        }
    }
}
