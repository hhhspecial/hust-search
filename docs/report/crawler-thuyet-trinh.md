# Kịch bản thuyết trình: Crawler (Nhiệm vụ A)

Thời lượng dự kiến: 8 đến 10 phút, gồm 2 phút demo. Mỗi mục bên dưới là một slide: **nội dung trên slide** và **lời nói**.

Tài liệu đi kèm: `docs/report/crawler-giai-thich.md` (chi tiết từng file và 17 câu hỏi bảo vệ), `docs/report/crawler-e2e.png` (sơ đồ luồng).

---

## Slide 1: Mở đầu (30 giây)
**Trên slide:** Tên đề tài, "Nhiệm vụ A: Crawler *.hust.edu.vn", tên người trình bày.

**Lời nói:** "Em phụ trách phần crawler. Phần này thu thập trang web và tài liệu của các miền hust.edu.vn rồi giao dữ liệu thô cho phần xử lý của bạn [Người 2]."

## Slide 2: Bài toán và yêu cầu (1 phút)
**Trên slide:**
- Đầu vào: 3 trang bắt đầu (hust.edu.vn, ctt, ctsv)
- Đầu ra: `raw.jsonl`, `links.jsonl`, `data/files/` theo `docs/contract.md`
- Yêu cầu: tuân thủ robots.txt, không làm quá tải server, chạy tự động hằng ngày, biết trang nào mới hoặc đổi

**Lời nói:** Nhấn vào hai yêu cầu khó: "lịch sự với server" và "biết trang nào thay đổi giữa hai lần crawl".

## Slide 3: Kiến trúc và luồng (1,5 phút)
**Trên slide:** ảnh `crawler-e2e.png`.

**Lời nói:** Đi theo 5 bước trên sơ đồ:
1. Task Scheduler gọi `run_crawl.bat` lúc 2 giờ sáng.
2. Scrapy kiểm tra robots.txt rồi tải trang.
3. Spider nhận dạng loại tệp, chuẩn hóa url, lấy liên kết, tính hash. Liên kết mới quay lại hàng đợi.
4. Pipeline so hash với lần trước để gán new, updated hoặc unchanged, rồi ghi ba đầu ra.
5. Người 2 đọc dữ liệu.

## Slide 4: Công nghệ và lý do chọn (45 giây)
**Trên slide:** Python 3.13, Scrapy 2.20, lxml, Windows Task Scheduler.

**Lời nói:** "Scrapy có sẵn hàng đợi, loại trùng, robots.txt, giới hạn tốc độ theo miền và tự thử lại, nên em không phải tự viết những phần này."

## Slide 5: Ba kỹ thuật chính (2 phút)
**Trên slide:** ba cột.

| Chuẩn hóa url | Hash ổn định | Ghi an toàn |
|---|---|---|
| `www.hust.edu.vn/p/?utm_id=1&b=2&a=1#x` thành `hust.edu.vn/p?a=1&b=2` | bỏ script, style, token Drupal, VIEWSTATE, pixel cron, slideshow rồi SHA-256 | ghi file tạm rồi `os.replace`; checkpoint mỗi 500 item |
| một trang chỉ có một url, không tải trùng | trang không đổi thì hash không đổi | bị ngắt chỉ mất tối đa 500 item |

**Lời nói:** Kể một ví dụ thật: "Ban đầu gần như mọi trang đều bị báo `updated` vì Drupal sinh token mới mỗi lần tải. Sau khi bỏ các phần động, crawl lại ngay thì 95,8% trang là `unchanged`."

## Slide 6: Kết quả (1 phút)
**Trên slide** (số liệu tính đến 21/12):
- 18.535 url trong `raw.jsonl`: html 16.777, pdf 1.617, docx 84, doc 57
- Lần chạy 21/12: 12.008 item trong 4 giờ
- 44 miền con (đo ngày 18/12)
- 22 unit test, đều đạt

**Lời nói:** Đọc số liệu. Không nói "crawl toàn bộ trường": lần chạy dừng do giới hạn 4 giờ, chưa phủ hết.

## Slide 7: Demo (2 phút)
Chuẩn bị trước khi lên:
1. Mở terminal ở `crawler/`.
2. Kiểm tra mạng.

