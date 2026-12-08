package com.asnproject.asndict.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.asnproject.asndict.R;
import com.asnproject.asndict.data.Dictionary;
import com.asnproject.asndict.data.Word;
import com.asnproject.asndict.util.ResultFormatter;
import com.asnproject.asndict.util.SpeakerIconSpan;

import java.util.List;

public class WordAdapter extends ArrayAdapter<Word> implements Dictionary.SearchResultListener {
    private static final int ICON_SIZE_DP = 20;
    private static final float TAP_SCALE = 0.97f;
    private static final float TAP_ALPHA = 0.7f;
    private static final long TAP_IN_MS = 100;
    private static final long TAP_OUT_MS = 150;

    public interface OnSpeakListener {
        void onSpeak(Word word);
    }

    private final Drawable mIcon;
    private final Interpolator mInterpolator;
    private final OnSpeakListener mSpeakListener;

    public WordAdapter(Context context, OnSpeakListener speakListener) {
        super(context, R.layout.item_word);
        mSpeakListener = speakListener;
        float density = context.getResources().getDisplayMetrics().density;
        int size = Math.round(ICON_SIZE_DP * density);
        mInterpolator = AnimationUtils.loadInterpolator(context, R.interpolator.asn_ease_standard);
        mIcon = ContextCompat.getDrawable(context, R.drawable.asn_ic_volume_up);
        if (mIcon != null) mIcon.setBounds(0, 0, size, size);
    }

    private CharSequence withSpeakerIcon(String word) {
        if (mIcon == null) return word;
        SpannableStringBuilder sb = new SpannableStringBuilder(word);
        sb.append('\u00A0');
        sb.append('\u00A0');
        sb.setSpan(new SpeakerIconSpan(mIcon), sb.length() - 1, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private void playSpeakFeedback(final TextView v) {
        v.animate().cancel();
        v.setPivotX(0f);
        v.setPivotY(v.getHeight() / 2f);
        v.animate()
                .scaleX(TAP_SCALE).scaleY(TAP_SCALE).alpha(TAP_ALPHA)
                .setDuration(TAP_IN_MS)
                .setInterpolator(mInterpolator)
                .withEndAction(() -> v.animate()
                        .scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(TAP_OUT_MS)
                        .setInterpolator(mInterpolator)
                        .start())
                .start();
    }

    private static void resetSpeakFeedback(TextView v) {
        v.animate().cancel();
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setAlpha(1f);
    }

    @Override
    public View getView(int pos, View convertView, ViewGroup parent) {
        View row = convertView;
        RowHolder holder;

        if (row == null) {
            row = LayoutInflater.from(getContext()).inflate(R.layout.item_word, parent, false);
            holder = new RowHolder();
            holder.wordTextView = row.findViewById(R.id.text_item_word);
            holder.transTextView = row.findViewById(R.id.text_item_translation);
            row.setTag(holder);
        } else {
            holder = (RowHolder) row.getTag();
        }

        final Word w = getItem(pos);
        if (w != null) {
            resetSpeakFeedback(holder.wordTextView);
            if (w.getHeadlineText() == null) w.setHeadlineText(withSpeakerIcon(w.getWord()));
            if (w.getTransText() == null) {
                w.setTransText(ResultFormatter.format(getContext(), w.getTrans()));
            }
            holder.wordTextView.setText(w.getHeadlineText());
            holder.transTextView.setText(w.getTransText());
            holder.wordTextView.setOnClickListener(v -> {
                // Suara lebih dulu, animasi sesudahnya, agar tidak ada jeda yang terasa.
                if (mSpeakListener != null) mSpeakListener.onSpeak(w);
                playSpeakFeedback((TextView) v);
            });
        }

        return row;
    }

    @Override
    public void onFound(List<Word> results) {
        setNotifyOnChange(false);
        clear();
        addAll(results);
        notifyDataSetChanged();
    }

    @Override
    public void onNotFound(String keyword) {
        setNotifyOnChange(false);
        clear();
        notifyDataSetChanged();
    }

    private static class RowHolder {
        TextView wordTextView;
        TextView transTextView;
    }
}
