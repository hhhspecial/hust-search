package edu.hust.search.search;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.spell.DirectSpellChecker;
import org.apache.lucene.search.spell.SuggestMode;
import org.apache.lucene.search.spell.SuggestWord;

/**
 * Sửa lỗi chính tả bằng DirectSpellChecker trên chính chỉ mục (trường đã tách từ).
 * Từ không có trong chỉ mục được thay bằng từ gần nhất (tối đa 2 phép sửa). Hai từ liền nhau
 * đều lạ được thử ghép lại trước, để "hoc bong" thành "học_bổng" thay vì sửa từng âm tiết.
 */
final class SpellCorrector {
    private static final String[] FIELDS = {"body", "title", "anchor"};
    private static final String[] RAW_FIELDS = {"body_raw", "title_raw"};
    private final IndexReader reader;
    private final DirectSpellChecker checker = new DirectSpellChecker();

    SpellCorrector(IndexReader reader) {
        this.reader = reader;
        checker.setMaxEdits(2);
        checker.setMinPrefix(0);
        checker.setMinQueryLength(2);
        checker.setAccuracy(0.5f);
    }

    /** Trả về truy vấn đã sửa (âm tiết cách nhau bởi dấu cách) hoặc null nếu không cần sửa. */
    String correct(List<String> tokens) throws IOException {
        List<String> out = new ArrayList<>();
        boolean changed = false;
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (known(token)) {
                out.add(token);
                continue;
            }
            if (i + 1 < tokens.size() && !known(tokens.get(i + 1))) {
                String joined = best(token + "_" + tokens.get(i + 1));
                if (joined != null) {
                    out.add(joined);
                    changed = true;
                    i++;
                    continue;
                }
            }
            String fixed = best(token);
            if (fixed == null && token.contains("_")) {
                List<String> parts = new ArrayList<>();
                for (String syllable : token.split("_")) {
                    String s = known(syllable) ? syllable : best(syllable);
                    parts.add(s == null ? syllable : s);
                }
                String rebuilt = String.join("_", parts);
                if (!rebuilt.equals(token)) fixed = rebuilt;
            }
            if (fixed != null) {
                out.add(fixed);
                changed = true;
            } else {
                out.add(token);
            }
        }
        return changed ? String.join(" ", out).replace('_', ' ') : null;
    }

    private boolean known(String token) throws IOException {
        if (!token.codePoints().anyMatch(Character::isLetter)) return true;
        for (String field : FIELDS)
            if (reader.docFreq(new Term(field, token)) > 0) return true;
        // Không có trong trường đã tách từ nhưng mọi âm tiết đều có trong văn bản gốc:
        // chỉ là tách từ khác (vd. "bổng" nằm trong "học_bổng"), không phải lỗi gõ.
        for (String syllable : token.split("_")) {
            boolean found = false;
            for (String field : RAW_FIELDS)
                if (reader.docFreq(new Term(field, syllable)) > 0) { found = true; break; }
            if (!found) return false;
        }
        return true;
    }

    /**
     * Từ gần nhất: ưu tiên trường đã tách từ (từ ghép), sau đó mới tới âm tiết trong *_raw.
     * Bỏ các term của *_raw còn dính dấu câu như "bổng," (do *_raw chỉ tách theo khoảng trắng).
     */
    private String best(String token) throws IOException {
        for (String[] group : new String[][]{FIELDS, RAW_FIELDS}) {
            SuggestWord best = null;
            for (String field : group) {
                for (SuggestWord word : checker.suggestSimilar(new Term(field, token), 5, reader,
                        SuggestMode.SUGGEST_WHEN_NOT_IN_INDEX)) {
                    if (!TextUtil.trimPunctuation(word.string).equals(word.string)) continue;
                    if (best == null || word.score > best.score
                            || (word.score == best.score && word.freq > best.freq))
                        best = word;
                }
            }
            if (best != null) return best.string;
        }
        return null;
    }
}
