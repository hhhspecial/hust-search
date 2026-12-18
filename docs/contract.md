# Quy ước dữ liệu giữa các phần (bản nháp, cả nhóm chốt ngày 17/12)

Mọi file JSONL: UTF-8, mỗi dòng một bản ghi.

## data/raw.jsonl (crawler -> processing)
| Trường | Kiểu | Ghi chú |
|---|---|---|
| url | string | đã chuẩn hóa, là khóa duy nhất. Quy tắc: bỏ #fragment, bỏ tiền tố `www.`, host viết thường, scheme giữ như URL cuối sau chuyển hướng, bỏ `/` cuối, bỏ tham số theo dõi (utm_*, fbclid, gclid), sắp xếp tham số còn lại |
| type | string | html, pdf, doc, docx |
| file | string | đường dẫn tệp đã tải, trong data/files/. Trang HTML cũng được lưu, tên `<hash>.html` |
| links | [{url, anchor}] | liên kết đi ra |
| hash | string | SHA-256 của nội dung chuẩn hóa, chỉ dùng để so sánh giữa các lần crawl của cùng một url. Không băm lại từ tệp trong data/files/ (tệp lưu là bản gốc) và không dùng để so trùng giữa hai url. HTML: bỏ `<script>`, `<style>`, comment và các phần đổi mỗi lần tải dù nội dung không đổi (token form, `__VIEWSTATE`, ảnh captcha/cron, stylesheet, slideshow của Drupal Views) rồi băm. pdf/doc/docx: băm bytes tải về |
| crawled_at | string | ISO 8601 |
| status | string | `new` (URL mới), `updated` (hash đổi so với lần trước) hoặc `unchanged`. File được upsert theo `url`: mỗi url đúng một dòng, luôn là bản mới nhất; trang không được gặp trong lần chạy này giữ nguyên dòng cũ, kể cả `status` và `crawled_at`, nên chỉ `crawled_at` cho biết lần crawl gần nhất của trang đó |

## data/links.jsonl (crawler -> processing)
Mỗi dòng một liên kết. File được sinh từ trường `links` của mọi bản ghi trong raw.jsonl, nên luôn khớp với raw.jsonl: trang không được gặp trong lần chạy này giữ các cạnh của lần trước. Processing dùng file này để gom chữ liên kết (anchor) trỏ tới từng trang. `target` lấy từ href đã chuẩn hóa nên có thể không có trong raw.jsonl (chuyển hướng http sang https, vượt độ sâu crawl, bị robots.txt chặn).
| Trường | Kiểu | Ghi chú |
|---|---|---|
| source | string | url trang chứa liên kết |
| target | string | url đích, đã chuẩn hóa |
| anchor | string | chữ hiển thị trên liên kết |

Thư mục data/ nằm ở gốc repo (hust-search/data/).

## data/pages.jsonl (processing -> indexer)
| Trường | Kiểu |
|---|---|
| url, type, hash, crawled_at | như trên |
| title | string |
| body | string |
| anchor | [string], chữ của các liên kết trỏ TỚI trang này |

## Trường trong chỉ mục (indexer -> search)
url, title, body, anchor (đã tách từ); title_raw, body_raw (theo âm tiết, để tìm nguyên câu)

## Hàm tìm kiếm (search -> web)
- search(query, page, size) -> {total, didYouMean, results: [{url, title, snippet, score}]}
- suggest(prefix) -> [string]
