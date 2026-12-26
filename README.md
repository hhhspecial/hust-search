# hust-search

BTL môn Tìm kiếm thông tin: máy tìm kiếm cho `hust.edu.vn` và các miền con.

**Bảo vệ và nộp báo cáo: 30/12/2026**

## Luồng hệ thống

```
crawler ──raw.jsonl + files──► processing ──pages.jsonl──► indexer ──index/──► search ──► web
```

Indexer cũng nhận trực tiếp `submission.json` (mảng JSON `url`, `title`, `content`, `desc`, do `processing/export_json.py` xuất ra `data/submission.json`) thay cho `pages.jsonl`.

## Cây thư mục

| Thư mục | Nội dung | Phụ trách | Hạn bản đầu |
|---|---|---|---|
| `crawler/` | Scrapy: thu thập, robots.txt, cập nhật định kỳ | Người 1: ____ | 19/12 |
| `processing/` | Lọc HTML, Tika, anchor text, đồng nghĩa, thống kê | Người 2: ____ | 21/12 |
| `analyzer/`, `indexer/` | Tách từ VnCoreNLP, analyzer dùng chung, lập chỉ mục Lucene | Người 3 | 21/12 |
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

## Build và lập chỉ mục

Cần JDK 21 trở lên và Maven 3.9 trở lên. Đặt `VnCoreNLP-1.2.jar` và thư mục `models/wordsegmenter/` cạnh nhau ở gốc repo (hai thứ này không có trên Git), hoặc đặt biến `VNCORENLP_JAR` trỏ tới file jar.

Chạy ở gốc repo:

```bash
# 1. Kiểm thử analyzer và indexer
mvn test

# 2. Lập chỉ mục vào index/, chọn một trong hai đầu vào (sửa đường dẫn theo nơi đặt tệp)
mvn compile exec:java "-Dexec.args=data/submission.json index"
mvn compile exec:java "-Dexec.args=data/pages.jsonl index"

# 3. Build và mở dịch vụ tìm kiếm tại http://127.0.0.1:9100
mvn -f search/pom.xml package
java -jar search/target/hust-search.jar
```

Trên PowerShell phải giữ dấu nháy quanh `"-Dexec.args=..."` như trên. Lập chỉ mục xong in ra `Indexed N pages into ...`; nếu dịch vụ tìm kiếm đang chạy thì khởi động lại.

Chạy lại sẽ thêm hoặc cập nhật theo `url`, không xóa trang đã bị gỡ khỏi dữ liệu. Muốn lập lại từ đầu thì tắt dịch vụ, xóa thư mục `index/` rồi chạy bước 2.

Chi tiết từng phần: [crawler](crawler/README.md), [processing](processing/README.md), [analyzer và indexer](analyzer/README.md), [search](search/README.md), [web](web/README.md), [eval](eval/README.md).
