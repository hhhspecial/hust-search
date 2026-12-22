# Tìm kiếm (người 4)

Dịch vụ HTTP cung cấp hai hàm trong [docs/contract.md](../docs/contract.md) cho web (người 5). Mã nằm trong gói `edu.hust.search.search`.

## Build và chạy

Cần JDK 21, Maven 3.9 và VnCoreNLP 1.2 (xem bên dưới). Chạy từ gốc repo:

```bash
mvn -f search/pom.xml package              # build và chạy kiểm thử, tạo search/target/hust-search.jar
java -jar search/target/hust-search.jar    # mở dịch vụ tại http://127.0.0.1:9100
```

Web đặt `SEARCH_BASE_URL=http://127.0.0.1:9100`.

`pom.xml` gốc (người 3) là dự án đơn, không chia module. Vì vậy `search/pom.xml` cũng lấy thẳng mã nguồn `analyzer/` và `indexer/`, và jar chạy được cả Indexer:

```bash
java -cp search/target/hust-search.jar edu.hust.search.indexer.Indexer data/pages.jsonl index
```

Lệnh này tương đương `mvn exec:java -Dexec.args="data/pages.jsonl index"` ở pom gốc.

### VnCoreNLP

Truy vấn phải được tách từ bằng đúng VnCoreNLP như lúc lập chỉ mục. Đặt biến `VNCORENLP_JAR` trỏ tới `VnCoreNLP-1.2.jar`. Thư mục `models/wordsegmenter/` phải nằm **cạnh file jar**: VnCoreNLP tìm model theo vị trí của jar, không theo thư mục đang chạy. **Đường dẫn tới jar không được có dấu cách.** Ví dụ, `C:\Users\Ly Cam\...` sẽ báo lỗi không tìm thấy `wordsegmenter.rdr`. Có thể đặt ở `C:\Users\Public\vncorenlp\`.

Nếu chỉ muốn thử khi chưa có VnCoreNLP, dùng `--segmenter=simple`. Lúc đó từ ghép sẽ không khớp với chỉ mục.

## Tùy chọn khi khởi động

| Tùy chọn | Mặc định | Ý nghĩa |
|---|---|---|
| `--index=` | `index` | Thư mục chỉ mục Lucene |
| `--synonyms-file=` | `data/synonyms.txt` | Từ điển đồng nghĩa. Không có tệp thì tắt tính năng |
| `--synonyms=on\|off` | `off` | Giá trị mặc định khi request không ghi rõ |
| `--prf=on\|off` | `off` | Giá trị mặc định khi request không ghi rõ |
| `--fold=on\|off` | `on` | Tìm kiếm không dấu (xem bên dưới) |
| `--prf-docs=` `--prf-terms=` `--prf-weight=` | `5` `5` `0.3` | Số tài liệu coi là liên quan, số từ thêm vào, trọng số của từ thêm |
| `--host=` `--port=` | `127.0.0.1` `9100` | Địa chỉ dịch vụ |
| `--vncorenlp=` | biến `VNCORENLP_JAR` | Đường dẫn jar VnCoreNLP |

Mặc định dùng cổng 9100 vì trên một số máy cổng 9000 đã bị Docker hoặc MinIO chiếm.

## API

| Đường dẫn | Trả về |
|---|---|
| `GET /search?query=&page=1&size=10` | `{total, didYouMean, results: [{url, title, snippet, score}]}`. Trang đánh số từ 1, `size` từ 1 đến 100 |
| `GET /suggest?prefix=` | Mảng chuỗi, tối đa 8 |
| `GET /explain?query=&url=` | Văn bản: truy vấn Lucene và `IndexSearcher.explain()` của tài liệu |
| `GET /health` | Số tài liệu, số nhóm đồng nghĩa, cấu hình mặc định |

`/search` và `/explain` nhận thêm `synonyms=0|1`, `prf=0|1` và `fold=0|1`. Không truyền thì dùng giá trị mặc định khi khởi động. Tham số sai trả HTTP 400 kèm `{"error": "..."}`.

**`snippet` là HTML.** Văn bản đã được escape, từ khớp truy vấn bọc trong `<b>…</b>`. Web cần hiển thị bằng `innerHTML`, không dùng `textContent`.

### Đo MAP theo cấu hình (người 5)

Có hai cách:

- Chạy 3 tiến trình ở 3 cổng rồi đổi `SEARCH_BASE_URL` khi đo:

  ```bash
  java -jar search/target/hust-search.jar --port=9100                    # cơ bản
  java -jar search/target/hust-search.jar --port=9101 --synonyms=on      # đồng nghĩa
  java -jar search/target/hust-search.jar --port=9102 --prf=on           # phản hồi giả lập
  ```

- Hoặc dùng một tiến trình và thêm `&synonyms=1` / `&prf=1` vào request.

Thứ tự kết quả ổn định giữa các trang: điểm giảm dần, bằng điểm thì xét theo docID. `total` là số chính xác.

## Dòng lệnh để thử

```bash
java -jar search/target/hust-search.jar query "học bổng" --prf=on
java -jar search/target/hust-search.jar explain "học bổng" https://ctsv.hust.edu.vn/a
java -jar search/target/hust-search.jar suggest "hoc b"
```

Trên Windows, Java nhận tham số có dấu theo bảng mã cũ nên chữ bị hỏng (`h?c`). Khi đó truyền `-` để đọc truy vấn từ stdin (UTF-8):

```powershell
"học bổng" | java -jar search/target/hust-search.jar query -
```

## Cách hoạt động

| Tính năng | Cách làm |
|---|---|
| Văn bản tự do | Tách từ bằng VnCoreNLP. `BooleanQuery` SHOULD trên `title^3`, `anchor^2`, `body^1`. Xếp hạng BM25 |
| Cụm `"..."` | Bắt buộc khớp (MUST). `PhraseQuery` trên `title_raw` và `body_raw` theo âm tiết, hoặc trên `title`, `anchor`, `body` theo từ. Âm tiết lấy qua `HustIndexAnalyzer` của người 3 (StandardAnalyzer cho `*_raw`), nên dấu câu không chặn cụm |
| Đoạn trích | `UnifiedHighlighter` trên `body_raw`, phân tích lại văn bản bằng StandardAnalyzer giống lúc lập chỉ mục. `học_bổng` được bôi đậm thành cụm "học bổng" |
| Không dấu | Lúc khởi động, gom âm tiết của `title_raw`/`body_raw` theo dạng bỏ dấu (`hoc` → học, hóc…). Khi **cả câu** gõ không dấu, mỗi âm tiết được mở rộng thành các dạng có dấu (`SynonymQuery`), phải khớp đủ âm tiết, cộng điểm khi đứng liền nhau (`MultiPhraseQuery`). Chỉ cần một dấu là không mở rộng, nên điểm của truy vấn có dấu không đổi. Không cần thêm trường vào chỉ mục |
| Gợi ý | `AnalyzingInfixSuggester` dựng trong bộ nhớ từ tiêu đề, có bỏ dấu: gõ `hoc b` vẫn ra "Học bổng …" |
| Sửa lỗi | `DirectSpellChecker` (tối đa 2 phép sửa) cho từ không có trong chỉ mục. Hai từ lạ liền nhau được thử ghép trước, nên `hoc bong` thành "học bổng" |
| Đồng nghĩa | `SynonymGraphFilter` lúc truy vấn. Mỗi dòng của `synonyms.txt` có dạng `ktx, ký túc xá` hoặc `a => b`. Mỗi vế được tách từ bằng VnCoreNLP để khớp với token trong chỉ mục |
| Phản hồi giả lập | Lấy top 5 làm tài liệu liên quan. Chọn 5 từ có tf × idf cao nhất, xuất hiện ở ít nhất 2 tài liệu trong top và không phải hư từ. Thêm vào truy vấn với trọng số 0.3. Nếu truy vấn có cụm `"..."` thì cụm vẫn bắt buộc |

Nếu lập chỉ mục lại thì phải khởi động lại dịch vụ, vì chỉ mục, gợi ý và sửa lỗi đều được nạp một lần lúc khởi động.

## Kiểm thử

`mvn -f search/pom.xml test` chạy 16 kiểm thử trên chỉ mục trong bộ nhớ, cùng lược đồ với `Indexer`, với một bộ tách từ giả theo từ điển. Các kiểm thử bao gồm: xếp hạng, cụm từ, phân trang, đoạn trích, đồng nghĩa, phản hồi giả lập, sửa lỗi, gợi ý, không dấu và explain.
