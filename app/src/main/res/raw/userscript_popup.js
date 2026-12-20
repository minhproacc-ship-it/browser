// ==UserScript==
// @name         Popup Blocker
// @namespace    nova.builtin
// @version      1.0
// @description  Chặn window.open tự động (popup quảng cáo)
// @match        *://*/*
// @run-at       document-start
// ==/UserScript==
try {
    window.open = function () { return null; };
} catch (e) { }
