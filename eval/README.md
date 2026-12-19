# Đánh giá thứ hạng bằng MAP

Chạy từ gốc repo sau khi [cài môi trường web](../web/README.md). Phép đo sử dụng danh sách kết quả của dịch vụ tìm kiếm và bộ nhãn liên quan do người đánh giá cung cấp.

## Chuẩn bị nhãn

1. Chốt các truy vấn cần đánh giá và phiên bản chỉ mục. Với mỗi truy vấn, xác định tài liệu phù hợp độc lập với thứ hạng. Khi so sánh nhiều hệ thống, có thể gom kết quả của các hệ thống rồi đánh giá chung để giảm thiên lệch.
2. Lưu một mảng JSON UTF-8 vào `data/labels.json` hoặc đặt `MAP_LABELS` trỏ đến tệp khác. Mỗi phần tử có hai trường dưới đây. Không đưa tệp nhãn và CSV vào Git.
3. Dùng cùng bộ nhãn cho các lần đo cần so sánh. Ghi lại phiên bản chỉ mục, mã nguồn và cấu hình tìm kiếm cùng mỗi CSV.

| Trường | Kiểu | Điều kiện |
|---|---|---|
| `query` | Chuỗi | Dài 1–256 ký tự, duy nhất sau khi bỏ khoảng trắng hai đầu và chuẩn hóa NFC |
| `relevant` | Mảng chuỗi | Ít nhất một URL liên quan. Dùng URL HTTP(S) chính xác theo [quy ước](../docs/contract.md). Các URL trùng trong nhãn chỉ tính một lần |

## Chạy phép đo

Đo trực tiếp qua dịch vụ đã đặt trong `SEARCH_BASE_URL` hoặc dùng `--api` để truy vấn qua máy chủ web. Mỗi lệnh thực hiện một lần đo độc lập. Bỏ `--csv` để chỉ in ra màn hình.

```bash
python -m eval.evaluate --labels data/labels.json --csv data/map.csv
python -m eval.evaluate --api http://127.0.0.1:3000/api --labels data/labels.json --csv data/map-web.csv
```

Trên web, `GET /api/evaluation` trả kết quả JSON, `GET /api/evaluation.csv` tải CSV UTF-8. Lần truy cập đầu tiên chạy toàn bộ phép đo và có thể mất thời gian với chỉ mục lớn. Mỗi tiến trình web lưu kết quả thành công trong bộ nhớ để bảng MAP, báo cáo, slide và CSV dùng chung. Khi thời điểm sửa tệp nhãn thay đổi hoặc máy chủ khởi động lại, lần truy cập tiếp theo sẽ đo lại. Nên dùng một tiến trình và giữ cố định chỉ mục trong suốt buổi trình diễn.

## Quy tắc tính điểm

- Duyệt đủ các trang, 50 kết quả mỗi lần. Dịch vụ cần trả tổng số kết quả chính xác và thứ tự ổn định. Lỗi dịch vụ, trang thiếu tài liệu hoặc thay đổi tổng số kết quả làm dừng lần đo.
- Với R URL liên quan theo nhãn và các vị trí liên quan lần đầu k₁, …, kₘ, **AP = (1/R) × Σᵢ i/kᵢ**. URL trùng vẫn chiếm vị trí nhưng không được cộng điểm lần thứ hai. URL ngoài bộ nhãn được coi là không liên quan.
- Tài liệu phù hợp bị bỏ sót vẫn nằm trong mẫu số. Truy vấn có nhãn nhưng không có kết quả nhận AP bằng 0. Bộ nhãn rỗng, truy vấn lặp hoặc truy vấn không có URL liên quan đều không hợp lệ.
- **MAP** là trung bình cộng AP trên toàn bộ truy vấn. Chỉ làm tròn khi hiển thị hoặc ghi CSV.
