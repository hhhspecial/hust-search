package edu.hust.search.search;

/**
 * Bật/tắt các tính năng để người 5 đo MAP từng cấu hình.
 *
 * @param synonyms   mở rộng truy vấn bằng từ điển đồng nghĩa
 * @param prf        phản hồi giả lập (pseudo relevance feedback)
 * @param prfDocs    số tài liệu đầu coi là liên quan
 * @param prfTerms   số từ thêm vào truy vấn
 * @param prfWeight  trọng số của phần từ mở rộng
 */
public record SearchOptions(boolean synonyms, boolean prf, int prfDocs, int prfTerms, float prfWeight) {

    public static final SearchOptions BASIC = new SearchOptions(false, false, 5, 5, 0.3f);

    public SearchOptions withSynonyms(boolean on) {
        return new SearchOptions(on, prf, prfDocs, prfTerms, prfWeight);
    }

    public SearchOptions withPrf(boolean on) {
        return new SearchOptions(synonyms, on, prfDocs, prfTerms, prfWeight);
    }

    public String label() {
        if (synonyms && prf) return "đồng nghĩa + phản hồi giả lập";
        if (synonyms) return "đồng nghĩa";
        if (prf) return "phản hồi giả lập";
        return "cơ bản";
    }
}
