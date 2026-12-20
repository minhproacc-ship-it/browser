// ==UserScript==
// @name         Dark Mode+
// @namespace    nova.builtin
// @version      1.0
// @description  Ép giao diện tối cho mọi trang web chưa có dark mode riêng
// @match        *://*/*
// @run-at       document-start
// @grant        GM_addStyle
// ==/UserScript==
GM_addStyle('html{filter:invert(1) hue-rotate(180deg) !important}img,video,picture,canvas,svg,iframe,[style*="background-image"]{filter:invert(1) hue-rotate(180deg) !important}');
