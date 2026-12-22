package edu.hust.search.search;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.LowerCaseFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.miscellaneous.ASCIIFoldingFilter;
import org.apache.lucene.analysis.standard.StandardTokenizer;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.search.suggest.InputIterator;
import org.apache.lucene.search.suggest.Lookup;
import org.apache.lucene.search.suggest.analyzing.AnalyzingInfixSuggester;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.util.Bits;
import org.apache.lucene.util.BytesRef;

/**
 * Gợi ý khi gõ bằng AnalyzingInfixSuggester, dựng trong bộ nhớ từ tiêu đề các trang.
 * Analyzer bỏ dấu (ASCIIFolding) nên gõ "hoc bo" vẫn gợi ý được "Học bổng ...".
 */
final class TitleSuggester implements AutoCloseable {
    private static final int MAX_LENGTH = 160;
    private final AnalyzingInfixSuggester suggester;
    private final boolean built;

    TitleSuggester(IndexReader reader) throws IOException {
        Map<String, Long> titles = new LinkedHashMap<>();
        StoredFields stored = reader.storedFields();
        Bits live = org.apache.lucene.index.MultiBits.getLiveDocs(reader);
        for (int doc = 0; doc < reader.maxDoc(); doc++) {
            if (live != null && !live.get(doc)) continue;
            String title = TextUtil.nfc(stored.document(doc).get("title_raw")).replaceAll("\\s+", " ");
            if (title.isEmpty() || title.length() > MAX_LENGTH) continue;
            titles.merge(title, 1L, Long::sum);
        }
        Analyzer analyzer = foldingAnalyzer();
        suggester = new AnalyzingInfixSuggester(new ByteBuffersDirectory(), analyzer, analyzer,
                AnalyzingInfixSuggester.DEFAULT_MIN_PREFIX_CHARS, false);
        built = !titles.isEmpty();
        if (built) suggester.build(new MapInput(titles));
    }

    List<String> suggest(String prefix, int count) throws IOException {
        String key = TextUtil.nfc(prefix);
        if (!built || key.isEmpty()) return List.of();
        Set<String> out = new LinkedHashSet<>();
        for (Lookup.LookupResult r : suggester.lookup(key, count * 2, true, false)) {
            out.add(r.key.toString());
            if (out.size() == count) break;
        }
        return new ArrayList<>(out);
    }

    @Override
    public void close() throws IOException {
        suggester.close();
    }

    private static Analyzer foldingAnalyzer() {
        return new Analyzer() {
            @Override
            protected TokenStreamComponents createComponents(String fieldName) {
                StandardTokenizer tokenizer = new StandardTokenizer();
                TokenStream stream = new ASCIIFoldingFilter(new LowerCaseFilter(tokenizer));
                return new TokenStreamComponents(tokenizer, stream);
            }
        };
    }

    private static final class MapInput implements InputIterator {
        private final Iterator<Map.Entry<String, Long>> it;
        private long weight;

        MapInput(Map<String, Long> entries) {
            it = entries.entrySet().iterator();
        }

        @Override public BytesRef next() {
            if (!it.hasNext()) return null;
            Map.Entry<String, Long> e = it.next();
            weight = e.getValue();
            return new BytesRef(e.getKey());
        }
        @Override public long weight() { return weight; }
        @Override public BytesRef payload() { return null; }
        @Override public boolean hasPayloads() { return false; }
        @Override public Set<BytesRef> contexts() { return null; }
        @Override public boolean hasContexts() { return false; }
    }
}
