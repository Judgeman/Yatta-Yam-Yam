/*
 * Hidden page /music: builds jukebox links (…?music=3,7,12) from the ticked songs,
 * in the order they were ticked, and makes sure only one song plays at a time.
 * The ticked songs can also be moved into an album at once ("Move the ticked songs
 * to"), "Tick all" ticks the songs of one album, and "Upload here" picks the album in
 * the upload form. The jukebox that such a link opens is js/jukebox.js.
 */
(function () {
    'use strict';

    var PARAM = 'music';

    var box = document.getElementById('mu-generator');
    if (!box) return;
    var max = parseInt(box.getAttribute('data-max'), 10) || 50;
    var checkboxes = Array.prototype.slice.call(document.querySelectorAll('.mu-pick'));
    var pickedList = document.getElementById('mu-picked');
    var emptyNote = document.getElementById('mu-empty');
    var tooMany = document.getElementById('mu-too-many');
    var count = document.getElementById('mu-count');
    var target = document.getElementById('mu-target');
    var otherWrap = document.getElementById('mu-other-wrap');
    var other = document.getElementById('mu-other');
    var output = document.getElementById('mu-link');
    var copyButton = document.getElementById('mu-copy');
    var openLink = document.getElementById('mu-open');
    var moveIds = document.getElementById('mu-move-ids');
    var moveButton = document.getElementById('mu-move-button');
    var uploadAlbum = document.getElementById('mu-album');

    var picked = []; // song ids in playing order

    function songTitle(id) {
        var box = document.getElementById('pick-' + id);
        return box ? box.getAttribute('data-title') : '#' + id;
    }

    // ── The page the link opens ──────────────────────────────────────────────

    // A path of this app ("/orders/12?x=1#top"); also takes a pasted link of the app.
    // Returns null if it is not one.
    function targetPath() {
        if (target.value) return target.value;
        var value = other.value.trim();
        if (!value) return null;
        try {
            var url = new URL(value, window.location.origin);
            if (url.origin !== window.location.origin) return null;
            return url.pathname + url.search + url.hash;
        } catch (e) {
            return null;
        }
    }

    function buildLink(path, ids) {
        var hash = '';
        var hashAt = path.indexOf('#');
        if (hashAt >= 0) {
            hash = path.substring(hashAt);
            path = path.substring(0, hashAt);
        }
        var query = '';
        var queryAt = path.indexOf('?');
        if (queryAt >= 0) {
            // Keep the page's own parameters (?location=…, ?theme=…); an old music=… is replaced
            query = path.substring(queryAt + 1).split('&').filter(function (part) {
                return part && part.split('=')[0] !== PARAM;
            }).join('&');
            path = path.substring(0, queryAt);
        }
        // Commas stay readable; URLSearchParams would write %2C
        var music = PARAM + '=' + ids.join(',');
        return window.location.origin + path + '?' + (query ? query + '&' : '') + music + hash;
    }

    // ── Showing the playlist and the link ────────────────────────────────────

    function iconButton(icon, label, onClick, disabled) {
        var button = document.createElement('button');
        button.type = 'button';
        button.className = 'btn btn-outline-secondary btn-sm';
        button.title = label;
        button.setAttribute('aria-label', label);
        button.disabled = !!disabled;
        var i = document.createElement('i');
        i.className = 'bi ' + icon;
        button.appendChild(i);
        button.addEventListener('click', onClick);
        return button;
    }

    function move(index, by) {
        var to = index + by;
        if (to < 0 || to >= picked.length) return;
        var id = picked[index];
        picked[index] = picked[to];
        picked[to] = id;
        render();
    }

    function unpick(id) {
        picked = picked.filter(function (p) { return p !== id; });
        var box = document.getElementById('pick-' + id);
        if (box) box.checked = false;
        render();
    }

    function render() {
        pickedList.textContent = '';
        picked.forEach(function (id, index) {
            var li = document.createElement('li');
            var number = document.createElement('span');
            number.className = 'text-muted';
            number.textContent = (index + 1) + '.';
            var title = document.createElement('span');
            title.className = 'mu-pick-title';
            title.textContent = songTitle(id);
            title.title = songTitle(id);
            li.appendChild(number);
            li.appendChild(title);
            li.appendChild(iconButton('bi-arrow-up', 'Play earlier', function () { move(index, -1); }, index === 0));
            li.appendChild(iconButton('bi-arrow-down', 'Play later', function () { move(index, 1); },
                index === picked.length - 1));
            li.appendChild(iconButton('bi-x-lg', 'Remove', function () { unpick(id); }));
            pickedList.appendChild(li);
        });

        checkboxes.forEach(function (box) {
            var row = box.closest('.mu-song');
            if (row) row.classList.toggle('is-picked', box.checked);
        });
        count.textContent = '(' + picked.length + ')';
        if (moveButton) {
            moveIds.value = picked.join(',');
            moveButton.disabled = picked.length === 0;
        }
        emptyNote.classList.toggle('d-none', picked.length > 0);
        tooMany.classList.toggle('d-none', picked.length <= max);

        var path = targetPath();
        otherWrap.classList.toggle('d-none', !!target.value);
        other.classList.toggle('is-invalid', !target.value && other.value.trim() !== '' && path === null);

        var link = picked.length && path ? buildLink(path, picked.slice(0, max)) : '';
        output.value = link;
        copyButton.disabled = !link;
        if (link) {
            openLink.href = link;
            openLink.classList.remove('disabled');
            openLink.removeAttribute('aria-disabled');
        } else {
            openLink.removeAttribute('href');
            openLink.classList.add('disabled');
            openLink.setAttribute('aria-disabled', 'true');
        }
    }

    // ── Copying ──────────────────────────────────────────────────────────────

    function copied(ok) {
        var label = copyButton.querySelector('span');
        var icon = copyButton.querySelector('i');
        label.textContent = ok ? 'Copied' : 'Select and copy';
        icon.className = 'bi ' + (ok ? 'bi-clipboard-check' : 'bi-clipboard');
        window.setTimeout(function () {
            label.textContent = 'Copy';
            icon.className = 'bi bi-clipboard';
        }, 1800);
    }

    // The clipboard API needs HTTPS; on plain HTTP the selected text field is copied instead
    function copyLink() {
        var text = output.value;
        if (!text) return;
        if (navigator.clipboard && navigator.clipboard.writeText && window.isSecureContext) {
            navigator.clipboard.writeText(text).then(function () { copied(true); }, fallbackCopy);
        } else {
            fallbackCopy();
        }
    }

    function fallbackCopy() {
        output.focus();
        output.select();
        var ok = false;
        try {
            ok = document.execCommand('copy');
        } catch (e) { /* the text stays selected for Ctrl+C */ }
        copied(ok);
    }

    // ── Wiring ───────────────────────────────────────────────────────────────

    checkboxes.forEach(function (box) {
        box.checked = false; // the browser may restore ticks after "back"; the order would be lost
        box.addEventListener('change', function () {
            var id = box.getAttribute('data-id');
            picked = picked.filter(function (p) { return p !== id; });
            if (box.checked) picked.push(id);
            render();
        });
    });

    document.getElementById('mu-all').addEventListener('click', function () {
        checkboxes.forEach(function (box) {
            var id = box.getAttribute('data-id');
            if (picked.indexOf(id) < 0) picked.push(id);
            box.checked = true;
        });
        render();
    });

    // "Tick all" of one album (or of "Unsorted"): adds its songs that aren't ticked yet
    document.querySelectorAll('.mu-tick-shelf').forEach(function (button) {
        button.addEventListener('click', function () {
            var shelf = document.getElementById(button.getAttribute('data-shelf'));
            if (!shelf) return;
            shelf.querySelectorAll('.mu-pick').forEach(function (box) {
                var id = box.getAttribute('data-id');
                if (picked.indexOf(id) < 0) picked.push(id);
                box.checked = true;
            });
            render();
        });
    });

    // "Upload here": pick the album in the upload form and go there, without reloading
    // (the link itself, /music?album=3#upload, does the same without JavaScript)
    document.querySelectorAll('.mu-upload-here').forEach(function (link) {
        link.addEventListener('click', function (event) {
            if (!uploadAlbum) return;
            event.preventDefault();
            uploadAlbum.value = link.getAttribute('data-album') || '';
            var upload = document.getElementById('upload');
            var calm = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
            upload.scrollIntoView({behavior: calm ? 'auto' : 'smooth', block: 'start'});
            var files = document.getElementById('mu-files');
            if (files) files.focus({preventScroll: true});
        });
    });

    document.getElementById('mu-none').addEventListener('click', function () {
        picked = [];
        checkboxes.forEach(function (box) { box.checked = false; });
        render();
    });

    target.addEventListener('change', function () {
        render();
        if (!target.value) other.focus();
    });
    other.addEventListener('input', render);
    copyButton.addEventListener('click', copyLink);
    output.addEventListener('focus', function () { output.select(); });

    // Only one song at a time: starting one pauses the others (the jukebox pauses itself)
    document.addEventListener('play', function (event) {
        document.querySelectorAll('audio').forEach(function (audio) {
            if (audio !== event.target) audio.pause();
        });
    }, true);

    render();
})();
