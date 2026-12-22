package edu.hust.search.search;

import java.util.List;

/** Kết quả đúng theo docs/contract.md: {total, didYouMean, results: [{url, title, snippet, score}]}. */
public record SearchResponse(long total, String didYouMean, List<Hit> results) {

    /** snippet là HTML: văn bản đã escape, từ khớp truy vấn bọc trong &lt;b&gt;...&lt;/b&gt;. */
    public record Hit(String url, String title, String snippet, float score) {}
}
