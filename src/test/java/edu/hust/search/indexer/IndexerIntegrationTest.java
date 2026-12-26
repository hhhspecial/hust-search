package edu.hust.search.indexer;

import edu.hust.search.analyzer.HustIndexAnalyzer;
import edu.hust.search.analyzer.VietnameseText;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.store.FSDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class IndexerIntegrationTest {
    @TempDir Path temp;

    @Test
    void realVnCoreNlpSegmentationAndLucenePhraseSearchWorkTogether() throws Exception {
        Path jar = Path.of(System.getenv().getOrDefault("VNCORENLP_JAR", "VnCoreNLP-1.2.jar"));
        assumeTrue(Files.isRegularFile(jar), "Set VNCORENLP_JAR or place the ignored runtime JAR in the repo root");

        Path input = temp.resolve("pages.jsonl");
        Path index = temp.resolve("index");
        Files.writeString(input,
                "{\"url\":\"https://hust.test/a\",\"title\":\"Học bổng\",\"body\":\"Thông báo: học bổng, sinh viên.\",\"anchor\":[\"Học bổng\"]}\n" +
                "{\"url\":\"https://hust.test/b\",\"title\":\"Hỗ trợ\",\"body\":\"Học bổng cho sinh viên.\",\"anchor\":[]}\n",
                StandardCharsets.UTF_8);

        try (VietnameseText vn = new VietnameseText(jar)) {
            assertTrue(vn.segment("học bổng").contains("học_bổng"));
        }
        assertEquals(2, Indexer.build(input, index, jar));
        assertEquals(2, Indexer.build(input, index, jar), "rebuilding should upsert URLs, not duplicate documents");

        try (var directory = FSDirectory.open(index); var reader = DirectoryReader.open(directory);
             var analyzer = HustIndexAnalyzer.create()) {
            assertEquals(2, reader.numDocs());
            var searcher = new IndexSearcher(reader);
            var phrase = new QueryParser("body_raw", analyzer).parse("\"bổng, sinh\"");
            var hits = searcher.search(phrase, 10);
            assertEquals(1, hits.totalHits.value());
            assertEquals("https://hust.test/a", reader.storedFields().document(hits.scoreDocs[0].doc).get("url"));
        }
    }

    @Test
    void malformedJsonReportsInputLine() throws Exception {
        Path jar = Path.of(System.getenv().getOrDefault("VNCORENLP_JAR", "VnCoreNLP-1.2.jar"));
        assumeTrue(Files.isRegularFile(jar), "VnCoreNLP runtime required for indexer integration tests");
        Path input = temp.resolve("bad.jsonl");
        Files.writeString(input, "{\"url\":\"https://hust.test/valid\",\"body\":\"a\"}\n{bad json}\n", StandardCharsets.UTF_8);
        var error = assertThrows(IllegalArgumentException.class,
                () -> Indexer.build(input, temp.resolve("bad-index"), jar));
        assertTrue(error.getMessage().contains("line 2"));
        try (var directory = FSDirectory.open(temp.resolve("bad-index"))) {
            assertFalse(DirectoryReader.indexExists(directory), "a failed run must not commit a partial index");
        }
    }

    @Test
    void submissionArrayIndexesTheSameFieldsAsPagesJsonl() throws Exception {
        Path jar = Path.of(System.getenv().getOrDefault("VNCORENLP_JAR", "VnCoreNLP-1.2.jar"));
        assumeTrue(Files.isRegularFile(jar), "VnCoreNLP runtime required for indexer integration tests");
        Path pages = temp.resolve("pages.jsonl"), submission = temp.resolve("submission.json");
        Files.writeString(pages, """
                {"url":"https://hust.test/a","title":"Học bổng","body":"Thông báo học bổng.","anchor":["Học bổng","Sinh viên"]}
                {"url":"https://hust.test/b","title":"Lịch thi","body":"Lịch thi cuối kỳ.","anchor":[]}
                """);
        Files.writeString(submission, """
                [
                  {"url":"https://hust.test/a","title":"Học bổng","content":"Thông báo học bổng.","anchor":null,"desc":"Học bổng\\nSinh viên"},
                  {"url":"https://hust.test/b","title":"Lịch thi","content":"Lịch thi cuối kỳ.","desc":""}
                ]
                """);
        Path fromPages = temp.resolve("i1"), fromSubmission = temp.resolve("i2");
        assertEquals(2, Indexer.build(pages, fromPages, jar));
        assertEquals(2, Indexer.build(submission, fromSubmission, jar));
        try (var d1 = FSDirectory.open(fromPages); var r1 = DirectoryReader.open(d1);
             var d2 = FSDirectory.open(fromSubmission); var r2 = DirectoryReader.open(d2)) {
            assertEquals("học_bổng sinh_viên", r2.storedFields().document(0).get("anchor"));
            for (int i = 0; i < 2; i++) for (String f : new String[]{"url", "title", "body", "anchor", "title_raw", "body_raw"})
                assertEquals(r1.storedFields().document(i).get(f), r2.storedFields().document(i).get(f), f);
        }
    }

    @Test
    void badSubmissionRecordsReportTheirPosition() throws Exception {
        Path jar = Path.of(System.getenv().getOrDefault("VNCORENLP_JAR", "VnCoreNLP-1.2.jar"));
        assumeTrue(Files.isRegularFile(jar), "VnCoreNLP runtime required for indexer integration tests");
        String ok = "{\"url\":\"https://hust.test/a\",\"content\":\"a\"}";
        for (String second : new String[]{"{\"content\":\"a\"}", "{\"url\":\"https://hust.test/b\",\"content\":null}", "{bad", "5"}) {
            Path input = temp.resolve("bad.json");
            Files.writeString(input, "[" + ok + "," + second + "]");
            var error = assertThrows(IllegalArgumentException.class,
                    () -> Indexer.build(input, temp.resolve("bad-array"), jar), second);
            assertTrue(error.getMessage().contains("record 2"), error.getMessage());
        }
    }
}
