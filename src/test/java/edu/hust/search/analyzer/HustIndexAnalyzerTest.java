package edu.hust.search.analyzer;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HustIndexAnalyzerTest {
    @Test
    void rawFieldsUseStandardAnalyzerAndRemovePunctuationFromTerms() throws Exception {
        try (Analyzer analyzer = HustIndexAnalyzer.create()) {
            assertEquals(List.of("học", "bổng", "sinh", "viên"), tokens(analyzer, "body_raw", "học bổng, sinh viên."));
        }
    }

    @Test
    void segmentedFieldsKeepVnCoreNlpUnderscoreTermsIntact() throws Exception {
        try (Analyzer analyzer = HustIndexAnalyzer.create()) {
            assertEquals(List.of("học_bổng", "sinh_viên"), tokens(analyzer, "body", "học_bổng sinh_viên"));
        }
    }

    private static List<String> tokens(Analyzer analyzer, String field, String text) throws Exception {
        List<String> result = new ArrayList<>();
        try (var stream = analyzer.tokenStream(field, text)) {
            var term = stream.addAttribute(CharTermAttribute.class);
            stream.reset();
            while (stream.incrementToken()) result.add(term.toString());
            stream.end();
        }
        return result;
    }
}
