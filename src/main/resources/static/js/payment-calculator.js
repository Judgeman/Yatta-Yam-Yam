/*
 * Payment calculator on the dashboard (markup: templates/fragments/payment-calculator.html).
 *
 * Lists every payment made for an order (PayPal, Wero or cash) grouped by order and
 * lets people filter it by "Paid by", payment type, PayPal / Wero link and order date.
 * Archived orders are hidden unless "Include archived orders" is switched on; amounts
 * people still owe for closed orders can be added with "Include amounts not paid yet".
 * Orders or single payments can be unticked, the viewer's own open debts added (to pay
 * them along with the rest), what others still owe the viewer subtracted, and a free
 * adjustment entered. Everything is added up in cents in the
 * browser; nothing is saved on the server. The filters (and the debt switches) are
 * remembered per browser in localStorage, unticked payments only while the page is open.
 *
 * "Share" turns what is ticked into a short summary for the person being paid: an image
 * drawn on a canvas (PNG, to send, copy or save) and the same as text, without filters,
 * links or unticked rows.
 *
 * Opens via the "Calculator" button, the shortcut Alt+C (⌥C on a Mac) or the link
 * /orders/dashboard?calculator (the parameter survives both login steps).
 */
(function () {
    'use strict';

    var modalEl = document.getElementById('paymentCalculatorModal');
    if (!modalEl || !window.bootstrap) {
        return;
    }

    var STORAGE_KEY = 'yy-payment-calculator';
    var URL_PARAM = 'calculator';
    var FACETS = ['payee', 'type', 'paypal', 'wero'];
    var TYPES = [
        {key: 'PAYPAL', label: 'PayPal', icon: 'bi-paypal'},
        {key: 'WERO', label: 'Wero', icon: 'bi-phone'},
        {key: 'CASH', label: 'Cash', icon: 'bi-cash-coin'}
    ];
    var UNKNOWN_TYPE = {key: 'NONE', label: 'Not specified', icon: 'bi-question-circle'};
    var MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

    var modal = window.bootstrap.Modal.getOrCreateInstance(modalEl);
    var dataUrl = modalEl.getAttribute('data-url');
    var orderUrl = modalEl.getAttribute('data-order-url');
    var userName = (modalEl.getAttribute('data-user') || '').trim(); // the viewer

    var payments = [];
    var debts = [];
    var owed = [];          // what others still owe the viewer
    var loaded = false;
    var loading = false;
    var filters = emptyFilters();
    var debtsOn = false;
    var owedOn = false;
    var excluded = {};      // payment id → true while unticked
    var excludedDebts = {}; // order id → true while unticked
    var excludedOwed = {};  // participation id → true while unticked
    var orderViews = [];    // rendered orders: {head, checkbox, amountEl, rows: [{payment, row, checkbox}]}
    var debtViews = [];     // rendered debts: {debt, row, checkbox}
    var owedViews = [];     // rendered amounts owed to the viewer: {item, row, checkbox}
    var shareDetail = 'people'; // shared summary: 'people' (one line per person) or 'orders'
    var shareMode = false;      // the dialog shows the share preview instead of the list

    function byId(id) {
        return document.getElementById(id);
    }

    // Builds an element; text children are inserted as text, never as HTML
    function el(tag, props, children) {
        var node = document.createElement(tag);
        Object.keys(props || {}).forEach(function (key) {
            if (key.indexOf('-') >= 0) {
                node.setAttribute(key, props[key]);
            } else {
                node[key] = props[key];
            }
        });
        (children || []).forEach(function (child) {
            if (child !== null && child !== undefined) {
                node.appendChild(typeof child === 'string' ? document.createTextNode(child) : child);
            }
        });
        return node;
    }

    // ── Formatting ──

    // 1250 → "€12.50", -1250 → "−€12.50"; signed adds "+" to positive amounts
    function money(cents, signed) {
        var text = '€' + (Math.abs(cents) / 100).toFixed(2);
        if (cents < 0) {
            return '−' + text;
        }
        return signed && cents > 0 ? '+' + text : text;
    }

    // "2026-11-20" → "20 Nov 2026", like the order tiles
    function formatDate(iso) {
        var parts = (iso || '').split('-');
        if (parts.length !== 3) {
            return iso || '';
        }
        return parts[2] + ' ' + MONTHS[parseInt(parts[1], 10) - 1] + ' ' + parts[0];
    }

    function plural(count, word) {
        return count + ' ' + word + (count === 1 ? '' : 's');
    }

    // "https://www.paypal.me/max/" → "paypal.me/max"
    function shortLink(link) {
        return link.replace(/^https?:\/\//i, '').replace(/^www\./i, '').replace(/\/+$/, '');
    }

    function typeInfo(key) {
        for (var i = 0; i < TYPES.length; i++) {
            if (TYPES[i].key === key) {
                return TYPES[i];
            }
        }
        return UNKNOWN_TYPE;
    }

    function personKey(name) {
        return (name || '').trim().toLowerCase();
    }

    // ── Settings (filters + debt switches), kept per browser ──

    // Archived orders are left out unless "Include archived orders" is switched on
    function emptyFilters() {
        return {payee: {}, type: {}, paypal: {}, wero: {}, from: '', to: '', archived: false, unpaid: false};
    }

    function loadSettings() {
        try {
            var saved = JSON.parse(window.localStorage.getItem(STORAGE_KEY) || 'null');
            if (!saved) {
                return;
            }
            FACETS.forEach(function (facet) {
                (Array.isArray(saved[facet]) ? saved[facet] : []).forEach(function (key) {
                    filters[facet][key] = true;
                });
            });
            filters.from = typeof saved.from === 'string' ? saved.from : '';
            filters.to = typeof saved.to === 'string' ? saved.to : '';
            filters.archived = saved.archived === true;
            filters.unpaid = saved.unpaid === true;
            debtsOn = saved.debts === true;
            owedOn = saved.owed === true;
            shareDetail = saved.shareDetail === 'orders' ? 'orders' : 'people';
        } catch (e) {
            // Blocked storage or broken entry: start without filters
        }
    }

    function saveSettings() {
        var data = {
            from: filters.from, to: filters.to, archived: filters.archived, unpaid: filters.unpaid,
            debts: debtsOn, owed: owedOn, shareDetail: shareDetail
        };
        FACETS.forEach(function (facet) {
            data[facet] = Object.keys(filters[facet]);
        });
        try {
            window.localStorage.setItem(STORAGE_KEY, JSON.stringify(data));
        } catch (e) {
            // Private mode: the filters then last until the page is left
        }
    }

    function hasAny(set) {
        return Object.keys(set).length > 0;
    }

    // ── Filtering ──

    function inDateRange(iso) {
        return (!filters.from || iso >= filters.from) && (!filters.to || iso <= filters.to);
    }

    function isArchived(p) {
        return p.status === 'ARCHIVED';
    }

    function archiveOk(p) {
        return filters.archived || !isArchived(p);
    }

    // Amounts not paid yet only count while "Include amounts not paid yet" is on
    function unpaidOk(p) {
        return filters.unpaid || !p.open;
    }

    function inPool(p) {
        return archiveOk(p) && unpaidOk(p);
    }

    function matches(p) {
        return inPool(p) && matchesFilters(p);
    }

    // All filters except the archive switch. No chip selected in a group = no restriction.
    // Link chips work across both link groups: with any link selected, only payments
    // made through a selected link count.
    function matchesFilters(p) {
        if (hasAny(filters.payee) && !filters.payee[p.payeeKey]) {
            return false;
        }
        if (p.open) {
            // Not paid yet, so the payment type is unknown: the type filter doesn't apply,
            // and the link filters match the order's PayPal or Wero link
            if (hasAny(filters.paypal) || hasAny(filters.wero)) {
                var viaOrderLink = (p.paypalLink && filters.paypal[p.paypalLink] === true)
                    || (p.weroLink && filters.wero[p.weroLink] === true);
                if (!viaOrderLink) {
                    return false;
                }
            }
            return inDateRange(p.orderDate);
        }
        if (hasAny(filters.type) && !filters.type[p.typeKey]) {
            return false;
        }
        if (hasAny(filters.paypal) || hasAny(filters.wero)) {
            var viaLink = (p.typeKey === 'PAYPAL' && filters.paypal[p.linkKey] === true)
                || (p.typeKey === 'WERO' && filters.wero[p.linkKey] === true);
            if (!viaLink) {
                return false;
            }
        }
        return inDateRange(p.orderDate);
    }

    // Amounts owed to the viewer: "Paid by" picks the person who owes it
    function owedMatches(o) {
        return (!hasAny(filters.payee) || filters.payee[o.debtorKey] === true) && inDateRange(o.orderDate);
    }

    function debtMatches(d) {
        return (!hasAny(filters.payee) || filters.payee[d.payeeKey] === true) && inDateRange(d.orderDate);
    }

    // ── Filter chips ──

    function payeeOptions(pool, withOwed) {
        var seen = {};
        var options = [];
        function add(name) {
            var key = personKey(name);
            if (key && !seen[key]) {
                seen[key] = true;
                options.push({key: key, label: name.trim()});
            }
        }
        pool.forEach(function (p) { add(p.paidBy); });
        debts.forEach(function (d) { add(d.payee); });
        if (withOwed) {
            owed.forEach(function (o) { add(o.debtor); });
        }
        return options.sort(function (a, b) {
            return a.label.localeCompare(b.label, undefined, {sensitivity: 'base'});
        });
    }

    function typeOptions() {
        var options = TYPES.slice();
        if (payments.some(function (p) { return p.typeKey === UNKNOWN_TYPE.key; })) {
            options.push(UNKNOWN_TYPE);
        }
        return options;
    }

    function linkOptions(type, pool) {
        var seen = {};
        var options = [];
        pool.forEach(function (p) {
            // Paid: the link the payment went through; not paid yet: the order's link
            var key = p.open ? ((type === 'PAYPAL' ? p.paypalLink : p.weroLink) || null)
                : (p.typeKey === type ? p.linkKey : null);
            if (key !== null && !seen[key]) {
                seen[key] = true;
                options.push(key
                    ? {key: key, label: shortLink(key), title: key}
                    : {key: '', label: 'No link', title: 'Paid via ' + typeInfo(type).label + ' on an order without a link'});
            }
        });
        // Links alphabetically, "No link" last
        return options.sort(function (a, b) {
            if (!a.key || !b.key) {
                return a.key ? -1 : (b.key ? 1 : 0);
            }
            return a.label.localeCompare(b.label);
        });
    }

    // Forget remembered chips that no longer exist, so no invisible filter hides payments
    function prune(facet, options) {
        var valid = {};
        options.forEach(function (o) { valid[o.key] = true; });
        Object.keys(filters[facet]).forEach(function (key) {
            if (!valid[key]) {
                delete filters[facet][key];
            }
        });
    }

    function renderFacet(facet, containerId, options) {
        var box = byId(containerId);
        box.textContent = '';
        options.forEach(function (opt, i) {
            var id = 'calc-' + facet + '-' + i;
            var input = el('input', {type: 'checkbox', className: 'btn-check', id: id, autocomplete: 'off'});
            input.checked = filters[facet][opt.key] === true;
            input.addEventListener('change', function () {
                if (input.checked) {
                    filters[facet][opt.key] = true;
                } else {
                    delete filters[facet][opt.key];
                }
                saveSettings();
                renderList();
            });
            var label = el('label', {
                className: 'btn btn-sm btn-outline-secondary calc-chip',
                htmlFor: id,
                title: opt.title || opt.label
            }, [opt.icon ? el('i', {className: 'bi ' + opt.icon + ' me-1'}) : null, opt.label]);
            box.appendChild(input);
            box.appendChild(label);
        });
        if (!options.length) {
            box.appendChild(el('span', {className: 'text-muted small'}, ['–']));
        }
    }

    function facetOptions(pool, withOwed) {
        return {
            payee: payeeOptions(pool, withOwed),
            type: typeOptions(),
            paypal: linkOptions('PAYPAL', pool),
            wero: linkOptions('WERO', pool)
        };
    }

    function renderFilters() {
        // Remembered chips are only forgotten when they no longer exist at all ...
        var all = facetOptions(payments, true);
        FACETS.forEach(function (facet) { prune(facet, all[facet]); });
        saveSettings();

        // ... but only chips from the shown payments are offered (plus any still selected),
        // so archived orders and unpaid amounts don't add chips while they are hidden
        var shown = facetOptions(payments.filter(inPool), owedOn);
        var facets = {};
        FACETS.forEach(function (facet) {
            var offered = {};
            shown[facet].forEach(function (o) { offered[o.key] = true; });
            facets[facet] = all[facet].filter(function (o) {
                return offered[o.key] || filters[facet][o.key] === true;
            });
        });

        renderFacet('payee', 'calcFacetPayee', facets.payee);
        renderFacet('type', 'calcFacetType', facets.type);
        renderFacet('paypal', 'calcFacetPaypal', facets.paypal);
        renderFacet('wero', 'calcFacetWero', facets.wero);

        // Link groups only when there is something to pick
        byId('calcFilterPaypal').classList.toggle('d-none', !facets.paypal.length);
        byId('calcFilterWero').classList.toggle('d-none', !facets.wero.length);
        byId('calcLinkHint').classList.toggle('d-none', !facets.paypal.length && !facets.wero.length);

        byId('calcDateFrom').value = filters.from;
        byId('calcDateTo').value = filters.to;

        // Switches only when there is something to switch on
        byId('calcUnpaidToggle').checked = filters.unpaid;
        byId('calcFilterUnpaid').classList.toggle('d-none', !filters.unpaid && !payments.some(function (p) { return p.open; }));
        byId('calcArchivedToggle').checked = filters.archived;
        byId('calcFilterArchive').classList.toggle('d-none', !filters.archived && !payments.some(isArchived));
    }

    // ── Payments, grouped by order ──

    function setExcluded(payment, off) {
        if (off) {
            excluded[payment.id] = true;
        } else {
            delete excluded[payment.id];
        }
    }

    function openLink(orderId, place) {
        return el('a', {
            href: orderUrl + orderId,
            target: '_blank',
            rel: 'noopener',
            className: 'calc-open',
            title: 'Open order in a new tab',
            'aria-label': 'Open order ' + place + ' in a new tab'
        }, [el('i', {className: 'bi bi-box-arrow-up-right'})]);
    }

    // "PayPal", "Wero", "Cash" — or "Not paid yet" for amounts still owed
    function methodLabel(p) {
        if (p.open) {
            return el('span', {className: 'calc-method calc-unpaid', title: 'Not paid yet: still owes this amount'},
                [el('i', {className: 'bi bi-hourglass-split me-1'}), 'Not paid yet']);
        }
        var type = typeInfo(p.typeKey);
        var via = 'Paid via ' + type.label + (p.typeKey !== 'CASH' && p.linkKey ? ' to ' + shortLink(p.linkKey) : '');
        return el('span', {className: 'calc-method', title: via},
            [el('i', {className: 'bi ' + type.icon + ' me-1'}), type.label]);
    }

    function renderOrder(group) {
        var o = group[0];
        var id = 'calc-order-' + o.orderId;
        var meta = [formatDate(o.orderDate), 'Created by ' + o.owner];
        if (personKey(o.paidBy) !== personKey(o.owner)) {
            meta.push('Paid by ' + o.paidBy);
        }

        var checkbox = el('input', {type: 'checkbox', className: 'form-check-input calc-check', id: id});
        var amountEl = el('span', {className: 'calc-amount fw-semibold'});
        var head = el('div', {className: 'calc-order-head'}, [
            checkbox,
            el('label', {className: 'calc-order-title', htmlFor: id}, [
                el('span', {className: 'fw-semibold'}, [o.place]),
                o.status === 'ARCHIVED'
                    ? el('span', {className: 'order-status-badge badge-archived ms-2'}, ['Archived'])
                    : null,
                el('span', {className: 'calc-meta'}, [meta.join(' · ')])
            ]),
            openLink(o.orderId, o.place),
            amountEl
        ]);

        var view = {head: head, checkbox: checkbox, amountEl: amountEl, rows: []};
        var list = el('ul', {className: 'calc-rows'});
        group.forEach(function (p) {
            var rowId = 'calc-payment-' + p.id;
            var cb = el('input', {type: 'checkbox', className: 'form-check-input calc-check', id: rowId});
            var row = el('li', {className: 'calc-row' + (p.open ? ' calc-row-unpaid' : '')}, [
                cb,
                el('label', {className: 'calc-row-label', htmlFor: rowId}, [
                    el('span', {className: 'calc-name'}, [p.participant]),
                    methodLabel(p)
                ]),
                el('span', {className: 'calc-amount'}, [money(p.amountCents)])
            ]);
            cb.addEventListener('change', function () {
                setExcluded(p, !cb.checked);
                update();
            });
            list.appendChild(row);
            view.rows.push({payment: p, row: row, checkbox: cb});
        });

        // Ticks or unticks every payment of the order (a half-ticked order becomes fully ticked)
        checkbox.addEventListener('change', function () {
            view.rows.forEach(function (r) { setExcluded(r.payment, !checkbox.checked); });
            update();
        });

        orderViews.push(view);
        return el('div', {className: 'calc-order'}, [head, list]);
    }

    // Number of active filters, shown next to "Filter" (useful while the block is collapsed)
    function renderFilterCount() {
        var count = (filters.from ? 1 : 0) + (filters.to ? 1 : 0) + (filters.archived ? 1 : 0) + (filters.unpaid ? 1 : 0);
        FACETS.forEach(function (facet) { count += Object.keys(filters[facet]).length; });
        var badge = byId('calcFilterCount');
        badge.textContent = count;
        badge.classList.toggle('d-none', count === 0);
        badge.title = plural(count, 'active filter');
    }

    function renderList() {
        renderFilterCount();
        var visible = payments.filter(matches);
        var groups = [];
        var byOrder = {};
        visible.forEach(function (p) {
            if (!byOrder[p.orderId]) {
                byOrder[p.orderId] = [];
                groups.push(byOrder[p.orderId]);
            }
            byOrder[p.orderId].push(p);
        });

        var box = byId('calcOrders');
        box.textContent = '';
        orderViews = [];
        groups.forEach(function (group) { box.appendChild(renderOrder(group)); });

        byId('calcEmpty').classList.toggle('d-none', groups.length > 0);
        byId('calcEmpty').textContent = payments.length
            ? 'No payments match these filters.'
            : 'No payments yet.';
        byId('calcSelectAll').disabled = !groups.length;
        byId('calcSelectNone').disabled = !groups.length;
        var hiddenArchived = filters.archived ? 0
            : payments.filter(function (p) { return isArchived(p) && matchesFilters(p); }).length;
        var unpaidCount = visible.filter(function (p) { return p.open; }).length;
        byId('calcMatchInfo').textContent = plural(visible.length - unpaidCount, 'payment')
            + (unpaidCount ? ' + ' + unpaidCount + ' not paid yet' : '')
            + ' in ' + plural(groups.length, 'order')
            + (hiddenArchived ? ' · ' + hiddenArchived + ' from archived orders hidden' : '');

        renderDebts();
        renderOwed();
        update();
    }

    // ── Own open debts ──

    function renderDebts() {
        byId('calcDebtsSection').classList.toggle('d-none', !debts.length);
        byId('calcDebtsToggle').checked = debtsOn;
        byId('calcDebtsPayeeHint').classList.toggle('d-none', !hasAny(filters.payee));

        var visible = debts.filter(debtMatches);
        var list = byId('calcDebtList');
        list.textContent = '';
        debtViews = [];
        visible.forEach(function (d) {
            var id = 'calc-debt-' + d.orderId;
            var cb = el('input', {type: 'checkbox', className: 'form-check-input calc-check', id: id});
            var row = el('li', {className: 'calc-row'}, [
                cb,
                el('label', {className: 'calc-row-label', htmlFor: id}, [
                    el('span', {className: 'calc-name'}, [d.place]),
                    el('span', {className: 'calc-method'}, [formatDate(d.orderDate) + ' · to ' + d.payee])
                ]),
                openLink(d.orderId, d.place),
                el('span', {className: 'calc-amount'}, [money(d.amountCents, true)])
            ]);
            cb.addEventListener('change', function () {
                if (cb.checked) {
                    delete excludedDebts[d.orderId];
                } else {
                    excludedDebts[d.orderId] = true;
                }
                update();
            });
            list.appendChild(row);
            debtViews.push({debt: d, row: row, checkbox: cb});
        });

        list.classList.toggle('d-none', !debtsOn || !visible.length);
        byId('calcDebtsEmpty').classList.toggle('d-none', !debtsOn || visible.length > 0);
    }

    // ── What others still owe me ──

    function renderOwed() {
        byId('calcOwedSection').classList.toggle('d-none', !owed.length);
        byId('calcOwedToggle').checked = owedOn;
        byId('calcOwedPayeeHint').classList.toggle('d-none', !hasAny(filters.payee));

        var visible = owed.filter(owedMatches);
        var list = byId('calcOwedList');
        list.textContent = '';
        owedViews = [];
        visible.forEach(function (o) {
            var id = 'calc-owed-' + o.id;
            var cb = el('input', {type: 'checkbox', className: 'form-check-input calc-check', id: id});
            var row = el('li', {className: 'calc-row'}, [
                cb,
                el('label', {className: 'calc-row-label', htmlFor: id}, [
                    el('span', {className: 'calc-name'}, [o.place]),
                    el('span', {className: 'calc-method'}, [formatDate(o.orderDate) + ' · from ' + o.debtor])
                ]),
                openLink(o.orderId, o.place),
                el('span', {className: 'calc-amount'}, [money(-o.amountCents)])
            ]);
            cb.addEventListener('change', function () {
                if (cb.checked) {
                    delete excludedOwed[o.id];
                } else {
                    excludedOwed[o.id] = true;
                }
                update();
            });
            list.appendChild(row);
            owedViews.push({item: o, row: row, checkbox: cb});
        });

        list.classList.toggle('d-none', !owedOn || !visible.length);
        byId('calcOwedEmpty').classList.toggle('d-none', !owedOn || visible.length > 0);
    }

    // ── Totals ──

    function adjustmentCents() {
        var value = parseFloat(String(byId('calcAdjust').value || '').replace(',', '.'));
        return isFinite(value) ? Math.round(value * 100) : 0;
    }

    // What the adjustment is for, e.g. "cash handed over on Friday" (one line, trimmed)
    function adjustmentNote() {
        return String(byId('calcAdjustNote').value || '').replace(/\s+/g, ' ').trim();
    }

    // What is ticked right now and what it adds up to. The footer and the shared
    // summary both come from here, so they always show the same total.
    function collect() {
        var s = {
            orders: [], debts: [], owed: [],
            paymentCount: 0, paymentsTotal: 0,
            unpaidCount: 0, unpaidTotal: 0,
            debtsTotal: 0, owedTotal: 0,
            adjustment: adjustmentCents(),
            adjustmentNote: adjustmentNote()
        };
        orderViews.forEach(function (view) {
            var rows = view.rows.map(function (r) { return r.payment; })
                .filter(function (p) { return !excluded[p.id]; });
            var sum = 0;
            rows.forEach(function (p) {
                sum += p.amountCents;
                if (p.open) {
                    s.unpaidCount++;
                    s.unpaidTotal += p.amountCents;
                } else {
                    s.paymentCount++;
                    s.paymentsTotal += p.amountCents;
                }
            });
            if (rows.length) {
                s.orders.push({order: rows[0], rows: rows, amountCents: sum});
            }
        });
        if (debtsOn) {
            debtViews.forEach(function (view) {
                if (!excludedDebts[view.debt.orderId]) {
                    s.debts.push(view.debt);
                    s.debtsTotal += view.debt.amountCents;
                }
            });
        }
        if (owedOn) {
            owedViews.forEach(function (view) {
                if (!excludedOwed[view.item.id]) {
                    s.owed.push(view.item);
                    s.owedTotal += view.item.amountCents;
                }
            });
        }
        // The viewer's own debts are added (paid along with the rest),
        // what others owe the viewer is subtracted
        s.total = s.paymentsTotal + s.unpaidTotal + s.debtsTotal - s.owedTotal + s.adjustment;
        s.empty = !s.orders.length && !s.debts.length && !s.owed.length && !s.adjustment;
        s.counterpart = counterpart(s);
        return s;
    }

    // Whom the total is settled with: the one person behind everything ticked (who
    // advanced the money for the payments, whom the viewer's debts are to, who owes
    // the viewer). null if that is several people, or the viewer themselves: payments
    // for the viewer's own orders aren't passed on to anybody.
    function counterpart(s) {
        var people = {};
        function add(name) {
            var key = personKey(name);
            if (key && !people[key]) {
                people[key] = name.trim();
            }
        }
        s.orders.forEach(function (o) {
            o.rows.forEach(function (p) { add(p.paidBy); });
        });
        s.debts.forEach(function (d) { add(d.payee); });
        s.owed.forEach(function (o) { add(o.debtor); });
        var keys = Object.keys(people);
        return keys.length === 1 && keys[0] !== personKey(userName) ? people[keys[0]] : null;
    }

    // Who pays whom, in words, so a negative total needs no thinking: a positive
    // total is paid by the viewer, a negative one to the viewer. "me" is how the
    // viewer is called: "You" in the dialog, the name in the shared summary.
    function payoutText(s, me) {
        var other = s.counterpart;
        var you = me === 'You';
        if (s.total > 0) {
            return me + (you ? ' pay' : ' pays') + (other ? ' ' + other : '');
        }
        if (s.total < 0) {
            return other ? other + ' pays ' + (you ? 'you' : me) : me + (you ? ' get' : ' gets');
        }
        return 'Nothing to pay';
    }

    function update() {
        orderViews.forEach(function (view) {
            var included = 0;
            var sum = 0;
            view.rows.forEach(function (r) {
                var on = !excluded[r.payment.id];
                r.checkbox.checked = on;
                r.row.classList.toggle('calc-off', !on);
                if (on) {
                    included++;
                    sum += r.payment.amountCents;
                }
            });
            view.checkbox.checked = included === view.rows.length;
            view.checkbox.indeterminate = included > 0 && included < view.rows.length;
            view.head.classList.toggle('calc-off', included === 0);
            view.amountEl.textContent = money(sum);
        });
        debtViews.forEach(function (view) {
            var on = !excludedDebts[view.debt.orderId];
            view.checkbox.checked = on;
            view.row.classList.toggle('calc-off', !on);
        });
        owedViews.forEach(function (view) {
            var on = !excludedOwed[view.item.id];
            view.checkbox.checked = on;
            view.row.classList.toggle('calc-off', !on);
        });

        var s = collect();
        byId('calcPaymentCount').textContent = '(' + s.paymentCount + ')';
        byId('calcPaymentsTotal').textContent = money(s.paymentsTotal);
        byId('calcUnpaidLine').classList.toggle('d-none', !filters.unpaid);
        byId('calcUnpaidCount').textContent = '(' + s.unpaidCount + ')';
        byId('calcUnpaidTotal').textContent = money(s.unpaidTotal);
        byId('calcDebtsLine').classList.toggle('d-none', !debtsOn);
        byId('calcDebtCount').textContent = '(' + s.debts.length + ')';
        byId('calcDebtsTotal').textContent = money(s.debtsTotal, true);
        byId('calcOwedLine').classList.toggle('d-none', !owedOn);
        byId('calcOwedCount').textContent = '(' + s.owed.length + ')';
        byId('calcOwedTotal').textContent = money(-s.owedTotal);
        byId('calcAdjustLine').classList.toggle('d-none', s.adjustment === 0);
        byId('calcAdjustTotal').textContent = money(s.adjustment, true);
        byId('calcAdjustNoteText').textContent = s.adjustmentNote;
        byId('calcAdjustLine').title = s.adjustmentNote;
        byId('calcTotal').textContent = money(s.total);
        byId('calcTotal').classList.toggle('text-danger', s.total < 0);
        byId('calcPayoutLine').classList.toggle('d-none', s.total === 0);
        byId('calcPayoutText').textContent = payoutText(s, 'You');
        byId('calcPayoutAmount').textContent = money(Math.abs(s.total));

        // Nothing ticked: nothing to share
        var shareBtn = byId('calcShareOpen');
        shareBtn.disabled = s.empty;
        shareBtn.title = s.empty
            ? 'Tick something first, then share a summary of it'
            : 'Share a short summary of what is ticked and the total';
        if (shareMode) {
            renderShare(); // the data was reloaded while the preview is open
        }
    }

    // ── Share: a short summary for the person being paid ──
    //
    // Only what is ticked, grouped like in the dialog, and how it adds up to the total:
    // no filters, links, checkboxes or unticked rows. Drawn on a canvas as a PNG (shows
    // up as a picture in chats) and also offered as plain text.

    var SHARE_WIDTH = 560;           // CSS pixels; the PNG is drawn at twice that
    var SHARE_SCALE = 2;
    var SHARE_MAX_AREA = 16000000;   // canvas pixels; mobile Safari refuses larger canvases
    var SHARE_MAX_SIDE = 32000;
    var SHARE_FONT = 'system-ui, -apple-system, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif';
    // Always light, whatever look the viewer uses: it is sent to someone else
    var INK = {
        paper: '#ffffff', text: '#212529', soft: '#495057', muted: '#6c757d',
        rule: '#dee2e6', ruleSoft: '#eef0f2', unpaid: '#b45309', negative: '#dc3545',
        payout: '#3f4cc0', payoutBg: '#eef0fd',
        accent: '#667eea', accent2: '#764ba2'
    };
    // Part of logo.png with the dish and the lettering, as fractions of the image
    var LOGO_CROP = {x: 0.06, y: 0.14, w: 0.88, h: 0.68};
    var LOGO_HEIGHT = 60;

    var logoUrl = modalEl.getAttribute('data-logo');
    var logo = null;                 // Image, set once it has loaded
    var share = {token: 0, blob: null, file: null, url: null, name: '', text: ''};

    function pad2(n) {
        return (n < 10 ? '0' : '') + n;
    }

    function isoToday() {
        var d = new Date();
        return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate());
    }

    // The payment type next to a person; nothing for old rows without one
    function shareMethod(p) {
        if (p.open) {
            return 'not paid yet';
        }
        return p.typeKey === UNKNOWN_TYPE.key ? '' : typeInfo(p.typeKey).label;
    }

    // What the summary says, independent of how it is shown (image or text)
    function summaryDoc(s, withPeople) {
        var doc = {
            title: 'Payment summary',
            subtitle: (userName ? 'from ' + userName + ' · ' : '') + formatDate(isoToday()),
            sections: [],
            parts: [],
            total: money(s.total),
            negative: s.total < 0,
            payout: payoutText(s, userName || 'Me'),
            payoutAmount: s.total ? money(Math.abs(s.total)) : ''
        };
        if (s.orders.length) {
            doc.sections.push({
                title: 'Orders',
                items: s.orders.map(function (o) {
                    var count = o.rows.length;
                    return {
                        title: o.order.place,
                        meta: formatDate(o.order.orderDate)
                            + (withPeople ? '' : ' · ' + (count === 1 ? '1 person' : count + ' people')),
                        amount: money(o.amountCents),
                        rows: !withPeople ? [] : o.rows.map(function (p) {
                            return {name: p.participant, note: shareMethod(p), unpaid: p.open, amount: money(p.amountCents)};
                        })
                    };
                })
            });
        }
        if (s.debts.length) {
            doc.sections.push({
                title: 'My debts',
                items: s.debts.map(function (d) {
                    return {title: d.place, meta: formatDate(d.orderDate) + ' · to ' + d.payee,
                        amount: money(d.amountCents, true), rows: []};
                })
            });
        }
        if (s.owed.length) {
            doc.sections.push({
                title: 'Owed to me',
                items: s.owed.map(function (o) {
                    return {title: o.place, meta: formatDate(o.orderDate) + ' · from ' + o.debtor,
                        amount: money(-o.amountCents), rows: []};
                })
            });
        }

        // How the total comes together; a single part would only repeat the total.
        // The adjustment is listed nowhere else, so it always shows.
        var parts = [];
        if (s.paymentCount) {
            parts.push({label: 'Payments (' + s.paymentCount + ')', amount: money(s.paymentsTotal)});
        }
        if (s.unpaidCount) {
            parts.push({label: 'Not paid yet (' + s.unpaidCount + ')', amount: money(s.unpaidTotal)});
        }
        if (s.debts.length) {
            parts.push({label: 'My debts (' + s.debts.length + ')', amount: money(s.debtsTotal, true)});
        }
        if (s.owed.length) {
            parts.push({label: 'Owed to me (' + s.owed.length + ')', amount: money(-s.owedTotal)});
        }
        if (s.adjustment) {
            parts.push({label: 'Adjustment', note: s.adjustmentNote, amount: money(s.adjustment, true)});
        }
        doc.parts = parts.length > 1 || s.adjustment ? parts : [];
        return doc;
    }

    function summaryText(doc) {
        var lines = [doc.title + ' – ' + doc.subtitle, ''];
        doc.sections.forEach(function (section) {
            lines.push(section.title + ':');
            section.items.forEach(function (item) {
                lines.push('• ' + item.title + ' (' + item.meta + '): ' + item.amount);
                item.rows.forEach(function (row) {
                    lines.push('    – ' + row.name + (row.note ? ' (' + row.note + ')' : '') + ': ' + row.amount);
                });
            });
            lines.push('');
        });
        doc.parts.forEach(function (part) {
            lines.push(part.label + (part.note ? ' (' + part.note + ')' : '') + ': ' + part.amount);
        });
        lines.push('Total: ' + doc.total);
        lines.push('→ ' + doc.payout + (doc.payoutAmount ? ' ' + doc.payoutAmount : ''));
        return lines.join('\n');
    }

    // Cuts text to the width with "…", by characters (not UTF-16 halves of an emoji)
    function fitText(ctx, text, maxWidth) {
        if (ctx.measureText(text).width <= maxWidth) {
            return text;
        }
        var chars = Array.from(text);
        var lo = 0;
        var hi = chars.length;
        while (lo < hi) {
            var mid = (lo + hi + 1) >> 1;
            if (ctx.measureText(chars.slice(0, mid).join('') + '…').width <= maxWidth) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return chars.slice(0, lo).join('').replace(/\s+$/, '') + '…';
    }

    // Breaks text into lines that fit the width, at spaces; whatever doesn't fit into
    // maxLines ends up on the last line, cut with "…"
    function wrapText(ctx, text, maxWidth, maxLines) {
        var words = text.split(' ');
        var lines = [];
        var line = '';
        while (words.length) {
            var candidate = line ? line + ' ' + words[0] : words[0];
            if (!line || ctx.measureText(candidate).width <= maxWidth) {
                line = candidate;
                words.shift();
            } else {
                lines.push(line);
                line = '';
            }
        }
        if (line) {
            lines.push(line);
        }
        if (lines.length > maxLines) {
            lines = lines.slice(0, maxLines - 1).concat([lines.slice(maxLines - 1).join(' ')]);
        }
        return lines.map(function (l) { return fitText(ctx, l, maxWidth); });
    }

    // Lays out the summary and, with draw set, paints it; returns the height in CSS pixels.
    // Called once to measure (on a throwaway canvas) and once to draw.
    function paintSummary(ctx, doc, draw) {
        var W = SHARE_WIDTH;
        var L = 28;          // left edge of the text
        var R = W - 28;      // right edge, amounts are aligned to it
        var y = 0;

        function font(size, weight, style) {
            ctx.font = (style ? style + ' ' : '') + (weight || 400) + ' ' + size + 'px ' + SHARE_FONT;
        }
        function width(text) {
            return ctx.measureText(text).width;
        }
        function text(str, x, baseline, color, align) {
            if (draw) {
                ctx.fillStyle = color;
                ctx.textAlign = align || 'left';
                ctx.fillText(str, x, baseline);
            }
        }
        function rule(top, color, height) {
            if (draw) {
                ctx.fillStyle = color;
                ctx.fillRect(L, top, R - L, height || 1);
            }
        }

        // Accent band in the app's colours
        if (draw) {
            var band = ctx.createLinearGradient(0, 0, W, 0);
            band.addColorStop(0, INK.accent);
            band.addColorStop(1, INK.accent2);
            ctx.fillStyle = band;
            ctx.fillRect(0, 0, W, 6);
        }
        y = 28;

        // Header: logo, title, from whom and when
        var x = L;
        if (logo) {
            var sw = logo.naturalWidth * LOGO_CROP.w;
            var sh = logo.naturalHeight * LOGO_CROP.h;
            var lw = Math.round(LOGO_HEIGHT * sw / sh);
            if (draw) {
                ctx.drawImage(logo, logo.naturalWidth * LOGO_CROP.x, logo.naturalHeight * LOGO_CROP.y, sw, sh,
                    L, y - 4, lw, LOGO_HEIGHT);
            }
            x += lw + 16;
        }
        font(22, 700);
        text(fitText(ctx, doc.title, R - x), x, y + 22, INK.text);
        font(14);
        text(fitText(ctx, doc.subtitle, R - x), x, y + 44, INK.muted);
        y += LOGO_HEIGHT + 16;

        doc.sections.forEach(function (section) {
            font(11, 700);
            if ('letterSpacing' in ctx) {
                ctx.letterSpacing = '1px';
            }
            text(section.title.toUpperCase(), L, y + 12, INK.muted);
            if ('letterSpacing' in ctx) {
                ctx.letterSpacing = '0px';
            }
            y += 19;
            rule(y, INK.rule);
            y += 1;

            section.items.forEach(function (item, i) {
                if (i > 0) {
                    rule(y, INK.ruleSoft);
                }
                y += 9;
                font(15, 700);
                var amountWidth = width(item.amount);
                var titleWidth = width(item.title);
                var room = R - L - amountWidth - 16;
                text(item.amount, R, y + 15, INK.text, 'right');
                font(13);
                var metaWidth = width(item.meta);
                if (titleWidth + 10 + metaWidth <= room) {
                    // Title and date on one line
                    font(15, 700);
                    text(item.title, L, y + 15, INK.text);
                    font(13);
                    text(item.meta, L + titleWidth + 10, y + 15, INK.muted);
                    y += 22;
                } else {
                    // Too long: the date goes below the title
                    font(15, 700);
                    text(fitText(ctx, item.title, room), L, y + 15, INK.text);
                    font(13);
                    text(fitText(ctx, item.meta, room), L, y + 34, INK.muted);
                    y += 41;
                }

                item.rows.forEach(function (row) {
                    var left = L + 16;
                    font(14);
                    var rowAmountWidth = width(row.amount);
                    text(row.amount, R, y + 15, INK.soft, 'right');
                    var space = R - left - rowAmountWidth - 16;
                    font(13);
                    var noteWidth = row.note ? width(row.note) + 8 : 0;
                    font(14);
                    var name = fitText(ctx, row.name, Math.max(space - noteWidth, space / 2));
                    text(name, left, y + 15, INK.text);
                    if (row.note) {
                        var noteLeft = left + width(name) + 8;
                        font(13);
                        text(fitText(ctx, row.note, left + space - noteLeft), noteLeft, y + 15,
                            row.unpaid ? INK.unpaid : INK.muted);
                    }
                    y += 22;
                });
                y += 5;
            });
            y += 14;
        });

        // How it adds up
        doc.parts.forEach(function (part) {
            font(14);
            var labelWidth = width(part.label);
            var amountWidth = width(part.amount);
            text(part.label, L, y + 15, INK.muted);
            text(part.amount, R, y + 15, INK.soft, 'right');
            if (part.note) {
                // The adjustment's note, in italics: next to the label if it fits, else below
                var noteLeft = L + labelWidth + 8;
                font(14, 400, 'italic');
                if (width(part.note) <= R - amountWidth - 16 - noteLeft) {
                    text(part.note, noteLeft, y + 15, INK.soft);
                } else {
                    font(13, 400, 'italic');
                    wrapText(ctx, part.note, R - L, 2).forEach(function (line) {
                        y += 19;
                        text(line, L, y + 15, INK.soft);
                    });
                }
            }
            y += 22;
        });
        if (doc.parts.length) {
            y += 4;
        }

        rule(y, INK.text, 2);
        y += 14;
        font(20, 700);
        text('Total', L, y + 20, INK.text);
        text(doc.total, R, y + 20, doc.negative ? INK.negative : INK.text, 'right');
        y += 20 + 14;

        // Who pays whom, as a highlighted line right below the total
        var boxHeight = 44;
        if (draw) {
            ctx.fillStyle = INK.payoutBg;
            if (ctx.roundRect) {
                ctx.beginPath();
                ctx.roundRect(L, y, R - L, boxHeight, 10);
                ctx.fill();
            } else {
                ctx.fillRect(L, y, R - L, boxHeight);
            }
        }
        font(16, 700);
        var payoutWidth = doc.payoutAmount ? width(doc.payoutAmount) : 0;
        if (doc.payoutAmount) {
            text(doc.payoutAmount, R - 14, y + 28, INK.payout, 'right');
        }
        text(fitText(ctx, '→ ' + doc.payout, R - L - 28 - payoutWidth - (payoutWidth ? 16 : 0)),
            L + 14, y + 28, INK.payout);
        return y + boxHeight + 24;
    }

    function drawSummary(doc) {
        var height = paintSummary(document.createElement('canvas').getContext('2d'), doc, false);
        // Long lists are drawn smaller instead of failing on the canvas size limit
        var scale = Math.min(SHARE_SCALE,
            Math.sqrt(SHARE_MAX_AREA / (SHARE_WIDTH * height)), SHARE_MAX_SIDE / height);
        var canvas = document.createElement('canvas');
        canvas.width = Math.floor(SHARE_WIDTH * scale);
        canvas.height = Math.floor(height * scale);
        var ctx = canvas.getContext('2d');
        ctx.scale(scale, scale);
        ctx.fillStyle = INK.paper;
        ctx.fillRect(0, 0, SHARE_WIDTH, height);
        ctx.textBaseline = 'alphabetic';
        paintSummary(ctx, doc, true);
        return canvas;
    }

    // The logo is loaded on the first share; until then (or if it fails) there is none
    function withLogo(callback) {
        if (logo || !logoUrl || withLogo.failed) {
            callback();
            return;
        }
        var img = new Image();
        img.onload = function () {
            logo = img;
            callback();
        };
        img.onerror = function () {
            withLogo.failed = true;
            callback();
        };
        img.src = logoUrl;
    }

    function canShareFile() {
        try {
            return !!(share.file && navigator.canShare && navigator.share && navigator.canShare({files: [share.file]}));
        } catch (e) {
            return false;
        }
    }

    function canCopyImage() {
        return !!(window.ClipboardItem && navigator.clipboard && navigator.clipboard.write);
    }

    // Buttons stay disabled while the image is being drawn, so nothing outdated is sent
    function setShareReady(ready) {
        ['calcShareSend', 'calcShareCopy', 'calcShareText'].forEach(function (id) {
            byId(id).disabled = !ready;
        });
        var download = byId('calcShareDownload');
        download.classList.toggle('disabled', !ready);
        download.setAttribute('aria-disabled', String(!ready));
    }

    function renderShare() {
        var token = ++share.token;
        setShareReady(false);
        withLogo(function () {
            if (token !== share.token) {
                return;
            }
            var doc = summaryDoc(collect(), shareDetail === 'people');
            share.text = summaryText(doc);
            drawSummary(doc).toBlob(function (blob) {
                if (token !== share.token) {
                    return;
                }
                if (!blob) {
                    flash(byId('calcShareDownload'), 'Image failed', true);
                    return;
                }
                if (share.url) {
                    URL.revokeObjectURL(share.url);
                }
                share.blob = blob;
                share.url = URL.createObjectURL(blob);
                share.name = 'payment-summary-' + isoToday() + '.png';
                try {
                    share.file = new File([blob], share.name, {type: 'image/png'});
                } catch (e) {
                    share.file = null; // old browsers without the File constructor
                }

                var image = byId('calcShareImage');
                image.src = share.url;
                image.alt = share.text;
                var download = byId('calcShareDownload');
                download.href = share.url;
                download.setAttribute('download', share.name);
                // On phones the share sheet can copy the image itself, so one button less
                var canShare = canShareFile();
                var touch = window.matchMedia && window.matchMedia('(pointer: coarse)').matches;
                byId('calcShareSend').classList.toggle('d-none', !canShare);
                byId('calcShareCopy').classList.toggle('d-none', !canCopyImage() || (canShare && touch));
                setShareReady(true);
            }, 'image/png');
        });
    }

    // Short feedback in the button itself ("Copied", "Copy failed")
    function flash(button, message, failed) {
        var label = button.querySelector('span');
        if (!label) {
            return;
        }
        if (!button.hasAttribute('data-label')) {
            button.setAttribute('data-label', label.textContent);
        }
        label.textContent = message;
        button.classList.toggle('calc-flash-ok', !failed);
        button.classList.toggle('calc-flash-failed', !!failed);
        window.clearTimeout(button.flashTimer);
        button.flashTimer = window.setTimeout(function () {
            label.textContent = button.getAttribute('data-label');
            button.classList.remove('calc-flash-ok', 'calc-flash-failed');
        }, 2000);
    }

    // Clipboard API where allowed (HTTPS), otherwise the old way via a hidden text field
    // inside the dialog (the dialog keeps the focus to itself)
    function copyText(text) {
        if (navigator.clipboard && navigator.clipboard.writeText) {
            return navigator.clipboard.writeText(text);
        }
        return new Promise(function (resolve, reject) {
            var field = el('textarea', {className: 'calc-copy-field', readOnly: true, value: text});
            modalEl.appendChild(field);
            field.select();
            var ok = false;
            try {
                ok = document.execCommand('copy');
            } catch (e) {
                ok = false;
            }
            modalEl.removeChild(field);
            if (ok) {
                resolve();
            } else {
                reject(new Error('copy failed'));
            }
        });
    }

    function showShare(on) {
        shareMode = on;
        byId('calcContent').classList.toggle('d-none', on || !loaded);
        byId('calcShareView').classList.toggle('d-none', !on);
        byId('calcIntro').classList.toggle('d-none', on);
        byId('calcSummary').classList.toggle('d-none', on);
        byId('calcShareActions').classList.toggle('d-none', !on);
        byId('calcTitleMain').classList.toggle('d-none', on);
        byId('calcTitleShare').classList.toggle('d-none', !on);
        byId('calcShareOpen').classList.toggle('d-none', on);
        byId('calcShareBack').classList.toggle('d-none', !on);
        byId(shareDetail === 'orders' ? 'calcShareDetailOrders' : 'calcShareDetailPeople').checked = true;
        modalEl.querySelector('.modal-body').scrollTop = 0;
        var visible = modalEl.classList.contains('show'); // not while the dialog closes
        if (on) {
            renderShare();
            byId('calcShareBack').focus();
        } else {
            share.token++; // drop an image that is still being drawn
            if (visible) {
                byId('calcShareOpen').focus();
            }
        }
    }

    // ── Loading ──

    function showState(state) {
        if (state === 'error' && shareMode) {
            showShare(false);
        }
        byId('calcLoading').classList.toggle('d-none', state !== 'loading');
        byId('calcError').classList.toggle('d-none', state !== 'error');
        byId('calcContent').classList.toggle('d-none', state !== 'content' || shareMode);
        byId('calcShareOpen').classList.toggle('d-none', state !== 'content' || shareMode);
    }

    function preparePayment(p) {
        p.payeeKey = personKey(p.paidBy);
        p.typeKey = p.open ? 'OPEN' : (p.method || UNKNOWN_TYPE.key);
        p.linkKey = p.typeKey === 'PAYPAL' ? (p.paypalLink || '')
            : (p.typeKey === 'WERO' ? (p.weroLink || '') : '');
        return p;
    }

    function prepareOwed(o) {
        o.debtorKey = personKey(o.debtor);
        return o;
    }

    function prepareDebt(d) {
        d.payeeKey = personKey(d.payee);
        return d;
    }

    // Fetched every time the dialog opens, so new payments show up; unticked
    // payments stay unticked as long as the page is open.
    function load() {
        if (loading) {
            return;
        }
        loading = true;
        if (!loaded) {
            showState('loading');
        }
        fetch(dataUrl, {credentials: 'same-origin', cache: 'no-store', headers: {Accept: 'application/json'}})
            .then(function (res) {
                var type = res.headers.get('Content-Type') || '';
                // An expired session ends up on the login page (HTML) instead of JSON
                if (!res.ok || type.indexOf('json') < 0) {
                    throw new Error('Unexpected response: ' + res.status);
                }
                return res.json();
            })
            .then(function (data) {
                payments = (data.payments || []).map(preparePayment);
                debts = (data.debts || []).map(prepareDebt);
                owed = (data.owedToMe || []).map(prepareOwed);
                loaded = true;
                renderFilters();
                renderList();
                showState('content');
            })
            .catch(function () {
                showState('error');
            })
            .then(function () {
                loading = false;
            });
    }

    // ── Wiring ──

    loadSettings();

    // On phones the filters would fill the whole screen: start with them collapsed
    if (window.matchMedia && window.matchMedia('(max-width: 575.98px)').matches) {
        byId('calcFilterBody').classList.remove('show');
        byId('calcFilterToggle').setAttribute('aria-expanded', 'false');
    }

    modalEl.addEventListener('show.bs.modal', load);

    byId('calcResetFilters').addEventListener('click', function () {
        filters = emptyFilters();
        saveSettings();
        renderFilters();
        renderList();
    });

    ['calcDateFrom', 'calcDateTo'].forEach(function (id) {
        byId(id).addEventListener('change', function () {
            filters.from = byId('calcDateFrom').value;
            filters.to = byId('calcDateTo').value;
            saveSettings();
            renderList();
        });
    });

    byId('calcSelectAll').addEventListener('click', function () {
        orderViews.forEach(function (view) {
            view.rows.forEach(function (r) { setExcluded(r.payment, false); });
        });
        update();
    });

    byId('calcSelectNone').addEventListener('click', function () {
        orderViews.forEach(function (view) {
            view.rows.forEach(function (r) { setExcluded(r.payment, true); });
        });
        update();
    });

    byId('calcUnpaidToggle').addEventListener('change', function () {
        filters.unpaid = byId('calcUnpaidToggle').checked;
        saveSettings();
        renderFilters();
        renderList();
    });

    byId('calcArchivedToggle').addEventListener('change', function () {
        filters.archived = byId('calcArchivedToggle').checked;
        saveSettings();
        renderFilters();
        renderList();
    });

    byId('calcOwedToggle').addEventListener('change', function () {
        owedOn = byId('calcOwedToggle').checked;
        saveSettings();
        renderFilters(); // the people who owe the viewer become "Paid by" chips
        renderList();
    });

    byId('calcDebtsToggle').addEventListener('change', function () {
        debtsOn = byId('calcDebtsToggle').checked;
        saveSettings();
        renderDebts();
        update();
    });

    byId('calcAdjust').addEventListener('input', update);
    byId('calcAdjustNote').addEventListener('input', update);

    // Share
    byId('calcShareOpen').addEventListener('click', function () {
        showShare(true);
    });

    byId('calcShareBack').addEventListener('click', function () {
        showShare(false);
    });

    // Next time the dialog opens with the list again
    modalEl.addEventListener('hidden.bs.modal', function () {
        if (shareMode) {
            showShare(false);
        }
    });

    ['calcShareDetailPeople', 'calcShareDetailOrders'].forEach(function (id) {
        byId(id).addEventListener('change', function () {
            shareDetail = byId('calcShareDetailOrders').checked ? 'orders' : 'people';
            saveSettings();
            renderShare();
        });
    });

    // The file is ready before the click: Safari only shares right inside the click
    byId('calcShareSend').addEventListener('click', function () {
        var button = this;
        if (!canShareFile()) {
            return;
        }
        navigator.share({files: [share.file], title: 'Payment summary'}).catch(function (e) {
            if (!e || e.name !== 'AbortError') {
                flash(button, 'Sharing failed', true);
            }
        });
    });

    byId('calcShareCopy').addEventListener('click', function () {
        var button = this;
        if (!share.blob) {
            return;
        }
        var item;
        try {
            item = new window.ClipboardItem({'image/png': share.blob});
        } catch (e) {
            flash(button, 'Copy failed', true);
            return;
        }
        navigator.clipboard.write([item]).then(function () {
            flash(button, 'Copied');
        }, function () {
            flash(button, 'Copy failed', true);
        });
    });

    byId('calcShareText').addEventListener('click', function () {
        var button = this;
        copyText(share.text).then(function () {
            flash(button, 'Copied');
        }, function () {
            flash(button, 'Copy failed', true);
        });
    });

    byId('calcShareDownload').addEventListener('click', function (e) {
        if (!share.url) {
            e.preventDefault();
        }
    });

    // Shortcut Alt+C (⌥C on a Mac, where e.key is "ç" — hence the check on e.code)
    document.addEventListener('keydown', function (e) {
        if (!e.altKey || e.ctrlKey || e.metaKey || e.shiftKey) {
            return;
        }
        if (e.code !== 'KeyC' && (e.key || '').toLowerCase() !== 'c') {
            return;
        }
        var otherDialog = document.querySelector('.modal.show');
        if (otherDialog && otherDialog !== modalEl) {
            return;
        }
        e.preventDefault();
        modal.show();
    });

    // Link: /orders/dashboard?calculator opens the dialog right away. The parameter
    // is then removed, so reloading the page doesn't open it again.
    (function openFromUrl() {
        var url;
        try {
            url = new URL(window.location.href);
        } catch (e) {
            return;
        }
        if (!url.searchParams.has(URL_PARAM)) {
            return;
        }
        url.searchParams.delete(URL_PARAM);
        if (window.history.replaceState) {
            window.history.replaceState(window.history.state, '', url.pathname + url.search + url.hash);
        }
        modal.show();
    })();
})();
