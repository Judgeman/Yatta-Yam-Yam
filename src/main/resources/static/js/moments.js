// Little moments (see MomentService, ThanksService, UsualDishService):
//  - [data-yy-moment]: a celebration (a milestone, "everyone has paid you back"), shown one
//    after another once the page has loaded, with confetti. data-yy-moment-once="<key>"
//    shows it only once per browser (localStorage "yy-moment-<key>").
//  - form[data-yy-thanks]: "Say thanks" lets a few hearts fly up before the form goes off;
//    [data-yy-hearts] lets them fly once on load (right after the thanks was sent).
//  - [data-yy-card="<key>"]: a card that can be closed for good in this browser with its
//    [data-yy-card-close] button (localStorage "yy-card-<key>"); it is rendered hidden and
//    shown here unless it was closed. data-yy-card="always" always shows. [data-yy-confetti]
//    on a card bursts confetti from it when it shows.
// With "reduce motion" in the operating system nothing flies; the cards and dialogs still show.
(function () {
    const reduceMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    const COLORS = ['#ff5a5f', '#ffb400', '#00a699', '#7b61ff', '#ff8a00', '#2ec4b6', '#e71d36', '#f9c80e'];

    function remember(key) {
        try { localStorage.setItem(key, '1'); } catch (e) { /* private mode: shows again next time */ }
    }

    function remembered(key) {
        try { return localStorage.getItem(key) !== null; } catch (e) { return false; }
    }

    function layer(className) {
        const el = document.createElement('div');
        el.className = className;
        el.setAttribute('aria-hidden', 'true');
        document.body.appendChild(el);
        return el;
    }

    // Confetti bursting from a point (viewport coordinates) and falling down
    function confetti(x, y, count) {
        if (reduceMotion || !Element.prototype.animate) return;
        const box = layer('yy-confetti');
        for (let i = 0; i < count; i++) {
            const piece = document.createElement('i');
            piece.style.left = x + 'px';
            piece.style.top = y + 'px';
            piece.style.background = COLORS[i % COLORS.length];
            if (i % 3 === 0) piece.style.borderRadius = '50%';
            if (i % 4 === 1) piece.style.width = '6px';
            box.appendChild(piece);
            const angle = Math.random() * Math.PI * 2;
            const speed = 140 + Math.random() * 260;
            const dx = Math.cos(angle) * speed;
            const dy = Math.sin(angle) * speed - 200;
            const fall = window.innerHeight * 0.55 + Math.random() * 220;
            const spin = Math.random() * 900 - 450;
            piece.animate([
                { transform: 'translate(0, 0) rotate(0deg)', opacity: 1 },
                { transform: 'translate(' + dx + 'px, ' + dy + 'px) rotate(' + spin / 2 + 'deg)', opacity: 1, offset: 0.35 },
                { transform: 'translate(' + dx * 1.3 + 'px, ' + (dy + fall) + 'px) rotate(' + spin + 'deg)', opacity: 0 }
            ], { duration: 1700 + Math.random() * 1200, easing: 'cubic-bezier(.2, .7, .4, 1)', fill: 'forwards' });
        }
        setTimeout(function () { box.remove(); }, 3200);
    }

    function confettiFrom(el, count) {
        const r = el.getBoundingClientRect();
        confetti(r.left + r.width / 2, r.top + r.height / 2, count);
    }

    // Hearts floating up from an element
    function hearts(el) {
        if (reduceMotion || !Element.prototype.animate) return;
        const r = el.getBoundingClientRect();
        const box = layer('yy-hearts');
        const symbols = ['💛', '🙏', '💛', '❤️', '✨', '💛'];
        for (let i = 0; i < 12; i++) {
            const heart = document.createElement('span');
            heart.textContent = symbols[i % symbols.length];
            heart.style.left = (r.left + r.width / 2 + (Math.random() - 0.5) * r.width * 0.8) + 'px';
            heart.style.top = (r.top + r.height / 2) + 'px';
            box.appendChild(heart);
            const drift = (Math.random() - 0.5) * 120;
            const rise = 120 + Math.random() * 140;
            heart.animate([
                { transform: 'translate(-50%, 0) scale(0.4)', opacity: 0 },
                { transform: 'translate(calc(-50% + ' + drift / 3 + 'px), -30px) scale(1.1)', opacity: 1, offset: 0.2 },
                { transform: 'translate(calc(-50% + ' + drift + 'px), -' + rise + 'px) scale(0.9)', opacity: 0 }
            ], { duration: 1100 + Math.random() * 700, delay: i * 45, easing: 'ease-out', fill: 'both' });
        }
        setTimeout(function () { box.remove(); }, 2600);
    }

    // ── Celebrations, one after another ──────────────────────────────────────

    const queue = Array.from(document.querySelectorAll('[data-yy-moment]')).filter(function (el) {
        const once = el.dataset.yyMomentOnce;
        return !once || !remembered('yy-moment-' + once);
    });

    function focusables(el) {
        return Array.from(el.querySelectorAll('button, [href], input, select, textarea'))
            .filter(function (f) { return !f.disabled && f.offsetParent !== null; });
    }

    function showNext() {
        const el = queue.shift();
        if (!el) return;
        const previous = document.activeElement;
        const once = el.dataset.yyMomentOnce;
        if (once) remember('yy-moment-' + once);

        el.hidden = false;
        document.body.classList.add('yy-moment-open');
        requestAnimationFrame(function () { el.classList.add('is-shown'); });
        const card = el.querySelector('.yy-moment-card');
        const close = el.querySelector('[data-yy-moment-close]');
        if (close) close.focus();
        setTimeout(function () {
            confettiFrom(el.querySelector('.yy-moment-emoji') || card, 90);
        }, 150);

        function onKey(e) {
            if (e.key === 'Escape') {
                e.preventDefault();
                hide();
            } else if (e.key === 'Tab') {
                // Keep the focus in the dialog
                const items = focusables(card);
                if (!items.length) return;
                const first = items[0];
                const last = items[items.length - 1];
                if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
                else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
            }
        }

        function onClick(e) {
            if (e.target === el || e.target.closest('[data-yy-moment-close]')) hide();
        }

        function hide() {
            document.removeEventListener('keydown', onKey, true);
            el.removeEventListener('click', onClick);
            el.classList.remove('is-shown');
            el.hidden = true;
            document.body.classList.remove('yy-moment-open');
            if (previous && previous.focus && document.contains(previous)) previous.focus();
            setTimeout(showNext, 250);
        }

        document.addEventListener('keydown', onKey, true);
        el.addEventListener('click', onClick);
    }

    // ── Thanks ───────────────────────────────────────────────────────────────

    document.querySelectorAll('form[data-yy-thanks]').forEach(function (form) {
        form.addEventListener('submit', function (e) {
            if (reduceMotion || form.dataset.sending) return;
            e.preventDefault();
            form.dataset.sending = 'true';
            const button = form.querySelector('button[type="submit"]');
            if (button) {
                button.disabled = true;
                hearts(button);
            }
            setTimeout(function () { form.submit(); }, 900);
        });
    });

    // ── Cards that can be closed for good ────────────────────────────────────

    document.querySelectorAll('[data-yy-card]').forEach(function (card) {
        const key = card.dataset.yyCard && card.dataset.yyCard !== 'always' ? 'yy-card-' + card.dataset.yyCard : null;
        if (key && remembered(key)) {
            card.remove();
            return;
        }
        card.hidden = false;
        card.querySelectorAll('[data-yy-card-close]').forEach(function (button) {
            button.addEventListener('click', function () {
                if (key) remember(key);
                card.remove();
            });
        });
    });

    window.addEventListener('load', function () {
        document.querySelectorAll('[data-yy-hearts]').forEach(hearts);
        document.querySelectorAll('[data-yy-confetti]').forEach(function (el) {
            if (!el.hidden && document.contains(el)) {
                setTimeout(function () { confettiFrom(el.querySelector('.moment-card-icon') || el, 60); }, 300);
            }
        });
        setTimeout(showNext, 350);
    });

    window.yyMoments = { confetti: confetti, hearts: hearts };
})();
