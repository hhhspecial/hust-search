# Giải thích phần Crawler (Nhiệm vụ A)

Tài liệu này giải thích từng file code của phần crawler `*.hust.edu.vn`: file làm gì, chạy khi nào, ví dụ đầu vào và đầu ra. Cuối tài liệu có phần hỏi đáp để chuẩn bị bảo vệ.

Tài liệu liên quan: `docs/contract.md` (định dạng dữ liệu), `docs/crawl-data.md` (số liệu lần crawl), `crawler/README.md` (cách chạy).

---

## 1. Tổng quan

Crawler tải các trang và tệp đính kèm (pdf, doc, docx) trên các miền `*.hust.edu.vn`, rồi xuất ba đầu ra cho Người 2 (processing):

- `data/raw.jsonl`: mỗi url một dòng (url, loại, đường dẫn tệp, liên kết đi ra, hash, thời điểm crawl, trạng thái).
- `data/links.jsonl`: mỗi liên kết một dòng (trang nguồn, trang đích, chữ liên kết).
- `data/files/`: tệp gốc đã tải, tên là `<hash>.<loại>`.

Công nghệ: Python 3.13.5, Scrapy 2.20.0, lxml. Chạy trên Windows, lịch hằng ngày bằng Task Scheduler.

### Sơ đồ luồng end-to-end

![Luồng end-to-end của crawler](crawler-e2e.png)

Đọc sơ đồ từ trên xuống:

1. Task Scheduler gọi `run_crawl.bat` lúc 02:00, hoặc bạn chạy tay. Scrapy đọc cấu hình trong `settings.py`.
2. Scrapy lấy `start_urls`, kiểm tra `robots.txt`, gửi request tới website.
3. Với mỗi response, `hust_spider.parse` xác định loại, chuẩn hóa url, lấy liên kết, tính hash và tạo một *item*. Mỗi liên kết hợp lệ thành một request mới (vòng lặp nét đứt).
4. `RawJsonlPipeline` so hash với lần trước để gán `status`, lưu tệp và ghi `raw.jsonl` và `links.jsonl`.
5. Người 2 đọc ba đầu ra này.

---

## 2. Bản đồ file

| File | Vai trò | Chạy khi nào |
|---|---|---|
| `crawler/requirements.txt` | phiên bản thư viện | khi cài đặt |
| `crawler/scrapy.cfg` | chỉ cho Scrapy biết file cấu hình | mỗi lần gọi `scrapy` |
| `crawler/hust_crawler/settings.py` | cấu hình: tốc độ, robots, độ sâu, thư mục dữ liệu | đầu mỗi lần chạy |
| `crawler/hust_crawler/spiders/hust_spider.py` | spider: tải trang, lấy liên kết, tạo item | mỗi response |
| `crawler/hust_crawler/urlnorm.py` | chuẩn hóa url | mỗi url gặp được |
| `crawler/hust_crawler/hashing.py` | tính hash nội dung | mỗi response |
| `crawler/hust_crawler/pipelines.py` | gán status, lưu tệp, ghi jsonl | mỗi item, mỗi 500 item, cuối lần chạy |
| `crawler/hust_crawler/__init__.py`, `spiders/__init__.py` | đánh dấu package Python (file rỗng) | khi import |
| `crawler/run_crawl.bat` | lệnh chạy đầy đủ kèm log theo ngày | Task Scheduler hoặc chạy tay |
| `crawler/tests/test_crawler.py` | 22 unit test | khi kiểm thử |
| `crawler/README.md` | hướng dẫn cài, chạy, lịch | đọc |
| `docs/contract.md` | quy ước dữ liệu giữa các phần | đọc |
| `docs/sample/raw.jsonl` | mẫu 20 dòng thật | đọc, Người 2 dùng để thử |
| `docs/crawl-data.md` | vị trí và số liệu dữ liệu crawl | đọc |

Không commit: `data/` (3,9 GB, quy tắc 6 trong README gốc), `crawler/.venv/`, `crawler/logs/`.

---

## 3. Giải thích từng file

### 3.1 `requirements.txt` và `scrapy.cfg`

`requirements.txt` ghim `scrapy==2.20.0` và `lxml`. Ghim phiên bản giúp máy khác cài ra cùng hành vi.

