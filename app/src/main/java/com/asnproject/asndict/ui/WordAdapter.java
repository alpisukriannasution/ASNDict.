package com.asnproject.asndict.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.asnproject.asndict.R;
import com.asnproject.asndict.data.Dictionary;
import com.asnproject.asndict.data.Word;
import com.asnproject.asndict.util.Motion;
import com.asnproject.asndict.util.ResultFormatter;
import com.asnproject.asndict.util.SpeakerIconSpan;

import java.util.List;

public class WordAdapter extends ArrayAdapter<Word> implements Dictionary.SearchResultListener {
    private static final int ICON_SIZE_DP = 20;

    public interface OnSpeakListener {
        void onSpeak(Word word);
    }

    private final Drawable mIcon;
    private final OnSpeakListener mSpeakListener;

    public WordAdapter(Context context, OnSpeakListener speakListener) {
        super(context, R.layout.item_word);
        mSpeakListener = speakListener;
        float density = context.getResources().getDisplayMetrics().density;
        int size = Math.round(ICON_SIZE_DP * density);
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
            holder.wordTextView.animate().cancel();
            holder.wordTextView.setAlpha(1f);
            if (w.getHeadlineText() == null) w.setHeadlineText(withSpeakerIcon(w.getWord()));
            if (w.getTransText() == null) {
                w.setTransText(ResultFormatter.format(getContext(), w.getTrans()));
            }
            holder.wordTextView.setText(w.getHeadlineText());
            holder.transTextView.setText(w.getTransText());
            holder.wordTextView.setOnClickListener(v -> {
                // Suara lebih dulu, lalu kilau lembut.
                if (mSpeakListener != null) mSpeakListener.onSpeak(w);
                Motion.fadeIn(v, 0.4f);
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
