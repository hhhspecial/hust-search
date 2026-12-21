package edu.hust.search.search;

import edu.hust.search.analyzer.HustIndexAnalyzer;
import edu.hust.search.analyzer.VietnameseLuceneAnalyzer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.Explanation;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.MultiPhraseQuery;
import org.apache.lucene.search.PhraseQuery;
import org.apache.lucene.search.SynonymQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.search.TopScoreDocCollectorManager;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apache.lucene.util.QueryBuilder;

/**
 * Hai hàm theo docs/contract.md:
 * <ul>
 *   <li>{@code search(query, page, size) -> {total, didYouMean, results: [{url, title, snippet, score}]}}</li>
 *   <li>{@code suggest(prefix) -> [string]}</li>
 * </ul>
 *
 * <p>Xếp hạng BM25 (mặc định của Lucene). Văn bản tự do: tách từ bằng VnCoreNLP rồi tạo
 * BooleanQuery SHOULD trên title^3, anchor^2, body^1. Cụm trong "..." là điều kiện bắt buộc:
 * PhraseQuery trên title_raw/body_raw (theo âm tiết), hoặc trên title/anchor/body (theo từ).
 */
public final class SearchEngine implements AutoCloseable {
    static final String[] FIELDS = {"title", "anchor", "body"};
    static final float[] BOOSTS = {3f, 2f, 1f};
    private static final int MAX_WINDOW = 100_000;
    private static final int SUGGESTIONS = 8;

    private final Directory directory;
    private final boolean ownsDirectory;
    private final DirectoryReader reader;
    private final IndexSearcher searcher;
    private final Segmenter segmenter;
    private final SynonymDictionary synonyms;
    private final SearchOptions defaults;
    private final Analyzer plainAnalyzer = new VietnameseLuceneAnalyzer();
    /** Analyzer theo trường của người 3: title_raw/body_raw dùng StandardAnalyzer. */
    private final Analyzer fieldAnalyzer = HustIndexAnalyzer.create();
    private final Analyzer synonymAnalyzer;
    private final FoldedVocabulary folded;
    private final Snippets snippets;
    private final SpellCorrector spell;
    private final TitleSuggester suggester;
    private final PseudoRelevanceFeedback prf;

    public static SearchEngine open(Path index, Segmenter segmenter, SynonymDictionary synonyms,
                                    SearchOptions defaults) throws IOException {
        return new SearchEngine(FSDirectory.open(index), true, segmenter, synonyms, defaults);
    }

    public SearchEngine(Directory directory, Segmenter segmenter, SynonymDictionary synonyms,
                        SearchOptions defaults) throws IOException {
        this(directory, false, segmenter, synonyms, defaults);
    }

    private SearchEngine(Directory directory, boolean ownsDirectory, Segmenter segmenter,
                         SynonymDictionary synonyms, SearchOptions defaults) throws IOException {
        this.directory = directory;
        this.ownsDirectory = ownsDirectory;
        this.reader = DirectoryReader.open(directory);
        this.searcher = new IndexSearcher(reader);
        this.segmenter = segmenter;
        this.synonyms = synonyms == null ? SynonymDictionary.empty() : synonyms;
        this.defaults = defaults == null ? SearchOptions.BASIC : defaults;
        this.synonymAnalyzer = this.synonyms.queryAnalyzer();
        this.snippets = new Snippets(searcher);
        this.spell = new SpellCorrector(reader);
        this.suggester = new TitleSuggester(reader);
        this.prf = new PseudoRelevanceFeedback(searcher);
        this.folded = new FoldedVocabulary(reader);
    }

    public SearchOptions defaults() { return defaults; }
    public int numDocs() { return reader.numDocs(); }
    public int synonymGroups() { return synonyms.groups(); }

    // ------------------------------------------------------------------ search

    public SearchResponse search(String query, int page, int size) throws IOException {
        return search(query, page, size, defaults);
    }

