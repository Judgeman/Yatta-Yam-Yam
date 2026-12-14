/*
 * Triple-X visitors (see visitors.js for when and how they appear). The look is
 * link-only (?theme=triplex), see theme.js. All figures are our own drawings; nothing
 * is taken from the xXx films, and the stars only show up as allusions:
 *   - a stunt rider in a fur-collared coat jumps across the upper half on a motorbike,
 *     flames from the exhaust, and throws a backflip now and then (twice as likely),
 *   - a black muscle car with flames on its flanks rumbles along the bottom edge,
 *   - a jerry can of diesel dances by in sunglasses: "No colleagues. Only family."
 *     (Vin Diesel),
 *   - an ice cube in sunglasses and a gold chain hops by: "Today was a good day."
 *     (Ice Cube),
 *   - a clapperboard ("LUNCH, TAKE XXX") peeks in from an edge and claps,
 *   - a triple burger comes down from the top on a winch cable.
 * Typing "xxx" outside a form field calls one at once.
 */
(function () {
    'use strict';

    if (!window.yyVisitors) {
        return;
    }
    var clamp = window.yyVisitors.clamp;

    window.yyVisitors.add('triplex', {
        call: 'xxx',
        visitors: [
            {
                name: 'stunt-bike', weight: 2, motion: 'fly', facesRight: true, svg: stuntBikeSvg, inner: 'yy-v-backflip',
                size: function (vw) {
                    var w = clamp(vw * 0.18, 140, 210);
                    return [w, w * 110 / 170];
                },
                speed: 0.24, minMs: 4500, maxMs: 9000, climb: 40, wave: 26
            },
            {
                name: 'muscle-car', weight: 1, motion: 'walk', facesRight: true, svg: muscleCarSvg, inner: 'yy-v-bob',
                size: function (vw, vh) {
                    var h = clamp(vh * 0.1, 55, 80);
                    return [h * 240 / 80, h];
                },
                speed: 0.3, minMs: 3500, maxMs: 7000
            },
            {
                name: 'jerry-can', weight: 1, motion: 'walk', svg: jerryCanSvg, inner: 'yy-v-dance',
                size: function (vw, vh) {
                    var h = clamp(vh * 0.22, 120, 170);
                    return [h * 120 / 172, h];
                },
                speed: 0.09, minMs: 7000, maxMs: 14000
            },
            {
                name: 'ice-cube', weight: 1, motion: 'walk', svg: iceCubeSvg, inner: 'yy-v-dance',
                size: function (vw, vh) {
                    var h = clamp(vh * 0.2, 110, 160);
                    return [h * 120 / 150, h];
                },
                speed: 0.1, minMs: 7000, maxMs: 13000
            },
            { name: 'peek-clapper', weight: 1, motion: 'peek', svg: clapperPeekSvg },
            {
                name: 'drop-burger', weight: 1, motion: 'drop', svg: burgerSvg,
                thread: { color: '#8a949c', width: '2px' },
                size: function (vw, vh) {
                    var w = clamp(Math.min(vw, vh) * 0.11, 60, 95);
                    return [w, w * 100 / 80];
                }
            }
        ]
    });

    // ── Figures (inline SVG; animated parts carry yy-v-* classes, see visitors.css) ──

    var ORANGE = '#e8590c';
    var FLAME = '#ff8c1a';
    var YELLOW = '#ffe066';
    var ICE = '#7fd6ff';
    var STEEL = '#9aa3ab';
    var GUN = '#2b2f33';
    var INK = '#15171a';
    var FONT = 'font-family="Segoe UI, Arial, sans-serif" font-weight="700"';

    function svg(viewBox, body) {
        return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="' + viewBox + '">' + body + '</svg>';
    }

    // A wheel with spokes that spins around its hub
    function wheel(x, y, r, rim) {
        var spokes = '';
        for (var i = 0; i < 3; i++) {
            var a = i * Math.PI / 3;
            var dx = (Math.cos(a) * r * 0.62).toFixed(1);
            var dy = (Math.sin(a) * r * 0.62).toFixed(1);
            spokes += '<path d="M' + (x - dx) + ' ' + (y - dy) + ' L' + (x + +dx) + ' ' + (y + +dy) + '" stroke="' + rim + '" stroke-width="1.6"/>';
        }
        return '<circle cx="' + x + '" cy="' + y + '" r="' + r + '" fill="' + INK + '"/>'
            + '<g class="yy-v-spin" style="transform-origin:' + x + 'px ' + y + 'px;animation-duration:.35s">'
            + '<circle cx="' + x + '" cy="' + y + '" r="' + (r * 0.66) + '" fill="none" stroke="' + rim + '" stroke-width="2"/>'
            + spokes + '</g>'
            + '<circle cx="' + x + '" cy="' + y + '" r="' + (r * 0.18) + '" fill="' + rim + '"/>';
    }

    // Sunglasses centred on x, y; w is the width of one lens
    function shades(x, y, w) {
        var h = w * 0.62;
        return '<rect x="' + (x - w - 2) + '" y="' + (y - h / 2) + '" width="' + w + '" height="' + h + '" rx="' + (h / 2.4) + '" fill="' + INK + '"/>'
            + '<rect x="' + (x + 2) + '" y="' + (y - h / 2) + '" width="' + w + '" height="' + h + '" rx="' + (h / 2.4) + '" fill="' + INK + '"/>'
            + '<path d="M' + (x - 2.5) + ' ' + (y - h / 4) + ' L' + (x + 2.5) + ' ' + (y - h / 4) + '" stroke="' + INK + '" stroke-width="2"/>'
            + '<path d="M' + (x - w + 1) + ' ' + (y - h / 6) + ' l' + (w * 0.3) + ' ' + (-h * 0.22) + ' M' + (x + 5) + ' ' + (y - h / 6) + ' l' + (w * 0.3) + ' ' + (-h * 0.22)
            + '" stroke="#fff" stroke-width="1.4" stroke-linecap="round" opacity=".75"/>';
    }

    // A speech bubble across the top of a box w wide, its tail pointing down at tailX
    function bubble(w, h, tailX, line1, line2) {
        return '<path d="M8 2 L' + (w - 8) + ' 2 Q' + (w - 2) + ' 2 ' + (w - 2) + ' 8 L' + (w - 2) + ' ' + (h - 6) + ' Q' + (w - 2) + ' ' + h + ' ' + (w - 8) + ' ' + h
            + ' L' + (tailX + 6) + ' ' + h + ' L' + (tailX - 2) + ' ' + (h + 8) + ' L' + (tailX - 2) + ' ' + h + ' L8 ' + h + ' Q2 ' + h + ' 2 ' + (h - 6)
            + ' L2 8 Q2 2 8 2 Z" fill="#fff" stroke="' + GUN + '" stroke-width="1.6" stroke-linejoin="round"/>'
            + '<text x="' + (w / 2) + '" y="' + (h / 2 - 2) + '" text-anchor="middle" ' + FONT + ' font-size="11.5" fill="' + INK + '">' + line1 + '</text>'
            + '<text x="' + (w / 2) + '" y="' + (h / 2 + 11) + '" text-anchor="middle" ' + FONT + ' font-size="11.5" fill="' + ORANGE + '">' + line2 + '</text>';
    }

    // Stunt rider in a fur-collared coat on a motorbike, flames from the exhaust;
    // 170 x 110 box, facing right
    function stuntBikeSvg() {
        return svg('0 0 170 110', ''
            // speed lines and the flame from the exhaust
            + '<path d="M4 38 L28 38 M0 50 L20 50" stroke="' + ICE + '" stroke-width="2" stroke-linecap="round" opacity=".7"/>'
            + '<g class="yy-v-flame" style="transform-origin:38px 77px">'
            + '<path d="M38 72 C28 70 18 73 4 77 C18 81 28 84 38 82 Z" fill="' + FLAME + '"/>'
            + '<path d="M38 74.5 C31 74 24 75.5 15 77 C24 78.5 31 80 38 79.5 Z" fill="' + YELLOW + '"/></g>'
            // bike
            + wheel(44, 86, 17, STEEL) + wheel(128, 86, 17, STEEL)
            + '<path d="M44 86 L72 72" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round"/>'
            + '<path d="M66 80 L36 77" stroke="' + STEEL + '" stroke-width="4" stroke-linecap="round"/>'
            + '<rect x="62" y="66" width="26" height="16" rx="3" fill="#3a3f44"/>'
            + '<path d="M72 70 L102 58 L118 52" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round" fill="none"/>'
            + '<path d="M118 50 L128 86" stroke="' + STEEL + '" stroke-width="4" stroke-linecap="round"/>'
            + '<path d="M118 70 Q128 62 140 70 Z" fill="' + ORANGE + '"/>'
            + '<path d="M58 61 L80 59 L78 65 L60 67 Z" fill="' + INK + '"/>'
            + '<path d="M76 57 Q88 46 106 50 L108 60 L80 64 Z" fill="' + ORANGE + '"/>'
            + '<path d="M88 52 L95 59 M95 52 L88 59" stroke="#fff" stroke-width="2"/>'
            + '<circle cx="124" cy="56" r="3.2" fill="' + YELLOW + '"/>'
            // rider: legs, coat with a fur collar, arm, helmet
            + '<path d="M70 52 L88 58 L80 71" stroke="#2a3550" stroke-width="7" stroke-linecap="round" stroke-linejoin="round" fill="none"/>'
            + '<rect x="75" y="68" width="10" height="6" rx="2" fill="' + INK + '"/>'
            + '<path d="M62 57 C62 44 70 32 82 28 L96 30 C100 38 96 48 88 55 Z" fill="#7a4a22"/>'
            + '<path d="M92 33 L116 42" stroke="#7a4a22" stroke-width="6" stroke-linecap="round"/>'
            + '<circle cx="117" cy="42" r="3.6" fill="' + INK + '"/>'
            + '<path d="M114 46 L120 39" stroke="' + GUN + '" stroke-width="3" stroke-linecap="round"/>'
            + '<circle cx="80" cy="29" r="5" fill="#e3cba4"/><circle cx="86" cy="26.5" r="5" fill="#ecd7b4"/>'
            + '<circle cx="92" cy="28" r="5" fill="#e3cba4"/><circle cx="97" cy="32" r="4" fill="#ecd7b4"/>'
            + '<circle cx="98" cy="19" r="11" fill="#1b1d20"/>'
            + '<path d="M100 15 L110 15 Q112 21 108 25 L100 24 Z" fill="' + ICE + '"/>'
            + '<path d="M88 14 Q98 7 107 11" stroke="' + ORANGE + '" stroke-width="3" fill="none"/>'
            + '<path d="M90 18 L95 23 M95 18 L90 23" stroke="' + ORANGE + '" stroke-width="2"/>');
    }

    // Black muscle car with flames on its flanks, exhaust puffs behind it;
    // 240 x 80 box, facing right
    function muscleCarSvg() {
        return svg('0 0 240 80', ''
            + '<circle class="yy-v-puff" cx="8" cy="60" r="5" fill="#b8bec4"/>'
            + '<circle class="yy-v-puff" style="animation-delay:-.3s" cx="8" cy="60" r="4" fill="#cfd4d9"/>'
            + '<path d="M14 60 L16 46 L60 40 L84 26 L140 24 L164 40 L214 42 L226 50 L226 62 L14 64 Z" fill="#1b1d20"/>'
            + '<path d="M88 30 L136 29 L155 40 L68 41 Z" fill="' + ICE + '" opacity=".75"/>'
            + '<path d="M112 28 L112 42" stroke="#1b1d20" stroke-width="4"/>'
            + '<path d="M223 50 C204 46 196 53 182 47 C188 53 172 55 160 50 C166 56 150 58 138 53 C142 59 152 61 223 59 Z" fill="' + FLAME + '"/>'
            + '<path d="M223 53 C208 51 200 55 190 52 C194 56 182 57 172 55 C178 58 196 59 223 57.5 Z" fill="' + YELLOW + '"/>'
            + '<rect x="178" y="34" width="20" height="8" rx="1.5" fill="' + STEEL + '"/>'
            + '<rect x="181" y="30" width="14" height="4" rx="1" fill="#c9ced3"/>'
            + '<rect x="221" y="46" width="5" height="4" rx="1" fill="' + YELLOW + '"/>'
            + '<rect x="14" y="48" width="4" height="5" fill="#ff3b3b"/>'
            + '<rect x="222" y="57" width="10" height="6" rx="2" fill="#c9ced3"/>'
            + '<rect x="8" y="57" width="10" height="6" rx="2" fill="#c9ced3"/>'
            + wheel(54, 62, 16, '#c9ced3') + wheel(192, 63, 14, '#c9ced3'));
    }

    // A jerry can of diesel in sunglasses, the X pressed into its side, three handles on
    // top, a drop at the spout: "No colleagues. Only family."; 120 x 172 box
    function jerryCanSvg() {
        var CAN = '#f5c518';
        var EDGE = '#a37e00';
        var RIB = '#dcae0c';
        return svg('0 0 120 172', ''
            + bubble(120, 34, 50, 'No colleagues.', 'Only family.')
            // legs and arms
            + '<g class="yy-v-leg-l" style="transform-origin:46px 150px"><path d="M46 148 L42 164" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round"/>'
            + '<ellipse cx="38" cy="166" rx="8" ry="4" fill="' + ORANGE + '"/></g>'
            + '<g class="yy-v-leg-r" style="transform-origin:74px 150px"><path d="M74 148 L78 164" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round"/>'
            + '<ellipse cx="82" cy="166" rx="8" ry="4" fill="' + ORANGE + '"/></g>'
            // three handles bridged across the top, the spout with its cap at the front corner
            + '<rect x="30" y="44" width="44" height="8" rx="3.5" fill="' + CAN + '" stroke="' + EDGE + '" stroke-width="2"/>'
            + '<rect x="32" y="48" width="6" height="12" fill="' + CAN + '" stroke="' + EDGE + '" stroke-width="2"/>'
            + '<rect x="49" y="48" width="6" height="12" fill="' + CAN + '" stroke="' + EDGE + '" stroke-width="2"/>'
            + '<rect x="66" y="48" width="6" height="12" fill="' + CAN + '" stroke="' + EDGE + '" stroke-width="2"/>'
            + '<path d="M80 58 L84 46 L94 48 L92 60 Z" fill="' + EDGE + '"/>'
            + '<rect x="81" y="39" width="15" height="9" rx="2" fill="' + GUN + '" transform="rotate(12 88 43)"/>'
            + '<path class="yy-v-sparkle" style="transform-origin:99px 54px" d="M99 49 Q102.5 54 99 56.5 Q95.5 54 99 49 Z" fill="' + CAN + '" stroke="' + EDGE + '" stroke-width=".8"/>'
            // the can, with the X pressed into its side
            + '<rect x="24" y="56" width="72" height="94" rx="9" fill="' + CAN + '" stroke="' + EDGE + '" stroke-width="2.4"/>'
            + '<rect x="31" y="63" width="58" height="80" rx="5" fill="none" stroke="' + RIB + '" stroke-width="2.5"/>'
            + '<path d="M33 65 L87 141 M87 65 L33 141" stroke="' + RIB + '" stroke-width="7" stroke-linecap="round"/>'
            + '<path d="M34 64 L88 140 M86 64 L32 140" stroke="#ffe680" stroke-width="1.6" stroke-linecap="round" opacity=".8"/>'
            + '<path d="M28 66 L28 92" stroke="#fff" stroke-width="2.5" stroke-linecap="round" opacity=".6"/>'
            // arms in front of the can
            + '<g class="yy-v-arm-l" style="transform-origin:25px 102px"><path d="M25 102 L11 116" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round"/>'
            + '<circle cx="10" cy="117" r="5" fill="#fff" stroke="' + GUN + '" stroke-width="1.5"/></g>'
            + '<g class="yy-v-arm-r" style="transform-origin:95px 102px"><path d="M95 102 L109 116" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round"/>'
            + '<circle cx="110" cy="117" r="5" fill="#fff" stroke="' + GUN + '" stroke-width="1.5"/></g>'
            // face, and the label
            + shades(60, 86, 17)
            + '<path d="M49 101 Q60 108 71 101" stroke="' + GUN + '" stroke-width="2.6" fill="none" stroke-linecap="round"/>'
            + '<rect x="35" y="114" width="50" height="17" rx="2.5" fill="' + INK + '"/>'
            + '<text x="60" y="127" text-anchor="middle" font-family="Impact, Arial Black, Arial, sans-serif" font-weight="900" font-size="12.5" letter-spacing="1" fill="' + CAN + '">DIESEL</text>');
    }

    // An ice cube in sunglasses and a gold chain: "Today was a good day."; 120 x 150 box
    function iceCubeSvg() {
        return svg('0 0 120 150', ''
            + bubble(120, 34, 54, 'Today was a', 'good day.')
            // legs and arms
            + '<g class="yy-v-leg-l" style="transform-origin:44px 120px"><path d="M44 118 L40 138" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round"/>'
            + '<ellipse cx="36" cy="141" rx="8" ry="4" fill="#fff" stroke="' + GUN + '" stroke-width="1.5"/></g>'
            + '<g class="yy-v-leg-r" style="transform-origin:68px 120px"><path d="M68 118 L72 138" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round"/>'
            + '<ellipse cx="76" cy="141" rx="8" ry="4" fill="#fff" stroke="' + GUN + '" stroke-width="1.5"/></g>'
            + '<g class="yy-v-arm-l" style="transform-origin:23px 90px"><path d="M23 90 L9 104" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round"/>'
            + '<circle cx="8" cy="105" r="5" fill="#fff" stroke="' + GUN + '" stroke-width="1.5"/></g>'
            + '<g class="yy-v-arm-r" style="transform-origin:99px 88px"><path d="M99 88 L113 102" stroke="' + GUN + '" stroke-width="4" stroke-linecap="round"/>'
            + '<circle cx="114" cy="103" r="5" fill="#fff" stroke="' + GUN + '" stroke-width="1.5"/></g>'
            // the cube: top, side, front
            + '<path d="M22 56 L36 44 L100 44 L86 56 Z" fill="#f2fbff" stroke="#6cb8de" stroke-width="2" stroke-linejoin="round"/>'
            + '<path d="M86 56 L100 44 L100 104 L86 118 Z" fill="#b5e2f7" stroke="#6cb8de" stroke-width="2" stroke-linejoin="round"/>'
            + '<rect x="22" y="56" width="64" height="62" rx="6" fill="#dff4ff" stroke="#6cb8de" stroke-width="2"/>'
            + '<path d="M28 62 L28 84 M28 62 L44 62" stroke="#fff" stroke-width="3" stroke-linecap="round"/>'
            + shades(54, 78, 17)
            + '<path d="M44 96 Q55 101 65 94" stroke="#3d7ea6" stroke-width="2.6" fill="none" stroke-linecap="round"/>'
            // gold chain with an X pendant
            + '<path d="M30 104 Q54 120 78 104" stroke="#f2c94c" stroke-width="3" fill="none" stroke-dasharray="3 1.6"/>'
            + '<circle cx="54" cy="113" r="5.5" fill="#f2c94c" stroke="#c99a1c" stroke-width="1"/>'
            + '<path d="M51.5 110.5 L56.5 115.5 M56.5 110.5 L51.5 115.5" stroke="#8a6410" stroke-width="1.4"/>'
            // a few cool drops
            + '<path class="yy-v-sparkle" style="transform-origin:92px 126px" d="M92 121 Q95 126 92 128 Q89 126 92 121 Z" fill="' + ICE + '"/>'
            + '<path class="yy-v-sparkle" style="transform-origin:18px 122px;animation-delay:-.45s" d="M18 117 Q21 122 18 124 Q15 122 18 117 Z" fill="' + ICE + '"/>');
    }

    // A clapperboard peeking in and clapping: "LUNCH, TAKE XXX"; 120 x 110 box
    function clapperPeekSvg() {
        var stripes = '';
        for (var x = 24; x < 100; x += 16) {
            stripes += '<path d="M' + x + ' 26 L' + (x + 8) + ' 26 L' + (x + 2) + ' 38 L' + (x - 6) + ' 38 Z" fill="#fff"/>';
        }
        return svg('0 0 120 110', ''
            + '<rect x="18" y="40" width="84" height="76" rx="3" fill="#1b1d20"/>'
            + '<path d="M18 40 L102 40 L102 50 L18 50 Z" fill="#2b2f33"/>'
            + '<text x="60" y="68" text-anchor="middle" ' + FONT + ' font-size="15" fill="#fff" letter-spacing="2">LUNCH</text>'
            + '<path d="M26 75 L94 75" stroke="#5c636a" stroke-width="1"/>'
            + '<text x="28" y="90" ' + FONT + ' font-size="10" fill="' + STEEL + '">TAKE</text>'
            + '<text x="92" y="91" text-anchor="end" font-family="Impact, Arial Black, Arial, sans-serif" font-weight="900" font-size="15" fill="' + ORANGE + '">XXX</text>'
            + '<text x="28" y="105" ' + FONT + ' font-size="10" fill="' + STEEL + '">SCENE</text>'
            + '<text x="92" y="105" text-anchor="end" ' + FONT + ' font-size="10" fill="#fff">1</text>'
            // the clapstick, hinged at the top left
            + '<g class="yy-v-clap" style="transform-origin:19px 39px">'
            + '<rect x="18" y="26" width="84" height="12" rx="2" fill="#1b1d20"/>' + stripes
            + '<rect x="18" y="26" width="84" height="12" rx="2" fill="none" stroke="#1b1d20" stroke-width="1.5"/></g>'
            + '<circle cx="21" cy="39" r="3" fill="' + STEEL + '"/>');
    }

    // A triple burger on a winch hook, an orange X flag on its pick; 80 x 100 box
    function burgerSvg() {
        return svg('0 0 80 100', ''
            + '<path d="M40 0 L40 14" stroke="#8a949c" stroke-width="2"/>'
            + '<path d="M40 14 L40 22 Q40 28 34 28 Q29 28 29 23" stroke="' + STEEL + '" stroke-width="3" fill="none" stroke-linecap="round"/>'
            + '<circle cx="40" cy="27" r="3" fill="none" stroke="#c9a46a" stroke-width="1.6"/>'
            + '<path d="M40 30 L40 46" stroke="#c9a46a" stroke-width="1.8"/>'
            + '<path d="M41 31 L56 34.5 L41 38 Z" fill="' + ORANGE + '"/>'
            + '<path d="M45 32.5 L49 36.5 M49 32.5 L45 36.5" stroke="#fff" stroke-width="1.2"/>'
            // bun, lettuce, three patties with cheese, bun
            + '<path d="M12 54 Q12 38 40 38 Q68 38 68 54 Z" fill="#e09a3e"/>'
            + '<ellipse cx="30" cy="45" rx="1.6" ry="1" fill="#fff4dc"/><ellipse cx="42" cy="42" rx="1.6" ry="1" fill="#fff4dc"/>'
            + '<ellipse cx="52" cy="47" rx="1.6" ry="1" fill="#fff4dc"/><ellipse cx="37" cy="49" rx="1.6" ry="1" fill="#fff4dc"/>'
            + '<path d="M10 56 Q15 52 20 56 Q25 52 30 56 Q35 52 40 56 Q45 52 50 56 Q55 52 60 56 Q65 52 70 56 L70 58 L10 58 Z" fill="#7cb518"/>'
            + '<rect x="11" y="58" width="58" height="8" rx="3.5" fill="#5a3015"/>'
            + '<path d="M12 66 L68 66 L60 71 L52 66 L40 72 L30 66 L20 70 Z" fill="#ffc72c"/>'
            + '<rect x="11" y="68" width="58" height="8" rx="3.5" fill="#5a3015"/>'
            + '<path d="M12 76 L68 76 L62 80 L50 76 L42 81 L28 76 L18 80 Z" fill="#ffc72c"/>'
            + '<rect x="11" y="78" width="58" height="8" rx="3.5" fill="#5a3015"/>'
            + '<path d="M12 87 L68 87 Q68 96 58 96 L22 96 Q12 96 12 87 Z" fill="#d68a32"/>');
    }
})();
