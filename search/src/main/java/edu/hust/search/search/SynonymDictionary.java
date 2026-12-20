package edu.hust.search.search;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.LowerCaseFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.core.WhitespaceTokenizer;
import org.apache.lucene.analysis.synonym.SynonymGraphFilter;
import org.apache.lucene.analysis.synonym.SynonymMap;
import org.apache.lucene.util.CharsRef;
import org.apache.lucene.util.CharsRefBuilder;

/**
 * Từ điển đồng nghĩa data/synonyms.txt (người 2 soạn), chỉ áp dụng lúc truy vấn.
 *
 * <p>Định dạng mỗi dòng: {@code ktx, ký túc xá} (cả nhóm tương đương nhau) hoặc
 * {@code ktx => ký túc xá} (một chiều). Dòng trống và dòng bắt đầu bằng {@code #} bị bỏ qua.
 * Mỗi vế được tách từ bằng cùng bộ tách từ với truy vấn, nên "ký túc xá" thành token
 * {@code ký_túc_xá}, khớp đúng token trong chỉ mục.
 */
public final class SynonymDictionary {
    private final SynonymMap map;
    private final int groups;

    private SynonymDictionary(SynonymMap map, int groups) {
        this.map = map;
        this.groups = groups;
    }

    public static SynonymDictionary empty() {
        return new SynonymDictionary(null, 0);
    }

    public static SynonymDictionary load(Path file, Segmenter segmenter) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return parse(reader, segmenter);
        }
    }

    public static SynonymDictionary parse(String text, Segmenter segmenter) throws IOException {
        return parse(new StringReader(text), segmenter);
    }

    public static SynonymDictionary parse(Reader input, Segmenter segmenter) throws IOException {
        BufferedReader reader = new BufferedReader(input);
        SynonymMap.Builder builder = new SynonymMap.Builder(true);
        CharsRefBuilder scratch = new CharsRefBuilder();
        int groups = 0;
        String line;
        while ((line = reader.readLine()) != null) {
            line = TextUtil.nfc(line.replace("\uFEFF", ""));
            if (line.isEmpty() || line.startsWith("#")) continue;
            int arrow = line.indexOf("=>");
            if (arrow >= 0) {
                List<String[]> from = entries(line.substring(0, arrow), segmenter);
                List<String[]> to = entries(line.substring(arrow + 2), segmenter);
                if (from.isEmpty() || to.isEmpty()) continue;
                for (String[] input1 : from)
                    for (String[] output : to)
                        add(builder, scratch, input1, output);
            } else {
                List<String[]> all = entries(line, segmenter);
                if (all.size() < 2) continue;
                for (String[] input1 : all)
                    for (String[] output : all)
                        if (input1 != output) add(builder, scratch, input1, output);
            }
            groups++;
        }
        return new SynonymDictionary(groups == 0 ? null : builder.build(), groups);
    }

    private static void add(SynonymMap.Builder builder, CharsRefBuilder scratch, String[] input, String[] output) {
        if (String.join(" ", input).equals(String.join(" ", output))) return;
        CharsRef in = SynonymMap.Builder.join(input, scratch);
        CharsRef in2 = CharsRef.deepCopyOf(in);
        CharsRef out = SynonymMap.Builder.join(output, scratch);
        builder.add(in2, CharsRef.deepCopyOf(out), true);
    }

    private static List<String[]> entries(String part, Segmenter segmenter) throws IOException {
        List<String[]> out = new ArrayList<>();
        for (String entry : part.split(",")) {
            List<String> tokens = TextUtil.tokens(segmenter.segment(entry));
            if (!tokens.isEmpty()) out.add(tokens.toArray(String[]::new));
        }
        return out;
    }

    public int groups() {
        return groups;
    }

    public boolean isEmpty() {
        return map == null;
    }

    /** Analyzer cho truy vấn đã tách từ: khoảng trắng, chữ thường, rồi chèn đồng nghĩa dạng đồ thị. */
    public Analyzer queryAnalyzer() {
        SynonymMap synonyms = map;
        return new Analyzer() {
            @Override
            protected TokenStreamComponents createComponents(String fieldName) {
                WhitespaceTokenizer tokenizer = new WhitespaceTokenizer();
                TokenStream stream = new LowerCaseFilter(tokenizer);
                if (synonyms != null) stream = new SynonymGraphFilter(stream, synonyms, true);
                return new TokenStreamComponents(tokenizer, stream);
            }
        };
    }
}
