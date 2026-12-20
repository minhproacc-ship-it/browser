# Nova Browser

[![Build APK](https://github.com/minhproacc-ship-it/browser/actions/workflows/android-build.yml/badge.svg)](https://github.com/minhproacc-ship-it/browser/actions/workflows/android-build.yml)

**Nova Browser** — trình duyệt Android hiện đại, nhẹ (~5 MB), tông **đen neon**, chặn quảng cáo tích hợp sẵn và hỗ trợ **userscript**.

![Nova Browser](https://img.shields.io/badge/platform-Android-3DDC84?logo=android) ![API](https://img.shields.io/badge/Android-7.0%2B-blue) ![License](https://img.shields.io/badge/license-MIT-green)

## Tính năng

- **Giao diện Material 3** — đen neon mặc định, đổi *chế độ sáng/tối* và *màu nhấn* (6 màu) trong Cài đặt
- **Ad blocker tích hợp sẵn** — chặn theo hostname + pattern, danh sách lọc tải về từ nguồn tùy chỉnh (mặc định [AdAway hosts](https://adaway.org/hosts.txt)), tạm tắt cho từng trang qua biểu tượng khiên
- **Hệ thống userscript** (kiểu Tampermonkey) — cài tiện ích từ tệp `.js` có header `==UserScript==`, hỗ trợ `@match` `@include` `@exclude` `@run-at` và `GM_addStyle`. Xem [docs/USERSCRIPTS.md](docs/USERSCRIPTS.md)
- 4 userscript tích hợp sẵn: *Cookie Banner Blocker*, *Popup Blocker*, *YouTube Ad Shield* và *Dark Mode+* (tắt mặc định — có thể bật trong mục Userscripts)
- **Đa thẻ** với ảnh xem trước thẻ + **thẻ riêng tư** (không lưu lịch sử/cache/cookie)
- Trang chủ tùy biến: ô tìm kiếm + lối tắt từ đánh dấu trang
- Gợi ý địa chỉ từ lịch sử/đánh dấu, tìm trong trang, chia sẻ, tải xuống (DownloadManager)
- Đánh dấu trang, lịch sử duyệt web, xóa dữ liệu duyệt
- Chế độ máy tính (desktop UA) từng thẻ, cỡ chữ 50–200%, bật/tắt JavaScript
- Chặn cookie bên thứ ba, đổi công cụ tìm kiếm (Google/Bing/DuckDuckGo/Cốc Cốc)
- Đa ngôn ngữ: tiếng Việt + tiếng Anh

## Tải APK

**Cách 1 — GitHub Releases:** vào tab [Releases](https://github.com/minhproacc-ship-it/browser/releases) (có sẵn mỗi khi đánh tag `v*`).

**Cách 2 — GitHub Actions:** vào tab [Actions](https://github.com/minhproacc-ship-it/browser/actions) → chạy *Build APK* mới nhất → mục **Artifacts** → tải `NovaBrowser-APKs` (gồm bản `debug` và `release`).

Sau đó trên điện thoại: mở tệp APK → cho phép *Cài đặt ứng dụng không rõ nguồn* → cài đặt.

## Build từ mã nguồn

Yêu cầu: JDK 17+, Android SDK 34 (platform + build-tools), Gradle 8.7.

**Icon launcher** được sinh tự động từ `resources/logo.png` bởi task `generateLauncherIcons` (chạy trước `preBuild` nên bạn không cần làm gì). Muốn đổi icon: thay `resources/logo.png` rồi `gradle generateLauncherIcons`.

```bash
# Mặc định Gradle sẽ tự tìm SDK qua ANDROID_HOME hoặc local.properties
gradle :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
gradle :app:assembleRelease
```

Hoặc mở dự án bằng Android Studio (Hedgehog trở lên). Nếu muốn ký release bằng khóa riêng, đặt các biến môi trường `NOVA_STORE_FILE`, `NOVA_STORE_PASSWORD`, `NOVA_KEY_ALIAS`, `NOVA_KEY_PASSWORD` trước khi build; không có thì APK release được ký bằng debug key (cài được, chỉ là không nên đăng lên store).

## Cấu trúc dự án

```
app/src/main/java/com/nova/browser/
├── MainActivity.kt          # Điều hướng các màn hình, intent link
├── NovaApp.kt               # Khởi tạo AdBlocker + UserscriptEngine
├── Prefs.kt                 # Cấu hình dùng chung
├── DownloadsHelper.kt
├── browser/                 # BrowserFragment, TabsManager, Tabs/Bookmarks/History/Scripts, MenuSheet
├── adblock/AdBlocker.kt     # Chặn request theo hostname/pattern + allowlist
├── userscript/UserscriptEngine.kt  # Parse + match + inject userscript
├── data/                    # BookmarksStore, HistoryStore (JSON)
├── settings/                 # SettingsActivity (PreferenceFragment)
└── util/
```

## Hạn chế cần biết

- WebView của Android **không chạy được extension Chrome thật**. Hệ thống userscript là phương án thay thế phổ biến nhất — hỗ trợ tốt các script đơn giản dùng `GM_addStyle`, tránh các script phụ thuộc API GM phức tạp (`GM_xmlhttpRequest`...).
- Thẻ riêng tư: WebView dùng chung tiến trình cookie với app; khi có thẻ riêng tư đang mở, Nova tạm ngừng ghi cookie mới cho toàn app để giảm rò rỉ.
- Chặn quảng cáo theo hostname chặn ở tầng mạng (không tải resource) — không lọc "cosmetic" (ẩn phần tử) trừ khi bật userscript tương ứng.

## Giấy phép

MIT — xem [LICENSE](LICENSE).
