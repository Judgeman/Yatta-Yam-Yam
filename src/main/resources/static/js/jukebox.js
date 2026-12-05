/*
 * Jukebox: a link with ?music=3,7,12 (built on the hidden page /music) pops up a small
 * player at the bottom right of any page with those songs, in that order.
 *
 * - The playlist stays for the rest of the tab (sessionStorage), like a look preview:
 *   moving to another page keeps the jukebox, the song and the position, and a song that
 *   was playing goes on where it was (if the browser allows sound without a click;
 *   otherwise the play button pulses). × closes it, ?music=off does the same.
 * - The parameter is removed from the address bar once stored, so a reload or a copied
 *   URL does not open it again.
 * - Nothing plays by itself when a link is opened: in an office a song should only
 *   start after a click.
 * - A play counts after 30 seconds of listening (or 90% of a shorter song), once per
 *   song start; the count is shown on /music. Seeking ahead does not count as listening.
 * - Songs need the name login: before it (and on /login) the jukebox waits for the
 *   next page.
 * - Easter egg: typing "jukebox" anywhere outside a form field opens the jukebox with the
 *   first song (the oldest) and plays it; every further "jukebox" adds a random song that
 *   isn't in it yet (GET /music/pick). The Symbolics command line has it as JUKEBOX,
 *   through window.yyJukebox.wish() (js/symbolics-apps.js).
 * - Looks like a 1950s jukebox: an arch of bubble lights that run while a song plays,
 *   a record turning behind the glass, title strips with selection codes (A1, A2, …),
 *   chrome buttons, a speaker grille (css/jukebox.css). In the Symbolics mode it is the
 *   terminal program JUKEBOX.EXE with a spectrum analyzer instead (css/symbolics.css).
 */