`scrapy.cfg` chỉ có một dòng quan trọng:
```
[settings]
default = hust_crawler.settings
```
Khi bạn gõ `scrapy crawl hust_spider` trong thư mục `crawler/`, Scrapy đọc file này để biết cấu hình nằm ở `hust_crawler/settings.py`.

### 3.2 `settings.py`: cấu hình

| Thiết lập | Giá trị | Ý nghĩa |
|---|---|---|
| `USER_AGENT` | `HustSearchProjectBot/1.0 (university course project)` | tự giới thiệu với server. Đặt biến môi trường `CRAWLER_CONTACT=email` để thêm email liên hệ |
| `ROBOTSTXT_OBEY` | `True` | tải `robots.txt` của mỗi miền trước, không tải đường dẫn bị cấm |
| `DOWNLOAD_DELAY` | `1.0` | chờ khoảng 1 giây giữa hai request cùng miền |
| `CONCURRENT_REQUESTS` / `_PER_DOMAIN` | `8` / `2` | tối đa 8 request cùng lúc, 2 trên mỗi miền |
| `AUTOTHROTTLE_*` | bật, mục tiêu 1.0 | tự chậm lại khi server phản hồi chậm |
| `DEPTH_LIMIT` | `5` | không đi xa quá 5 bước liên kết từ trang bắt đầu |
| `DOWNLOAD_MAXSIZE` | 20 MB | bỏ tệp lớn hơn và ghi log |
| `DATA_DIR` | `<repo>/data` | thư mục đầu ra, tính từ vị trí file nên không phụ thuộc thư mục hiện tại |
| `ITEM_PIPELINES` | `RawJsonlPipeline: 300` | mọi item đi qua pipeline này |

Ví dụ: `svbk.hust.edu.vn` trả lỗi 429 (Too Many Requests) khi crawl ở 0,5 giây và 4 luồng. Sau khi giảm xuống 1 giây và 2 luồng, lỗi 429 giảm nhưng vẫn còn.

### 3.3 `spiders/hust_spider.py`: spider

Đây là phần "đi tải trang". Có bốn phần chính.

**a) Hằng số lọc**
- `HTML_TYPES`, `DOC_MIME`, `DOC_EXT`: nhận diện html, pdf, doc, docx.
- `SKIP_EXT`: bỏ ảnh, css, js, video, nén, Excel, PowerPoint.
- `SKIP_PATH`: bỏ `/admin`, `/users`, `/login`... (trang quản trị, không có nội dung công khai).
- `SKIP_QUERY_KEYS = {"sort", "search"}`: bỏ url sắp xếp và tìm kiếm, vì chúng sinh vô hạn biến thể của cùng một danh sách.
- `DENY_HOSTS = {"csv.hust.edu.vn"}`: miền này trả HTTP 500 cho `robots.txt`.

**b) `in_scope(url)`**: url có được crawl không.

| url | Kết quả | Lý do |
|---|---|---|
| `https://ctt.hust.edu.vn/b.pdf` | có | miền con của hust.edu.vn |
| `https://evilhust.edu.vn/a` | không | chỉ *kết thúc* bằng `hust.edu.vn`, không phải miền con |
| `https://hust.edu.vn.evil.com/a` | không | miền khác |
| `https://csv.hust.edu.vn/a` | không | nằm trong `DENY_HOSTS` |
| `https://hust.edu.vn/admin/x` | không | `SKIP_PATH` |
| `https://hust.edu.vn/a.jpg` | không | `SKIP_EXT` |
| `https://hust.edu.vn/a?sort=1` | không | `SKIP_QUERY_KEYS` |

**c) `parse(response)`**: chạy cho mỗi response.
1. `_doc_type`: đọc header `Content-Type`. `text/html` cho ra `html`, `application/pdf` cho ra `pdf`. Nếu server trả `application/octet-stream` hoặc không trả gì, đoán theo đuôi file. Loại khác bị bỏ.
2. `normalize(response.url)`: chuẩn hóa url *cuối cùng* (sau chuyển hướng).
3. Nếu là html: `_extract_links` lấy mọi `<a href>`, chuẩn hóa, lọc bằng `in_scope`, bỏ cặp (url, anchor) trùng. Anchor lấy theo thứ tự: chữ trong thẻ, rồi `title`, rồi `alt` của ảnh. Mỗi liên kết thành một `scrapy.Request` mới. Liên kết tới pdf, doc, docx có `priority=10` để được tải sớm.
4. Tạo item. Trường `_body` mang nội dung tải về sang pipeline. Pipeline bỏ trường này trước khi ghi.

