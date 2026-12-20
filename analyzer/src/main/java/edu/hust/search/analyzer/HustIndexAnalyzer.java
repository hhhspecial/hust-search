package edu.hust.search.analyzer;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.miscellaneous.PerFieldAnalyzerWrapper;
import org.apache.lucene.analysis.standard.StandardAnalyzer;

import java.util.Map;

/** Shared field-aware analysis policy for index creation and query parsing. */
public final class HustIndexAnalyzer {
    private HustIndexAnalyzer() {}

    public static Analyzer create() {
        return new PerFieldAnalyzerWrapper(
                new VietnameseLuceneAnalyzer(),
                Map.of("title_raw", new StandardAnalyzer(), "body_raw", new StandardAnalyzer()));
    }
}
