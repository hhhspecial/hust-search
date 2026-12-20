package edu.hust.search.search;

import java.io.IOException;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.LowerCaseFilter;
import org.apache.lucene.analysis.util.CharTokenizer;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.PhraseQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.QueryVisitor;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.uhighlight.DefaultPassageFormatter;
import org.apache.lucene.search.uhighlight.LengthGoalBreakIterator;
import org.apache.lucene.search.uhighlight.UnifiedHighlighter;

/**
 * Đoạn trích bôi đậm bằng UnifiedHighlighter trên body_raw.
 *
 * <p>Chỉ mục không lưu offset nên highlighter phân tích lại văn bản gốc. Ở bước đó dùng
 * analyzer tách theo chữ/số (bỏ dấu câu), để "bổng," trong văn bản vẫn khớp "bổng" trong truy vấn.
 * Từ ghép {@code học_bổng} của truy vấn được đổi thành cụm "học bổng" trên body_raw.
 */
final class Snippets {
    static final String FIELD = "body_raw";
    private final UnifiedHighlighter highlighter;

    Snippets(IndexSearcher searcher) {
        highlighter = UnifiedHighlighter.builder(searcher, letterAnalyzer())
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
        BooleanQuery.Builder builder = new BooleanQuery.Builder();
        List<Query> parts = new ArrayList<>();
        searchQuery.visit(new QueryVisitor() {
            @Override
            public void consumeTerms(Query query, Term... terms) {
                if (query instanceof PhraseQuery) {
                    List<String> syllables = new ArrayList<>();
                    for (Term t : terms) syllables.addAll(TextUtil.syllables(t.text()));
                    addPart(parts, syllables);
                } else {
                    for (Term t : terms) addPart(parts, TextUtil.syllables(t.text()));
                }
            }

            @Override
            public QueryVisitor getSubVisitor(BooleanClause.Occur occur, Query parent) {
                return occur == BooleanClause.Occur.MUST_NOT ? QueryVisitor.EMPTY_VISITOR : this;
            }
        });
        int limit = Math.min(parts.size(), IndexSearcher.getMaxClauseCount() / 2);
        for (int i = 0; i < limit; i++) builder.add(parts.get(i), BooleanClause.Occur.SHOULD);
        return builder.build();
    }

    private static void addPart(List<Query> parts, List<String> syllables) {
        if (syllables.isEmpty()) return;
        Query q = syllables.size() == 1
                ? new TermQuery(new Term(FIELD, syllables.get(0)))
                : new PhraseQuery(FIELD, syllables.toArray(String[]::new));
        if (!parts.contains(q)) parts.add(q);
    }

    private static Analyzer letterAnalyzer() {
        return new Analyzer() {
            @Override
            protected TokenStreamComponents createComponents(String fieldName) {
                CharTokenizer tokenizer = CharTokenizer.fromTokenCharPredicate(Character::isLetterOrDigit);
                return new TokenStreamComponents(tokenizer, new LowerCaseFilter(tokenizer));
            }
        };
    }
}