    public SearchResponse search(String query, int page, int size, SearchOptions options) throws IOException {
        if (page < 1) throw new IllegalArgumentException("page phải >= 1");
        if (size < 1 || size > 100) throw new IllegalArgumentException("size phải trong khoảng 1..100");
        Prepared p = prepare(query, options);
        String didYouMean = p.tokens.isEmpty() ? null : spell.correct(p.tokens);
        if (p.query == null) return new SearchResponse(0, didYouMean, List.of());

        long start = (long) (page - 1) * size;
        if (start >= MAX_WINDOW) return new SearchResponse(searcher.count(p.query), didYouMean, List.of());
        int window = (int) Math.min(start + size, MAX_WINDOW);
        TopDocs top = searcher.search(p.query, new TopScoreDocCollectorManager(window, Integer.MAX_VALUE));

        ScoreDoc[] all = top.scoreDocs;
        int from = (int) Math.min(start, all.length), to = Math.min(all.length, from + size);
        int[] docIds = new int[to - from];
        for (int i = from; i < to; i++) docIds[i - from] = all[i].doc;
        String[] snippetText = snippets.make(p.highlight, docIds);

        StoredFields stored = searcher.storedFields();
        List<SearchResponse.Hit> hits = new ArrayList<>(docIds.length);
        for (int i = from; i < to; i++) {
            Document doc = stored.document(all[i].doc);
            String url = doc.get("url");
            String title = TextUtil.nfc(doc.get("title_raw"));
            hits.add(new SearchResponse.Hit(url, title.isEmpty() ? url : title, snippetText[i - from], all[i].score));
        }
        return new SearchResponse(top.totalHits.value(), didYouMean, hits);
    }

    // ------------------------------------------------------------------ suggest

    public List<String> suggest(String prefix) throws IOException {
        return suggester.suggest(prefix, SUGGESTIONS);
    }

    // ------------------------------------------------------------------ explain

    /** Truy vấn Lucene cuối cùng (sau đồng nghĩa và phản hồi giả lập), để xem và đưa vào báo cáo. */
    public String describe(String query, SearchOptions options) throws IOException {
        Prepared p = prepare(query, options);
        StringBuilder out = new StringBuilder();
        out.append("Cấu hình: ").append(options.label()).append('\n');
        out.append("Từ sau tách từ: ").append(p.tokens).append('\n');
        if (!p.expansionTerms.isEmpty()) out.append("Từ mở rộng (PRF): ").append(p.expansionTerms).append('\n');
        out.append("Truy vấn Lucene: ").append(p.query).append('\n');
        return out.toString();
    }

    /** Giải thích điểm BM25 của tài liệu có url này với truy vấn đã cho (IndexSearcher.explain). */
    public String explain(String query, String url, SearchOptions options) throws IOException {
        Prepared p = prepare(query, options);
        TopDocs found = searcher.search(new TermQuery(new Term("url", url)), 1);
        if (found.scoreDocs.length == 0) throw new IllegalArgumentException("Không có url trong chỉ mục: " + url);
        StringBuilder out = new StringBuilder(describe(query, options));
        if (p.query == null) return out.append("Truy vấn rỗng.\n").toString();
        Explanation e = searcher.explain(p.query, found.scoreDocs[0].doc);
        return out.append('\n').append(e).toString();
    }

    // ------------------------------------------------------------------ query building

    private record Prepared(Query query, Query highlight, List<String> tokens, List<String> expansionTerms) {}

    private Prepared prepare(String raw, SearchOptions options) throws IOException {
        UserQuery uq = UserQuery.parse(raw);
        List<String> tokens = new ArrayList<>();
        BooleanQuery.Builder root = new BooleanQuery.Builder();
        boolean hasClause = false, hasPhrase = false;

        if (!uq.free().isEmpty()) {
            List<String> free = TextUtil.tokens(segmenter.segment(uq.free()));
            tokens.addAll(free);
            Query q = freeTextQuery(free, options);
            if (q != null) {
                root.add(q, BooleanClause.Occur.SHOULD);
                hasClause = true;
            }
            Query unaccented = options.fold() ? foldedFreeTextQuery(rawSyllables(uq.free())) : null;
            if (unaccented != null) {
                root.add(unaccented, BooleanClause.Occur.SHOULD);
                hasClause = true;
            }
        }
        for (String phrase : uq.phrases()) {
            List<String> words = TextUtil.tokens(segmenter.segment(phrase));
            tokens.addAll(words);
            Query q = phraseQuery(phrase, words, options);
            if (q != null) {
                root.add(q, BooleanClause.Occur.MUST);
                hasClause = hasPhrase = true;
            }
        }
        if (!hasClause) return new Prepared(null, new BooleanQuery.Builder().build(), tokens, List.of());

        Query core = root.build();
        Query highlight = Snippets.highlightQuery(core);
        if (!options.prf()) return new Prepared(core, highlight, tokens, List.of());
        PseudoRelevanceFeedback.Expansion ex = prf.expand(core, options, hasPhrase);
        return new Prepared(ex.query(), highlight, tokens, ex.terms());
    }

