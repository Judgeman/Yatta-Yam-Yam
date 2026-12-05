/*
 * Ka-ching! A little show when someone confirms their own payment on an order, instead of
 * sending the form at once (forms marked data-yy-kaching in order-detail.html):
 *
 *   data-yy-kaching="cash" (the Cash button): the button jumps like a jackpot, a gush of
 *     gold coins springs out of it and piles up in a heap at the bottom of the screen
 *     under the button, each coin landing with a little bounce.
 *   data-yy-kaching (no value: "Yes, I paid!" in the PayPal and Wero dialogs): coins and
 *     banknotes burst out of the button and fall back down.
 *
 * Both: a "Ka-ching!" rises from the button, a PAID stamp slams onto the screen, the
 * dialog (or the page) shakes from the blow, a one-liner appears below the stamp
 * ("Lunch karma +1", "Cash is king.", ...), and the "you still owe" badge in the menu bar
 * flips like a coin and is gone. Then the form is sent as usual (after 1.7 s, cash 2.4 s).
 * A second click during the show does nothing. With "reduce motion" in the OS (or a
 * browser without the Web Animations API) the form is sent right away, without the show.
 * Works with every look; in the Money look (theme.js) it is the grand finale, because
 * confirming the payment ends that look, too. Styles: css/kaching.css.
 */
