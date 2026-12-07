// Opening hours in the restaurant form (restaurant-edit.html): add and remove time ranges per
// day, take over the day before's hours, and say what's missing before the form is sent.
(function () {
    var editor = document.getElementById('openingHours');
    if (!editor) return;
    var template = document.getElementById('hoursRangeTemplate');
    var clearAll = document.getElementById('clearHours');
    var maxRanges = parseInt(editor.dataset.maxRanges, 10) || 3;
    var days = Array.prototype.slice.call(editor.querySelectorAll('.hours-day'));

    function ranges(day) {
        return Array.prototype.slice.call(day.querySelectorAll('.hours-range'));
    }

    function addRange(day, opens, closes) {
        var row = template.content.firstElementChild.cloneNode(true);
        var name = day.querySelector('.hours-day-name').title;
        row.querySelector('[name="hoursDay"]').value = day.dataset.day;
        row.querySelector('[name="hoursOpens"]').value = opens || '';
        row.querySelector('[name="hoursOpens"]').setAttribute('aria-label', name + ', opens');
        row.querySelector('[name="hoursCloses"]').value = closes || '';
        row.querySelector('[name="hoursCloses"]').setAttribute('aria-label', name + ', closes');
        day.querySelector('.hours-ranges').appendChild(row);
        return row;
    }

    // A range needs both times, and they can't be the same; the browser then says so on sending
    function check(row) {
        var opens = row.querySelector('[name="hoursOpens"]');
        var closes = row.querySelector('[name="hoursCloses"]');
        opens.setCustomValidity(!opens.value && closes.value ? 'When does it open? Or remove this time range.' : '');
        closes.setCustomValidity(opens.value && !closes.value ? 'When does it close? Or remove this time range.'
            : opens.value && opens.value === closes.value ? 'It can\'t close when it opens.' : '');
    }

    function update() {
        var any = days.some(function (day) { return ranges(day).length > 0; });
        days.forEach(function (day, i) {
            var count = ranges(day).length;
            var closed = day.querySelector('.hours-closed');
            closed.hidden = count > 0;
            closed.textContent = any ? closed.dataset.closed : closed.dataset.unknown;
            day.classList.toggle('hours-day-closed', any && count === 0);
            day.querySelector('[data-add-range]').hidden = count >= maxRanges;
            var copy = day.querySelector('[data-copy-previous]');
            if (copy) copy.hidden = ranges(days[i - 1]).length === 0;
            ranges(day).forEach(check);
        });
        clearAll.hidden = !any;
    }

    editor.addEventListener('click', function (e) {
        var day = e.target.closest('.hours-day');
        if (!day) return;
        if (e.target.closest('[data-add-range]')) {
            addRange(day).querySelector('[name="hoursOpens"]').focus();
        } else if (e.target.closest('[data-remove-range]')) {
            e.target.closest('.hours-range').remove();
        } else if (e.target.closest('[data-copy-previous]')) {
            var previous = days[days.indexOf(day) - 1];
            ranges(day).forEach(function (row) { row.remove(); });
            ranges(previous).forEach(function (row) {
                addRange(day, row.querySelector('[name="hoursOpens"]').value,
                    row.querySelector('[name="hoursCloses"]').value);
            });
        } else {
            return;
        }
        update();
    });
    editor.addEventListener('input', function (e) {
        var row = e.target.closest('.hours-range');
        if (row) check(row);
    });
    clearAll.addEventListener('click', function () {
        if (!confirm('Remove all opening hours?')) return;
        editor.querySelectorAll('.hours-range').forEach(function (row) { row.remove(); });
        update();
    });

    update();
})();
