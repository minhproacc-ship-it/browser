// ==UserScript==
// @name         Cookie Banner Blocker
// @namespace    nova.builtin
// @version      1.0
// @description  Ẩn banner đồng ý cookie (consent) thường gặp
// @match        *://*/*
// @run-at       document-start
// @grant        GM_addStyle
// ==/UserScript==
GM_addStyle('#onetrust-consent-sdk,.fc-consent-root,#cookie-law-info-bar,#cookieBanner,#cookie-banner,.cookie-consent,#cookiescript_injected,#CybotCookiebotDialog,.cmp-root,#axeptio_root,#tcf-container,#cmpwrapper,#cookieDisclaimer,#cookie-notice,#cookieNotice,#cookieInfo,#cookie-bar,.cookie-banner,.cookie-banner-container,#cookieDisclaimer,#cookies-notification{display:none !important}html,body{overflow:auto !important}');