Các bước:
1. Chạy test: `.venv\Scripts\python -m unittest tests.test_crawler`. Kết quả: `Ran 22 tests ... OK`.
2. Crawl mẫu nhỏ vào thư mục riêng để không đụng dữ liệu thật:
   `.venv\Scripts\scrapy crawl hust_spider -s CLOSESPIDER_ITEMCOUNT=10 -s DATA_DIR=demo_data`
3. Mở `demo_data/raw.jsonl` và chỉ ra các trường url, type, hash, status, links.
4. Chạy lại lệnh ở bước 2. Chỉ ra `status` chuyển sang `unchanged`.

Đã thử ngày 22/12: lần 1 cho 14 dòng `new`; lần 2 cho 13 `unchanged` và 2 `new`. Số dòng hơi lớn hơn 10 vì các request đang tải dở vẫn được ghi khi Scrapy dừng. `data/` thật không bị đụng tới. Xóa `demo_data/` sau buổi bảo vệ.

Phương án dự phòng nếu mạng lỗi: mở `docs/sample/raw.jsonl` (20 dòng thật).

## Slide 8: Hạn chế và hướng phát triển (1 phút)
**Trên slide:**

| Hạn chế | Hướng sửa |
|---|---|
| Một số miền trả 429, mất trang | giảm tốc theo miền, thử lại muộn hơn |
| Mỗi lần chạy tải lại mọi trang | gửi `If-Modified-Since` / `ETag` |
| Không chạy JavaScript | Playwright cho các trang cần JS |
| Toàn bộ bản ghi nằm trong bộ nhớ | SQLite khi dữ liệu lớn |
| Lịch chạy phụ thuộc máy cá nhân đang bật | chạy trên máy chủ |
| Tỷ lệ `unchanged` sau 3 ngày chỉ 68%, chưa rõ lý do | phân tích các trang `updated` |

**Lời nói:** Chủ động nêu hạn chế. Thầy thường đánh giá cao việc tự nhận ra giới hạn.

## Slide 9: Kết luận (30 giây)
**Trên slide:** "Crawler chạy tự động hằng ngày, tuân thủ robots.txt, xuất dữ liệu đúng contract cho phần xử lý."

**Lời nói:** Mời thầy đặt câu hỏi.

---

## Thẻ số liệu (học thuộc)

| Mục | Giá trị |
|---|---|
| Tốc độ | delay 1 giây, 2 luồng mỗi miền, 8 luồng tổng |
| Giới hạn | độ sâu 5, tệp tối đa 20 MB, mỗi lần chạy tối đa 4 giờ |
| Lịch | 02:00 hằng ngày, chạy bù khi máy bật lại |
| Checkpoint | mỗi 500 item |
| Dữ liệu (21/12) | 18.535 url, 12.008 item ở lần chạy 21/12 |
| Ổn định hash | 95,8% khi crawl lại ngay (142 trang); 68% sau 3 ngày (5.054 trang) |
| Test | 22 unit test |
| Miền bị loại | `csv.hust.edu.vn` (robots.txt trả 500) |

## Câu hỏi hay gặp (trả lời ngắn)
Câu trả lời đầy đủ nằm ở mục 6 của `crawler-giai-thich.md`.

- **Vì sao Scrapy?** Có sẵn hàng đợi, robots.txt, giới hạn tốc độ, thử lại.
- **BFS hay DFS?** Scrapy mặc định dùng LIFO, gần với DFS, và có giới hạn độ sâu 5. Tệp pdf/doc được ưu tiên.
- **Biết trang đổi thế nào?** So SHA-256 của nội dung đã chuẩn hóa với lần trước.
- **Bị ngắt thì sao?** Mất tối đa 500 item, file không bao giờ bị ghi dở.
- **Sao không dùng database?** Contract quy định JSONL. Url và hash đã đủ để so sánh.
- **Có lịch sự với server không?** Có robots.txt, User-Agent, delay, AutoThrottle, chạy ban đêm. Vẫn còn 429 ở một số miền.

## Những điều không nên nói
- Không nói "crawl hết toàn bộ website trường". Lần chạy dừng ở 4 giờ.
- Không nói "không còn lỗi 429".
- Không nói "dữ liệu đầy đủ và toàn vẹn" khi chưa xử lý vụ thiếu tệp trong `data/files/` (H17 trong tài liệu giải thích).
