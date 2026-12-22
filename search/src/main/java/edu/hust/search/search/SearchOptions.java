package edu.hust.search.search;

/**
 * Bật/tắt các tính năng để người 5 đo MAP từng cấu hình.
 *
 * @param synonyms   mở rộng truy vấn bằng từ điển đồng nghĩa
 * @param prf        phản hồi giả lập (pseudo relevance feedback)
 * @param prfDocs    số tài liệu đầu coi là liên quan
 * @param prfTerms   số từ thêm vào truy vấn
 * @param prfWeight  trọng số của phần từ mở rộng
 * @param fold       tìm kiếm không dấu: "hoc bong" khớp "học bổng". Không ảnh hưởng truy vấn gõ có dấu
 */
public record SearchOptions(boolean synonyms, boolean prf, int prfDocs, int prfTerms, float prfWeight,
                            boolean fold) {

    public static final SearchOptions BASIC = new SearchOptions(false, false, 5, 5, 0.3f, true);

    public SearchOptions withSynonyms(boolean on) {
        return new SearchOptions(on, prf, prfDocs, prfTerms, prfWeight, fold);
    }

    public SearchOptions withPrf(boolean on) {
        return new SearchOptions(synonyms, on, prfDocs, prfTerms, prfWeight, fold);
    }

    public SearchOptions withFold(boolean on) {
        return new SearchOptions(synonyms, prf, prfDocs, prfTerms, prfWeight, on);
    }

    public String label() {
        String base;
        if (synonyms && prf) base = "đồng nghĩa + phản hồi giả lập";
        else if (synonyms) base = "đồng nghĩa";
        else if (prf) base = "phản hồi giả lập";
        else base = "cơ bản";
        return fold ? base : base + ", tắt không dấu";
    }
}
