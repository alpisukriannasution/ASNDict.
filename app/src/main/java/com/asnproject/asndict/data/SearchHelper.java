package com.asnproject.asndict.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class SearchHelper {
    private SearchHelper() {}

    public static String buildMatchQuery(String keyword) {
        List<String> tokens = tokens(keyword);
        if (tokens.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tokens.size(); i++) {
            if (i > 0) sb.append(' ');
            String t = tokens.get(i);
            sb.append(isOperator(t) ? t.toLowerCase(Locale.ROOT) : t);
        }
        sb.append('*');
        return sb.toString();
    }

    private static boolean isOperator(String token) {
        return token.equalsIgnoreCase("OR") || token.equalsIgnoreCase("AND")
                || token.equalsIgnoreCase("NOT") || token.equalsIgnoreCase("NEAR");
    }

    static List<String> tokens(String keyword) {
        List<String> out = new ArrayList<String>();
        if (keyword == null) return out;
        for (String t : keyword.trim().split("[^\\p{L}\\p{N}]+")) {
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    public static Comparator<Word> rankComparator(final String keyword) {
        final String kw = keyword.trim().toLowerCase(Locale.ROOT);
        return new Comparator<Word>() {
            @Override
            public int compare(Word a, Word b) {
                int ra = rank(a.getWord().toLowerCase(Locale.ROOT), kw);
                int rb = rank(b.getWord().toLowerCase(Locale.ROOT), kw);
                if (ra != rb) return ra - rb;
                int la = a.getWord().length();
                int lb = b.getWord().length();
                if (la != lb) return la - lb;
                return a.getWord().compareToIgnoreCase(b.getWord());
            }
        };
    }

    private static int rank(String word, String kw) {
        if (word.equals(kw)) return 0;
        if (word.startsWith(kw)) return 1;
        return 2;
    }
}
