# Dữ liệu crawl (Nhiệm vụ A)

Định dạng từng trường xem `docs/contract.md`. Cách chạy crawler xem `crawler/README.md`.

## Dữ liệu nằm ở đâu
Thư mục `data/` ở gốc repo, trên máy chạy crawler. **Không commit** (quy tắc 6 trong README gốc, chia sẻ qua Drive). `data/` nằm trong `.gitignore`.

| Đường dẫn | Nội dung |
|---|---|
| `data/raw.jsonl` | mỗi url một dòng: `url, type, file, links, hash, crawled_at, status` |
| `data/links.jsonl` | cạnh `source, target, anchor`, sinh từ `links` của mọi dòng trong `raw.jsonl` |
| `data/files/<hash>.<type>` | tệp gốc đã tải (html, pdf, doc, docx) |

Mẫu 20 dòng để xem định dạng: `docs/sample/raw.jsonl`.

## Số liệu lần crawl theo lịch ngày 18/12/2026
Task `HustSearchCrawler` chạy từ 02:00, dừng lúc 06:01 do `CLOSESPIDER_TIMEOUT` (log: `crawler/logs/crawl_2026-12-18.log`, không commit).

| Mục | Giá trị |
|---|---|
| Bản ghi trong `raw.jsonl` | 11.581 |
| Theo loại | html 10.197, pdf 1.313, docx 42, doc 29 |
| Theo `status` | new 10.289, updated 130, unchanged 1.162 |
| Cạnh trong `links.jsonl` | 828.811 |
| Tệp trong `data/files/` | 11.657 |
| Dung lượng `data/` | khoảng 3,9 GB |
| Số miền | 44 (nhiều nhất: hust.edu.vn 3.221, ts 1.522, research 1.492, library 1.438, scls 1.289) |

`status` ở đây lẫn kết quả của các lần chạy thử trước đó, vì `raw.jsonl` được upsert theo `url` và giữ dòng của trang không được gặp lại. Chỉ `crawled_at` cho biết lần crawl gần nhất của từng trang.

Log có 1.560 dòng chứa "429" (kể cả lần thử lại). Chưa phân tích số trang bị bỏ vì 429.

## Lấy dữ liệu
Xin bản nén `data/` từ người chạy crawler (qua Drive của nhóm). Không đưa `data/` vào git.
