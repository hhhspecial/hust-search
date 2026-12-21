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
        Files.writeString(input, "{\"url\":\"https://hust.test/valid\"}\n{bad json}\n", StandardCharsets.UTF_8);
        var error = assertThrows(IllegalArgumentException.class,
                () -> Indexer.build(input, temp.resolve("bad-index"), jar));
        assertTrue(error.getMessage().contains("line 2"));
    }
}