Ví dụ (giả sử, HTML viết minh họa; `links` đầu ra lấy từ mẫu thật): trang `https://library.hust.edu.vn` có thẻ:
```html
<a href="/vi/node/1619">https://library.hust.edu.vn/vi/node/1619</a>
<a href="/vi/"><img src="logo.png"></a>
```
`links` của item sẽ là:
```json
[{"url": "https://library.hust.edu.vn/vi/node/1619", "anchor": "https://library.hust.edu.vn/vi/node/1619"},
 {"url": "https://library.hust.edu.vn/vi", "anchor": ""}]
```
Liên kết thứ hai có anchor rỗng vì ảnh không có `alt`. `/vi/` thành `/vi` do bỏ `/` cuối.

### 3.4 `urlnorm.py`: chuẩn hóa url

Mục đích: một trang chỉ có **một** url, để không tải trùng và để `url` làm khóa duy nhất.

| Quy tắc | Trước | Sau |
|---|---|---|
| bỏ `#fragment` | `https://hust.edu.vn/p#x` | `https://hust.edu.vn/p` |
| bỏ `www.` | `https://www.hust.edu.vn/p` | `https://hust.edu.vn/p` |
| host viết thường, bỏ cổng mặc định | `HTTP://A.hust.edu.vn:80/x` | `http://a.hust.edu.vn/x` |
| bỏ `/` cuối | `https://hust.edu.vn/p/` | `https://hust.edu.vn/p` |
| bỏ tham số theo dõi | `?utm_id=1&fbclid=z` | (không còn) |
| sắp xếp tham số | `?b=2&a=1` | `?a=1&b=2` |

Ví dụ đủ các quy tắc (có trong test):
```
https://www.hust.edu.vn/p/?utm_id=1&b=2&a=1#x  ->  https://hust.edu.vn/p?a=1&b=2
```
Trả về `None` cho `mailto:`, `javascript:`, cổng sai (`:abc`), url hỏng (`http://[abc/`).

Lưu ý: scheme (http hay https) được giữ nguyên, nên `http://a` và `https://a` là hai url khác nhau.

### 3.5 `hashing.py`: hash nội dung

`content_hash(body, doc_type)` trả về SHA-256 dạng hex.
- pdf, doc, docx: băm nguyên bytes.
- html: chuẩn hóa trước rồi băm.

Vì sao chuẩn hóa: nhiều trang HTML thay đổi ở *mỗi lần tải* dù nội dung không đổi. Nếu băm thẳng, mọi trang đều thành `updated` và `status` vô nghĩa. `_strip_hidden` bỏ:

| Bỏ | Lý do (gặp trên site thật) |
|---|---|
| `<script>`, `<style>`, comment | không phải nội dung, thường chứa timestamp |
| `input[name=form_build_id, form_token]` | token Drupal đổi mỗi lần tải |
| `input[name=__VIEWSTATE, __EVENTVALIDATION]`, ảnh `DXCache=` | trạng thái và captcha của ASP.NET |
| ảnh `second=cronjobs` | ảnh 1 pixel kích hoạt cron của NukeViet, tham số đổi liên tục |
| `<link rel="stylesheet">` | WordPress gắn tham số thời gian vào đường dẫn CSS |
| phần tử có class bắt đầu `views_slideshow` / `views-slideshow` | slideshow Drupal xáo thứ tự ảnh mỗi lần tải |
| `view-dom-id-xxx` trong class | Drupal sinh mã ngẫu nhiên mỗi lần tải |

Ví dụ:
```html
<!-- lần 1 -->  <body>Xin chao<input name="form_build_id" value="tok1"></body>
<!-- lần 2 -->  <body>Xin chao<input name="form_build_id" value="tok2"></body>
```
Hai lần cho **cùng** hash, nên status là `unchanged`. Nếu đổi `Xin chao` thành `Tam biet`, hash khác, nên status là `updated`.

