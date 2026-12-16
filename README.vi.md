🌐 [English](README.md) | **Tiếng Việt**

# Dual Subtitle TV

Ứng dụng **Android TV / Google TV** (`.apk`) giúp học ngoại ngữ với phụ đề song ngữ YouTube ngay trên Smart TV (TCL, Sony, Xiaomi, Chromecast with Google TV, Nvidia Shield).

## Tính năng nổi bật

- **Phụ đề song ngữ chuẩn màn hình lớn (10-foot UI)**: Hiển thị rõ nét từ ghế sofa, đồng bộ chính xác theo timeline video YouTube.
- **Tải phụ đề trực tiếp từ Wi-Fi nhà bạn**: TV tự gọi YouTube bằng IP mạng gia đình, không bị chặn IP datacenter.
- **Dịch trước 0ms & Lưu Cache**: Tự động dịch trước toàn bộ video chạy ngầm (kể cả khi đang pause), có vòng tròn `%` tiến độ và lưu cache 20 video gần nhất.
- **Động cơ dịch linh hoạt**:
  - **Microsoft Translate (Natural)** — Mặc định miễn phí, không cần API key.
  - **Google Translate** — Lựa chọn miễn phí dự phòng.
  - **Private Cloud AI (Claude / Gemini)** — Nhập mật khẩu để dùng AI dịch mượt theo ngữ cảnh, tự động lùi về Microsoft Translate nếu mất kết nối.
- **Phiên âm IPA & Karaoke Highlight**: Hiển thị phiên âm IPA chuẩn trên từng từ tiếng Anh và tự động bôi sáng từng từ theo lời nhân vật nói.
- **Điều khiển & dán link YouTube bằng iPhone (QR LAN Remote)**: Quét mã QR trên màn hình TV (`http://<TV-IP>:8765`, cùng mạng Wi-Fi) để dán link YouTube và chỉnh cài đặt ngay trên điện thoại.
- **Phím tắt Remote TV**:
  - `OK` — Phát / Tạm dừng
  - `←` / `→` — Lùi / Tiến từng câu thoại
  - `↑` — Nghe lại câu hiện tại
  - `↓` — Làm mờ / Hiện bản dịch
  - `Back` / `Menu` — Mở / Đóng màn hình chính & mã QR

## Cách cài đặt lên Smart TV TCL

1. Tải file `dual-subtitle-tv-v1.0.0.apk` từ trang [Releases](https://github.com/cuongcody/dual-subtitle-tv/releases).
2. **Cách 1 (Dùng app Downloader trên TV)**: Vào Google Play trên TV tải **Downloader by AFTVnews** → Bật cho phép *Cài đặt ứng dụng không rõ nguồn gốc* cho Downloader → nhập link tải file `.apk` để cài.
3. **Cách 2 (Send Files to TV)**: Tải file `.apk` về điện thoại/máy tính, gửi sang TV bằng app **Send Files to TV** rồi mở lên cài đặt.
