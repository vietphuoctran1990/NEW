# Drive Transfer - Hướng dẫn cài đặt

## Yêu cầu
- Python 3.8+
- Tài khoản Google

## Bước 1: Tạo Google OAuth Credentials

1. Truy cập [Google Cloud Console](https://console.cloud.google.com)
2. Tạo project mới (hoặc chọn project có sẵn)
3. Vào **APIs & Services → Library** → tìm và bật **Google Drive API**
4. Vào **APIs & Services → Credentials** → **Create Credentials → OAuth 2.0 Client IDs**
5. Application type: **Web application**
6. Thêm Authorized redirect URI: `http://localhost:5000/callback`
7. Click **Create** → Download JSON
8. Đổi tên file vừa download thành `credentials.json`
9. Đặt file vào cùng thư mục với `app.py`

## Bước 2: Cài thư viện

```bash
pip install -r requirements.txt
```

## Bước 3: Chạy app

```bash
python app.py
```

Mở trình duyệt tại: http://localhost:5000

## Cách sử dụng

1. Click **Đăng nhập Google** và cấp quyền truy cập Drive
2. Paste link thư mục/file nguồn vào ô **Link Nguồn**
   - Ví dụ: `https://drive.google.com/drive/folders/ABC123`
   - Hoặc: `https://drive.google.com/file/d/XYZ789/view`
3. Paste link thư mục đích vào ô **Link Đích**
4. Click **Bắt đầu Copy** và theo dõi tiến trình

## Lưu ý

- Tài khoản Google cần có quyền truy cập vào cả nguồn và đích
- Khi copy folder, toàn bộ cấu trúc thư mục con sẽ được giữ nguyên
- Có thể huỷ copy bất cứ lúc nào bằng nút **Huỷ**
- Lỗi từng file sẽ được báo nhưng không dừng toàn bộ quá trình
