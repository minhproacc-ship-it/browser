# Nova Browser for Windows

![Platform](https://img.shields.io/badge/platform-Windows%2064--bit-0078D6?logo=windows) ![License](https://img.shields.io/badge/license-MIT-green)

**Nova Browser cho máy tính** — phiên bản Windows của [Nova Browser](../README.md) (Android). Trình duyệt nhanh, nhẹ, tông **đen neon**, **chặn quảng cáo** tích hợp sẵn và hỗ trợ **userscript**.

> Nhánh `windows` chứa toàn bộ mã nguồn bản Windows. Bản Android nằm ở nhánh `main`.

## Tính năng

- **Giao diện đen neon** Material-style, đổi **màu nhấn** (6 màu) trong Cài đặt, tiếng Việt + tiếng Anh
- **Chặn quảng cáo & theo dõi** — lọc theo hostname (danh sách trong `blocklist.txt`), tạm tắt cho từng trang qua biểu tượng khiên, đếm số lần chặn
- **Đa thẻ** + **cửa sổ riêng tư** (partition riêng — không lưu lịch sử/cache/cookie)
- Đánh dấu trang, lịch sử duyệt web (lưu cục bộ trong trình duyệt)
- **Userscript** (kiểu Tampermonkey) — cài từ tệp `.js` có header `==UserScript==`
- Ô tìm kiếm + gợi ý địa chỉ, đổi công cụ tìm kiếm (Google/Bing/DuckDuckGo/Cốc Cốc)
- Tải xuống có tiến độ: tạm dừng / tiếp tục / hủy, mở thư mục chứa tệp
- Tìm trong trang (`Ctrl+F`), phóng to/thu nhỏ, toàn màn hình
- Xoá dữ liệu duyệt web trong 1 cú nhấp

## Phím tắt

| Phím | Chức năng |
| --- | --- |
| `Ctrl+T` / `Ctrl+W` | Thẻ mới / đóng thẻ |
| `Ctrl+Shift+N` | Cửa sổ riêng tư |
| `Ctrl+L` | Focus thanh địa chỉ |
| `Ctrl+D` | Đánh dấu trang |
| `Ctrl+H` / `Ctrl+J` | Lịch sử / Tải xuống |
| `Ctrl+F` | Tìm trong trang |
| `Ctrl+R` | Làm mới |
| `Alt+←` / `Alt+→` | Lùi / tới |
| `Ctrl+0` / `Ctrl+=` / `Ctrl+-` | Cỡ chữ mặc định / phóng to / thu nhỏ |
| `F12` | Công cụ phát triển |
| `Ctrl+Alt+S` | Cài đặt |

## Tải EXE

**Cách 1 — GitHub Actions:** tab [Actions](https://github.com/minhproacc-ship-it/browser/actions/workflows/windows-build.yml) → chạy *Build Windows EXE* mới nhất → mục **Artifacts** → tải `NovaBrowser-Windows-x64` (gồm `NovaBrowser-Setup-x.y.z.exe` — bản cài, và `NovaBrowser-Portable-x.y.z.exe` — bản portable chạy ngay không cần cài).

**Cách 2 — Releases:** khi đẩy tag `win-v*` (vd `win-v1.0.0`), CI tự tạo [Release](https://github.com/minhproacc-ship-it/browser/releases) đính kèm cả 2 file EXE.

**Cách 3 — Build tay:** xem bên dưới (chỉ mất ~5 phút).

## Build từ mã nguồn

Yêu cầu: [Node.js 20+](https://nodejs.org), [Python 3](https://python.org) (có `pip`), Windows/Linux/macOS đều build được bản portable kiểm thử — riêng NSIS chỉ build trên Windows.

```bash
cd desktop/nova-browser

npm install          # tải Electron + electron-builder

npm run icon         # tạo assets/icon.png + icon.ico từ resources/logo.png
                      # (cần: pip install pillow; bỏ qua nếu không cần icon)

npm start            # chạy thử trong môi trường phát triển

npm run dist         # đóng gói EXE (Setup + Portable) vào thư mục dist/
```

Sau khi build xong, file nằm trong `desktop/nova-browser/dist/`:

- `NovaBrowser-Setup-1.0.0.exe` — bản cài (NSIS): cho phép chọn thư mục, tạo shortcut Desktop + Start Menu
- `NovaBrowser-Portable-1.0.0.exe` — bản portable 1 file, chạy ngay không cần cài đặt

## Cấu trúc thư mục

```
desktop/nova-browser/
├── main.js          # Tiến trình chính: cửa sổ, menu, chặn quảng cáo, tải xuống
├── preload.js       # Cầu nối an toàn (contextBridge) giữa UI và main
├── index.html       # Khung giao diện
├── renderer.js      # Logic UI: thẻ, địa chỉ, bookmark, lịch sử, cài đặt...
├── style.css        # Giao diện đen neon
├── blocklist.txt    # Danh sách hostname quảng cáo/tracking bị chặn
├── assets/          # icon.png + icon.ico (sinh từ resources/logo.png)
└── tools/
    └── make-icon.py # Script tạo icon (chạy bằng `npm run icon`)
```

## Tùy biến chặn quảng cáo

Mở `blocklist.txt` — mỗi dòng 1 hostname (hỗ trợ cả định dạng hosts file `0.0.0.0 domain`). Subdomain được chặn tự động (chặn `doubleclick.net` sẽ chặn cả `ads.doubleclick.net`). Dòng bắt đầu bằng `#` là ghi chú.

## Đóng góp & giấy phép

Mã nguồn mở theo giấy phép [MIT](../LICENSE). Báo lỗi hoặc đề xuất tính năng qua tab [Issues](https://github.com/minhproacc-ship-it/browser/issues).
