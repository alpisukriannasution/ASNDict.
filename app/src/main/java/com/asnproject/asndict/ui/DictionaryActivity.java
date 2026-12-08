package com.asnproject.asndict.ui;

import android.database.DataSetObserver;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.asnproject.asndict.R;
import com.asnproject.asndict.data.Dictionary;
import com.asnproject.asndict.data.Word;
import com.asnproject.asndict.util.Speaker;

import java.util.List;
import java.util.Locale;

public class DictionaryActivity extends AppCompatActivity
        implements WordAdapter.OnSpeakListener, Dictionary.SearchResultListener,
        Dictionary.LoadListener {
    private static final Locale LOCALE_ID = Locale.forLanguageTag("id-ID");
    private static final long FADE_MS = 140;
    private static final long SWITCH_MS = 200;

    private Dictionary mDictionary;
    private WordAdapter mAdapter;
    private Speaker mSpeaker;

    private Interpolator mEase;
    private ListView mList;
    private TextView mMessage;
    private TextView mLangLeft;
    private TextView mLangRight;
    private View mSwitchButton;
    private EditText mKeyword;
    private boolean mKeyboardRequested = false;
    private float mSwitchRotation = 0f;
    private String mLastQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Mulai pekerjaan berat sedini mungkin, paralel dengan inflate layout:
        // mesin TTS (bind ke layanan) dan pembukaan database di thread latar.
        mDictionary = Dictionary.getInstance(this);
        mDictionary.warmUp();
        mSpeaker = new Speaker(this, speechLocale());

        setContentView(R.layout.activity_dictionary);
        mEase = AnimationUtils.loadInterpolator(this, R.interpolator.asn_ease_standard);

        setSupportActionBar(findViewById(R.id.toolbar_main));
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayShowTitleEnabled(false);

        mMessage = findViewById(R.id.text_msg);
        mLangLeft = findViewById(R.id.langLeft);
        mLangRight = findViewById(R.id.langRight);
        mSwitchButton = findViewById(R.id.switchBtn);
        mSwitchButton.setOnClickListener(v -> switchLanguage());

        applyLanguageLabels();

        mAdapter = new WordAdapter(this, this);
        mDictionary.addSearchResultListener(mAdapter);
        mDictionary.addSearchResultListener(this);
        mDictionary.setLoadListener(this);

        final ListView list = findViewById(R.id.list_result);
        mList = list;
        list.setAdapter(mAdapter);
        mAdapter.registerDataSetObserver(new DataSetObserver() {
            @Override
            public void onChanged() {
                if (mAdapter.isEmpty()) {
                    list.animate().cancel();
                    list.setVisibility(View.GONE);
                    return;
                }
                list.setSelection(0);
                if (list.getVisibility() != View.VISIBLE) {
                    list.setAlpha(0f);
                    list.setVisibility(View.VISIBLE);
                    list.animate().alpha(1f).setDuration(FADE_MS).setInterpolator(mEase).start();
                }
            }

            @Override
            public void onInvalidated() {
                list.animate().cancel();
                list.setVisibility(View.GONE);
            }
        });

        final View clearButton = findViewById(R.id.clearKeywordButton);
        final EditText keyword = findViewById(R.id.edit_search_keyword);
        mKeyword = keyword;
        // Kursor selalu berwarna sama dengan teks utama (asn_text_primary).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            keyword.setTextCursorDrawable(R.drawable.asn_cursor);
        }
        keyword.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                clearButton.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                String query = s.toString().trim();
                if (query.equals(mLastQuery)) return;
                mLastQuery = query;
                mDictionary.search(query);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
        keyword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
            InputMethodManager imm = getSystemService(InputMethodManager.class);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
            return true;
        });
        clearButton.setOnClickListener(v -> keyword.setText(""));

        // Kolom pencarian langsung aktif dengan kursor; keyboard dimunculkan di bawah
        // (onWindowFocusChanged) begitu jendela siap, tanpa menunggu proses lain.
        keyword.requestFocus();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && !mKeyboardRequested && mKeyword != null) {
            mKeyboardRequested = true;
            mKeyword.requestFocus();
            WindowCompat.getInsetsController(getWindow(), mKeyword).show(WindowInsetsCompat.Type.ime());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        mList.animate().cancel();
        mMessage.animate().cancel();
        mSwitchButton.animate().cancel();
        mDictionary.setLoadListener(null);
        mDictionary.removeSearchResultListener(mAdapter);
        mDictionary.removeSearchResultListener(this);
        mSpeaker.close();

        if (isFinishing()) mDictionary.close();
    }

    private Locale speechLocale() {
        return isEnToId() ? Locale.US : LOCALE_ID;
    }

    private boolean isEnToId() {
        return mDictionary.getTranslationType() == Dictionary.TranslationType.EN_TO_ID;
    }

    private void applyLanguageLabels() {
        mLangLeft.setText(isEnToId() ? R.string.lang_en : R.string.lang_id);
        mLangRight.setText(isEnToId() ? R.string.lang_id : R.string.lang_en);
    }

    private void fadeIn(View view) {
        view.animate().cancel();
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(FADE_MS).setInterpolator(mEase).start();
    }

    private void switchLanguage() {
        mDictionary.setTranslationType(isEnToId()
                ? Dictionary.TranslationType.ID_TO_EN
                : Dictionary.TranslationType.EN_TO_ID);
        applyLanguageLabels();
        mSpeaker.prepare(speechLocale());

        fadeIn(mLangLeft);
        fadeIn(mLangRight);
        mSwitchRotation += 180f;
        mSwitchButton.animate().rotation(mSwitchRotation)
                .setDuration(SWITCH_MS).setInterpolator(mEase).start();
    }

    private void showMessage(CharSequence text) {
        mMessage.setText(text);
        if (mMessage.getVisibility() != View.VISIBLE) {
            mMessage.setAlpha(0f);
            mMessage.setVisibility(View.VISIBLE);
            mMessage.animate().alpha(1f).setDuration(FADE_MS).setInterpolator(mEase).start();
        }
    }

    private void hideMessage() {
        mMessage.animate().cancel();
        mMessage.setVisibility(View.GONE);
    }

    @Override
    public void onLoading() {
        showMessage(getText(R.string.preparing));
    }

    @Override
    public void onLoadFailed() {
        showMessage(getText(R.string.db_error));
    }

    @Override
    public void onFound(List<Word> results) {
        hideMessage();
    }

    @Override
    public void onNotFound(String keyword) {
        showMessage(getString(R.string.not_found, keyword));
    }

    @Override
    public void onSpeak(Word w) {
        mSpeaker.speak(w.getWord(), speechLocale());
    }
}
