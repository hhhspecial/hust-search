# Processing (phần 2)
Sau khi chạy xong Bước crawler:

Đọc dữ liệu thô của crawler (`data/raw.jsonl` và `data/files/`), làm sạch rồi ghi `data/pages.jsonl` cho người lập chỉ mục.

## Cài đặt (một lần)
```
pip install trafilatura requests
```
Cần **Apache Tika Server** để đọc PDF/Word. Tải `tika-server-standard-3.x.x.jar` ở https://tika.apache.org/download.html, để ngoài repo (ví dụ `F:\TKTT\tools\`).

## Chạy (sau khi crawler xong)
1. Bảo đảm `data/raw.jsonl` và `data/files/` đã có (từ crawler hoặc người 1 gửi).
2. Mở một cửa sổ terminal riêng, bật Tika và để nguyên:
   ```
   java -jar F:\TKTT\tools\tika-server-standard-3.x.x.jar
   ```
   Kiểm tra: mở http://localhost:9998 thấy trang chào của Tika.
3. Ở **thư mục gốc repo**, chạy:
   ```
   python processing/process.py
   ```
4. Kết quả: `data/pages.jsonl`. Cuối lệnh in `Đã ghi N trang` và `Số tệp lỗi`.

Chạy lại bất cứ lúc nào, file `pages.jsonl` được ghi đè hoàn toàn.

## Chương trình làm gì
1. Đọc `raw.jsonl`, mỗi url giữ một bản mới nhất.
2. HTML: dùng Trafilatura để bỏ menu, footer, chỉ giữ tiêu đề và nội dung chính.
3. PDF/DOC/DOCX: gửi cho Tika để lấy chữ.
4. Gom chữ của các liên kết trỏ tới mỗi trang (anchor), bỏ chữ vô nghĩa như "xem thêm" và anchor chỉ là địa chỉ.
5. Chuẩn hóa Unicode NFC, bỏ trang rỗng và trang trùng nội dung chữ.

## Cấu trúc `data/pages.jsonl`
Mỗi dòng là một JSON riêng (không có `[ ]` bao ngoài, không có dấu phẩy giữa các dòng), UTF-8.

| Trường | Kiểu | Ý nghĩa |
|---|---|---|
| `url` | string | Địa chỉ trang, khóa duy nhất |
| `type` | string | `html`, `pdf`, `doc`, `docx` |
| `title` | string | Tiêu đề. PDF/Word không có tiêu đề thì lấy anchor đầu tiên, không có nữa thì là url |
| `body` | string | Toàn bộ chữ đã làm sạch, một dòng liền |
| `anchor` | [string] | Chữ của các liên kết trỏ TỚI trang này, có thể rỗng `[]` |
| `hash` | string | Mã nội dung do crawler tính, chỉ so sánh giữa các lần crawl của cùng một url |
| `crawled_at` | string | Giờ crawl, ISO 8601 |

Ví dụ một dòng:
```json
{"url": "https://ctsv.hust.edu.vn/thong-bao-hoc-bong", "type": "html", "title": "Thông báo học bổng cho sinh viên", "body": "Nhà trường thông báo xét học bổng...", "anchor": ["Học bổng sinh viên"], "hash": "9f2c41...", "crawled_at": "2026-12-18T10:00:00+07:00"}
```

## Lưu ý
- Chưa bật Tika thì PDF/Word báo `Lỗi: ... Connection refused` và bị bỏ qua, HTML vẫn xử lý bình thường.
- PDF dạng ảnh scan không có chữ nên bị bỏ qua.
- `data/` không lên Git, chia sẻ `pages.jsonl` qua Drive.