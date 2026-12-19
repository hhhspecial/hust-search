package edu.hust.search.indexer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.hust.search.analyzer.VietnameseText;
import edu.hust.search.analyzer.VietnameseLuceneAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.FSDirectory;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Build a Lucene index from the processing pages.jsonl contract. */
public final class Indexer {
    private static final ObjectMapper JSON = new ObjectMapper();
    private Indexer() {}
    public static void main(String[] args) throws Exception {
        Path input = Path.of(args.length > 0 ? args[0] : "data/pages.jsonl");
        Path output = Path.of(args.length > 1 ? args[1] : "index");
        Path vnCoreJar = Path.of(System.getenv().getOrDefault("VNCORENLP_JAR", "VnCoreNLP-1.2.jar"));
        Files.createDirectories(output);
        try (VietnameseText vietnamese = new VietnameseText(vnCoreJar);
             VietnameseLuceneAnalyzer analyzer = new VietnameseLuceneAnalyzer();
             FSDirectory directory = FSDirectory.open(output);
             IndexWriter writer = new IndexWriter(directory, new IndexWriterConfig(analyzer));
             BufferedReader reader = Files.newBufferedReader(input, StandardCharsets.UTF_8)) {
            String line; long count = 0; long suspiciousEncoding = 0; int lineNo = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) continue;
                JsonNode row;
                try { row = JSON.readTree(line); }
                catch (Exception e) { throw new IllegalArgumentException("Invalid JSON at line " + lineNo, e); }
                String url = text(row, "url");
                if (url.isBlank()) throw new IllegalArgumentException("Missing url at line " + lineNo);
                Document doc = new Document();
                doc.add(new StringField("url", url, Field.Store.YES));
                String title = text(row, "title");
                String body = text(row, "body");
                if (looksMojibake(title) || looksMojibake(body) || looksMojibake(anchors(row.path("anchor"))))
                    suspiciousEncoding++;
                addText(doc, "title", vietnamese.segment(title));
                addText(doc, "body", vietnamese.segment(body));
                addText(doc, "anchor", vietnamese.segment(anchors(row.path("anchor"))));
                // Raw syllable text is indexed with StandardAnalyzer-compatible tokens
                // through field-specific query analysis downstream, and retained verbatim.
                doc.add(new TextField("title_raw", title, Field.Store.YES));
                doc.add(new TextField("body_raw", body, Field.Store.YES));
                writer.updateDocument(new org.apache.lucene.index.Term("url", url), doc);
                count++;
            }
            writer.commit();
            System.out.println("Indexed " + count + " pages into " + output.toAbsolutePath());
            if (suspiciousEncoding > 0)
                System.err.println("Warning: " + suspiciousEncoding + " pages contain likely UTF-8 mojibake (Ã/áº). Check pages.jsonl encoding.");
        }
    }
    private static void addText(Document doc, String field, String value) {
        if (!value.isBlank()) doc.add(new TextField(field, value, Field.Store.YES));
    }
    private static String text(JsonNode node, String key) {
        JsonNode value = node.path(key);
        return value.isTextual() ? VietnameseText.normalize(value.asText()) : "";
    }
    private static String anchors(JsonNode node) {
        if (!node.isArray()) return "";
        StringBuilder result = new StringBuilder();
        for (JsonNode item : node) if (item.isTextual() && !item.asText().isBlank()) {
            if (!result.isEmpty()) result.append(' ');
            result.append(VietnameseText.normalize(item.asText()));
        }
        return result.toString();
    }
    private static boolean looksMojibake(String value) {
        for (int i = 0; i + 1 < value.length(); i++) {
            int first = value.charAt(i), second = value.charAt(i + 1);
            if ((first == 0x00c3 && second >= 0x0080 && second <= 0x00bf) ||
                    (first == 0x00e1 && (second == 0x00ba || second == 0x00bb))) return true;
        }
        return false;
    }
}
