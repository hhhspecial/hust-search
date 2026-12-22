package edu.hust.search.search;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.MultiTerms;
import org.apache.lucene.index.Terms;
import org.apache.lucene.index.TermsEnum;
import org.apache.lucene.util.BytesRef;

/**
 * Tìm kiếm không dấu mà không cần thêm trường vào chỉ mục: lúc khởi động, gom các âm tiết của
 * title_raw/body_raw theo dạng bỏ dấu ("hoc" -> học, hóc, hộc...). Âm tiết không dấu trong truy vấn
 * được mở rộng thành các âm tiết có dấu tương ứng có trong chỉ mục.
 */
final class FoldedVocabulary {
    static final String[] FIELDS = {"title_raw", "body_raw"};
    private static final int MAX_VARIANTS = 12;
    private final Map<String, List<String>> variants = new HashMap<>();

    FoldedVocabulary(IndexReader reader) throws IOException {
        Map<String, Map<String, Integer>> byFolded = new HashMap<>();
        for (String field : FIELDS) {
            Terms terms = MultiTerms.getTerms(reader, field);
            if (terms == null) continue;
            TermsEnum it = terms.iterator();
            for (BytesRef term = it.next(); term != null; term = it.next()) {
                String text = term.utf8ToString();
                String folded = fold(text);
                if (!folded.equals(text))
                    byFolded.computeIfAbsent(folded, k -> new HashMap<>()).merge(text, it.docFreq(), Integer::sum);
            }
        }
        // Lượt hai: thêm chính dạng không dấu nếu nó cũng có trong chỉ mục (vd. "ktx", "email").
        for (String field : FIELDS) {
            Terms terms = MultiTerms.getTerms(reader, field);
            if (terms == null) continue;
            TermsEnum it = terms.iterator();
            for (Map.Entry<String, Map<String, Integer>> e : byFolded.entrySet()) {
                if (it.seekExact(new BytesRef(e.getKey()))) e.getValue().merge(e.getKey(), it.docFreq(), Integer::sum);
            }
        }
        for (Map.Entry<String, Map<String, Integer>> e : byFolded.entrySet()) {
            List<Map.Entry<String, Integer>> list = new ArrayList<>(e.getValue().entrySet());
            list.sort(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
            variants.put(e.getKey(), list.stream().limit(MAX_VARIANTS).map(Map.Entry::getKey).toList());
        }
    }

    /** Bỏ dấu tiếng Việt, đổi đ thành d, chữ thường. */
    static String fold(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return decomposed.replace('đ', 'd').replace('Đ', 'D').toLowerCase(Locale.ROOT);
    }

    /** Âm tiết gõ không dấu (chỉ ký tự ASCII) và trong chỉ mục có dạng có dấu tương ứng. */
    boolean expandable(String syllable) {
        if (!syllable.chars().allMatch(c -> c < 128)) return false;
        List<String> v = variants.get(syllable);
        return v != null && v.stream().anyMatch(s -> !s.equals(syllable));
    }

    /**
     * Cả câu gõ không dấu: mọi âm tiết đều là ASCII và ít nhất một âm tiết có dạng có dấu trong chỉ mục.
     * Chỉ cần một dấu thanh là coi như người dùng gõ có dấu, không mở rộng nữa.
     */
    boolean unaccentedQuery(List<String> syllables) {
        if (syllables.isEmpty()) return false;
        for (String s : syllables) if (!s.chars().allMatch(c -> c < 128)) return false;
        return syllables.stream().anyMatch(this::expandable);
    }

    /** Các dạng trong chỉ mục của một âm tiết: chính nó nếu đã có dấu, hoặc các dạng có dấu nếu gõ không dấu. */
    List<String> expand(String syllable) {
        return expandable(syllable) ? variants.get(syllable) : List.of(syllable);
    }

    int size() {
        return variants.size();
    }
}
