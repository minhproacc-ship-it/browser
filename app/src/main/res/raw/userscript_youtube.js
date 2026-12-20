// ==UserScript==
// @name         YouTube Ad Shield
// @namespace    nova.builtin
// @version      1.0
// @description  Tự bỏ qua và ẩn quảng cáo trên YouTube (thử nghiệm)
// @match        *://*.youtube.com/*
// @match        *://*.youtube-nocookie.com/*
// @run-at       document-end
// ==/UserScript==
(function () {
    var t = setInterval(function () {
        try {
            var s = document.querySelector('.ytp-ad-skip-button-modern, .ytp-ad-skip-button, .ytp-skip-ad-button');
            if (s) { s.click(); }
            var hide = document.querySelectorAll('.ytp-ad-overlay-slot, .video-ads, #masthead-ad, #player-ads');
            for (var i = 0; i < hide.length; i++) { hide[i].style.display = 'none'; }
        } catch (e) { }
    }, 500);
})();
