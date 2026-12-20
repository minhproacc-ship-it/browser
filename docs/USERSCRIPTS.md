# Nova Browser — Userscripts

Nova Browser hỗ trợ **userscript** kiểu Tampermonkey/Greasemonkey. WebView của Android không chạy được extension Chrome thật, nên đây là phương án mở rộng phổ biến nhất cho trình duyệt dựa trên WebView.

## Cài đặt

1. Mở menu (⋮) → **Tiện ích**
2. Bấm nút 📁 trên thanh tiêu đề → chọn tệp `.js`

## Định dạng tệp

Tệp userscript phải bắt đầu bằng header:

```js
// ==UserScript==
// @name         Ví dụ của tôi
// @namespace    https://example.com/
// @version      1.0
// @description  Mô tả ngắn
// @author       you
// @match        *://example.com/*
// @include      *.vn
// @exclude      *://mail.example.com/*
// @run-at       document-start
// @grant        GM_addStyle
// ==/UserScript==

// Mã JavaScript của bạn
GM_addStyle('body { background: #000 !important; }');
```

### Các thẻ được hỗ trợ

| Thẻ | Ý nghĩa |
|---|---|
| `@name` | *(bắt buộc)* tên tiện ích |
| `@version`, `@@description`, `@author` | thông tin hiển thị |
| `@match` | khớp URL kiểu Tampermonkey: `scheme://host/path` — `*` scheme, host `*.<domain>` |
| `@include` | glob khớp cả URL (`*` = mọi ký tự) |
| `@exclude` | loại trừ URL, ưu tiên cao nhất |
| `@run-at` | `document-start` (inject sớm) hoặc `document-end` / `document-idle` (sau khi trang tải xong) |
| `@grant` | Nova cung cấp `GM_addStyle` và shim `GM.getValue/GM.setValue` (no-op) |

### Lưu ý kỹ thuật

- Script chỉ chạy ở **khung chính** của trang (không inject vào iframe).
- Mỗi script được bọc `try/catch` riêng — lỗi của script này không ảnh hưởng script khác.
- `unsafeWindow` = `window`.
- Bật/tắt cần **tải lại trang** để áp dụng.
- Giới hạn kích thước tệp: 2 MB.

## Ví dụ đầy đủ: ẩn thanh thông báo

```js
// ==UserScript==
// @name         Hide annoying bars
// @version      1.1
// @description  Ẩn các thanh thông báo dính dưới
// @match        *://*/*
// @run-at       document-end
// @grant        GM_addStyle
// ==/UserScript==
GM_addStyle('.app-banner, .sticky-promo, #newsletter_popup { display: none !important; }');
```
