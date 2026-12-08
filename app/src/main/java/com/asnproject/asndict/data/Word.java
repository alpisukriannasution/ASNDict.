package com.asnproject.asndict.data;

public class Word {
    private final String mWord;
    private final String mTrans;

    // Cache teks berformat (dibuat oleh adapter) agar tidak dibangun ulang setiap baris di-bind.
    private CharSequence mHeadlineText;
    private CharSequence mTransText;

    public Word(String word, String trans) {
        mWord = word;
        mTrans = trans;
    }

    public String getWord() {
        return mWord;
    }

    public String getTrans() {
        return mTrans;
    }

    public CharSequence getHeadlineText() {
        return mHeadlineText;
    }

    public void setHeadlineText(CharSequence text) {
        mHeadlineText = text;
    }

    public CharSequence getTransText() {
        return mTransText;
    }

    public void setTransText(CharSequence text) {
        mTransText = text;
    }
}
