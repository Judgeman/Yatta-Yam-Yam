/*
 * Symbolics mode: TELNET, and the film behind it.
 *
 *   TELNET towel.blinkenlights.nl    play "Broiler Bros", a short film in ASCII art
 *   TELNET towel.broiler.de          (the same film; any port, any case)
 *   TELNET <other host>              connection jokes, like SSH
 *
 * A homage to the Star Wars film in ASCII art by Simon Jansen (asciimation.co.nz) that
 * many know from "telnet towel.blinkenlights.nl". Ours tells, in German, of the Friday
 * broiler ritual: an opening crawl, then ASCII scenes (the order, the call, the walk, the
 * Rosmarin Grill, the broiler call, the feast) and a finale with fries raining from the
 * sky and dancing drumsticks. Nothing is taken from the original: no frames, logo,
 * characters, music or lines.
 *
 * In the film: Space, Enter, Right or a tap skip to the next scene; Esc, Q, Ctrl+C or
 * Ctrl+] close the connection. With prefers-reduced-motion it is one still page.
 * Runs in the browser only. Styles: css/symbolics.css (TELNET).
 */
(function () {
    'use strict';

    var sh = window.yySymbolics;
    if (!sh) {
        return;
    }

    var print = sh.print;
    var make = sh.make;
    var clean = sh.clean;

    var FILM_HOSTS = ['towel.blinkenlights.nl', 'towel.broiler.de'];
    var HINT = 'LEERTASTE ODER TIPPEN: NÄCHSTE SZENE  ·  ESC: VERBINDUNG TRENNEN';

    // ── ASCII helpers ──

    function repeat(text, count) {
        return new Array(Math.max(0, count) + 1).join(text);
    }

    function pad(text, width) {
        return text + repeat(' ', width - text.length);
    }

    function widest(lines) {
        return lines.reduce(function (max, line) {
            return Math.max(max, line.length);
        }, 0);
    }

    // Left and right text in one line of the given width
    function spread(left, right, width) {
        return left + repeat(' ', Math.max(1, width - left.length - right.length)) + right;
    }

    // Blocks of lines side by side, top-aligned
    function beside() {
        var blocks = [].slice.call(arguments);
        var height = Math.max.apply(null, blocks.map(function (block) {
            return block.length;
        }));
        var out = [];
        for (var i = 0; i < height; i++) {
            out.push(blocks.map(function (block, b) {
                var line = block[i] || '';
                return b === blocks.length - 1 ? line : pad(line, widest(block));
            }).join(''));
        }
        return out;
    }

    function indent(lines, count) {
        return lines.map(function (line) {
            return repeat(' ', count) + line;
        });
    }

    // A frame around rows; '-' is a separator. bottom: a line of its own instead of the edge.
    function box(width, rows, bottom) {
        var inner = width - 2;
        var out = ['.' + repeat('-', inner) + '.'];
        rows.forEach(function (row) {
            out.push(row === '-' ? '|' + repeat('-', inner) + '|' : '| ' + pad(row, inner - 2) + ' |');
        });
        out.push(bottom || "'" + repeat('-', inner) + "'");
        return out;
    }

    function wrap(text, width) {
        var out = [];
        var line = '';
        text.split(' ').forEach(function (word) {
            if (line && (line + ' ' + word).length > width) {
                out.push(line);
                line = word;
            } else {
                line = line ? line + ' ' + word : word;
            }
        });
        out.push(line);
        return out;
    }

    // A speech bubble whose text appears letter by letter: shown = letters so far.
    // tail: column of the arrow, below the bubble (down) or above it (up).
    function bubble(text, width, shown, tail, up) {
        var rows = wrap(text, width - 4);
        var left = shown;
        var visible = rows.map(function (row) {
            var part = row.substring(0, Math.max(0, left));
            left -= row.length + 1;
            return part;
        });
        var edge = repeat('-', width - 2);
        var marked = edge.substring(0, tail - 1) + (up ? '^' : 'v') + edge.substring(tail);
        var lines = box(width, visible, up ? null : "'" + marked + "'");
        if (up) {
            lines[0] = '.' + marked + '.';
        }
        return lines;
    }

    // ── The film: an opening crawl, then scenes ──

    var INTRO = 'Vor gar nicht langer Zeit, an einem Freitag gar nicht weit von hier …';
    var TITLE = ['BROILER', 'BROS'];
    var EPISODE = ['EPISODE V', 'DIE RÜCKKEHR DER BROILER BROS'];
    var CRAWL = [
        'Es ist Freitag. Eine lange Woche voller Meetings, Tickets und kalt gewordener Kaffees liegt hinter der '
            + 'tapferen Belegschaft. Die Mägen knurren. Nur ein uraltes Ritual kann sie jetzt noch retten: DER BROILER.',
        'Auf der legendären YATTA-YAM-YAM-Bestellseite sammeln die BROILER BROS, NIK und PAUL, die Bestellungen ein. '
            + 'Halbe Hähnchen, ganze Hähnchen, Pommes in rauen Mengen. Niemand wird zurückgelassen.',
        'Nik greift zum Telefon und gibt alles beim sagenumwobenen ROSMARIN GRILL durch, einem Hähnchenwagen, '
            + 'der am Edeka unermüdlich seine Spieße dreht.',
        'Dort wartet ein Verkäufer mit goldenem Herzen und einer ganz eigenen Mathematik. Das Wechselgeld ist jedes '
            + 'Mal eine Überraschung, mal zu viel, mal zu wenig, aber immer mit einem Lächeln. Die Bros zählen lieber '
            + 'zweimal nach …',
        'Mit dampfenden Tüten kehren die Helden heim. Dann erschallt PAULS BROILER-RUF durch die Flure und holt sechs '
            + 'bis acht hungrige Seelen an den Tisch.',
        'Die Musik läuft, die Servietten liegen bereit. Das Festmahl kann beginnen …'
    ];
    var CRAWL_MS = 42000;   // keep in step with .yy-towel-crawl-text in symbolics.css
    var CRAWL_DELAY = 4500; // the crawl starts while the title is still flying away

    var ORDER_LINES = [
        'NIK ........... 1/2 HÄHNCHEN + POMMES',
        'PAUL .......... 1/2 HÄHNCHEN + POMMES',
        'DAS TEAM ...... 6 x 1/2 HÄHNCHEN',
        'ALLE .......... POMMES. VIEL POMMES.',
        'NIK ........... NOCH MAL POMMES'
    ];
    var ORDER_PEOPLE = [1, 2, 8, 8, 8];

    var NIK_CALLING = ['  _O)', '   |\\', '  / \\', '  NIK'];
    var GRILL_SMALL = [
        ".-----------------.",
        "| ROSMARIN GRILL  |",
        "|  <@> <@> <@>    |",
        "'-(O)---------(O)-'"
    ];
    var NIK_SAYS = 'Hallo, Rosmarin Grill? Hier ist Nik. Acht halbe Hähnchen und zehn Pommes, bitte!';
    var GRILL_SAYS = 'Kommt sofort, mein Freund! In zwanzig Minuten ist alles fertig.';

    var WALKERS = [
        ['  O     O', ' /|\\   /|\\', ' / \\   / \\', ' NIK   PAUL'],
        ['  O     O', ' /|\\   /|\\', '  |\\    |\\', ' NIK   PAUL']
    ];
    var SIGN = [
        '.------------.',
        '|  EDEKA ->  |',
        "'-----.------'",
        '      |',
        '      |',
        '      |'
    ];

    var COUNTING = [
        { says: 'Das macht … 47,30!', bros: ' ?    ?' },
        { says: 'Moment … 52,80?', bros: ' ??   ??' },
        { says: 'Nee, warte: 38,90!', bros: ' ?!   ?!' },
        { says: 'Sagen wir 45. Passt schon!', bros: ' 1, 2, 3 … WIR ZÄHLEN NACH.' }
    ];
    var CHICKENS = ['<@>', '<o>', '<O>', '<o>'];

    var BROS_BELOW = ['    O    O', '   /|\\  /|\\', '   / \\  / \\', '   NIK  PAUL'];
    var PAUL = ['   O ', '  /|\\', '  / \\', ' PAUL'];
    var WAVES = [')', ')  )', ')  )  )', ')  )  )  )'];
    var SHOUT = 'BROOOOIIIILEEEER!!!';

    // A drumstick in two dance moves: meat (with a face) on top, the bone below
    var DRUMSTICK = [
        ['\\ .-""-. /', ' ( ^  ^ )', ' (  O   )', "  '-..-'", '    ||', '   _||_', '  /    \\'],
        ['  .-""-.', '/( ^  ^ )\\', ' (  o   )', "  '-..-'", '    ||', '   _||_', '   |  |']
    ];
    var MEAT_LINES = 4;
    var BANNERS = [
        'ACHTUNG: POMMES-REGEN!',
        'WETTER FÜR FREITAG: 100 % POMMES',
        'DIE KEULEN TANZEN!',
        'BROILER BROS FOREVER'
    ];
    var CREDITS = [
        { text: 'MÖGE DER BROILER MIT EUCH SEIN.', className: 'yy-towel-end-big' },
        { text: 'BROILER BROS · EPISODE V' },
        { text: 'mit NIK und PAUL' },
        { text: 'sowie dem Rosmarin Grill und sechs bis acht hungrigen Helden' },
        { text: 'Bei den Dreharbeiten wurde das Wechselgeld mehrfach nachgezählt.', className: 'yy-towel-end-small' }
    ];

    function orderWindow(count, status) {
        var rows = [spread('YATTA-YAM-YAM :: BROILER-FREITAG', '[_][X]', 46), '-'];
        for (var i = 0; i < ORDER_LINES.length; i++) {
            rows.push(i < count ? ORDER_LINES[i] : '');
        }
        rows.push('-');
        rows.push(spread('TEILNEHMER: ' + (count ? ORDER_PEOPLE[count - 1] : 0), status, 46));
        return box(50, rows);
    }

    // Six chickens on a spit, each turned a little further than the one before
    function spit(tick) {
        var out = [];
        for (var i = 0; i < 6; i++) {
            out.push(CHICKENS[(tick + i) % CHICKENS.length]);
        }
        return out.join('-');
    }

    function grillTruck(tick) {
        var flames = repeat('^ ', 12).substring(tick % 2, tick % 2 + 22);
        var smoke = tick % 2 ? ['      ~   ~   ~', '     ~   ~   ~'] : ['     ~   ~   ~', '      ~   ~   ~'];
        var rows = [
            '   * ~ R O S M A R I N   G R I L L ~ *',
            '-',
            '.--------------------------.     O',
            '| ' + spit(tick) + '  |    /|\\',
            '| ' + spit(tick + 2) + '  |   [$$$]',
            '|  ' + flames + '  |',
            "'--------------------------'  PREISE:",
            '                              NACH TAGESFORM'
        ];
        return indent(smoke, 8).concat(box(48, rows, "'--(O)" + repeat('-', 36) + "(O)--'"));
    }

    function feastTable(tick) {
        function people(phase) {
            var arms = ['\\o/', ' o/', '\\o ', '\\o/'];
            var cells = [];
            for (var i = 0; i < 4; i++) {
                cells.push(arms[(i + tick + phase) % arms.length]);
            }
            return ['   ' + cells.join('     '), '    ' + repeat('|       ', 4).trim()];
        }
        var table = box(33, [' (@)  [|||]  (@)  [|||]  (@)', '[|||]  (@)  [|||]  (@)  [|||]']);
        return people(0).concat(table, people(2));
    }

    function drumstickLines(move) {
        return DRUMSTICK[move % DRUMSTICK.length];
    }

    // ── Fries from the sky: a canvas, and the pile they make on the floor ──

    function friesRain(box, alive) {
        var canvas = make('canvas', 'yy-towel-fries');
        canvas.setAttribute('aria-hidden', 'true');
        box.appendChild(canvas);
        var ctx = canvas.getContext('2d');
        var pile = document.createElement('canvas');
        var pileCtx = pile.getContext('2d');
        var ratio = Math.min(2, window.devicePixelRatio || 1);
        var COLUMN = 6;
        var COLORS = ['#ffd34d', '#ffc933', '#f5b82e', '#ffdf70'];
        var fries = [];
        var heights = [];
        var width = 0;
        var height = 0;
        var frame = 0;
        var last = 0;
        var owed = 0;

        function resize() {
            width = box.clientWidth;
            height = box.clientHeight;
            [canvas, pile].forEach(function (c) {
                c.width = Math.round(width * ratio);
                c.height = Math.round(height * ratio);
            });
            ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
            pileCtx.setTransform(ratio, 0, 0, ratio, 0, 0);
            heights = [];
            for (var i = 0; i <= Math.ceil(width / COLUMN); i++) {
                heights.push(0);
            }
        }

        function spawn() {
            fries.push({
                x: Math.random() * width,
                y: -30,
                vx: (Math.random() - 0.5) * 40,
                vy: 60 + Math.random() * 120,
                angle: Math.random() * Math.PI,
                spin: (Math.random() - 0.5) * 6,
                length: 16 + Math.random() * 14,
                thick: 4 + Math.random() * 2,
                color: COLORS[Math.floor(Math.random() * COLORS.length)]
            });
        }

        function draw(c, fry) {
            c.save();
            c.translate(fry.x, fry.y);
            c.rotate(fry.angle);
            c.fillStyle = fry.color;
            c.fillRect(-fry.thick / 2, -fry.length / 2, fry.thick, fry.length);
            c.fillStyle = 'rgba(170, 95, 10, 0.6)';
            c.fillRect(-fry.thick / 2, -fry.length / 2, fry.thick, 3);
            c.fillStyle = 'rgba(255, 255, 255, 0.35)';
            c.fillRect(-fry.thick / 2, -fry.length / 2, 1.5, fry.length);
            c.restore();
        }

        function land(fry) {
            fry.angle = Math.PI / 2 + (Math.random() - 0.5) * 0.9;
            var reach = Math.abs(Math.sin(fry.angle)) * fry.length / 2;
            var from = Math.max(0, Math.floor((fry.x - reach) / COLUMN));
            var to = Math.min(heights.length - 1, Math.floor((fry.x + reach) / COLUMN));
            var top = 0;
            for (var i = from; i <= to; i++) {
                top = Math.max(top, heights[i]);
            }
            fry.y = height - top - fry.thick / 2;
            draw(pileCtx, fry);
            for (var j = from; j <= to; j++) {
                heights[j] = top + fry.thick * 0.8;
            }
        }

        function step(time) {
            if (!alive()) {
                return;
            }
            frame = window.requestAnimationFrame(step);
            var dt = last ? Math.min(0.05, (time - last) / 1000) : 0;
            last = time;
            owed += dt * width / 22; // fries per second grow with the screen
            while (owed >= 1 && fries.length < 450) {
                spawn();
                owed--;
            }
            ctx.clearRect(0, 0, width, height);
            ctx.drawImage(pile, 0, 0, width, height);
            fries = fries.filter(function (fry) {
                fry.vy = Math.min(620, fry.vy + 700 * dt);
                fry.x += fry.vx * dt;
                fry.y += fry.vy * dt;
                fry.angle += fry.spin * dt;
                var column = Math.max(0, Math.min(heights.length - 1, Math.floor(fry.x / COLUMN)));
                var floor = height - heights[column];
                if (fry.y + fry.thick / 2 >= floor) {
                    if (heights[column] < height * 0.45) {
                        land(fry);
                    }
                    return false;
                }
                draw(ctx, fry);
                return true;
            });
        }

        resize();
        window.addEventListener('resize', resize);
        frame = window.requestAnimationFrame(step);
        return function () {
            window.cancelAnimationFrame(frame);
            window.removeEventListener('resize', resize);
        };
    }

    // ── Scenes: play(box, api) builds one into box; ms is how long it runs ──

    var SCENES = [
        {
            id: 'intro', ms: 5500,
            play: function (box) {
                box.appendChild(make('div', 'yy-towel-intro', INTRO));
            }
        },
        {
            id: 'opening', ms: CRAWL_DELAY + CRAWL_MS,
            play: function (box) {
                var title = make('div', 'yy-towel-title');
                TITLE.forEach(function (word) {
                    title.appendChild(make('div', null, word));
                });
                var wrap = make('div', 'yy-towel-crawl');
                var text = make('div', 'yy-towel-crawl-text');
                text.setAttribute('lang', 'de');
                text.style.animationDelay = CRAWL_DELAY + 'ms';
                text.style.animationDuration = CRAWL_MS + 'ms';
                var head = make('div', 'yy-towel-episode');
                EPISODE.forEach(function (line) {
                    head.appendChild(make('div', null, line));
                });
                text.appendChild(head);
                CRAWL.forEach(function (paragraph) {
                    text.appendChild(make('p', null, paragraph));
                });
                wrap.appendChild(text);
                box.appendChild(wrap);
                box.appendChild(title);
            }
        },
        {
            id: 'order', ms: 8000, chapter: 'KAPITEL 1 · DIE BESTELLUNG',
            caption: 'Freitag, kurz vor zwölf. Die Bestellseite glüht.',
            play: function (box, api) {
                var art = api.art(box);
                var count = 0;
                api.every(function () {
                    count = Math.min(ORDER_LINES.length, count + 1);
                    art.textContent = orderWindow(count, count < ORDER_LINES.length
                        ? 'STATUS: HUNGRIG' : 'NIK GREIFT ZUM TELEFON …').join('\n');
                }, 1100);
            }
        },
        {
            id: 'call', ms: 8500, chapter: 'KAPITEL 2 · DER ANRUF',
            caption: 'Nik ruft an. Beim Rosmarin Grill wird sofort abgehoben.',
            play: function (box, api) {
                var art = api.art(box);
                var tick = 0;
                var nik = 0;
                var grill = 0;
                api.every(function () {
                    tick++;
                    nik = Math.min(NIK_SAYS.length, nik + 2);
                    if (tick > 45) {
                        grill = Math.min(GRILL_SAYS.length, grill + 2);
                    }
                    var wire = ['', tick % 2 ? '  ~-~-~-~-~-~-~  ' : '  -~-~-~-~-~-~-  '];
                    var middle = beside(NIK_CALLING, wire, GRILL_SMALL);
                    var lines = bubble(NIK_SAYS, 38, nik, 4).concat([''], middle, ['']);
                    if (grill) {
                        lines = lines.concat(indent(bubble(GRILL_SAYS, 34, grill, 28, true), 8));
                    }
                    art.textContent = lines.join('\n');
                }, 70);
            }
        },
        {
            id: 'walk', ms: 6500, chapter: 'KAPITEL 3 · DER WEG',
            caption: 'Die Broiler Bros ziehen los. Ziel: der Rosmarin Grill am Edeka.',
            play: function (box, api) {
                var road = make('div', 'yy-towel-road');
                var walkers = make('pre', 'yy-towel-art yy-towel-walkers');
                var sign = make('pre', 'yy-towel-art yy-towel-sign', SIGN.join('\n'));
                road.appendChild(sign);
                road.appendChild(walkers);
                box.appendChild(road);
                var tick = 0;
                api.every(function () {
                    walkers.textContent = WALKERS[tick++ % WALKERS.length].join('\n');
                }, 260);
            }
        },
        {
            id: 'grill', ms: 9500, chapter: 'KAPITEL 4 · DER ROSMARIN GRILL',
            caption: 'Der Verkäufer: ein Herz aus Gold, eine Mathematik ganz für sich.',
            play: function (box, api) {
                var art = api.art(box);
                var tick = 0;
                var step = 0;
                var shown = 0;
                api.every(function () {
                    tick++;
                    var now = Math.min(COUNTING.length - 1, Math.floor(tick / 9));
                    if (now !== step) {
                        step = now;
                        shown = 0;
                    }
                    shown += 2;
                    var says = COUNTING[step].says;
                    var bros = shown >= says.length ? COUNTING[step].bros : step ? COUNTING[step - 1].bros : '';
                    var lines = indent(bubble(says, 30, shown, 25), 11)
                        .concat(grillTruck(Math.floor(tick / 2)))
                        .concat([''], ['   ' + bros], BROS_BELOW);
                    art.textContent = lines.join('\n');
                }, 210);
            }
        },
        {
            id: 'shout', ms: 7000, chapter: 'KAPITEL 5 · DER BROILER-RUF',
            caption: 'Zurück im Büro: Pauls Broiler-Ruf hallt durch die Flure. Alle zu Tisch!',
            play: function (box, api) {
                var row = make('div', 'yy-towel-shout-row');
                var paul = make('pre', 'yy-towel-art');
                var shout = make('div', 'yy-towel-shout');
                row.appendChild(paul);
                row.appendChild(shout);
                box.appendChild(row);
                var heads = make('pre', 'yy-towel-art yy-towel-heads');
                box.appendChild(heads);
                var tick = 0;
                api.every(function () {
                    tick++;
                    var waves = WAVES[tick % WAVES.length];
                    paul.textContent = beside(PAUL, ['', '  ' + waves]).join('\n');
                    shout.textContent = SHOUT.substring(0, Math.min(SHOUT.length, 3 + tick));
                    var count = Math.max(0, Math.min(8, Math.floor((tick - 14) / 2)));
                    var cells = [];
                    for (var i = 0; i < 8; i++) {
                        cells.push(i < count ? (tick % 4 < 2 === (i % 2 === 0) ? '\\o/' : '_o_') : '   ');
                    }
                    heads.textContent = cells.join('  ') + '\n' + (count === 8 ? '     ALLE ZU TISCH!' : ' ');
                }, 150);
            }
        },
        {
            id: 'feast', ms: 7500, chapter: 'KAPITEL 6 · DAS FESTMAHL',
            caption: 'Musik an, Hähnchen auf den Tisch: sechs bis acht Helden feiern das Festmahl.',
            play: function (box, api) {
                var art = api.art(box);
                for (var i = 0; i < 14; i++) {
                    var note = make('span', 'yy-towel-note', i % 2 ? '♫' : '♪');
                    note.style.left = (5 + Math.random() * 90) + '%';
                    note.style.animationDelay = (Math.random() * 3.5).toFixed(2) + 's';
                    note.style.animationDuration = (2.6 + Math.random() * 1.6).toFixed(2) + 's';
                    box.appendChild(note);
                }
                var tick = 0;
                api.every(function () {
                    art.textContent = feastTable(tick++).join('\n');
                }, 420);
            }
        },
        {
            id: 'finale', ms: 16000, chapter: 'KAPITEL 7 · POMMES!',
            caption: 'Und dann regnet es Pommes. Die Keulen tanzen. Niemand fragt, warum.',
            play: function (box, api) {
                var stop = friesRain(box, api.alive);
                var banner = make('div', 'yy-towel-banner');
                box.appendChild(banner);
                var conga = make('div', 'yy-towel-conga');
                conga.setAttribute('aria-hidden', 'true');
                var bodies = [];
                for (var i = 0; i < 9; i++) {
                    var dancer = make('div', 'yy-towel-dancer' + (i % 3 === 2 ? ' is-back' : ''));
                    dancer.style.animationDelay = (i * 0.8) + 's';
                    var body = make('div', 'yy-towel-drumstick');
                    body.style.animationDelay = (i % 2 ? -0.32 : 0) + 's';
                    var lines = [];
                    for (var l = 0; l < DRUMSTICK[0].length; l++) {
                        var line = make('div', l < MEAT_LINES ? 'is-meat' : 'is-bone');
                        body.appendChild(line);
                        lines.push(line);
                    }
                    bodies.push({ lines: lines, phase: i % 2 });
                    dancer.appendChild(body);
                    conga.appendChild(dancer);
                }
                box.appendChild(conga);
                var tick = 0;
                api.every(function () {
                    tick++;
                    bodies.forEach(function (body) {
                        var move = drumstickLines(tick + body.phase);
                        body.lines.forEach(function (line, l) {
                            line.textContent = move[l];
                        });
                    });
                    if (tick % 6 === 1) {
                        banner.textContent = BANNERS[Math.floor(tick / 6) % BANNERS.length];
                        banner.classList.toggle('is-pink', Math.floor(tick / 6) % 2 === 1);
                    }
                }, 320);
                return stop;
            }
        },
        {
            id: 'end', ms: 11000,
            play: function (box, api) {
                CREDITS.forEach(function (credit, i) {
                    var line = make('div', 'yy-towel-end-line ' + (credit.className || ''), credit.text);
                    line.style.animationDelay = (i === 0 ? 0 : 1.5 + i * 0.5) + 's';
                    box.appendChild(line);
                });
                var homage = make('div', 'yy-towel-end-line yy-towel-end-small');
                homage.style.animationDelay = '4.5s';
                homage.appendChild(document.createTextNode('Eine Hommage an Simon Jansens Star-Wars-ASCIImation, bekannt aus '
                    + '„telnet towel.blinkenlights.nl“ · '));
                homage.appendChild(api.link('asciimation.co.nz', 'https://www.asciimation.co.nz/'));
                box.appendChild(homage);
            }
        }
    ];

    // The film as one still page, for prefers-reduced-motion
    function stillPage(el, api) {
        el.classList.add('is-still');
        var page = make('div', 'yy-towel-page');
        page.setAttribute('lang', 'de');
        page.appendChild(make('div', 'yy-towel-intro', INTRO));
        page.appendChild(make('div', 'yy-towel-title', TITLE.join(' ')));
        var crawl = make('div', 'yy-towel-crawl-text');
        var head = make('div', 'yy-towel-episode');
        EPISODE.forEach(function (line) {
            head.appendChild(make('div', null, line));
        });
        crawl.appendChild(head);
        CRAWL.forEach(function (paragraph) {
            crawl.appendChild(make('p', null, paragraph));
        });
        page.appendChild(crawl);
        var art = grillTruck(0).concat([''], feastTable(0), [''],
            beside(drumstickLines(0), ['   '], drumstickLines(1), ['   '], drumstickLines(0)),
            ['', ' \\|/  |  \\|/  |/  \\|  /|\\  |  \\|/  | ', '\\|||/\\|/|||\\|//|||\\|/||\\\\|||/|\\|//\\|||']);
        page.appendChild(make('pre', 'yy-towel-art', art.join('\n')));
        CREDITS.forEach(function (credit) {
            page.appendChild(make('div', 'yy-towel-end-line ' + (credit.className || ''), credit.text));
        });
        var homage = make('div', 'yy-towel-end-line yy-towel-end-small', 'Eine Hommage an Simon Jansens Star-Wars-ASCIImation · ');
        homage.appendChild(api.link('asciimation.co.nz', 'https://www.asciimation.co.nz/'));
        page.appendChild(homage);
        page.appendChild(make('div', 'yy-towel-hint is-still', 'ESC: VERBINDUNG TRENNEN'));
        el.appendChild(page);
    }

    function film() {
        var closed = false;
        var token = 0;
        var index = -1;
        var stopScene = null;
        var hint = null;
        var screen = sh.screen({
            className: 'yy-towel', label: 'Broiler Bros, a film in ASCII art',
            onKey: key,
            onClose: function () {
                closed = true;
                token++;
                if (stopScene) {
                    stopScene();
                    stopScene = null;
                }
            }
        });
        var stage = make('div', 'yy-towel-stage');
        stage.setAttribute('aria-live', 'off');
        screen.el.appendChild(stage);
        var quit = make('button', 'yy-screen-quit', '^]');
        quit.type = 'button';
        quit.setAttribute('aria-label', 'Close the connection');
        quit.addEventListener('click', function (e) {
            e.stopPropagation();
            leave('CONNECTION CLOSED.');
        });
        screen.el.appendChild(quit);

        var api = {
            alive: null,
            art: function (box) {
                var pre = make('pre', 'yy-towel-art');
                box.appendChild(pre);
                return pre;
            },
            every: function (fn, ms) {
                var mine = token;
                (function tick() {
                    if (mine !== token || closed) {
                        return;
                    }
                    fn();
                    sh.later(tick, ms);
                })();
            },
            link: function (text, href) {
                var a = make('a', null, text);
                a.href = href;
                a.target = '_blank';
                a.rel = 'noopener';
                a.addEventListener('click', function (e) {
                    e.stopPropagation();
                });
                return a;
            }
        };

        function leave(message) {
            if (closed) {
                return;
            }
            screen.close();
            print(message, 'info');
        }

        function next() {
            token++;
            if (stopScene) {
                stopScene();
                stopScene = null;
            }
            stage.textContent = '';
            index++;
            if (index >= SCENES.length) {
                leave('CONNECTION CLOSED BY FOREIGN HOST.');
                return;
            }
            var scene = SCENES[index];
            var mine = token;
            api.alive = function () {
                return mine === token && !closed;
            };
            var box = make('div', 'yy-towel-scene yy-towel-scene-' + scene.id);
            stage.appendChild(box);
            if (scene.chapter) {
                box.appendChild(make('div', 'yy-towel-chapter', scene.chapter));
            }
            stopScene = scene.play(box, api) || null;
            if (scene.caption) {
                box.appendChild(make('div', 'yy-towel-caption', scene.caption));
            }
            sh.later(function () {
                if (mine === token && !closed) {
                    next();
                }
            }, scene.ms);
        }

        // Skipping a scene: the viewer knows the keys now, so the hint goes at once (on a phone
        // it takes two lines at the bottom, where the crawl comes in)
        function skip() {
            if (hint) {
                hint.remove();
                hint = null;
            }
            next();
        }

        function key(e) {
            var k = e.key;
            if (e.ctrlKey && k === ']') {
                e.preventDefault();
                print('^]', 'echo');
                print('TELNET> QUIT', 'echo');
                leave('CONNECTION CLOSED.');
            } else if (k === 'Escape' || k === 'q' || k === 'Q' || (e.ctrlKey && (k === 'c' || k === 'C'))) {
                e.preventDefault();
                leave('CONNECTION CLOSED.');
            } else if (!sh.motion()) {
                return; // the still page: arrows and Page keys scroll it
            } else if (k === ' ' || k === 'Enter' || k === 'ArrowRight') {
                e.preventDefault();
                skip();
            }
        }

        if (!sh.motion()) {
            stillPage(screen.el, api);
            return;
        }
        screen.el.addEventListener('click', skip);
        hint = make('div', 'yy-towel-hint', HINT);
        screen.el.appendChild(hint);
        next();
    }

    // ── TELNET ──

    // The same made-up address PING shows for a host
    function address(host) {
        return '10.0.' + host.length + '.' + (host.charCodeAt(0) % 250);
    }

    sh.define('TELNET', {
        hidden: true, args: true, synopsis: 'TELNET <HOST> [<PORT>]', summary: 'connect to another machine, the old way',
        man: [
            'Opens a connection to a host the way it was done before SSH: unencrypted,',
            'one line at a time. Ctrl+] (the escape character) or Esc ends it.',
            'Some hosts still show a film, like in the old days. Bring a towel.'
        ],
        run: function (arg) {
            var host = (clean(arg).split(' ').filter(function (part) {
                return part && part.charAt(0) !== '-';
            })[0] || '').toLowerCase().replace(/^telnet:\/\//, '').replace(/\/.*$/, '').replace(/^([^:]+):\d*$/, '$1').replace(/\.$/, '');
            if (!host) {
                print('USAGE: TELNET <HOST> [<PORT>]', 'info');
                return;
            }
            var name = host.toUpperCase();
            if (/towel/.test(host) && FILM_HOSTS.indexOf(host) < 0) {
                print('TELNET: COULD NOT RESOLVE ' + name + ': NAME OR SERVICE NOT KNOWN', 'err');
                print("DON'T PANIC.", 'echo');
                return;
            }
            var local = /^(localhost|127\.|::1)/.test(host);
            print('TRYING ' + (local ? '127.0.0.1' : address(host)) + '...', 'info');
            var cancelled = false;
            var done = sh.job(function () {
                cancelled = true;
                print('^C', 'echo');
            });
            sh.later(function () {
                if (cancelled) {
                    return;
                }
                if (FILM_HOSTS.indexOf(host) >= 0) {
                    print('CONNECTED TO ' + name + '.', 'ok');
                    print("ESCAPE CHARACTER IS '^]'.", 'ok');
                    sh.later(function () {
                        done();
                        if (!cancelled && !sh.screenOpen()) {
                            film();
                        }
                    }, 1100);
                    return;
                }
                done();
                if (local) {
                    print('CONNECTED TO LOCALHOST.', 'ok');
                    print('YOU ARE ALREADY HERE. CONNECTION CLOSED BY FOREIGN HOST.', 'info');
                } else if (/kitchen|kueche|küche/.test(host)) {
                    print('TELNET: UNABLE TO CONNECT TO REMOTE HOST: CONNECTION REFUSED (THE KITCHEN IS BUSY)', 'err');
                } else if (/broiler|rosmarin|grill|edeka|chicken|haehnchen|hähnchen/.test(host)) {
                    print('TELNET: UNABLE TO CONNECT TO REMOTE HOST: CONNECTION REFUSED (THE GRILL ONLY TAKES CALLS. ASK NIK.)', 'err');
                } else {
                    print('TELNET: UNABLE TO CONNECT TO REMOTE HOST: CONNECTION TIMED OUT (PROBABLY AT LUNCH)', 'err');
                }
            }, local ? 300 : 1300);
        }
    });
})();