(function () {
    'use strict';

    var PARAM = 'music';
    var STATE_KEY = 'yy-jukebox';          // sessionStorage: playlist and position in this tab
    var VOLUME_KEY = 'yy-jukebox-volume';  // localStorage: volume in this browser
    var COUNT_AFTER_S = 30;
    var SAVE_EVERY_MS = 2000;
    var MAX_SONGS = 50;
    var WORD = 'jukebox';                  // the easter egg's call word

    if (!window.fetch || !window.JSON) return;

    var base = appBase();
    var fromLink = false;
    var state = stateFromUrl();
    if (state === undefined) state = readState();
    var player = null;    // the jukebox on this page, once it is built (see build)
    var loading = false;  // the songs of a stored playlist are on their way
    var wishing = false;  // an easter egg request is on its way

    // ── State ────────────────────────────────────────────────────────────────

    // The app's base path, from this script's own address (…/js/jukebox.js)
    function appBase() {
        var script = document.currentScript;
        var src = script && script.src ? script.src : '';
        var m = /^(?:https?:\/\/[^/]+)?(.*)\/js\/jukebox\.js(?:[?#].*)?$/.exec(src);
        return m ? m[1] : '';
    }

    function parseIds(value) {
        var ids = [];
        String(value || '').split(/[^0-9]+/).forEach(function (part) {
            var id = part ? parseInt(part, 10) : 0;
            if (id > 0 && ids.indexOf(id) < 0 && ids.length < MAX_SONGS) ids.push(id);
        });
        return ids;
    }

    // undefined: no parameter; null: ?music=off (or no ids); else the new state
    function stateFromUrl() {
        var url;
        try {
            url = new URL(window.location.href);
        } catch (e) {
            return undefined;
        }
        if (!url.searchParams.has(PARAM)) return undefined;
        var ids = parseIds(url.searchParams.getAll(PARAM).join(','));
        var fresh = ids.length ? {
            ids: ids, songId: ids[0], time: 0, playing: false, min: false, listened: 0, counted: false
        } : null;
        if (writeState(fresh) && window.history.replaceState) {
            url.searchParams.delete(PARAM);
            window.history.replaceState(window.history.state, '', url.pathname + url.search + url.hash);
        }
        fromLink = !!fresh;
        return fresh;
    }

    function readState() {
        try {
            var value = JSON.parse(window.sessionStorage.getItem(STATE_KEY) || 'null');
            return value && Array.isArray(value.ids) ? value : null;
        } catch (e) {
            return null;
        }
    }

    // Returns false if it could not be stored (private mode, blocked storage)
    function writeState(value) {
        try {
            if (value) {
                window.sessionStorage.setItem(STATE_KEY, JSON.stringify(value));
            } else {
                window.sessionStorage.removeItem(STATE_KEY);
            }
            return true;
        } catch (e) {
            return false;
        }
    }

    function readVolume() {
        try {
            var v = parseFloat(window.localStorage.getItem(VOLUME_KEY));
            return isFinite(v) && v >= 0 && v <= 1 ? v : 0.8;
        } catch (e) {
            return 0.8;
        }
    }

    function writeVolume(v) {
        try {
            window.localStorage.setItem(VOLUME_KEY, String(v));
        } catch (e) { /* only for this page then */ }
    }

    // ── Loading the songs ────────────────────────────────────────────────────

    function getJson(path) {
        return window.fetch(base + path, {
            credentials: 'same-origin',
            cache: 'no-store',
            headers: { Accept: 'application/json' }
        }).then(function (response) {
            if (response.status === 204) return null;
            var type = response.headers.get('Content-Type') || '';
            // Not logged in yet (401, or redirected to /login)
            if (!response.ok || type.indexOf('json') < 0) throw new Error('No songs: ' + response.status);
            return response.json();
        });
    }

    function load() {
        loading = true;
        getJson('/music/playlist?ids=' + state.ids.join(',')).then(function (songs) {
            loading = false;
            if (!Array.isArray(songs) || player) return;
            if (!songs.length) {
                writeState(null); // all songs of the link were deleted
                return;
            }
            build(songs, fromLink ? 'link' : null);
        }).catch(function () {
            // Not logged in yet: try again on the next page (offline or the like: no jukebox here)
            loading = false;
        });
    }

    // ── The easter egg: "jukebox" ────────────────────────────────────────────

    // Opens the jukebox with the first song, or adds a random song it doesn't have yet.
    // Resolves with what happened: { status: 'opened' | 'added' | 'all' | 'full' | 'none'
    // | 'busy' | 'failed', code, song } (for the JUKEBOX command of the Symbolics mode).
    function wish() {
        if (wishing || (loading && !player)) return Promise.resolve({ status: 'busy' });
        var have = player ? player.ids() : [];
        if (have.length >= MAX_SONGS) {
            player.note('The jukebox is full.');
            return Promise.resolve({ status: 'full' });
        }
        wishing = true;
        return getJson('/music/pick?have=' + have.join(',')).then(function (song) {
            wishing = false;
            if (!song) {
                if (!have.length) return { status: 'none' }; // no songs uploaded yet
                if (player) player.note('Every song is in the jukebox already.');
                return { status: 'all' };
            }
            if (player) {
                if (player.ids().indexOf(song.id) >= 0) return { status: 'busy' };
                return { status: 'added', code: player.add(song), song: song };
            }
            if (have.length) return { status: 'busy' }; // closed in the meantime
            // Typing is a deliberate act (unlike opening a link): the first song plays right away
            state = { ids: [song.id], songId: song.id, time: 0, playing: true, min: false, listened: 0, counted: false };
            writeState(state);
            build([song], 'egg');
            return { status: 'opened', code: selectionCode(0), song: song };
        }).catch(function () {
            wishing = false;
            return { status: 'failed' };
        });
    }

    // ── The player ───────────────────────────────────────────────────────────

    var ICONS = {
        play: '<path d="M8 5.5v13a1 1 0 0 0 1.5.86l10.2-6.5a1 1 0 0 0 0-1.72L9.5 4.64A1 1 0 0 0 8 5.5z"/>',
        pause: '<rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/>',
        prev: '<rect x="5" y="6" width="2.5" height="12" rx="1"/><path d="M19 6.9v10.2a.9.9 0 0 1-1.4.74L10 12.74a.9.9 0 0 1 0-1.48l7.6-5.1a.9.9 0 0 1 1.4.74z"/>',
        next: '<rect x="16.5" y="6" width="2.5" height="12" rx="1"/><path d="M5 6.9v10.2a.9.9 0 0 0 1.4.74L14 12.74a.9.9 0 0 0 0-1.48L6.4 6.16A.9.9 0 0 0 5 6.9z"/>',
        volume: '<path d="M3 9.5v5a1 1 0 0 0 1 1h3l4.3 3.6a.6.6 0 0 0 1-.46V5.36a.6.6 0 0 0-1-.46L7 8.5H4a1 1 0 0 0-1 1z"/><path d="M15.5 8.5a5 5 0 0 1 0 7" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
        muted: '<path d="M3 9.5v5a1 1 0 0 0 1 1h3l4.3 3.6a.6.6 0 0 0 1-.46V5.36a.6.6 0 0 0-1-.46L7 8.5H4a1 1 0 0 0-1 1z"/><path d="M16 9.5l5 5m0-5l-5 5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
        min: '<path d="M6 12h12" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/>',
        close: '<path d="M7 7l10 10M17 7L7 17" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/>'
    };

    function icon(name) {
        var span = document.createElement('span');
        span.className = 'yy-jukebox-icon';
        span.setAttribute('aria-hidden', 'true');
        span.innerHTML = '<svg viewBox="0 0 24 24" width="1em" height="1em" fill="currentColor">' + ICONS[name] + '</svg>';
        return span;
    }

    function el(tag, className, text) {
        var node = document.createElement(tag);
        if (className) node.className = className;
        if (text != null) node.textContent = text;
        return node;
    }

    function button(className, label, iconName) {
        var b = el('button', className);
        b.type = 'button';
        b.title = label;
        b.setAttribute('aria-label', label);
        if (iconName) b.appendChild(icon(iconName));
        return b;
    }

    function setIcon(b, name) {
        b.replaceChild(icon(name), b.querySelector('.yy-jukebox-icon'));
    }

    function formatTime(s) {
        if (!isFinite(s) || s < 0) return '–:––';
        s = Math.floor(s);
        var m = Math.floor(s / 60);
        var sec = s % 60;
        return m + ':' + (sec < 10 ? '0' : '') + sec;
    }

    // Selection codes like on a real jukebox: A1 … A9, B1 … B9, …
    function selectionCode(index) {
        return String.fromCharCode(65 + Math.floor(index / 9)) + (index % 9 + 1);
    }

    function formatDate(iso) {
        if (!iso) return '';
        var d = new Date(iso + 'T00:00:00');
        if (isNaN(d.getTime())) return '';
        try {
            return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
        } catch (e) {
            return iso;
        }
    }

    // how: 'link' (just opened by a ?music= link), 'egg' (by typing "jukebox"), or nothing
    function build(songs, how) {
        var audio = new Audio();
        audio.preload = 'metadata';
        audio.volume = readVolume();

        var current = 0;
        for (var i = 0; i < songs.length; i++) {
            if (songs[i].id === state.songId) current = i;
        }
        if (songs[current].id !== state.songId) {
            state.songId = songs[current].id;
            state.time = 0;
            state.listened = 0;
            state.counted = false;
        }
        state.ids = songs.map(function (s) { return s.id; });

        var pendingSeek = 0;    // position to go on from once the song's length is known
        var wantsToPlay = false;
        var lastTime = null;
        var lastSave = 0;
        var leaving = false;
        var seeking = false;
        var errorsInRow = 0;

        // ── Markup ──

        var root = el('div', 'yy-jukebox');
        root.setAttribute('role', 'region');
        root.setAttribute('aria-label', 'Jukebox');
        if (songs.length === 1) root.classList.add('is-single');

        // Made smaller: a pill with a small record (dancing bars in the Symbolics mode) and the title
        var pill = button('yy-jukebox-pill', 'Open the jukebox');
        var miniRecord = el('span', 'yy-jukebox-mini-record');
        miniRecord.setAttribute('aria-hidden', 'true');
        var eq = el('span', 'yy-jukebox-eq');
        eq.setAttribute('aria-hidden', 'true');
        eq.appendChild(el('i'));
        eq.appendChild(el('i'));
        eq.appendChild(el('i'));
        var pillTitle = el('span', 'yy-jukebox-pill-title');
        pill.appendChild(miniRecord);
        pill.appendChild(eq);
        pill.appendChild(pillTitle);

        var panel = el('div', 'yy-jukebox-panel');

        // The sign at the top ("JUKEBOX.EXE" title bar in the Symbolics mode) and two knobs
        var head = el('div', 'yy-jukebox-head');
        var label = el('span', 'yy-jukebox-label');
        label.appendChild(el('span', 'yy-jukebox-label-text', 'Jukebox'));
        var minButton = button('yy-jukebox-btn yy-jukebox-knob yy-jukebox-knob-min', 'Make smaller', 'min');
        var closeButton = button('yy-jukebox-btn yy-jukebox-knob yy-jukebox-knob-close', 'Close the jukebox', 'close');
        head.appendChild(minButton);
        head.appendChild(label);
        head.appendChild(closeButton);

        // The glass dome: a record that turns while a song plays, with its tone arm; in the
        // Symbolics mode a spectrum analyzer instead (both only for the eye)
        var dome = el('div', 'yy-jukebox-dome');
        dome.setAttribute('aria-hidden', 'true');
        var record = el('span', 'yy-jukebox-record');
        record.appendChild(el('span', 'yy-jukebox-record-label'));
        dome.appendChild(record);
        dome.appendChild(el('span', 'yy-jukebox-tonearm'));
        var bars = el('span', 'yy-jukebox-bars');
        for (var b = 0; b < 16; b++) bars.appendChild(el('i'));
        dome.appendChild(bars);

        // The title strip of the song playing, with its selection code (A1, A2, …)
        var card = el('div', 'yy-jukebox-card');
        var codeEl = el('span', 'yy-jukebox-code');
        codeEl.setAttribute('aria-hidden', 'true');
        var titleEl = el('div', 'yy-jukebox-title');
        var subEl = el('div', 'yy-jukebox-sub');
        card.appendChild(codeEl);
        card.appendChild(titleEl);
        card.appendChild(subEl);

        var seek = el('input', 'yy-jukebox-seek');
        seek.type = 'range';
        seek.min = '0';
        seek.max = '1000';
        seek.step = '1';
        seek.value = '0';
        seek.setAttribute('aria-label', 'Position in the song');

        var times = el('div', 'yy-jukebox-times');
        var timeNow = el('span', null, '0:00');
        var timeAll = el('span', null, '–:––');
        times.appendChild(timeNow);
        times.appendChild(timeAll);

        var controls = el('div', 'yy-jukebox-controls');
        var prevButton = button('yy-jukebox-btn', 'Previous song', 'prev');
        var playButton = button('yy-jukebox-btn yy-jukebox-play', 'Play', 'play');
        var nextButton = button('yy-jukebox-btn', 'Next song', 'next');
        controls.appendChild(prevButton);
        controls.appendChild(playButton);
        controls.appendChild(nextButton);

        var list = el('ol', 'yy-jukebox-list');
        var rows = songs.map(makeRow);

        function makeRow(song, index) {
            var li = el('li');
            var row = el('button', 'yy-jukebox-track');
            row.type = 'button';
            row.appendChild(el('span', 'yy-jukebox-track-no', selectionCode(index)));
            row.appendChild(el('span', 'yy-jukebox-track-title', song.title));
            row.title = song.title;
            row.addEventListener('click', function () {
                if (index === current) {
                    toggle();
                } else {
                    select(index, true);
                }
            });
            li.appendChild(row);
            list.appendChild(li);
            return row;
        }

        // At the bottom: the speaker grille, with the volume on a small plate
        var grille = el('div', 'yy-jukebox-grille');
        var plate = el('div', 'yy-jukebox-plate');
        var muteButton = button('yy-jukebox-btn yy-jukebox-btn-sm yy-jukebox-mute', 'Mute', 'volume');
        var volume = el('input', 'yy-jukebox-volume');
        volume.type = 'range';
        volume.min = '0';
        volume.max = '1';
        volume.step = '0.05';
        volume.value = String(audio.volume);
        volume.setAttribute('aria-label', 'Volume');
        plate.appendChild(muteButton);
        plate.appendChild(volume);
        grille.appendChild(plate);

        panel.appendChild(head);
        panel.appendChild(dome);
        panel.appendChild(card);
        panel.appendChild(seek);
        panel.appendChild(times);
        panel.appendChild(controls);
        if (songs.length > 1) panel.appendChild(list);
        panel.appendChild(grille);
        root.appendChild(pill);
        root.appendChild(panel);

        // ── Showing ──

        function renderSong() {
            var song = songs[current];
            titleEl.textContent = song.title;
            titleEl.title = song.title;
            codeEl.textContent = selectionCode(current);
            pillTitle.textContent = song.title;
            var date = formatDate(song.date);
            subEl.textContent = (songs.length > 1 ? 'Song ' + (current + 1) + ' of ' + songs.length : 'Song')
                + (date ? ' · ' + date : '');
            rows.forEach(function (row, index) {
                row.classList.toggle('is-current', index === current);
                if (index === current) {
                    row.setAttribute('aria-current', 'true');
                } else {
                    row.removeAttribute('aria-current');
                }
            });
            prevButton.disabled = songs.length < 2;
            nextButton.disabled = songs.length < 2;
            if ('mediaSession' in navigator && window.MediaMetadata) {
                try {
                    navigator.mediaSession.metadata = new window.MediaMetadata({
                        title: song.title, artist: 'Yatta-Yam-Yam Jukebox'
                    });
                } catch (e) { /* not supported */ }
            }
        }

        function renderTime() {
            var d = audio.duration;
            var t = pendingSeek || audio.currentTime;
            timeNow.textContent = formatTime(t);
            timeAll.textContent = formatTime(d);
            if (!seeking) seek.value = isFinite(d) && d > 0 ? String(Math.round(t / d * 1000)) : '0';
            seek.setAttribute('aria-valuetext', formatTime(t) + ' of ' + formatTime(d));
            fill(seek);
        }

        function renderPlaying() {
            var playing = !audio.paused;
            root.classList.toggle('is-playing', playing);
            setIcon(playButton, playing ? 'pause' : 'play');
            playButton.title = playing ? 'Pause' : 'Play';
            playButton.setAttribute('aria-label', playButton.title);
            if (playing) playButton.classList.remove('is-nudge');
            if ('mediaSession' in navigator) {
                try {
                    navigator.mediaSession.playbackState = playing ? 'playing' : 'paused';
                } catch (e) { /* not supported */ }
            }
        }

        function renderVolume() {
            var silent = audio.muted || audio.volume === 0;
            setIcon(muteButton, silent ? 'muted' : 'volume');
            muteButton.title = audio.muted ? 'Sound on' : 'Mute';
            muteButton.setAttribute('aria-label', muteButton.title);
            volume.value = String(audio.muted ? 0 : audio.volume);
            fill(volume);
        }

        function setMinimised(min) {
            root.classList.toggle('is-min', min);
            state.min = min;
            save(true);
        }

        // How much room the jukebox takes at the bottom right, for notes that would sit in
        // the same place (the "Incoming message" of the Symbolics mode moves up above it)
        function reserveSpace() {
            var height = root.parentNode ? root.offsetHeight : 0;
            document.documentElement.style.setProperty('--yy-jukebox-space', height ? (height + 12) + 'px' : '0px');
        }

        // The seek and volume bars are drawn by css/jukebox.css; the played part needs its share
        function fill(range) {
            var max = parseFloat(range.max) || 1;
            range.style.setProperty('--yy-jukebox-fill', (parseFloat(range.value) / max * 100) + '%');
        }

        // ── Playing ──

        function save(now) {
            if (leaving) return;
            var t = Date.now();
            if (!now && t - lastSave < SAVE_EVERY_MS) return;
            lastSave = t;
            state.songId = songs[current].id;
            state.time = pendingSeek || audio.currentTime || 0;
            state.playing = !audio.paused;
            writeState(state);
        }

        function play() {
            wantsToPlay = true;
            // Only one thing plays at a time: other players on the page stop
            document.querySelectorAll('audio, video').forEach(function (media) {
                if (media !== audio) media.pause();
            });
            var started = audio.play();
            if (started && started.catch) {
                started.catch(function (err) {
                    // AbortError: another song was picked meanwhile; a broken file shows up as "error"
                    if (!err || err.name !== 'NotAllowedError') return;
                    // No sound without a click: wait for one
                    wantsToPlay = false;
                    playButton.classList.add('is-nudge');
                    renderPlaying();
                    save(true);
                });
            }
        }

        function toggle() {
            if (audio.paused) {
                play();
            } else {
                wantsToPlay = false;
                audio.pause();
            }
        }

        // Loads song number index; at = position in seconds to go on from (after a page
        // change), applied once the song's length is known (see loadedmetadata)
        function select(index, autoplay, at) {
            current = (index + songs.length) % songs.length;
            if (!at) {
                state.listened = 0;
                state.counted = false;
            }
            pendingSeek = at > 0 ? at : 0;
            lastTime = null;
            audio.src = songs[current].url;
            renderSong();
            renderTime();
            if (autoplay) play();
            save(true);
        }

        function next() {
            select(current + 1, true);
        }

        function prev() {
            // Like any player: back to the start of the song first, unless it just began
            if (audio.currentTime > 3 || songs.length < 2) {
                audio.currentTime = 0;
                lastTime = null;
            } else {
                select(current - 1, true);
            }
        }

        function close() {
            leaving = true;
            audio.pause();
            audio.removeAttribute('src');
            audio.load();
            writeState(null);
            if ('mediaSession' in navigator) {
                try {
                    navigator.mediaSession.metadata = null;
                    navigator.mediaSession.playbackState = 'none';
                } catch (e) { /* not supported */ }
            }
            root.parentNode.removeChild(root);
            document.documentElement.style.removeProperty('--yy-jukebox-space');
            player = null;
        }

        // ── The easter egg (see wish) ──

        // One more song at the end of the list; it lights up so you see what came in
        function addSong(song) {
            var index = songs.length;
            songs.push(song);
            state.ids.push(song.id);
            var row = makeRow(song, index);
            rows.push(row);
            if (!list.parentNode) panel.insertBefore(list, grille);
            root.classList.remove('is-single');
            renderSong();
            setMinimised(false);
            list.scrollTop = list.scrollHeight;
            row.classList.add('is-added');
            window.setTimeout(function () {
                row.classList.remove('is-added');
            }, 1800);
            return selectionCode(index);
        }

        // A short message in place of "Song 2 of 5", with a little shake
        var noteTimer = null;
        function note(text) {
            setMinimised(false);
            subEl.textContent = text;
            root.classList.remove('is-shake');
            void root.offsetWidth; // start the shake again
            root.classList.add('is-shake');
            window.clearTimeout(noteTimer);
            noteTimer = window.setTimeout(function () {
                root.classList.remove('is-shake');
                renderSong();
            }, 3500);
        }

        // Counts a play once per song start, after 30 s of listening (90% of a shorter song)
        function countListening() {
            var t = audio.currentTime;
            if (!audio.paused && lastTime !== null) {
                var step = t - lastTime;
                if (step > 0 && step < 1.5) state.listened = (state.listened || 0) + step;
            }
            lastTime = t;
            if (state.counted) return;
            var d = audio.duration;
            var needed = isFinite(d) && d > 0 ? Math.min(COUNT_AFTER_S, d * 0.9) : COUNT_AFTER_S;
            if (state.listened >= needed) {
                state.counted = true;
                save(true);
                reportPlay(songs[current]);
            }
        }

        function reportPlay(song) {
            var headers = {};
            var csrf = document.querySelector('meta[name="yy-csrf"]');
            if (csrf) headers[csrf.getAttribute('data-header') || 'X-CSRF-TOKEN'] = csrf.getAttribute('content');
            window.fetch(base + '/music/' + song.id + '/played', {
                method: 'POST', credentials: 'same-origin', headers: headers, keepalive: true
            }).catch(function () { /* not counted then */ });
        }

        // ── Events ──

        audio.addEventListener('loadedmetadata', function () {
            if (pendingSeek) {
                if (pendingSeek < audio.duration - 1) audio.currentTime = pendingSeek;
                pendingSeek = 0;
                lastTime = null;
            }
            renderTime();
        });
        audio.addEventListener('timeupdate', function () {
            countListening();
            renderTime();
            save(false);
        });
        audio.addEventListener('play', function () {
            errorsInRow = 0;
            renderPlaying();
            save(true);
        });
        audio.addEventListener('pause', function () {
            renderPlaying();
            save(true);
        });
        audio.addEventListener('seeking', function () {
            lastTime = null;
        });
        audio.addEventListener('ended', function () {
            if (current < songs.length - 1) {
                next();
            } else {
                // End of the playlist: back to the first song, paused
                select(0, false);
                renderPlaying();
            }
        });
        audio.addEventListener('error', function () {
            if (!audio.getAttribute('src')) return;
            errorsInRow++;
            subEl.textContent = 'This song can’t be played right now.';
            renderPlaying();
            // While playing, skip to the next song, but don't go round in circles
            if (wantsToPlay && songs.length > 1 && errorsInRow < songs.length) {
                window.setTimeout(next, 1500);
            }
        });

        playButton.addEventListener('click', toggle);
        nextButton.addEventListener('click', next);
        prevButton.addEventListener('click', prev);
        closeButton.addEventListener('click', close);
        minButton.addEventListener('click', function () {
            setMinimised(true);
            pill.focus();
        });
        pill.addEventListener('click', function () {
            setMinimised(false);
            playButton.focus();
        });

        seek.addEventListener('input', function () {
            seeking = true;
            fill(seek);
            var d = audio.duration;
            if (isFinite(d) && d > 0) timeNow.textContent = formatTime(seek.value / 1000 * d);
        });
        seek.addEventListener('change', function () {
            seeking = false;
            var d = audio.duration;
            if (isFinite(d) && d > 0) {
                audio.currentTime = seek.value / 1000 * d;
                lastTime = null;
            }
            renderTime();
            save(true);
        });

        muteButton.addEventListener('click', function () {
            if (audio.muted || audio.volume === 0) {
                audio.muted = false;
                if (audio.volume === 0) audio.volume = 0.5;
            } else {
                audio.muted = true;
            }
            renderVolume();
        });
        volume.addEventListener('input', function () {
            audio.volume = parseFloat(volume.value);
            audio.muted = audio.volume === 0;
            writeVolume(audio.volume);
            renderVolume();
        });

        // Another player on the page starts (e.g. on /music): the jukebox makes way
        document.addEventListener('play', function (event) {
            if (event.target !== audio && !audio.paused) audio.pause();
        }, true);

        // Keep the place for the next page of this tab
        window.addEventListener('pagehide', function () {
            save(true);
            leaving = true;
        });
        window.addEventListener('pageshow', function (event) {
            if (event.persisted) leaving = false; // back from the browser's page cache
        });
        document.addEventListener('visibilitychange', function () {
            if (document.visibilityState === 'hidden') save(true);
        });

        if ('mediaSession' in navigator) {
            var actions = {
                play: function () { if (audio.paused) toggle(); },
                pause: function () { if (!audio.paused) toggle(); },
                previoustrack: prev,
                nexttrack: next
            };
            Object.keys(actions).forEach(function (action) {
                try {
                    navigator.mediaSession.setActionHandler(action, actions[action]);
                } catch (e) { /* not supported */ }
            });
        }

        player = {
            ids: function () {
                return songs.map(function (song) { return song.id; });
            },
            add: addSong,
            note: note
        };

        // ── Start ──

        if (state.min) root.classList.add('is-min');
        if (how === 'link') {
            root.classList.add('is-new');
            playButton.classList.add('is-nudge');
        } else if (how === 'egg') {
            root.classList.add('is-new');
        }
        renderVolume();
        renderPlaying();
        document.body.appendChild(root);
        reserveSpace();
        if (window.ResizeObserver) new window.ResizeObserver(reserveSpace).observe(root);
        // Goes on where the last page of this tab stopped; plays on only if it was playing
        select(current, !!state.playing, state.time || 0);
    }

    // Typing "jukebox" anywhere except in form fields (like "symbolics" in js/theme.js)
    var typed = '';
    document.addEventListener('keydown', function (e) {
        if (e.ctrlKey || e.metaKey || e.altKey || !e.key || e.key.length !== 1) return;
        var t = e.target;
        if (t && (t.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(t.tagName))) return;
        typed = (typed + e.key.toLowerCase()).slice(-WORD.length);
        if (typed === WORD) {
            typed = '';
            wish();
        }
    });

    window.yyJukebox = { wish: wish };

    if (state && state.ids && state.ids.length) {
        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', load);
        } else {
            load();
        }
    }
})();