(function () {
    'use strict';

    var SENT = 'data-yy-kaching-sent';

    var SHOWS = {
        transfer: {
            ms: 1700,
            lines: [
                'Lunch karma +1',
                'The piggy bank thanks you.',
                'Debt-free. For now.',
                'Pleasure doing business with you.',
                'Your credit score just went up. Probably.',
                'Achievement unlocked: Settled Up',
                'The accountant is smiling.',
                'Money well spent. Mostly on food.'
            ],
            run: function (stage, x0, y0, lines) {
                burst(stage, x0, y0);
                pop(stage, x0, y0);
                stamp(stage, lines, 150);
                flipBadge(500);
            }
        },
        cash: {
            ms: 2400,
            lines: [
                'Cash is king.',
                'Cold, hard cash. Respect.',
                'Keep the change!',
                'Straight from the piggy bank.',
                'Old school. We like it.',
                'No app, no fees, no problem.'
            ],
            run: function (stage, x0, y0, lines, button) {
                jackpot(button);
                heap(stage, x0, y0);
                pop(stage, x0, y0);
                stamp(stage, lines, 700);
                flipBadge(1000);
            }
        }
    };

    var reduced = window.matchMedia ? window.matchMedia('(prefers-reduced-motion: reduce)') : null;

    document.addEventListener('submit', function (e) {
        var form = e.target;
        if (e.defaultPrevented || !form || !form.hasAttribute || !form.hasAttribute('data-yy-kaching')) {
            return;
        }
        if (form.hasAttribute(SENT)) {
            e.preventDefault(); // already on its way
            return;
        }
        if ((reduced && reduced.matches) || !document.body.animate) {
            return; // no show: the form goes off right away
        }
        e.preventDefault();
        form.setAttribute(SENT, '');
        var show = SHOWS[form.getAttribute('data-yy-kaching')] || SHOWS.transfer;
        var button = e.submitter || form.querySelector('[type="submit"]');
        run(show, button);
        window.setTimeout(function () {
            HTMLFormElement.prototype.submit.call(form);
        }, show.ms);
    });

    // Back to the page from the browser's cache (back button): clean up after the show
    window.addEventListener('pageshow', function (e) {
        if (!e.persisted) {
            return;
        }
        Array.prototype.forEach.call(document.querySelectorAll('form[' + SENT + ']'), function (form) {
            form.removeAttribute(SENT);
        });
        Array.prototype.forEach.call(document.querySelectorAll('.yy-kaching'), function (stage) {
            stage.parentNode.removeChild(stage);
        });
    });

    function run(show, button) {
        var stage = document.createElement('div');
        stage.className = 'yy-kaching';
        stage.setAttribute('aria-hidden', 'true');
        document.body.appendChild(stage);

        var x0 = window.innerWidth / 2;
        var y0 = window.innerHeight * 0.6;
        if (button && button.getBoundingClientRect) {
            var r = button.getBoundingClientRect();
            x0 = r.left + r.width / 2;
            y0 = r.top + r.height / 2;
        }
        show.run(stage, x0, y0, show.lines, button);
    }

    function clamp(value, min, max) {
        return Math.min(max, Math.max(min, value));
    }

    function coin(stage, large) {
        var el = document.createElement('span');
        el.className = 'yy-kaching-coin' + (large ? ' yy-kaching-coin-lg' : '');
        el.textContent = '€';
        stage.appendChild(el);
        return el;
    }

    // Transfer: coins and banknotes thrown up out of the button, falling back down
    function burst(stage, x0, y0) {
        for (var i = 0; i < 26; i++) {
            var isNote = i % 3 === 2;
            var el;
            if (isNote) {
                el = document.createElement('span');
                el.className = 'yy-kaching-note';
                el.textContent = '€';
                stage.appendChild(el);
            } else {
                el = coin(stage);
            }

            var w = isNote ? 34 : 22;
            var h = isNote ? 18 : 22;
            var angle = (-90 + (Math.random() * 2 - 1) * 65) * Math.PI / 180; // mostly upwards
            var speed = 0.45 + Math.random() * 0.6;                            // px per ms
            var vx = Math.cos(angle) * speed;
            var vy = Math.sin(angle) * speed;
            var gravity = isNote ? 0.0011 : 0.0016;                           // notes sail a little
            var duration = 1100 + Math.random() * 500;
            var spin = (Math.random() < 0.5 ? -1 : 1) * (360 + Math.random() * 540);
            var frames = [];
            for (var k = 0; k <= 12; k++) {
                var t = duration * k / 12;
                var x = x0 - w / 2 + vx * t;
                var y = y0 - h / 2 + vy * t + 0.5 * gravity * t * t;
                var flutter = isNote ? ' scaleY(' + Math.cos(k * 1.3).toFixed(2) + ')' : '';
                frames.push({
                    transform: 'translate(' + x.toFixed(1) + 'px,' + y.toFixed(1) + 'px) rotate('
                        + Math.round(spin * k / 12) + 'deg)' + flutter,
                    opacity: k < 9 ? 1 : 1 - (k - 8) / 4
                });
            }
            el.animate(frames, { duration: duration, easing: 'linear', fill: 'forwards' });
        }
    }

    // Cash: the button jumps like a slot machine paying out
    function jackpot(button) {
        if (!button || !button.animate) {
            return;
        }
        button.animate([
            { transform: 'none' },
            { transform: 'translateY(-6px) scale(1.15) rotate(-4deg)', offset: 0.2 },
            { transform: 'translateY(0) scale(0.95) rotate(3deg)', offset: 0.45 },
            { transform: 'translateY(-3px) scale(1.06) rotate(-2deg)', offset: 0.7 },
            { transform: 'none' }
        ], { duration: 650, easing: 'ease-out' });
    }

    // Cash: a gush of gold coins springs out of the button and piles up in a heap at the
    // bottom of the screen under it, bottom row first, each coin landing with a bounce
    function heap(stage, x0, y0) {
        var D = 28;                                   // coin size (.yy-kaching-coin-lg)
        var vw = window.innerWidth;
        var vh = window.innerHeight;
        var floor = vh - 4;
        var cx = clamp(x0, D * 5, vw - D * 5);        // under the button, kept on the screen
        var slots = [];
        for (var row = 0, perRow = 10; perRow > 0 && slots.length < 45; row++, perRow--) {
            for (var c = 0; c < perRow; c++) {
                slots.push({
                    x: cx + (c - (perRow - 1) / 2) * D * 0.8 + (Math.random() * 6 - 3),
                    y: floor - D / 2 - row * D * 0.52 - Math.random() * 2,
                    tilt: Math.round(Math.random() * 50 - 25)
                });
            }
        }
        slots.forEach(function (slot, i) {
            var el = coin(stage, true);
            var xL = slot.x - D / 2;
            var yL = slot.y - D / 2;
            var xS = x0 - D / 2 + (Math.random() * 10 - 5);
            var yS = y0 - D / 2;
            // A throw: up to its highest point 120-300 px above the button (kept on the
            // screen), then down onto its place in the heap. y(t) = yS + b t + a t², with
            // the top of the parabola at that height and y(1) on the heap.
            var rise = Math.min(120 + Math.random() * 180, Math.max(yS - 30, 40));
            var drop = yL - yS;
            var b = -2 * rise - 2 * Math.sqrt(rise * rise + rise * Math.max(drop, 0));
            var a = drop - b;
            var spin = (Math.random() < 0.5 ? -1 : 1) * (360 + Math.random() * 360);
            var duration = 950 + Math.random() * 300;
            var frames = [];
            var FLIGHT = 0.82;                         // the rest is the bounce on landing
            for (var k = 0; k <= 16; k++) {
                var t = k / 16;
                var x = xS + (xL - xS) * t;
                var y = yS + b * t + a * t * t;
                frames.push({
                    offset: FLIGHT * t,
                    transform: 'translate(' + x.toFixed(1) + 'px,' + y.toFixed(1) + 'px) rotate('
                        + Math.round(spin * t + slot.tilt * t) + 'deg)'
                });
            }
            var at = function (dy, offset) {
                return {
                    offset: offset,
                    transform: 'translate(' + xL.toFixed(1) + 'px,' + (yL - dy).toFixed(1) + 'px) rotate('
                        + Math.round(spin + slot.tilt) + 'deg)'
                };
            };
            frames.push(at(10, 0.89), at(0, 0.94), at(3, 0.97), at(0, 1));
            el.animate(frames, { duration: duration, delay: i * 16, easing: 'linear', fill: 'both' });
        });
    }

    // "Ka-ching!" rising from the button
    function pop(stage, x0, y0) {
        var el = document.createElement('div');
        el.className = 'yy-kaching-pop';
        el.textContent = 'Ka-ching!';
        el.style.left = x0 + 'px';
        el.style.top = y0 + 'px';
        stage.appendChild(el);
        el.animate([
            { transform: 'translate(-50%, -50%) scale(0.5)', opacity: 0 },
            { transform: 'translate(-50%, -130%) scale(1.15)', opacity: 1, offset: 0.25 },
            { transform: 'translate(-50%, -280%) scale(1)', opacity: 0 }
        ], { duration: 1200, easing: 'ease-out', fill: 'forwards' });
    }

    // The PAID stamp slams down, the dialog (or the page) shakes, the one-liner follows
    function stamp(stage, lines, delay) {
        var wrap = document.createElement('div');
        wrap.className = 'yy-kaching-stamp-wrap';
        var mark = document.createElement('div');
        mark.className = 'yy-kaching-stamp';
        mark.textContent = 'Paid';
        var line = document.createElement('div');
        line.className = 'yy-kaching-line';
        line.textContent = lines[Math.floor(Math.random() * lines.length)];
        wrap.appendChild(mark);
        wrap.appendChild(line);
        stage.appendChild(wrap);

        var IMPACT_MS = 300;
        mark.animate([
            { transform: 'scale(3.2) rotate(-2deg)', opacity: 0 },
            { transform: 'scale(0.9) rotate(-13deg)', opacity: 1, offset: 0.8 },
            { transform: 'scale(1) rotate(-12deg)', opacity: 1 }
        ], { duration: IMPACT_MS + 60, delay: delay, easing: 'cubic-bezier(.55, 0, .8, .3)', fill: 'forwards' });
        line.animate([
            { transform: 'translateY(10px)', opacity: 0 },
            { transform: 'none', opacity: 1 }
        ], { duration: 260, delay: delay + IMPACT_MS + 150, easing: 'ease-out', fill: 'forwards' });

        var target = document.querySelector('.modal.show .modal-content') || document.querySelector('body > .container');
        if (target) {
            target.animate([
                { transform: 'translate(0, 0)' },
                { transform: 'translate(-7px, 4px)' },
                { transform: 'translate(6px, -3px)' },
                { transform: 'translate(-4px, 2px)' },
                { transform: 'translate(2px, -1px)' },
                { transform: 'translate(0, 0)' }
            ], { duration: 320, delay: delay + IMPACT_MS - 20, easing: 'ease-out' });
        }
    }

    // The "you still owe" badge in the menu bar flips like a coin and vanishes
    // (the next page shows what is left, if anything)
    function flipBadge(delay) {
        var badge = document.querySelector('.open-debt-badge');
        if (!badge) {
            return;
        }
        badge.animate([
            { transform: 'scale(1) rotateY(0deg)', opacity: 1 },
            { transform: 'scale(1.4) rotateY(360deg)', opacity: 1, offset: 0.6 },
            { transform: 'scale(0) rotateY(720deg)', opacity: 0 }
        ], { duration: 900, delay: delay, easing: 'ease-in', fill: 'forwards' });
    }
})();
