package edu.hust.search.search;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Các hàm xử lý chuỗi dùng chung trong module tìm kiếm. */
final class TextUtil {
    private TextUtil() {}

    static String nfc(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFC).strip();
    }

    static boolean hasWordChar(String token) {
        return token.codePoints().anyMatch(Character::isLetterOrDigit);
    }

    /** Bỏ dấu câu ở hai đầu token, giữ '_' bên trong từ ghép. */
    static String trimPunctuation(String token) {
        int start = 0, end = token.length();
        while (start < end && !isWordChar(token.codePointAt(start))) start += Character.charCount(token.codePointAt(start));
        while (end > start && !isWordChar(token.codePointBefore(end))) end -= Character.charCount(token.codePointBefore(end));
        return token.substring(start, end);
    }

    private static boolean isWordChar(int cp) {
        return Character.isLetterOrDigit(cp);
    }

    /** Tách chuỗi theo khoảng trắng và dấu câu, giữ '_' và các ký tự nối bên trong như "covid-19". */
    static List<String> words(String text) {
        List<String> out = new ArrayList<>();
        for (String raw : text.split("\\s+")) {
            String token = trimPunctuation(raw);
            if (!token.isEmpty() && hasWordChar(token)) out.add(token);
        }
        return out;
    }

    /** Các token (đã tách từ) của chuỗi kết quả VnCoreNLP, chữ thường, bỏ token chỉ có dấu câu. */
    static List<String> tokens(String segmented) {
        return words(nfc(segmented).toLowerCase(Locale.ROOT));
    }

    /** Âm tiết của một chuỗi: tách theo khoảng trắng và '_', chữ thường. */
    static List<String> syllables(String text) {
        return words(nfc(text).toLowerCase(Locale.ROOT).replace('_', ' '));
    }

    /** Các token mà analyzer sinh ra cho một trường, dùng để truy vấn khớp đúng cách chỉ mục đã phân tích. */
    static List<String> analyze(org.apache.lucene.analysis.Analyzer analyzer, String field, String text) {
        List<String> out = new ArrayList<>();
        try (org.apache.lucene.analysis.TokenStream ts = analyzer.tokenStream(field, nfc(text))) {
            var term = ts.addAttribute(org.apache.lucene.analysis.tokenattributes.CharTermAttribute.class);
            ts.reset();
            while (ts.incrementToken()) out.add(term.toString());
            ts.end();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return out;
    }

    /** Hư từ tiếng Việt thường gặp, bỏ qua khi chọn từ mở rộng cho phản hồi giả lập. */
    static final Set<String> STOPWORDS = Set.of(
            "của", "và", "các", "là", "được", "cho", "có", "trong", "với", "những", "này", "đã",
            "một", "để", "theo", "từ", "tại", "về", "khi", "thì", "ở", "đến", "do", "sẽ", "cũng",
            "như", "không", "hoặc", "bị", "nên", "vào", "ra", "lên", "đó", "nhiều", "số", "trên",
            "sau", "trước", "hơn", "còn", "mà", "nếu", "vẫn", "rằng", "nhằm", "cùng", "qua", "nhất",
            "đang", "giữa", "việc", "đây", "vì", "lại", "rất", "hay", "chỉ", "mỗi", "tới", "bởi",
            "thông_qua", "bao_gồm", "đối_với", "tuy_nhiên", "ngoài_ra", "trong_đó", "vì_vậy",
            "do_đó", "các_bạn", "chúng_tôi", "chúng_ta", "xem_thêm", "chi_tiết", "tại_đây",
            "ngày", "tháng", "năm");
}
