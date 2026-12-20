package edu.hust.search.search;

import edu.hust.search.analyzer.VietnameseText;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Tách từ câu truy vấn. Bản chạy thật phải dùng đúng VnCoreNLP như lúc lập chỉ mục
 * (lớp {@link VietnameseText} của người 3), nếu không từ ghép như {@code học_bổng}
 * trong truy vấn sẽ không khớp với chỉ mục.
 */
public interface Segmenter extends AutoCloseable {

    /** Trả về chuỗi các từ cách nhau bởi khoảng trắng, âm tiết trong một từ nối bằng '_'. */
    String segment(String text) throws IOException;

    @Override
    default void close() throws IOException {}

    /** VnCoreNLP 1.2 qua lớp dùng chung của người 3. Có khóa vì VnCoreNLP không an toàn đa luồng. */
    static Segmenter vnCoreNlp(Path jar) throws IOException {
        VietnameseText text = new VietnameseText(jar);
        return new Segmenter() {
            @Override public synchronized String segment(String value) throws IOException {
                return text.segment(value);
            }
            @Override public void close() throws IOException { text.close(); }
        };
    }

    /** Không ghép âm tiết: chỉ chuẩn hóa NFC, chữ thường, tách dấu câu. Dùng khi chưa có VnCoreNLP. */
    static Segmenter simple() {
        return value -> {
            String text = TextUtil.nfc(value).toLowerCase(Locale.ROOT);
            return String.join(" ", TextUtil.words(text));
        };
    }
}
