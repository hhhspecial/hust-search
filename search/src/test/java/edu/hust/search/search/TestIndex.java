package edu.hust.search.search;

import edu.hust.search.analyzer.VietnameseLuceneAnalyzer;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;

/** Chỉ mục nhỏ trong bộ nhớ, cùng lược đồ với indexer/Indexer.java của người 3. */
final class TestIndex {
    private TestIndex() {}

    /** Thay VnCoreNLP trong kiểm thử: ghép âm tiết theo từ điển, ưu tiên từ dài nhất. */
    static final Segmenter SEGMENTER = new DictSegmenter(List.of(
            "học bổng", "khuyến khích", "học tập", "sinh viên", "kết quả", "hồ sơ", "công tác",
            "lịch thi", "cuối kỳ", "học kỳ", "đào tạo", "ký túc xá", "bách khoa", "tòa nhà",
            "đăng ký", "tin tức", "tổ chức", "xuất sắc", "tuyển sinh", "đại học", "chính quy",
            "điểm chuẩn", "học phí", "thông báo", "thông tin", "trang chủ"));

    record Page(String url, String title, String body, List<String> anchors) {}

    static final List<Page> PAGES = List.of(
            new Page("https://ctsv.hust.edu.vn/a", "Thông báo học bổng khuyến khích học tập",
                    "Sinh viên đạt kết quả tốt được xét học bổng khuyến khích học tập. "
                            + "Hồ sơ học bổng nộp tại phòng Công tác sinh viên.",
                    List.of("học bổng")),
            new Page("https://soict.hust.edu.vn/b", "Lịch thi cuối kỳ học kỳ 1",
                    "Lịch thi cuối kỳ dành cho sinh viên các khoa. Sinh viên xem lịch thi trên trang đào tạo.",
                    List.of("lịch thi")),
            new Page("https://hust.edu.vn/c", "Ký túc xá Bách khoa",
                    "Ký túc xá có 10 tòa nhà dành cho sinh viên. Đăng ký ở ký túc xá theo học kỳ.",
                    List.of()),
            new Page("https://hust.edu.vn/d", "Tin tức",
                    "Trường tổ chức lễ trao học bổng cho sinh viên xuất sắc.",
                    List.of()),
            new Page("https://ts.hust.edu.vn/e", "Tuyển sinh đại học",
                    "Thông tin tuyển sinh đại học chính quy năm 2026, điểm chuẩn và học phí.",
                    List.of("tuyển sinh")));

    static Directory build() throws IOException {
        Directory dir = new ByteBuffersDirectory();
        try (IndexWriter writer = new IndexWriter(dir, new IndexWriterConfig(new VietnameseLuceneAnalyzer()))) {
            for (Page p : PAGES) {
                Document doc = new Document();
                doc.add(new StringField("url", p.url(), Field.Store.YES));
                addText(doc, "title", SEGMENTER.segment(p.title()));
                addText(doc, "body", SEGMENTER.segment(p.body()));
                addText(doc, "anchor", SEGMENTER.segment(String.join(" ", p.anchors())));
                doc.add(new TextField("title_raw", p.title(), Field.Store.YES));
                doc.add(new TextField("body_raw", p.body(), Field.Store.YES));
                writer.updateDocument(new Term("url", p.url()), doc);
            }
        }
        return dir;
    }

    private static void addText(Document doc, String field, String value) {
        if (!value.isBlank()) doc.add(new TextField(field, value, Field.Store.YES));
    }

    private static final class DictSegmenter implements Segmenter {
        private final List<String[]> words = new ArrayList<>();

        DictSegmenter(List<String> dict) {
            for (String w : dict) words.add(w.split(" "));
            words.sort(Comparator.comparingInt((String[] w) -> w.length).reversed());
        }

        @Override
        public String segment(String text) {
            List<String> tokens = new ArrayList<>();
            for (String raw : TextUtil.nfc(text).toLowerCase(Locale.ROOT).split("\\s+")) {
                String word = TextUtil.trimPunctuation(raw);
                if (!word.isEmpty()) tokens.add(word);
                String tail = raw.substring(raw.indexOf(word) + word.length());
                if (!tail.isEmpty() && !word.isEmpty()) tokens.add(tail);
            }
            List<String> out = new ArrayList<>();
            for (int i = 0; i < tokens.size(); ) {
                int matched = 1;
                for (String[] w : words) {
                    if (i + w.length > tokens.size()) continue;
                    boolean ok = true;
                    for (int k = 0; k < w.length && ok; k++) ok = tokens.get(i + k).equals(w[k]);
                    if (ok) { matched = w.length; break; }
                }
                out.add(String.join("_", tokens.subList(i, i + matched)));
                i += matched;
            }
            return String.join(" ", out);
        }
    }
}
