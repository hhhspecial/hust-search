# HUST Search · API và giao diện

Chạy từ **gốc repo** bằng Python 3.11. Ứng dụng chỉ dùng dịch vụ tìm kiếm của nhóm. Web khởi động được khi chưa cấu hình, nhưng các API cần tìm kiếm sẽ báo HTTP 503.

## Cài đặt và chạy

```bash
python -m venv .venv
```

Kích hoạt môi trường bằng `source .venv/bin/activate` trên Linux/macOS hoặc `.\.venv\Scripts\Activate.ps1` trên PowerShell. Sau đó chạy `python -m pip install -r web/requirements.txt`.

Đặt địa chỉ dịch vụ phần 4 trước khi khởi động. Thay địa chỉ bên dưới bằng URL cơ sở thực tế, gồm cả tiền tố đường dẫn nếu có. Không trỏ về chính API web.

**Linux/macOS**

```bash
export SEARCH_BASE_URL=http://127.0.0.1:9000
export MAP_LABELS=data/labels.json
python -m uvicorn web.app:app --port 3000
```

**PowerShell**

```powershell
$env:SEARCH_BASE_URL="http://127.0.0.1:9000"
$env:MAP_LABELS="data/labels.json"
python -m uvicorn web.app:app --port 3000
```

Chỉ cần bộ nhãn khi đo MAP. Xem [hướng dẫn gán nhãn và đo](../eval/README.md). Nếu thay đổi cấu hình, chỉ mục hoặc cách xếp hạng, hãy khởi động lại web để đo lại.

| Địa chỉ cục bộ | Chức năng |
|---|---|
| [Trang chủ](http://127.0.0.1:3000/) | Tìm kiếm, chọn gợi ý bằng chuột hoặc phím mũi tên và Enter, xem đề xuất sửa lỗi, chuyển trang và mở tài liệu gốc |
| [Đánh giá MAP](http://127.0.0.1:3000/?map) | Xem AP từng truy vấn, mở lại truy vấn và tải CSV |
| [Báo cáo](http://127.0.0.1:3000/report) | Báo cáo tổng hợp với bảng kết quả của lần đo hiện tại |
| [Trình chiếu](http://127.0.0.1:3000/slides) | 7 slide HTML. Dùng phím trái/phải để chuyển trang. Sau khi tính xong MAP, nhấn Ctrl+P để lưu PDF |
| [OpenAPI](http://127.0.0.1:3000/docs) | Thử API, xem lược đồ tại `/openapi.json` |

## Giao tiếp giữa web và phần 4

[Quy ước chung](../docs/contract.md) mô tả hai hàm. [HttpSearch](backend.py) giả định dịch vụ cung cấp hai lệnh GET trả JSON như sau.

| API web | Đường dẫn sau SEARCH_BASE_URL | Kết quả |
|---|---|---|
| `/api/search` | `/search?query=...&page=1&size=10` | `{total, didYouMean, results: [{url, title, snippet, score}]}` |
| `/api/suggest` | `/suggest?prefix=...` | Mảng chuỗi |

- Web đánh số trang từ 1. Đặt `SEARCH_PAGE_BASE=0` nếu dịch vụ đánh số từ 0. Mặc định là 1.
- Từ khóa dài 1–256 ký tự sau khi bỏ khoảng trắng ở hai đầu và chuẩn hóa NFC. Kích thước trang từ 1 đến 100. Giao diện yêu cầu 10 kết quả mỗi trang.
- HTTP 422 báo tham số sai, 502 báo lỗi phản hồi của dịch vụ, 503 báo thiếu cấu hình hoặc nhãn không hợp lệ, 504 báo quá thời gian chờ.
- Nếu nhóm dùng giao thức khác, thay lớp kết nối trong `web/backend.py`. Giữ nguyên thứ tự và URL để phép đo khớp với kết quả hiển thị.

## Kiểm thử

```bash
python -m unittest -v web.test_app eval.test_evaluate
```

Kiểm thử cô lập HTTP bằng `httpx.MockTransport` trong mã kiểm thử. Khi ghép nhóm, kiểm tra thêm một truy vấn có nhiều trang, so URL và thứ tự với dịch vụ phần 4 rồi đối chiếu bảng web với CSV do dòng lệnh tạo.
