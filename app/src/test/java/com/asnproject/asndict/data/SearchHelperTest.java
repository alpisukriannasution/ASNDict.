package com.asnproject.asndict.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SearchHelperTest {
    @Test
    public void matchQuery_singleWordGetsPrefixStar() {
        assertEquals("dog*", SearchHelper.buildMatchQuery("dog"));
    }

    @Test
    public void matchQuery_multipleWords() {
        assertEquals("look up*", SearchHelper.buildMatchQuery("look up"));
    }

    @Test
    public void matchQuery_punctuationIsRemoved() {
        assertEquals("don t*", SearchHelper.buildMatchQuery("don't"));
        assertEquals("dog*", SearchHelper.buildMatchQuery("\"dog\""));
        assertEquals("a n b*", SearchHelper.buildMatchQuery("a.n.b."));
    }

    @Test
    public void matchQuery_operatorsBecomeLowercaseWords() {
        assertEquals("or dog*", SearchHelper.buildMatchQuery("OR dog"));
        assertEquals("dog and cat*", SearchHelper.buildMatchQuery("dog AND cat"));
        assertEquals("not*", SearchHelper.buildMatchQuery("NOT"));
    }

    @Test
    public void matchQuery_emptyWhenNoLettersOrDigits() {
        assertEquals("", SearchHelper.buildMatchQuery(""));
        assertEquals("", SearchHelper.buildMatchQuery("   "));
        assertEquals("", SearchHelper.buildMatchQuery("-+*()"));
        assertEquals("", SearchHelper.buildMatchQuery(null));
    }

    @Test
    public void matchQuery_keepsDigitsAndNonAsciiLetters() {
        assertEquals("covid 19*", SearchHelper.buildMatchQuery("covid-19"));
        assertEquals("caf\u00e9*", SearchHelper.buildMatchQuery("caf\u00e9"));
    }

    @Test
    public void tokens_splitOnNonLettersAndDigits() {
        List<String> t = SearchHelper.tokens("  well-known, word! ");
        assertEquals(3, t.size());
        assertEquals("well", t.get(0));
        assertEquals("known", t.get(1));
        assertEquals("word", t.get(2));
        assertTrue(SearchHelper.tokens(null).isEmpty());
    }

    private static List<Word> words(String... w) {
        List<Word> out = new ArrayList<Word>();
        for (String s : w) out.add(new Word(s, ""));
        return out;
    }

    @Test
    public void rank_exactFirstThenPrefixThenRest_shorterFirst() {
        List<Word> list = words("runner", "up run", "running", "run", "rung");
        Collections.sort(list, SearchHelper.rankComparator("run"));
        assertEquals("run", list.get(0).getWord());
        assertEquals("rung", list.get(1).getWord());
        assertEquals("runner", list.get(2).getWord());
        assertEquals("running", list.get(3).getWord());
        assertEquals("up run", list.get(4).getWord());
    }

    @Test
    public void rank_isCaseInsensitive() {
        List<Word> list = words("Cat", "cats", "CAT");
        Collections.sort(list, SearchHelper.rankComparator("cat"));
        assertEquals("cats", list.get(2).getWord());
    }

    @Test
    public void rank_capitalizedHeadwordCountsAsExactMatch() {
        List<Word> list = words("Indonesian", "Indonesia", "Republic of Indonesia");
        Collections.sort(list, SearchHelper.rankComparator("indonesia"));
        assertEquals("Indonesia", list.get(0).getWord());
        assertEquals("Indonesian", list.get(1).getWord());
    }
}