Kết quả đo:
- Crawl lại ngay sau đó 150 trang: 136 `unchanged`, 6 `updated` (95,8% trên 142 trang đã có từ trước).
- Lần chạy 21/12, so với 18/12: 3.446 `unchanged`, 1.608 `updated` (68% trên 5.054 trang). Chưa phân tích bao nhiêu trang trong 1.608 thực sự đổi nội dung sau 3 ngày (tin tức, lịch) và bao nhiêu là phần động chưa được chuẩn hóa.

Chi tiết kỹ thuật: comment nằm ngoài thẻ `<html>` không có phần tử cha. Gọi `drop_tree()` trên nó gây `AssertionError` và làm mất 596 trang ở lần crawl đầu tiên. Code bỏ qua phần tử không có cha.

### 3.6 `pipelines.py`: `RawJsonlPipeline`

Pipeline nhận mọi item từ spider. Có bốn giai đoạn.

**`open_spider` (đầu lần chạy)**
- Tạo `data/files/` nếu chưa có.
- Xóa `files/*.tmp` còn sót từ lần chạy bị ngắt.
- Đọc `raw.jsonl` cũ vào bộ nhớ: `self.records = {url: bản ghi}`. Dòng hỏng (JSON sai, thiếu `url`) bị bỏ qua và ghi cảnh báo.

**`process_item` (mỗi item)**
1. Lấy `_body` ra khỏi item.
2. Nếu url đã gặp trong lần chạy này: `DropItem` (giữ bản đầu tiên).
3. Gán `status`:
   - không có bản ghi cũ: `new`
   - hash khác bản cũ: `updated`
   - hash giống: `unchanged`
4. Ghi `files/<hash>.<type>` nếu chưa có: ghi ra `.tmp` rồi `os.replace` sang tên thật.
5. Upsert: `records[url] = item`.
6. Đếm, đủ 500 item thì `_flush()` (checkpoint).

**`_flush` (mỗi 500 item và cuối lần chạy)**
- Ghi `links.jsonl`: duyệt mọi bản ghi, mỗi phần tử trong `links` thành một dòng `{source, target, anchor}`.
- Ghi `raw.jsonl`: mỗi bản ghi một dòng.
- Cả hai ghi ra `.tmp` rồi `os.replace`, xuống dòng kiểu `\n`.

**Ví dụ ba lần chạy liên tiếp** (lấy từ test):

| Lần | Crawler gặp | Status trả ra | `raw.jsonl` sau lần chạy |
|---|---|---|---|
| 1 | a (hash 1), b (hash 1) | new, new | a:1, b:1 |
| 2 | a (hash 1), b (hash 2) | unchanged, updated | a:1, b:2 |
| 3 | c (hash 3) | new | a:1, b:2, c:3 (a, b giữ dòng cũ) |

**Ví dụ một dòng `raw.jsonl` thật** (rút gọn `links`):
```json
{"url": "https://library.hust.edu.vn", "type": "html",
 "file": "data/files/2e22550c...65dc.html",
 "links": [{"url": "https://library.hust.edu.vn/vi/node/1619", "anchor": "..."},
           {"url": "https://library.hust.edu.vn/vi", "anchor": ""}],
 "hash": "2e22550c...65dc", "crawled_at": "2026-12-17T23:56:47+07:00", "status": "unchanged"}
```
Từ dòng này, `links.jsonl` có:
```json
{"source": "https://library.hust.edu.vn", "target": "https://library.hust.edu.vn/vi/node/1619", "anchor": "..."}
{"source": "https://library.hust.edu.vn", "target": "https://library.hust.edu.vn/vi", "anchor": ""}
```

### 3.7 `run_crawl.bat` và Task Scheduler

`run_crawl.bat` làm bốn việc:
1. `cd` vào thư mục chứa file (`%~dp0`), nên chạy từ đâu cũng được.
2. Tạo `logs/` và lấy ngày hôm nay qua PowerShell.
3. Chạy `.venv\Scripts\scrapy.exe crawl hust_spider` với `CLOSESPIDER_TIMEOUT=14400` (tự dừng sau 4 giờ) và `LOG_FILE=logs\crawl_<ngày>.log`. Tham số thêm (`%*`) được chuyển tiếp, ví dụ `run_crawl.bat -s CLOSESPIDER_ITEMCOUNT=30`.
4. Trả mã lỗi của Scrapy để Task Scheduler biết thành công hay thất bại.

File chỉ dùng ký tự ASCII. `cmd` đọc sai comment UTF-8 tiếng Việt và làm hỏng lệnh.

