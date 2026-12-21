# hust-search

BTL môn Tìm kiếm thông tin: máy tìm kiếm cho `hust.edu.vn` và các miền con.

**Bảo vệ và nộp báo cáo: 30/12/2026**

## Luồng hệ thống

```
crawler ──raw.jsonl + files──► processing ──pages.jsonl──► indexer ──index/──► search ──► web
```

## Cây thư mục

| Thư mục | Nội dung | Phụ trách | Hạn bản đầu |
|---|---|---|---|
| `crawler/` | Scrapy: thu thập, robots.txt, cập nhật định kỳ | Người 1: ____ | 19/12 |
| `processing/` | Lọc HTML, Tika, anchor text, đồng nghĩa, thống kê | Người 2: ____ | 21/12 |
| `analyzer/`, `indexer/` | VnCoreNLP word segmentation and Lucene indexing | Member 3 | 21/12 |
| `search/` | Truy vấn, xếp hạng, gợi ý, sửa lỗi, phản hồi giả lập | Người 4: ____ | 24/12 |
| `web/`, `eval/` | API, giao diện, đo MAP, gộp báo cáo và slide | Người 5: ____ | 25/12 |
| `docs/` | Quy ước dữ liệu, dữ liệu mẫu, báo cáo | Cả nhóm | |
| `data/`, `index/` | Dữ liệu sinh ra khi chạy, **không commit** | | |

## Mốc chung

- 17/12: chốt `docs/contract.md`
- 25/12: ghép toàn bộ lần đầu
- 27–29/12: sửa lỗi, làm slide, tập demo
- 30/12: bảo vệ

## Phiên bản

Java 21, Maven, Lucene 10.1.0, Python 3.11, VnCoreNLP 1.2

## Quy tắc làm việc

1. Chỉ sửa thư mục của mình. Cần sửa phần người khác thì nhắn người đó.
2. Muốn đổi `docs/contract.md` phải báo cả nhóm.
3. Mỗi người một nhánh `feat/<mang>`, gộp vào `main` bằng pull request.
4. Pull `main` trước khi làm, gộp từng phần nhỏ.
5. `pom.xml` gốc và `.gitignore` do người 3 quản lý.
6. Không commit dữ liệu, chỉ mục, model. Chia sẻ qua Drive.
7. Mọi file dùng UTF-8, văn bản chuẩn hóa Unicode NFC.

## Bắt đầu

```bash
git clone <link-repo>
cd hust-search
git checkout -b feat/<mang-cua-ban>
```
