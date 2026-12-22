package edu.hust.search.search;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.QueryVisitor;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.TopDocs;

/**
 * Phản hồi giả lập: coi top k tài liệu của truy vấn gốc là liên quan, chọn các từ nổi bật
 * (tf trong top k nhân idf trên toàn chỉ mục) rồi thêm vào truy vấn với trọng số thấp.
 */
final class PseudoRelevanceFeedback {
    private final IndexSearcher searcher;

    PseudoRelevanceFeedback(IndexSearcher searcher) {
        this.searcher = searcher;
    }

    record Expansion(Query query, List<String> terms) {}

    /**
     * @param mustKeepOriginal true khi truy vấn có cụm "..." bắt buộc: từ mở rộng chỉ để xếp hạng lại,
     *                         không được kéo thêm tài liệu thiếu cụm đó.
     */
    Expansion expand(Query original, SearchOptions options, boolean mustKeepOriginal) throws IOException {
        TopDocs top = searcher.search(original, options.prfDocs());
        if (top.scoreDocs.length == 0 || options.prfTerms() <= 0) return new Expansion(original, List.of());

        Set<String> queryTerms = new HashSet<>();
        original.visit(new QueryVisitor() {
            @Override public void consumeTerms(Query query, Term... terms) {
                for (Term t : terms) queryTerms.add(t.text());
            }
        });

        Map<String, Integer> tf = new HashMap<>();
        Map<String, Integer> docsWithTerm = new HashMap<>();
        StoredFields stored = searcher.storedFields();
        for (ScoreDoc sd : top.scoreDocs) {
            Document doc = stored.document(sd.doc);
            Set<String> seen = new HashSet<>();
            for (String field : new String[]{"title", "body"}) {
                String value = doc.get(field);
                if (value == null) continue;
                for (String token : TextUtil.tokens(value)) {
                    if (!candidate(token) || queryTerms.contains(token)) continue;
                    tf.merge(token, 1, Integer::sum);
                    if (seen.add(token)) docsWithTerm.merge(token, 1, Integer::sum);
                }
            }
        }

        IndexReader reader = searcher.getIndexReader();
        int n = Math.max(1, reader.numDocs());
        int minDocs = Math.min(2, top.scoreDocs.length);
        record Scored(String term, double score) {}
        List<Scored> scored = new ArrayList<>();
        for (Map.Entry<String, Integer> e : tf.entrySet()) {
            if (docsWithTerm.get(e.getKey()) < minDocs) continue;
            int df = reader.docFreq(new Term("body", e.getKey())) + reader.docFreq(new Term("title", e.getKey()));
            if (df == 0) continue;
            df = Math.min(df, n);
            double idf = Math.log(1 + (n - df + 0.5) / (df + 0.5));
            scored.add(new Scored(e.getKey(), e.getValue() * idf));
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed().thenComparing(Scored::term));
        List<String> chosen = scored.stream().limit(options.prfTerms()).map(Scored::term).toList();
        if (chosen.isEmpty()) return new Expansion(original, List.of());

        BooleanQuery.Builder extra = new BooleanQuery.Builder();
        for (String term : chosen) {
            extra.add(new TermQuery(new Term("title", term)), BooleanClause.Occur.SHOULD);
            extra.add(new TermQuery(new Term("body", term)), BooleanClause.Occur.SHOULD);
        }
        Query expansion = new BoostQuery(extra.build(), options.prfWeight());
        Query expanded = new BooleanQuery.Builder()
                .add(original, mustKeepOriginal ? BooleanClause.Occur.MUST : BooleanClause.Occur.SHOULD)
                .add(expansion, BooleanClause.Occur.SHOULD)
                .build();
        return new Expansion(expanded, chosen);
    }

    private static boolean candidate(String token) {
        if (token.length() < 2 || TextUtil.STOPWORDS.contains(token)) return false;
        boolean letter = false;
        for (int i = 0; i < token.length(); ) {
            int cp = token.codePointAt(i);
            if (Character.isLetter(cp)) letter = true;
            else if (!Character.isDigit(cp) && cp != '_' && cp != '-') return false;
            i += Character.charCount(cp);
        }
        return letter;
    }
}
