# Quy ước dữ liệu giữa các phần (bản nháp, cả nhóm chốt ngày 17/12)

Mọi file JSONL: UTF-8, mỗi dòng một bản ghi.

## data/raw.jsonl (crawler -> processing)
| Trường | Kiểu | Ghi chú |
|---|---|---|
| url | string | đã chuẩn hóa, là khóa duy nhất |
| type | string | html, pdf, doc, docx |
| file | string | đường dẫn tệp đã tải, trong data/files/ |
| links | [{url, anchor}] | liên kết đi ra |
| hash | string | SHA-256 của nội dung tải về |
| crawled_at | string | ISO 8601 |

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
