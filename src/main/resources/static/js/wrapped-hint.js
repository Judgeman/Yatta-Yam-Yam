/*
 * During the Wrapped season only (by default 15 December to 31 January, adjustable
 * on /wrapped/setup): places the small hint for the year-end review (/wrapped) at
 * the bottom right of the page. The markup is a <template
 * id="yy-wrapped-hint"> from fragments/theme.html, which only renders it then, for
 * logged-in users. The × shrinks the hint to the gift icon; that is remembered per
 * browser and data-key: the year, plus "-so-far" in December, so a hint shrunk in
 * December shows again in January with the final figures.
 */
(function () {
    'use strict';

    var STORAGE_KEY = 'yy-wrapped-hint-min';

    function readMinimised() {
        try {
            return window.localStorage.getItem(STORAGE_KEY);
        } catch (e) {
            return null;
        }
    }

    function writeMinimised(key) {
        try {
            window.localStorage.setItem(STORAGE_KEY, key);
        } catch (e) { /* only for this page then */ }
    }

    function init() {
        var template = document.getElementById('yy-wrapped-hint');
        if (!template || !template.content || !document.body) return;
        var hint = template.content.firstElementChild.cloneNode(true);
        var key = hint.getAttribute('data-key');
        if (readMinimised() === key) hint.classList.add('is-min');

        hint.querySelector('.wrapped-hint-min').addEventListener('click', function () {
            hint.classList.add('is-min');
            writeMinimised(key);
            hint.querySelector('.wrapped-hint-link').focus();
        });
        document.body.appendChild(hint);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();