Task `HustSearchCrawler`: 02:00 hằng ngày, chạy bù nếu máy tắt lúc đó (`StartWhenAvailable`), tối đa 5 giờ.

Các lần chạy theo log `crawler/logs/`:

| Ngày | Chạy | Kết thúc |
|---|---|---|
| 18/12 | 02:00 đến 06:01 | dừng do hết 4 giờ |
| 19/12 | không có log | không chạy (nguyên nhân chưa rõ) |
| 20/12 | 14:59 đến 19:14 | log dừng đột ngột, không có dòng "Spider closed" (nguyên nhân chưa rõ) |
| 21/12 | 08:05 đến 12:08 (chạy bù) | dừng do hết 4 giờ, 12.008 item |
| 22/12 | chưa có log (lúc kiểm tra 14:31) | |

### 3.8 `tests/test_crawler.py`: 22 unit test

| Nhóm | Kiểm tra |
|---|---|
| `UrlNormTest` (2) | quy tắc chuẩn hóa; url sai trả `None` |
| `InScopeTest` (4) | miền hust được phép; miền giả bị chặn; `csv` bị chặn; path, đuôi, query bị bỏ |
| `HashTest` (9) | bỏ script/style/comment; comment ngoài gốc không lỗi; token Drupal; class chứa chữ "slideshow" không bị bỏ nhầm; ASP.NET; cron NukeViet; stylesheet; đổi chữ thì đổi hash; tệp băm bytes |
| `PipelineTest` (7) | upsert; links có cả khi unchanged; trang không gặp giữ dòng và cạnh; dòng hỏng bị bỏ qua; checkpoint ghi trước khi đóng; url trùng bị drop; xuống dòng LF, không còn `.tmp` |

Chạy: `cd crawler` rồi `.venv\Scripts\python -m unittest tests.test_crawler`.

Test không gọi mạng. Hành vi trên site thật được kiểm tra bằng các lần crawl thật (mẫu 20, 30, 150 trang và crawl đầy đủ).

---

## 4. Một trang đi qua toàn bộ hệ thống

Lấy `https://www.hust.edu.vn/tin-tuc/abc/?utm_source=fb` làm ví dụ (giả định):

1. Trang khác chứa liên kết này. `_extract_links` chuẩn hóa thành `https://hust.edu.vn/tin-tuc/abc`. `in_scope` cho qua, nên spider tạo một request.
2. Scrapy kiểm tra `robots.txt` của `hust.edu.vn`, chờ đủ delay rồi tải.
3. Server trả `text/html`. `parse` gán `type = html` và lấy 120 liên kết (mỗi liên kết thành request mới).
4. `content_hash` bỏ script, token... rồi băm, được `9f3a...`.
5. Pipeline: url có trong `raw.jsonl` cũ với hash `9f3a...`, nên status là `unchanged`. Tệp `files/9f3a....html` đã có nên không ghi lại.
6. Cuối lần chạy: dòng của url này trong `raw.jsonl` được thay bằng bản mới (`crawled_at` mới). 120 cạnh của nó được ghi vào `links.jsonl`.
7. Người 2 đọc `files/9f3a....html` để lấy tiêu đề và nội dung, và gom anchor từ `links.jsonl` cho các trang đích.

---

## 5. Giải đáp những điểm dễ nhầm

**Upsert khác ghi nối (append) thế nào?**
Ghi nối thêm dòng mới mỗi lần crawl, nên một url có nhiều dòng và người đọc phải tự lọc bản mới nhất. Upsert giữ đúng một dòng mỗi url: url mới thì thêm, url cũ thì thay. Crawler dùng upsert.

**Vì sao trang không gặp lại vẫn còn trong `raw.jsonl` với status cũ?**
Lần chạy có thể dừng sớm (hết 4 giờ, bị ngắt). Không gặp lại một trang không có nghĩa là trang đã bị xóa. Giữ dòng cũ tránh mất dữ liệu. Muốn biết trang được crawl lần cuối khi nào, xem `crawled_at`.

**Vì sao hash của HTML không bằng SHA-256 của tệp trong `data/files/`?**
Hash tính trên HTML đã chuẩn hóa, còn tệp lưu là bản gốc để Người 2 có đủ dữ liệu. Hash chỉ dùng để so một url giữa các lần crawl.

