package edu.hust.search.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.lucene.store.Directory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SearchEngineTest {
    static Directory dir;
    static SearchEngine engine;
    static final SearchOptions BASIC = SearchOptions.BASIC;

    @BeforeAll
    static void setUp() throws Exception {
        dir = TestIndex.build();
        SynonymDictionary syn = SynonymDictionary.parse("# thử\nktx, ký túc xá\nhọc phí => tiền học\n",
                TestIndex.SEGMENTER);
        engine = new SearchEngine(dir, TestIndex.SEGMENTER, syn, BASIC);
    }

    @AfterAll
    static void tearDown() throws Exception {
        engine.close();
        dir.close();
    }

    private static List<String> urls(SearchResponse r) {
        return r.results().stream().map(SearchResponse.Hit::url).toList();
    }

    @Test
    void freeTextRanksTitleAndAnchorMatchFirst() throws Exception {
        SearchResponse r = engine.search("Học bổng", 1, 10, BASIC);
        assertEquals(2, r.total());
        assertEquals(List.of("https://ctsv.hust.edu.vn/a", "https://hust.edu.vn/d"), urls(r));
        assertEquals("Thông báo học bổng khuyến khích học tập", r.results().get(0).title());
        assertTrue(r.results().get(0).score() > r.results().get(1).score());
        assertNull(r.didYouMean());
    }

    @Test
    void phraseIsRequired() throws Exception {
        SearchResponse r = engine.search("sinh viên \"lịch thi\"", 1, 10, BASIC);
        assertEquals(List.of("https://soict.hust.edu.vn/b"), urls(r));
        SearchResponse none = engine.search("\"thi lịch\"", 1, 10, BASIC);
        assertEquals(0, none.total());
    }

    @Test
    void phraseMatchesDespitePunctuationInRawText() throws Exception {
        // "học tập." trong body_raw dính dấu chấm, vẫn phải khớp nhờ trường đã tách từ.
        SearchResponse r = engine.search("\"học tập\"", 1, 10, BASIC);
        assertEquals(List.of("https://ctsv.hust.edu.vn/a"), urls(r));
    }

    @Test
    void rawPhraseIgnoresPunctuation() throws Exception {
        // "học tập. Hồ sơ": body_raw dùng StandardAnalyzer nên dấu chấm không chặn cụm.
        SearchResponse r = engine.search("\"tập hồ sơ\"", 1, 10, BASIC);
        assertEquals(List.of("https://ctsv.hust.edu.vn/a"), urls(r));
    }

    @Test
    void unaccentedQueryMatchesAccentedText() throws Exception {
        SearchResponse r = engine.search("hoc bong", 1, 10, BASIC);
        assertEquals(List.of("https://ctsv.hust.edu.vn/a", "https://hust.edu.vn/d"), urls(r));
        assertEquals("học bổng", r.didYouMean());
        assertTrue(r.results().get(0).snippet().toLowerCase().contains("học bổng</b>"), r.results().get(0).snippet());
        assertFalse(r.results().get(0).snippet().contains("<b>học</b> tập"), r.results().get(0).snippet());
        assertEquals(0, engine.search("hoc bong", 1, 10, BASIC.withFold(false)).total());
        assertEquals(List.of("https://soict.hust.edu.vn/b"), urls(engine.search("\"lich thi\"", 1, 10, BASIC)));
        assertEquals(List.of("https://hust.edu.vn/c"), urls(engine.search("ky tuc xa", 1, 3, BASIC)).subList(0, 1));
    }

    @Test
    void accentedQueryIsNotFolded() throws Exception {
        // Có một dấu là coi như gõ có dấu: không mở rộng, điểm giữ như khi tắt fold.
        SearchResponse on = engine.search("sinh viên", 1, 10, BASIC);
        SearchResponse off = engine.search("sinh viên", 1, 10, BASIC.withFold(false));
        assertEquals(off, on);
    }

    @Test
    void pagingIsStableAndTotalIsExact() throws Exception {
        SearchResponse all = engine.search("sinh viên", 1, 100, BASIC);
        assertEquals(4, all.total());
        List<String> paged = new ArrayList<>();
        for (int page = 1; page <= 3; page++) {
            SearchResponse r = engine.search("sinh viên", page, 2, BASIC);
            assertEquals(all.total(), r.total());
            paged.addAll(urls(r));
        }
        assertEquals(urls(all), paged);
        assertTrue(engine.search("sinh viên", 9, 2, BASIC).results().isEmpty());
    }

    @Test
    void snippetIsHighlightedAndEscaped() throws Exception {
        SearchResponse r = engine.search("học bổng", 1, 10, BASIC);
        String snippet = r.results().get(0).snippet();
        assertTrue(snippet.contains("<b>"), snippet);
        assertTrue(snippet.toLowerCase().contains("học bổng</b>") || snippet.toLowerCase().contains("bổng</b>"), snippet);
        assertFalse(snippet.contains("<b>tốt"), snippet);
    }

    @Test
    void synonymsCanBeSwitched() throws Exception {
        assertEquals(0, engine.search("ktx", 1, 10, BASIC).total());
        SearchResponse on = engine.search("ktx", 1, 10, BASIC.withSynonyms(true));
        assertEquals(List.of("https://hust.edu.vn/c"), urls(on));
        assertTrue(on.results().get(0).snippet().contains("<b>"), on.results().get(0).snippet());
    }

    @Test
    void prfAddsRelatedDocuments() throws Exception {
        SearchResponse base = engine.search("khuyến khích", 1, 10, BASIC);
        assertEquals(List.of("https://ctsv.hust.edu.vn/a"), urls(base));
        SearchResponse prf = engine.search("khuyến khích", 1, 10, BASIC.withPrf(true));
        assertTrue(prf.total() > base.total(), "PRF phải kéo thêm tài liệu: " + urls(prf));
        assertEquals("https://ctsv.hust.edu.vn/a", prf.results().get(0).url());
        assertTrue(engine.describe("khuyến khích", BASIC.withPrf(true)).contains("Từ mở rộng"));
    }

    @Test
    void prfKeepsRequiredPhrase() throws Exception {
        SearchResponse prf = engine.search("\"lịch thi\"", 1, 10, BASIC.withPrf(true));
        assertEquals(List.of("https://soict.hust.edu.vn/b"), urls(prf));
    }

    @Test
    void didYouMeanFixesMissingDiacritics() throws Exception {
        SearchResponse r = engine.search("hoc bong", 1, 10, BASIC);
        assertEquals("học bổng", r.didYouMean());
        assertEquals("lịch thi", engine.search("lich thi", 1, 10, BASIC).didYouMean());
        assertNull(engine.search("bổng", 1, 10, BASIC).didYouMean());
    }

    @Test
    void suggestMatchesInfixWithoutDiacritics() throws Exception {
        assertTrue(engine.suggest("học b").contains("Thông báo học bổng khuyến khích học tập"));
        assertTrue(engine.suggest("hoc b").contains("Thông báo học bổng khuyến khích học tập"));
        assertTrue(engine.suggest("ky tuc").contains("Ký túc xá Bách khoa"));
        assertTrue(engine.suggest("zzzz").isEmpty());
    }

    @Test
    void explainShowsScoreBreakdown() throws Exception {
        String text = engine.explain("học bổng", "https://ctsv.hust.edu.vn/a", BASIC);
        assertTrue(text.contains("weight("), text);
        assertTrue(text.contains("title:học_bổng"), text);
        assertThrows(IllegalArgumentException.class,
                () -> engine.explain("học bổng", "https://khong-co.vn", BASIC));
    }

    @Test
    void emptyAndInvalidInput() throws Exception {
        assertEquals(0, engine.search("\"\"", 1, 10, BASIC).total());
        assertEquals(0, engine.search("...", 1, 10, BASIC).total());
        assertThrows(IllegalArgumentException.class, () -> engine.search("x", 0, 10, BASIC));
        assertThrows(IllegalArgumentException.class, () -> engine.search("x", 1, 101, BASIC));
    }

    @Test
    void queryParsing() {
        assertEquals(new UserQuery("a c", List.of("b")), UserQuery.parse("a \"b\" c"));
        assertEquals(new UserQuery("a b", List.of()), UserQuery.parse("a \"b"));
        assertEquals(new UserQuery("", List.of("x y")), UserQuery.parse("“x y”"));
        Map<String, String> p = SearchServer.parseQuery("query=h%E1%BB%8Dc+b%E1%BB%95ng&prf=1");
        assertEquals("học bổng", p.get("query"));
        assertTrue(SearchServer.options(BASIC, p).prf());
        assertFalse(SearchServer.options(BASIC, p).synonyms());
    }
}
