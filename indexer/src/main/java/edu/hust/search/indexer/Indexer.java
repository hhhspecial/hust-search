package edu.hust.search.indexer;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.hust.search.analyzer.HustIndexAnalyzer;
import edu.hust.search.analyzer.VietnameseText;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.store.FSDirectory;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Build a Lucene index from processing output: pages.jsonl (one {url, title, body, anchor[]} per line)
 * or submission.json (a JSON array of {url, title, content, desc}).
 */
public final class Indexer {
    private static final ObjectMapper JSON = new ObjectMapper();
    private Indexer() {}

    public static void main(String[] args) throws Exception {
        Path input = Path.of(args.length > 0 ? args[0] : "data/pages.jsonl");
        Path output = Path.of(args.length > 1 ? args[1] : "index");
        Path vnCoreJar = Path.of(System.getenv().getOrDefault("VNCORENLP_JAR", "VnCoreNLP-1.2.jar"));
        long count = build(input, output, vnCoreJar);
        System.out.println("Indexed " + count + " pages into " + output.toAbsolutePath());
    }

    /** Public entry point so integration tests and the team runner can supply explicit paths. */
    public static long build(Path input, Path output, Path vnCoreJar) throws Exception {
        Files.createDirectories(output);
        long count = 0;
        long suspiciousEncoding = 0;
        // commitOnClose=false: a failed run must not leave a partially updated index behind.
        try (VietnameseText vietnamese = new VietnameseText(vnCoreJar);
             Analyzer analyzer = HustIndexAnalyzer.create();
             FSDirectory directory = FSDirectory.open(output);
             IndexWriter writer = new IndexWriter(directory, new IndexWriterConfig(analyzer).setCommitOnClose(false));
             RecordReader records = new RecordReader(input)) {
            JsonNode row;
            while ((row = records.next()) != null) {
                String url = text(row, "url");
                if (url.isBlank()) throw new IllegalArgumentException("Missing url at " + records.position());

                String title = text(row, "title");
                String body = body(row, records);
                String anchor = anchors(row);
                if (looksMojibake(title) || looksMojibake(body) || looksMojibake(anchor)) suspiciousEncoding++;

                Document doc = new Document();
                doc.add(new StringField("url", url, Field.Store.YES));
                addText(doc, "title", vietnamese.segment(title));
                addText(doc, "body", vietnamese.segment(body));
                addText(doc, "anchor", vietnamese.segment(anchor));
                doc.add(new TextField("title_raw", title, Field.Store.YES));
                doc.add(new TextField("body_raw", body, Field.Store.YES));
                writer.updateDocument(new Term("url", url), doc);
                count++;
            }
            writer.commit();
        }
        if (suspiciousEncoding > 0)
            System.err.println("Warning: " + suspiciousEncoding + " pages contain likely UTF-8 mojibake. Check the input file encoding.");
        return count;
    }

    private static void addText(Document doc, String field, String value) {
        if (!value.isBlank()) doc.add(new TextField(field, value, Field.Store.YES));
    }

    private static String text(JsonNode node, String key) {
        JsonNode value = node.path(key);
        return value.isTextual() ? VietnameseText.normalize(value.asText()) : "";
    }

    /** pages.jsonl calls the main text "body"; submission.json calls it "content". */
    private static String body(JsonNode row, RecordReader records) {
        for (String key : new String[]{"body", "content"})
            if (row.path(key).isTextual()) return text(row, key);
        throw new IllegalArgumentException("Missing body/content at " + records.position());
    }

    /** Anchors are an array in pages.jsonl and newline-joined in submission.json's "desc". */
    private static String anchors(JsonNode row) {
        StringBuilder result = new StringBuilder();
        for (JsonNode item : row.path("anchor")) if (item.isTextual()) appendAnchor(result, item.asText());
        if (!row.path("anchor").isArray()) text(row, "desc").lines().forEach(line -> appendAnchor(result, line));
        return result.toString();
    }

    private static void appendAnchor(StringBuilder result, String anchor) {
        String value = VietnameseText.normalize(anchor);
        if (value.isEmpty()) return;
        if (!result.isEmpty()) result.append(' ');
        result.append(value);
    }

    private static boolean looksMojibake(String value) {
        for (int i = 0; i + 1 < value.length(); i++) {
            int first = value.charAt(i), second = value.charAt(i + 1);
            if ((first == 0x00c3 && second >= 0x0080 && second <= 0x00bf) ||
                    (first == 0x00e1 && (second == 0x00ba || second == 0x00bb))) return true;
        }
        return false;
    }

    /** Streams records from either format, chosen by the first non-blank character rather than the file name. */
    private static final class RecordReader implements AutoCloseable {
        private final BufferedReader reader;
        private final JsonParser array; // null when the input is JSONL
        private int number; // line number for JSONL, record number for an array

        RecordReader(Path input) throws IOException {
            reader = Files.newBufferedReader(input, StandardCharsets.UTF_8);
            try {
                int c;
                do {
                    reader.mark(1);
                    c = reader.read();
                    if (c == '\n') number++;
                } while (c == 0xFEFF || Character.isWhitespace(c));
                if (c != -1) reader.reset();
                if (c == '[') {
                    number = 0;
                    array = JSON.getFactory().createParser(reader);
                    array.nextToken();
                } else {
                    array = null;
                }
            } catch (IOException | RuntimeException e) {
                reader.close();
                throw e;
            }
        }

        /** The next record, or null at the end of the input. */
        JsonNode next() throws IOException {
            JsonNode row;
            try {
                if (array != null) {
                    number++;
                    if (array.nextToken() == JsonToken.END_ARRAY) {
                        if (array.nextToken() != null)
                            throw new IllegalArgumentException("Unexpected data after the JSON array");
                        return null;
                    }
                    row = JSON.readTree(array);
                } else {
                    String line;
                    do {
                        line = reader.readLine();
                        if (line == null) return null;
                        number++;
                    } while (line.isBlank());
                    row = JSON.readTree(line);
                }
            } catch (JsonProcessingException e) {
                throw new IllegalArgumentException("Invalid JSON at " + position(), e);
            }
            if (row == null || !row.isObject())
                throw new IllegalArgumentException("Expected a JSON object at " + position());
            return row;
        }

        String position() { return (array != null ? "record " : "line ") + number; }

        @Override public void close() throws IOException { reader.close(); }
    }
}
