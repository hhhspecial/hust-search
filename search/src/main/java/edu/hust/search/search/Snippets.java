package edu.hust.search.search;

import java.io.IOException;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.MultiPhraseQuery;
import org.apache.lucene.search.PhraseQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.QueryVisitor;
import org.apache.lucene.search.SynonymQuery;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.uhighlight.DefaultPassageFormatter;
import org.apache.lucene.search.uhighlight.LengthGoalBreakIterator;
import org.apache.lucene.search.uhighlight.UnifiedHighlighter;

/**
 * Đoạn trích bôi đậm bằng UnifiedHighlighter trên body_raw.
 *
 * <p>Chỉ mục không lưu offset nên highlighter phân tích lại văn bản gốc bằng StandardAnalyzer, đúng
 * analyzer người 3 dùng cho body_raw (HustIndexAnalyzer). Term của truy vấn trên các trường đã tách từ
 * như {@code học_bổng} được đổi thành cụm "học bổng" trên body_raw; truy vấn không dấu
 * (MultiPhraseQuery) được chuyển nguyên sang body_raw.
 */
final class Snippets {
    static final String FIELD = "body_raw";
    private static final Analyzer RAW = new StandardAnalyzer();
    private final UnifiedHighlighter highlighter;

    Snippets(IndexSearcher searcher) {
        highlighter = UnifiedHighlighter.builder(searcher, RAW)
                .withFormatter(new DefaultPassageFormatter("<b>", "</b>", " … ", true))
                .withBreakIterator(() -> LengthGoalBreakIterator.createClosestToLength(
                        BreakIterator.getSentenceInstance(Locale.ROOT), 160, 0.5f))
                .withMaxLength(200_000)
                .build();
    }

    String[] make(Query highlightQuery, int[] docIds) throws IOException {
        if (docIds.length == 0) return new String[0];
        Map<String, String[]> result = highlighter.highlightFields(new String[]{FIELD}, highlightQuery,
                docIds, new int[]{2});
        String[] snippets = result.get(FIELD);
        String[] out = new String[docIds.length];
        for (int i = 0; i < out.length; i++) {
            String s = snippets == null ? null : snippets[i];
            out[i] = s == null ? "" : s.strip();
        }
        return out;
    }

    /** Đổi mọi term của truy vấn tìm kiếm thành truy vấn âm tiết trên body_raw để bôi đậm. */
    static Query highlightQuery(Query searchQuery) {
        List<Query> parts = new ArrayList<>();
        List<Query> foldedSyllables = new ArrayList<>();
        Set<Query> multiPhrases = Collections.newSetFromMap(new IdentityHashMap<>());
        searchQuery.visit(new QueryVisitor() {
            @Override
            public void consumeTerms(Query query, Term... terms) {
                if (query instanceof MultiPhraseQuery mpq) {
                    if (multiPhrases.add(mpq)) addUnique(parts, toBodyRaw(mpq));
                } else if (query instanceof SynonymQuery && terms.length > 0 && terms[0].field().endsWith("_raw")) {
                    // Âm tiết lẻ của truy vấn không dấu: chỉ dùng khi không có cụm để bôi đậm.
                    for (Term t : terms) addPart(foldedSyllables, syllables(t.text()));
                } else if (query instanceof PhraseQuery) {
                    List<String> syllables = new ArrayList<>();
                    for (Term t : terms) syllables.addAll(syllables(t.text()));
                    addPart(parts, syllables);
                } else {
                    for (Term t : terms) addPart(parts, syllables(t.text()));
                }
            }

            @Override
            public QueryVisitor getSubVisitor(BooleanClause.Occur occur, Query parent) {
                return occur == BooleanClause.Occur.MUST_NOT ? QueryVisitor.EMPTY_VISITOR : this;
            }
        });
        if (multiPhrases.isEmpty()) for (Query q : foldedSyllables) addUnique(parts, q);
        BooleanQuery.Builder builder = new BooleanQuery.Builder();
        int limit = Math.min(parts.size(), IndexSearcher.getMaxClauseCount() / 2);
        for (int i = 0; i < limit; i++) builder.add(parts.get(i), BooleanClause.Occur.SHOULD);
        return builder.build();
    }

    private static List<String> syllables(String term) {
        return TextUtil.analyze(RAW, FIELD, term.replace('_', ' '));
    }

    private static Query toBodyRaw(MultiPhraseQuery mpq) {
        MultiPhraseQuery.Builder b = new MultiPhraseQuery.Builder().setSlop(mpq.getSlop());
        for (Term[] position : mpq.getTermArrays()) {
            Term[] moved = new Term[position.length];
            for (int i = 0; i < position.length; i++) moved[i] = new Term(FIELD, position[i].text());
            b.add(moved);
        }
        return b.build();
    }

    private static void addPart(List<Query> parts, List<String> syllables) {
        if (syllables.isEmpty()) return;
        addUnique(parts, syllables.size() == 1
                ? new TermQuery(new Term(FIELD, syllables.get(0)))
                : new PhraseQuery(FIELD, syllables.toArray(String[]::new)));
    }

    private static void addUnique(List<Query> parts, Query q) {
        if (!parts.contains(q)) parts.add(q);
    }
}