**Vì sao số tệp trong `files/` không bằng số bản ghi?**
Khi trang `updated`, tệp mới có tên theo hash mới và tệp cũ không bị xóa, nên số tệp tăng. Hai url có nội dung giống hệt dùng chung một tệp, nên số tệp giảm. Ngày 18/12: 11.657 tệp cho 11.581 bản ghi. Ngày 22/12 số tệp ít hơn hẳn vì tệp bị xóa (xem H17).

**Scrapy đã loại request trùng, sao pipeline còn `DropItem` url trùng?**
Scrapy loại trùng theo url *request*. Hai url khác nhau có thể chuyển hướng về cùng một url cuối (ví dụ `http://x` và `https://x/`). Sau khi chuẩn hóa url cuối, chúng trùng nhau, nên pipeline giữ bản đầu tiên.

**Vì sao `target` trong `links.jsonl` có thể không có trong `raw.jsonl`?**
Trang đích có thể bị chặn bởi `robots.txt`, vượt độ sâu 5, chưa tới lượt khi hết 4 giờ, hoặc chuyển hướng sang url khác.

**`_body` là gì?**
Trường tạm chứa bytes tải về, để spider chuyển nội dung sang pipeline. Pipeline lấy nó ra để ghi tệp và không ghi nó vào `raw.jsonl`.

**Checkpoint và ghi nguyên tử (`.tmp` + `os.replace`) để làm gì?**
Nếu máy tắt giữa lúc ghi, file cũ vẫn nguyên vì file thật chỉ bị thay khi file tạm đã ghi xong. Checkpoint mỗi 500 item đảm bảo lần chạy bị ngắt chỉ mất tối đa 500 item, không mất cả lần chạy.

**Vì sao không dùng cơ sở dữ liệu?**
Contract quy định đầu ra là JSONL. Dữ liệu cần so sánh (url và hash) đã có trong `raw.jsonl`. Thêm SQLite sẽ có hai nguồn dữ liệu phải giữ khớp nhau.

---

## 6. Câu hỏi thầy có thể hỏi khi bảo vệ

**H1. Vì sao chọn Scrapy, không dùng `requests` + BeautifulSoup?**
Scrapy có sẵn hàng đợi, loại trùng, tuân thủ `robots.txt`, giới hạn tốc độ theo miền, tự thử lại, giới hạn độ sâu và kích thước, và chạy bất đồng bộ. Tự viết những phần này bằng `requests` sẽ dài hơn và dễ sai hơn.

**H2. Crawler duyệt theo chiều rộng hay chiều sâu?**
Mặc định Scrapy dùng hàng đợi LIFO, nên thứ tự gần với duyệt theo chiều sâu. Code không đổi `DEPTH_PRIORITY`. Crawler chỉ ưu tiên tệp pdf/doc/docx (`priority=10`). `DEPTH_LIMIT=5` chặn việc đi quá sâu. Có thể đổi sang chiều rộng bằng `DEPTH_PRIORITY=1` và hàng đợi FIFO.

**H3. Làm sao đảm bảo không crawl ra ngoài trường?**
`allowed_domains = ["hust.edu.vn"]` và hàm `in_scope` chỉ nhận host bằng `hust.edu.vn` hoặc kết thúc bằng `.hust.edu.vn`. Có test cho `evilhust.edu.vn` và `hust.edu.vn.evil.com`.

**H4. Crawler có "lịch sự" với server không?**
Có: tuân thủ `robots.txt`, User-Agent tự giới thiệu, delay 1 giây, 2 luồng mỗi miền, AutoThrottle, chạy lúc 2 giờ sáng. Vẫn còn lỗi 429 ở một số miền (log ngày 18/12 có 1.560 dòng chứa "429", kể cả lần thử lại).

**H5. `csv.hust.edu.vn` trả 500 cho `robots.txt`, xử lý thế nào?**
RFC 9309 coi lỗi 5xx là cấm toàn bộ, còn Scrapy mặc định cho phép. Nhóm chọn cách an toàn: loại cả miền bằng `DENY_HOSTS`.

