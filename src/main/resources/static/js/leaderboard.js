/*
 * Hidden leaderboard (/leaderboard): small helpers around the GET form, which works
 * without them too.
 *   - The address bar gets the tidy link to exactly this view (body[data-lb-query]),
 *     so copying it from there shares the same view as "Copy link".
 *   - "Copy link" copies that link; where the browser won't (plain HTTP, old
 *     browsers), a field with the link appears to copy by hand.
 *   - Restaurants and dishes: search field, "All …" to clear, the button names the pick.
 *   - Picking a dish while ranked by money switches the ranking to dishes once
 *     (the server does the same when no ranking is given).
 */
(function () {
    'use strict';

    var query = document.body.getAttribute('data-lb-query');
    if (query && window.history && history.replaceState) {
        var tidy = location.pathname + '?' + query;
        if (location.pathname + location.search !== tidy) {
            history.replaceState(history.state, '', tidy + location.hash);
        }
    }

    // ── Copy link ─────────────────────────────────────────────────────────────
    var copyBtn = document.querySelector('[data-lb-copy]');
    var copyField = document.querySelector('[data-lb-copy-field]');
    if (copyBtn) {
        var label = copyBtn.querySelector('[data-lb-copy-label]');
        var resetTimer = null;
        copyBtn.addEventListener('click', function () {
            var url = copyBtn.getAttribute('data-lb-url');
            copy(url).then(function () {
                label.textContent = 'Copied!';
                copyBtn.classList.add('btn-success');
                copyBtn.classList.remove('btn-outline-secondary');
                clearTimeout(resetTimer);
                resetTimer = setTimeout(function () {
                    label.textContent = 'Copy link';
                    copyBtn.classList.remove('btn-success');
                    copyBtn.classList.add('btn-outline-secondary');
                }, 2000);
            }, function () {
                if (copyField) {
                    copyField.hidden = false;
                    copyField.focus();
                    copyField.select();
                }
            });
        });
    }

    function copy(text) {
        if (navigator.clipboard && window.isSecureContext) {
            return navigator.clipboard.writeText(text);
        }
        return new Promise(function (resolve, reject) {
            var area = document.createElement('textarea');
            area.value = text;
            area.setAttribute('readonly', '');
            area.style.position = 'fixed';
            area.style.opacity = '0';
            document.body.appendChild(area);
            area.select();
            var ok = false;
            try { ok = document.execCommand('copy'); } catch (e) { ok = false; }
            document.body.removeChild(area);
            if (ok) resolve(); else reject();
        });
    }

    // ── Restaurants and dishes ───────────────────────────────────────────────
    var sortSelect = document.getElementById('lb-sort');
    var sortTouched = false;
    if (sortSelect) sortSelect.addEventListener('change', function () { sortTouched = true; });

    document.querySelectorAll('[data-lb-pick]').forEach(function (pick) {
        var summary = pick.querySelector('[data-lb-pick-summary]');
        var search = pick.querySelector('[data-lb-pick-search]');
        var nothing = pick.querySelector('[data-lb-pick-nothing]');
        var clear = pick.querySelector('[data-lb-pick-clear]');
        var items = Array.prototype.slice.call(pick.querySelectorAll('[data-lb-pick-item]'));
        var boxes = items.map(function (item) { return item.querySelector('input[type=checkbox]'); });
        var isDishes = pick.hasAttribute('data-lb-dishes');

        function update() {
            var picked = items.filter(function (item, i) { return boxes[i].checked; });
            if (picked.length === 0) {
                summary.textContent = pick.getAttribute('data-lb-all');
            } else if (picked.length === 1) {
                var only = picked[0];
                summary.textContent = only.getAttribute('data-lb-label')
                    || only.querySelector('.lb-pick-name').textContent.trim();
            } else {
                summary.textContent = picked.length + ' ' + pick.getAttribute('data-lb-many');
            }
            if (isDishes && picked.length > 0 && sortSelect && !sortTouched && sortSelect.value === 'spent') {
                sortSelect.value = 'dishes';
            }
        }

        boxes.forEach(function (box) { box.addEventListener('change', update); });

        if (search) {
            search.addEventListener('input', function () {
                var term = search.value.trim().toLowerCase();
                var shown = 0;
                items.forEach(function (item) {
                    // Broilers and fries stay visible; the search is for the dishes below
                    if (item.classList.contains('lb-pick-group')) return;
                    var match = !term || (item.getAttribute('data-lb-name') || '').indexOf(term) !== -1;
                    item.hidden = !match;
                    if (match) shown++;
                });
                if (nothing) nothing.hidden = shown > 0 || !term;
            });
            // Enter in the search field filters, it doesn't send the form
            search.addEventListener('keydown', function (e) {
                if (e.key === 'Enter') e.preventDefault();
            });
        }

        if (clear) {
            clear.addEventListener('click', function () {
                boxes.forEach(function (box) { box.checked = false; });
                update();
            });
        }

        // The search field gets the focus when the dropdown opens
        pick.addEventListener('shown.bs.dropdown', function () {
            if (search) search.focus();
        });
    });
})();
