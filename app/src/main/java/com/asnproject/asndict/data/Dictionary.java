package com.asnproject.asndict.data;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class Dictionary {
    private static final int MAX_RESULT_LIMIT = 30;
    private static final int FETCH_LIMIT = 150;
    private static final int SHORT_KEYWORD_FETCH_LIMIT = 800;
    private static final int CACHE_SIZE = 200;

    private static Dictionary instance = null;

    private final SQLiteOpenHelper mOpenHelper;
    private final List<SearchResultListener> mSearchListener = new ArrayList<SearchResultListener>();
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor mWorker = new ThreadPoolExecutor(0, 1, 20, TimeUnit.SECONDS,
            new LinkedBlockingQueue<Runnable>(), r -> {
                Thread t = new Thread(r, "dictionary-worker");
                t.setDaemon(true);
                return t;
            });
    private final AtomicInteger mSeq = new AtomicInteger();
    private final Map<String, List<Word>> mLastResults =
            new LinkedHashMap<String, List<Word>>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<Word>> eldest) {
                    return size() > CACHE_SIZE;
                }
            };

    private volatile SQLiteDatabase mDb = null;
    private volatile String mLastKeyword = "";
    private volatile TranslationType mTType = TranslationType.EN_TO_ID;
    private LoadListener mLoadListener;

    public enum TranslationType {
        ID_TO_EN, EN_TO_ID
    }

    public static synchronized Dictionary getInstance(Context context) {
        if (instance == null) instance = new Dictionary(context);
        return instance;
    }

    private Dictionary(Context context) {
        mOpenHelper = new DbHelper(context.getApplicationContext());
    }

    private synchronized boolean ensureOpen() {
        if (mDb != null) return true;
        try {
            mDb = mOpenHelper.getReadableDatabase();
            return true;
        } catch (RuntimeException e) {
            mDb = null;
            return false;
        }
    }

    public synchronized void close() {
        if (mDb != null) {
            mDb.close();
            mDb = null;
            mOpenHelper.close();
        }
    }

    /**
     * Membuka (dan bila perlu menyalin) database di thread latar tanpa menunggu pencarian pertama,
     * sehingga ketikan pertama langsung mendapat hasil.
     */
    public void warmUp() {
        if (mDb != null) return;
        mWorker.execute(this::ensureOpen);
    }

    public void search(final String keyword) {
        mLastKeyword = keyword;
        final int seq = mSeq.incrementAndGet();

        if (keyword.length() == 0) {
            callListener(keyword, new ArrayList<Word>());
            return;
        }

        List<Word> cached = mLastResults.get(keyword);
        if (cached != null) {
            callListener(keyword, cached);
            return;
        }

        if (mDb == null && mLoadListener != null) mLoadListener.onLoading();

        final TranslationType type = mTType;
        mWorker.execute(() -> {
            if (seq != mSeq.get()) return;

            if (!ensureOpen()) {
                mMain.post(() -> {
                    if (seq == mSeq.get() && mLoadListener != null) mLoadListener.onLoadFailed();
                });
                return;
            }

            List<Word> found;
            boolean failed = false;
            try {
                found = query(keyword, type);
            } catch (RuntimeException e) {
                found = new ArrayList<Word>();
                failed = true;
            }
            final List<Word> result = found;
            final boolean cacheable = !failed;
            mMain.post(() -> {
                if (cacheable && type == mTType) mLastResults.put(keyword, result);
                if (seq == mSeq.get()) callListener(keyword, result);
            });
        });
    }

    private List<Word> query(String keyword, TranslationType type) {
        boolean enToId = (type == TranslationType.EN_TO_ID);
        String table = enToId ? "data_en_id" : "data_id_en";

        List<Word> result = findPrefixMatches(table, keyword);
        if (result.size() > MAX_RESULT_LIMIT) {
            result = new ArrayList<Word>(result.subList(0, MAX_RESULT_LIMIT));
        }

        if (enToId) {
            addBaseEntries(result, keyword);
            if (result.size() > MAX_RESULT_LIMIT) {
                result = new ArrayList<Word>(result.subList(0, MAX_RESULT_LIMIT));
            }
        }
        return result;
    }

    private List<Word> findPrefixMatches(String table, String keyword) {
        List<Word> result = new ArrayList<Word>();

        String match = SearchHelper.buildMatchQuery(keyword);
        if (match.isEmpty()) return result;

        int limit = keyword.length() <= 2 ? SHORT_KEYWORD_FETCH_LIMIT : FETCH_LIMIT;

        try (Cursor cursor = requireDb().rawQuery(
                "SELECT word, trans FROM " + table + " WHERE word MATCH ? LIMIT " + limit,
                new String[]{match})) {
            while (cursor.moveToNext()) {
                result.add(new Word(cursor.getString(0), cursor.getString(1)));
            }
        }

        // Batas fetch dapat memotong kata yang persis sama dengan kunci; pastikan tetap ikut.
        if (result.size() >= limit && !containsWord(result, keyword.trim())) {
            Word exact = findExact(table, keyword.trim());
            if (exact != null) result.add(exact);
        }

        Collections.sort(result, SearchHelper.rankComparator(keyword));
        return result;
    }

    private void addBaseEntries(List<Word> result, String keyword) {
        String typed = keyword.trim().toLowerCase(Locale.ENGLISH);
        List<Word> derived = new ArrayList<Word>();
        for (String base : findBases(typed)) {
            if (containsWord(result, base) || containsWord(derived, base)) continue;
            Word entry = findExact("data_en_id", base);
            if (entry != null) derived.add(entry);
        }
        if (derived.isEmpty()) return;

        int insertAt = 0;
        while (insertAt < result.size() && result.get(insertAt).getWord().equalsIgnoreCase(typed)) {
            insertAt++;
        }
        result.addAll(insertAt, derived);
    }

    private static boolean containsWord(List<Word> list, String word) {
        for (Word w : list) {
            if (w.getWord().equalsIgnoreCase(word)) return true;
        }
        return false;
    }

    private List<String> findBases(String form) {
        List<String> out = new ArrayList<String>();
        if (form.length() == 0) return out;
        try (Cursor cursor = requireDb().rawQuery(
                "SELECT base FROM forms WHERE form = ? LIMIT 8", new String[]{form})) {
            while (cursor.moveToNext()) {
                out.add(cursor.getString(0));
            }
        }
        return out;
    }

    private Word findExact(String table, String word) {
        String match = SearchHelper.buildMatchQuery(word);
        if (match.isEmpty()) return null;
        match = match.substring(0, match.length() - 1);

        try (Cursor cursor = requireDb().rawQuery(
                "SELECT word, trans FROM " + table + " WHERE word MATCH ? LIMIT 300",
                new String[]{match})) {
            while (cursor.moveToNext()) {
                if (cursor.getString(0).equalsIgnoreCase(word)) {
                    return new Word(cursor.getString(0), cursor.getString(1));
                }
            }
        }
        return null;
    }

    private SQLiteDatabase requireDb() {
        SQLiteDatabase db = mDb;
        if (db == null) throw new IllegalStateException("database closed");
        return db;
    }

    private void callListener(String keyword, List<Word> result) {
        if (mSearchListener.isEmpty()) return;

        List<SearchResultListener> listeners = new ArrayList<SearchResultListener>(mSearchListener);
        if (keyword.length() > 0 && result.isEmpty()) {
            for (SearchResultListener l : listeners) l.onNotFound(keyword);
        } else {
            for (SearchResultListener l : listeners) l.onFound(result);
        }
    }

    public void addSearchResultListener(SearchResultListener listener) {
        if (listener != null && !mSearchListener.contains(listener)) mSearchListener.add(listener);
    }

    public void removeSearchResultListener(SearchResultListener listener) {
        mSearchListener.remove(listener);
    }

    public void setLoadListener(LoadListener listener) {
        mLoadListener = listener;
    }

    public void setTranslationType(TranslationType type) {
        if (mTType != type) {
            mTType = type;
            mLastResults.clear();
            search(mLastKeyword);
        }
    }

    public TranslationType getTranslationType() {
        return mTType;
    }

    public interface LoadListener {
        void onLoading();

        void onLoadFailed();
    }

    public interface SearchResultListener {
        void onFound(List<Word> results);

        void onNotFound(String keyword);
    }
}