**H6. Làm sao biết trang đã thay đổi?**
So SHA-256 của nội dung đã chuẩn hóa với lần trước. Chuẩn hóa bỏ các phần đổi mỗi lần tải. Kết quả: crawl lại ngay sau đó cho 95,8% `unchanged` (142 trang). Sau 3 ngày (21/12 so với 18/12) chỉ còn 68% (5.054 trang). Phần chênh lệch chưa được phân tích: có thể là trang đổi thật, có thể là phần động chưa được xử lý.

**H7. Sao không dùng `Last-Modified` / `ETag` để khỏi tải lại?**
Crawler chưa làm việc này. Mỗi lần chạy vẫn tải lại mọi trang. Đây là hướng cải tiến: gửi `If-Modified-Since` / `If-None-Match` để tiết kiệm băng thông. Nhiều trang động không trả các header này đúng, nên vẫn cần hash để kiểm tra.

**H8. Va chạm SHA-256 có làm sai không?**
Xác suất va chạm của SHA-256 nhỏ tới mức bỏ qua được trong thực tế. Hash cũng chỉ dùng để so cùng một url, không dùng làm khóa chính.

**H9. Bỏ `www.` có rủi ro gì?**
Nếu một site cho `www.` và không `www.` nội dung khác nhau, crawler sẽ gộp nhầm. Lý do chọn: `www.hust.edu.vn` không phân giải DNS từ máy crawl, và bỏ `www.` giảm trùng lặp.

**H10. Trang dùng JavaScript để hiện nội dung thì sao?**
Scrapy không chạy JavaScript. Khoảng 17 đến 20 trang html không có liên kết nào, có thể do nội dung được dựng bằng JS (chưa kiểm chứng). Có thể thêm Playwright cho những trang này nếu cần.

**H11. Nếu crawl bị ngắt giữa chừng thì mất gì?**
Tối đa 500 item gần nhất. `raw.jsonl` và `links.jsonl` được ghi lại mỗi 500 item và luôn ghi qua file tạm. Tệp `.tmp` dở dang bị xóa ở lần chạy sau.

**H12. Bộ nhớ có đủ khi dữ liệu lớn lên không?**
Pipeline giữ mọi bản ghi trong một dict. Với 11.581 bản ghi thì chạy được. Chưa đo ở quy mô lớn hơn nhiều. Nếu cần, có thể chuyển sang SQLite hoặc ghi theo từng phần.

**H13. Kiểm thử thế nào?**
22 unit test cho chuẩn hóa url, phạm vi, hash, và pipeline (upsert, checkpoint, dòng hỏng, trùng url, ghi nguyên tử). Ngoài ra có các lần crawl thật: mẫu 20 trang, đo ổn định hash với 150 trang, và crawl đầy đủ theo lịch.

**H14. Dữ liệu thu được bao nhiêu?**
Tính đến 21/12: `raw.jsonl` có 18.535 bản ghi (html 16.777, pdf 1.617, docx 84, doc 57). Riêng lần chạy 21/12 tải 12.008 item trong 4 giờ. Ngày 18/12 `data/` nặng 3,9 GB.

**H15. Vì sao không commit dữ liệu lên git?**
Quy tắc 6 của nhóm: không commit dữ liệu, chỉ mục, model, mà chia sẻ qua Drive. `data/` nặng vài GB (3,9 GB ngày 18/12) và thay đổi mỗi ngày.

**H16. Hạn chế lớn nhất hiện tại là gì?**
Lỗi 429 làm mất một số trang. Mỗi lần chạy tải lại toàn bộ (chưa có conditional GET). Không chạy JavaScript. Toàn bộ bản ghi nằm trong bộ nhớ. Dữ liệu có thể lệch về miền có nhiều trang. Lịch chạy phụ thuộc máy cá nhân đang bật.

**H17. Nếu tệp trong `data/files/` bị xóa thì sao?**
Ngày 22/12 phát hiện 6.505 dòng crawl ngày 17–18/12 trỏ tới tệp không còn trong `data/files/`. Tệp cũ nhất còn lại có thời điểm 20/12 15:00. Code crawler chỉ xóa `files/*.tmp`, nên tệp bị xóa từ bên ngoài (chưa rõ do ai hoặc do gì). Trang nào được crawl lại sẽ tự có tệp, vì pipeline ghi tệp khi tệp chưa tồn tại. Trang không được gặp lại vẫn trỏ tới tệp thiếu. Cải tiến: kiểm tra tệp khi `open_spider` và coi dòng thiếu tệp như chưa crawl.
