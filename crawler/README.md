# Crawler `*.hust.edu.vn` (Nhiệm vụ A)

Scrapy crawler, tuân thủ `robots.txt`, xuất dữ liệu thô cho phần processing. Định dạng dữ liệu theo `docs/contract.md`.

## Cài đặt (một lần)
```
cd crawler
python -m venv .venv
.venv\Scripts\python -m pip install -r requirements.txt
```
Đã thử trên Python 3.13.5 và Scrapy 2.20.0.

## Chạy
- Thủ công, mẫu nhỏ: `.venv\Scripts\scrapy crawl hust_spider -s CLOSESPIDER_ITEMCOUNT=20`
- Đầy đủ kèm log theo ngày: `run_crawl.bat` (tự dừng sau 4 giờ). Log ở `crawler/logs/`.
- Đặt `CRAWLER_CONTACT=email` để gắn email liên hệ vào User-Agent.

## Đầu ra (ở gốc repo, `hust-search/data/`, không commit)
| Đường dẫn | Nội dung |
|---|---|
| `data/raw.jsonl` | Mỗi `url` đúng một dòng (upsert). `status`: `new`, `updated` (hash đổi), `unchanged`. Trang không được gặp trong lần chạy này giữ nguyên dòng cũ |
| `data/files/` | Tệp tải về, tên `<hash>.<type>` (html, pdf, doc, docx) |
| `data/links.jsonl` | Cạnh `{source, target, anchor}`, sinh từ trường `links` của mọi bản ghi trong `raw.jsonl` nên luôn khớp với nó. `target` có thể không có trong `raw.jsonl` |

Mẫu 20 dòng: `docs/sample/raw.jsonl`.

## Hành vi cần biết
- `hash` = SHA-256 nội dung chuẩn hóa. HTML bỏ `<script>`, `<style>`, comment và các phần đổi mỗi lần tải (token form Drupal, `__VIEWSTATE`, ảnh cron NukeViet, stylesheet, slideshow...). Sửa nội dung slideshow hoặc stylesheet không làm `status` thành `updated`.
- Tệp lớn hơn 20 MB bị bỏ qua và ghi log.
- `csv.hust.edu.vn` bị loại (`DENY_HOSTS` trong `spiders/hust_spider.py`) vì `robots.txt` của nó trả HTTP 500.
- Một số miền trả 429 khi bị crawl nhanh; tốc độ đã giảm (1 giây, 2 luồng mỗi miền) nhưng vẫn còn một số yêu cầu bị bỏ.
- Dữ liệu có thể lệch về miền có nhiều trang: `library.hust.edu.vn` chiếm khoảng 56% ở lần chạy 1.500 bản ghi. Scrapy mặc định dùng hàng đợi LIFO (gần với duyệt theo chiều sâu).

## Thay đổi trong `docs/contract.md` (cần cả nhóm biết)
So với bản nháp ngày 17/12, ba mục đã được làm rõ:
- `hash`: chỉ dùng để so sánh giữa các lần crawl của cùng một `url`. Không băm lại từ tệp trong `data/files/` (tệp lưu là bản gốc) và không dùng để so trùng giữa hai `url`.
- `status`: `raw.jsonl` được upsert theo `url`. Trang không được gặp trong lần chạy này giữ nguyên dòng cũ, kể cả `status` và `crawled_at`. Chỉ `crawled_at` cho biết lần crawl gần nhất.
- `links.jsonl`: sinh từ trường `links` của mọi bản ghi trong `raw.jsonl`, nên luôn khớp với nó. `target` có thể không có trong `raw.jsonl` (chuyển hướng http sang https, vượt độ sâu, bị `robots.txt` chặn).

## Kiểm thử
```
cd crawler
.venv\Scripts\python -m unittest tests.test_crawler
```

## Lịch chạy tự động (Windows Task Scheduler)
Đăng ký, chạy 2:00 hằng ngày, chạy bù khi máy tắt lúc đó, tối đa 5 giờ:
```
$a = New-ScheduledTaskAction -Execute "<đường dẫn>\crawler\run_crawl.bat"
$t = New-ScheduledTaskTrigger -Daily -At 2:00AM
$s = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 5)
Register-ScheduledTask -TaskName HustSearchCrawler -Action $a -Trigger $t -Settings $s
```
Gỡ: `Unregister-ScheduledTask -TaskName HustSearchCrawler -Confirm:$false`