    private Query freeTextQuery(List<String> tokens, SearchOptions options) {
        if (tokens.isEmpty()) return null;
        String text = String.join(" ", tokens);
        boolean useSynonyms = options.synonyms() && !synonyms.isEmpty();
        QueryBuilder builder = new QueryBuilder(useSynonyms ? synonymAnalyzer : plainAnalyzer);
        builder.setAutoGenerateMultiTermSynonymsPhraseQuery(true);
        BooleanQuery.Builder fields = new BooleanQuery.Builder();
        boolean any = false;
        for (int i = 0; i < FIELDS.length; i++) {
            Query q = builder.createBooleanQuery(FIELDS[i], text, BooleanClause.Occur.SHOULD);
            if (q == null) continue;
            fields.add(new BoostQuery(q, BOOSTS[i]), BooleanClause.Occur.SHOULD);
            any = true;
        }
        return any ? fields.build() : null;
    }

    /** Âm tiết của câu truy vấn theo đúng analyzer của title_raw/body_raw (StandardAnalyzer). */
    private List<String> rawSyllables(String text) {
        return TextUtil.analyze(fieldAnalyzer, "body_raw", text);
    }

    private Query phraseQuery(String phrase, List<String> words, SearchOptions options) {
        List<String> syllables = rawSyllables(phrase);
        if (syllables.isEmpty()) return null;
        BooleanQuery.Builder b = new BooleanQuery.Builder();
        String[] syl = syllables.toArray(String[]::new);
        b.add(new BoostQuery(new PhraseQuery("title_raw", syl), 3f), BooleanClause.Occur.SHOULD);
        b.add(new PhraseQuery("body_raw", syl), BooleanClause.Occur.SHOULD);
        if (!words.isEmpty()) {
            String[] w = words.toArray(String[]::new);
            for (int i = 0; i < FIELDS.length; i++)
                b.add(new BoostQuery(new PhraseQuery(FIELDS[i], w), BOOSTS[i]), BooleanClause.Occur.SHOULD);
        }
        if (options.fold() && folded.unaccentedQuery(syllables)) {
            b.add(new BoostQuery(foldedPhrase("title_raw", syllables, 0), 3f), BooleanClause.Occur.SHOULD);
            b.add(foldedPhrase("body_raw", syllables, 0), BooleanClause.Occur.SHOULD);
        }
        return b.build();
    }

    /**
     * Truy vấn không dấu: mỗi âm tiết gõ không dấu thành SynonymQuery của các dạng có dấu trong chỉ mục,
     * cộng thêm điểm khi các âm tiết đứng liền nhau (MultiPhraseQuery). Chỉ tạo khi cả câu gõ không dấu,
     * nên truy vấn có dấu (dù có âm tiết ASCII như "sinh" trong "sinh viên") giữ nguyên điểm.
     */
    private Query foldedFreeTextQuery(List<String> syllables) {
        if (!folded.unaccentedQuery(syllables)) return null;
        BooleanQuery.Builder b = new BooleanQuery.Builder();
        String[] fields = {"title_raw", "body_raw"};
        float[] boosts = {3f, 1f};
        for (int f = 0; f < fields.length; f++) {
            BooleanQuery.Builder words = new BooleanQuery.Builder();
            for (String s : syllables) {
                SynonymQuery.Builder syn = new SynonymQuery.Builder(fields[f]);
                for (String v : folded.expand(s)) syn.addTerm(new Term(fields[f], v));
                words.add(syn.build(), BooleanClause.Occur.SHOULD);
            }
            // Âm tiết lẻ như "hoc" khớp quá rộng (học tập, đại học...), nên đòi khớp đủ âm tiết:
            // câu ngắn (<= 3 âm tiết) khớp hết, câu dài khớp ít nhất 75%.
            int n = syllables.size();
            words.setMinimumNumberShouldMatch(n <= 3 ? n : (int) Math.ceil(0.75 * n));
            b.add(new BoostQuery(words.build(), boosts[f]), BooleanClause.Occur.SHOULD);
            if (syllables.size() > 1)
                b.add(new BoostQuery(foldedPhrase(fields[f], syllables, 1), boosts[f]), BooleanClause.Occur.SHOULD);
        }
        return b.build();
    }

    private Query foldedPhrase(String field, List<String> syllables, int slop) {
        MultiPhraseQuery.Builder mp = new MultiPhraseQuery.Builder().setSlop(slop);
        for (String s : syllables)
            mp.add(folded.expand(s).stream().map(v -> new Term(field, v)).toArray(Term[]::new));
        return mp.build();
    }

    @Override
    public void close() throws IOException {
        suggester.close();
        reader.close();
        if (ownsDirectory) directory.close();
    }
}
