/*
 * Money look visitors (see visitors.js for when and how they appear). The look is
 * link-only (?theme=money) and switches itself on as a joke when a pay dialog opens,
 * see theme.js. All figures are our own drawings.
 *   - a flock of banknotes with wings flies across the upper half (your money, leaving;
 *     the wings are symmetric, so the notes are never mirrored),
 *   - a piggy bank trots along the bottom edge, a coin bobbing over its slot,
 *   - a big coin rolls along the bottom edge,
 *   - a coin taped to a fishing line comes down from the top and is jerked back up,
 *   - an empty wallet peeks in from an edge, a moth fluttering out of it.
 * Typing "kaching" outside a form field calls one at once.
 */
(function () {
    'use strict';

    if (!window.yyVisitors) {
        return;
    }
    var clamp = window.yyVisitors.clamp;

    window.yyVisitors.add('money', {
        call: 'kaching',
        visitors: [
            {
                // the wings are symmetric, so the notes are never mirrored (that would turn 100 into 001)
                name: 'flying-money', weight: 2, motion: 'fly', svg: flyingMoneySvg,
                size: function (vw) {
                    var w = clamp(vw * 0.22, 160, 260);
                    return [w, w * 110 / 200];
                },
                speed: 0.22, minMs: 5000, maxMs: 10000, climb: 50, wave: 24
            },
            {
                name: 'piggy-bank', weight: 1, motion: 'walk', facesRight: true, svg: piggySvg, inner: 'yy-v-bob',
                size: function (vw, vh) {
                    var h = clamp(vh * 0.12, 60, 95);
                    return [h * 140 / 100, h];
                },
                speed: 0.12, minMs: 6000, maxMs: 14000
            },
            {
                name: 'rolling-coin', weight: 1, motion: 'walk', facesRight: true, svg: rollingCoinSvg, inner: 'yy-v-spin',
                size: function (vw, vh) {
                    var h = clamp(vh * 0.1, 54, 80);
                    return [h, h];
                },
                speed: 0.28, minMs: 3000, maxMs: 7000
            },
            {
                name: 'drop-coin', weight: 1, motion: 'drop', svg: coinOnLineSvg,
                thread: { color: '#9aa5b1', width: '1px' },
                size: function (vw, vh) {
                    var w = clamp(Math.min(vw, vh) * 0.1, 56, 86);
                    return [w, w * 100 / 80];
                }
            },
            { name: 'peek-wallet', weight: 1, motion: 'peek', svg: walletPeekSvg }
        ]
    });

    // ── Figures (inline SVG; animated parts carry yy-v-* classes, see visitors.css) ──

    var GOLD = '#f2c94c';
    var GOLD_DARK = '#b8860b';
    var GOLD_DEEP = '#8a6408';
    var INK = '#2b1d14';

    function svg(viewBox, body) {
        return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="' + viewBox + '">' + body + '</svg>';
    }

    // The euro sign as two strokes and an arc, centred on x/y; s = scale (1 = 9 units tall)
    function euro(x, y, s, color, width) {
        var r = 4 * s;
        var ox = x + 0.8 * s;
        var ex = (ox + r * Math.cos(50 * Math.PI / 180)).toFixed(2);
        var dy = (r * Math.sin(50 * Math.PI / 180)).toFixed(2);
        return '<path d="M' + ex + ' ' + (y - dy) + ' A' + r + ' ' + r + ' 0 1 0 ' + ex + ' ' + (y + +dy)
            + ' M' + (x - 4.6 * s) + ' ' + (y - 0.9 * s) + ' H' + (x + 1.4 * s)
            + ' M' + (x - 4.6 * s) + ' ' + (y + 0.9 * s) + ' H' + (x + 1.4 * s) + '"'
            + ' stroke="' + color + '" stroke-width="' + width + '" fill="none" stroke-linecap="round"/>';
    }

    // A gold coin with a euro sign, centred on x/y
    function coin(x, y, r) {
        return '<circle cx="' + x + '" cy="' + y + '" r="' + r + '" fill="' + GOLD + '" stroke="' + GOLD_DARK + '" stroke-width="' + (r / 8) + '"/>'
            + '<circle cx="' + x + '" cy="' + y + '" r="' + (r * 0.72) + '" fill="none" stroke="#d9a521" stroke-width="' + (r / 12) + '"/>'
            + euro(x, y, r / 8.5, '#9c6f08', r / 6.5)
            + '<path d="M' + (x - r * 0.55) + ' ' + (y - r * 0.35) + ' A' + (r * 0.65) + ' ' + (r * 0.65) + ' 0 0 1 '
            + (x - r * 0.1) + ' ' + (y - r * 0.62) + '" stroke="#fff" stroke-width="' + (r / 9) + '" fill="none" opacity=".75" stroke-linecap="round"/>';
    }

    // A green banknote, 80 x 40, with its top left corner at x/y
    function banknote(x, y) {
        return '<rect x="' + x + '" y="' + y + '" width="80" height="40" rx="3" fill="#a7d8b1" stroke="#2e7d4f" stroke-width="2"/>'
            + '<rect x="' + (x + 5) + '" y="' + (y + 5) + '" width="70" height="30" rx="2" fill="none" stroke="#2e7d4f" stroke-width=".9" opacity=".6"/>'
            + '<circle cx="' + (x + 40) + '" cy="' + (y + 20) + '" r="11" fill="#dff2e3" stroke="#2e7d4f" stroke-width="1.2"/>'
            + euro(x + 40, y + 20, 1.3, '#2e7d4f', 2)
            + '<text x="' + (x + 9) + '" y="' + (y + 15) + '" font-family="Arial Black, Arial, sans-serif" font-weight="900" font-size="8" fill="#2e7d4f">100</text>'
            + '<text x="' + (x + 56) + '" y="' + (y + 33) + '" font-family="Arial Black, Arial, sans-serif" font-weight="900" font-size="8" fill="#2e7d4f">100</text>';
    }

    // A white feathered wing, its root at 0/0, reaching up and out to the left
    var WING = 'M0 0 C-8 -22 -34 -30 -52 -26 C-42 -21 -40 -18 -46 -14 C-34 -12 -32 -8 -38 -4 C-24 -4 -14 0 -8 4 Z';

    // A banknote with a flapping wing on either side (like the flying-money emoji);
    // 160 x 100 units, scaled to s
    function wingedNote(dx, dy, s, delay) {
        var d = 'animation-delay:' + delay + 's;';
        return '<g transform="translate(' + dx + ' ' + dy + ') scale(' + s + ')">'
            + '<g class="yy-v-wing-l" style="' + d + 'transform-origin:52px 38px">'
            + '<path d="' + WING + '" transform="translate(52 38)" fill="#fff" stroke="#aab2bd" stroke-width="1.2"/></g>'
            + '<g class="yy-v-wing-r" style="' + d + 'transform-origin:108px 38px">'
            + '<path d="' + WING + '" transform="translate(108 38) scale(-1 1)" fill="#fff" stroke="#aab2bd" stroke-width="1.2"/></g>'
            + banknote(40, 34)
            + '</g>';
    }

    // Three winged banknotes in a loose flock; 200 x 110 box
    function flyingMoneySvg() {
        return svg('0 0 200 110', ''
            + wingedNote(0, 46, 0.5, -0.12)
            + wingedNote(18, 0, 0.42, -0.05)
            + wingedNote(64, 18, 0.85, 0));
    }

    // A piggy bank trotting, a coin bobbing over its slot, facing right; 140 x 100 box
    function piggySvg() {
        function leg(x, cls, delay) {
            return '<g class="' + cls + '" style="transform-origin:' + (x + 4) + 'px 78px;animation-delay:' + delay + 's">'
                + '<rect x="' + x + '" y="74" width="9" height="20" rx="3" fill="#f39ab8" stroke="#d9728f" stroke-width="1.5"/>'
                + '<rect x="' + x + '" y="89" width="9" height="5" rx="2" fill="#c45c7c"/></g>';
        }
        return svg('0 0 140 100', ''
            + leg(36, 'yy-v-leg-r', -0.1) + leg(84, 'yy-v-leg-l', -0.1)
            + '<path d="M24 54 C14 52 12 44 18 42 C24 40 24 48 18 48" stroke="#e57f9f" stroke-width="2.4" fill="none" stroke-linecap="round"/>'
            + '<ellipse cx="66" cy="56" rx="44" ry="31" fill="#f6a5c0" stroke="#d9728f" stroke-width="2"/>'
            + '<ellipse cx="54" cy="44" rx="18" ry="8" fill="#fff" opacity=".35"/>'
            + '<path d="M86 30 L92 12 L104 32 Z" fill="#f48fb1" stroke="#d9728f" stroke-width="1.6" stroke-linejoin="round"/>'
            + '<ellipse cx="110" cy="58" rx="9" ry="11" fill="#f48fb1" stroke="#d9728f" stroke-width="1.8"/>'
            + '<ellipse cx="107" cy="55" rx="1.8" ry="3" fill="#b34d6e"/><ellipse cx="113" cy="55" rx="1.8" ry="3" fill="#b34d6e"/>'
            + '<circle cx="96" cy="44" r="3.4" fill="' + INK + '"/><circle cx="97.2" cy="42.8" r="1.1" fill="#fff"/>'
            + '<ellipse cx="94" cy="56" rx="5" ry="3" fill="#ff7aa2" opacity=".5"/>'
            + '<rect x="54" y="24.5" width="22" height="5" rx="2.5" fill="#8a3d58"/>'
            + leg(44, 'yy-v-leg-l', 0) + leg(92, 'yy-v-leg-r', 0)
            + '<g class="yy-v-bob" style="animation-delay:-.3s">' + coin(65, 10, 8) + '</g>');
    }

    // A two-tone coin with a ring of stars, rolling (the spin comes from visitors.css);
    // the motif is mirror-symmetric, so it also reads right when the coin rolls left. 100 x 100 box
    function rollingCoinSvg() {
        function star(cx, cy, r) {
            var p = [];
            for (var i = 0; i < 10; i++) {
                var a = -Math.PI / 2 + i * Math.PI / 5;
                var rr = i % 2 ? r * 0.42 : r;
                p.push((cx + rr * Math.cos(a)).toFixed(2) + ' ' + (cy + rr * Math.sin(a)).toFixed(2));
            }
            return 'M' + p.join(' L') + ' Z';
        }
        var ring = '';
        for (var i = 0; i < 12; i++) {
            var a = i * Math.PI / 6;
            ring += star(50 + 38 * Math.cos(a), 50 + 38 * Math.sin(a), 3.2) + ' ';
        }
        return svg('0 0 100 100', ''
            + '<circle cx="50" cy="50" r="47" fill="#e9b730" stroke="' + GOLD_DEEP + '" stroke-width="3"/>'
            + '<circle cx="50" cy="50" r="44.5" fill="none" stroke="' + GOLD_DARK + '" stroke-width="3" stroke-dasharray="2 2.6"/>'
            + '<path d="' + ring + '" fill="#fbe7a1" stroke="' + GOLD_DARK + '" stroke-width=".6"/>'
            + '<circle cx="50" cy="50" r="30" fill="#dfe3e8" stroke="#9aa3ad" stroke-width="2.4"/>'
            + '<circle cx="50" cy="50" r="24" fill="none" stroke="#b5bcc5" stroke-width="1.2"/>'
            + '<path d="' + star(50, 50, 15) + '" fill="#c3c9d1" stroke="#8a929c" stroke-width="1.4" stroke-linejoin="round"/>'
            + '<path d="M28 30 A30 30 0 0 1 44 21" stroke="#fff" stroke-width="2.4" fill="none" opacity=".7" stroke-linecap="round"/>');
    }

    // A coin taped to a fishing line, the oldest trick in the book; 80 x 100 box
    function coinOnLineSvg() {
        return svg('0 0 80 100', ''
            + '<path d="M40 0 L40 40" stroke="#9aa5b1" stroke-width="1"/>'
            + coin(40, 66, 30)
            + '<rect x="30" y="31" width="20" height="11" rx="1" fill="#f4ecd8" opacity=".85" stroke="#d8ccae" stroke-width=".6" transform="rotate(-6 40 36)"/>'
            + '<path d="M33 34 L47 33" stroke="#d8ccae" stroke-width=".6" transform="rotate(-6 40 36)"/>');
    }

    // An empty wallet peeking in, a moth fluttering out of it and a receipt saying €0.00;
    // 120 x 110 box, the lower edge sits on the screen edge
    function walletPeekSvg() {
        function moth(x, y, s, delay) {
            var d = 'animation-delay:' + delay + 's;';
            return '<g transform="translate(' + x + ' ' + y + ') scale(' + s + ')">'
                + '<g class="yy-v-flutter" style="' + d + 'transform-origin:0 0">'
                + '<path d="M0 0 C-6 -12 -20 -12 -20 -2 C-20 4 -10 6 0 2 Z" fill="#cfc6b8" stroke="#9a8f80" stroke-width="1"/>'
                + '<path d="M0 0 C6 -12 20 -12 20 -2 C20 4 10 6 0 2 Z" fill="#cfc6b8" stroke="#9a8f80" stroke-width="1"/>'
                + '<circle cx="-10" cy="-4" r="1.6" fill="#9a8f80"/><circle cx="10" cy="-4" r="1.6" fill="#9a8f80"/></g>'
                + '<ellipse cx="0" cy="1" rx="2.4" ry="6" fill="#8c8174"/>'
                + '<path d="M-1 -5 Q-4 -10 -6 -10 M1 -5 Q4 -10 6 -10" stroke="#8c8174" stroke-width="1" fill="none"/></g>';
        }
        return svg('0 0 120 110', ''
            // the receipt sticking out
            + '<g transform="rotate(8 79 44)"><rect x="64" y="22" width="30" height="40" fill="#fff" stroke="#c9c2b4" stroke-width="1"/>'
            + '<path d="M68 29 h22 M68 34 h15" stroke="#c9c2b4" stroke-width="1.2"/>'
            + '<text x="79" y="47" text-anchor="middle" font-family="Courier New, monospace" font-weight="700" font-size="9" fill="' + INK + '">€0.00</text></g>'
            // the wallet, open, with nothing in it
            + '<rect x="16" y="56" width="88" height="64" rx="7" fill="#7a4b2a" stroke="#5a341b" stroke-width="2"/>'
            + '<rect x="22" y="60" width="76" height="12" rx="3" fill="#3d2414"/>'
            + '<path d="M16 76 L104 76 L104 120 L16 120 Z" fill="#8d5a34" stroke="#5a341b" stroke-width="2"/>'
            + '<path d="M22 82 L98 82" stroke="#d9b48a" stroke-width="1.2" stroke-dasharray="3 3"/>'
            + '<circle cx="60" cy="96" r="5" fill="#c9a46a" stroke="#5a341b" stroke-width="1.4"/>'
            // a puff of dust and the moths
            + '<circle class="yy-v-sparkle" style="transform-origin:40px 50px" cx="40" cy="50" r="3" fill="#d8d2c6"/>'
            + '<circle class="yy-v-sparkle" style="transform-origin:52px 44px;animation-delay:-.4s" cx="52" cy="44" r="2.2" fill="#d8d2c6"/>'
            + '<circle class="yy-v-sparkle" style="transform-origin:30px 42px;animation-delay:-.2s" cx="30" cy="42" r="2" fill="#d8d2c6"/>'
            + '<g class="yy-v-float">' + moth(44, 26, 1, 0) + '</g>'
            + '<g class="yy-v-float" style="animation-delay:-.7s">' + moth(24, 12, 0.6, -0.09) + '</g>');
    }
})();
