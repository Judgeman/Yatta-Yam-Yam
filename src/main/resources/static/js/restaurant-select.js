// Restaurant select of the order forms (fragments/restaurant-select.html): only the
// restaurants of the chosen location, the name field for a new restaurant, a hint when
// that name is already in the list, and the chosen restaurant's hours on the order date.
(function () {
    var select = document.getElementById('restaurantId');
    if (!select) return;
    var section = document.getElementById('newRestaurantSection');
    var nameInput = document.getElementById('newRestaurantName');
    var exists = document.getElementById('newRestaurantExists');
    var existsText = document.getElementById('newRestaurantExistsText');
    var location = document.querySelector('select[name="location"]');
    // The order's own restaurant (edit form) and location as saved
    var savedId = select.dataset.savedId || '';
    var savedLocation = location ? location.value : '';
    // All restaurants, kept aside: options can't be hidden in every browser, so the select
    // is filled with those of the chosen location
    var groups = Array.prototype.map.call(select.querySelectorAll('optgroup'), function (group) {
        return group.cloneNode(true);
    });
    var match = null;

    function norm(text) {
        return (text || '').trim().replace(/\s+/g, ' ').toLowerCase();
    }

    function restaurantOptions() {
        return select.querySelectorAll('optgroup option');
    }

    function update() {
        var isNew = select.value === 'new';
        section.hidden = !isNew;
        nameInput.required = isNew;
        checkExisting();
        showHours();
    }

    // The chosen restaurant's hours on the weekday of the order date: "Open on Monday
    // 11:30–14:30", or a warning when it's closed that day. Nothing if its hours aren't known.
    var hours = document.getElementById('restaurantHours');
    var hoursText = document.getElementById('restaurantHoursText');
    var dateInput = document.getElementById('orderDate');
    var DAY_NAMES = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];

    function showHours() {
        if (!hours) return;
        var option = select.selectedOptions[0];
        var days = option && option.dataset.hours != null ? option.dataset.hours.split('|') : null;
        var parts = dateInput ? (dateInput.value || '').split('-') : [];
        if (!days || days.length !== 7 || parts.length !== 3) {
            hours.hidden = true;
            return;
        }
        // UTC, so the browser's time zone can't shift the day; 0 = Monday
        var day = (new Date(Date.UTC(+parts[0], +parts[1] - 1, +parts[2])).getUTCDay() + 6) % 7;
        var closed = !days[day];
        hoursText.textContent = closed
            ? option.textContent.trim() + ' is closed on ' + DAY_NAMES[day] + 's.'
            : 'Open on ' + DAY_NAMES[day] + ' ' + days[day];
        hours.classList.toggle('text-warning-emphasis', closed);
        hours.classList.toggle('fw-semibold', closed);
        hours.hidden = false;
    }

    if (dateInput) {
        dateInput.addEventListener('input', showHours);
        dateInput.addEventListener('change', showHours);
    }

    // A name that is already in the list: pick that one instead of adding a second
    // "Pizza Palace" at the same location
    function checkExisting() {
        var name = norm(nameInput.value);
        match = null;
        if (select.value === 'new' && name) {
            restaurantOptions().forEach(function (option) {
                if (!match && norm(option.textContent) === name) match = option;
            });
        }
        exists.hidden = !match;
        if (match) {
            existsText.textContent = '"' + match.textContent.trim() + '"'
                + (match.dataset.locationName ? ' (' + match.dataset.locationName + ')' : '')
                + ' is already in the list.';
        }
    }

    // A restaurant fits the location if it is there or has no location. The order's own
    // restaurant stays while the order's location is kept: older orders may have one of
    // another location.
    function fits(option, loc) {
        var at = option.dataset.location || '';
        return !loc || !at || at === loc || (option.value === savedId && loc === savedLocation);
    }

    // Fills the select with the restaurants of the chosen location (all of them while no
    // location is chosen), that location's group first. The chosen restaurant stays if it
    // fits; otherwise it's "Choose a restaurant…", or "New restaurant…" when the location
    // has none or a new name is typed in. Returns whether the choice changed.
    function filterByLocation() {
        var loc = location ? location.value : '';
        var chosen = select.value;
        select.querySelectorAll('optgroup').forEach(function (group) { group.remove(); });
        groups.filter(function (g) { return g.dataset.location === loc; })
            .concat(groups.filter(function (g) { return g.dataset.location !== loc; }))
            .forEach(function (group) {
                var copy = group.cloneNode(false);
                group.querySelectorAll('option').forEach(function (option) {
                    if (fits(option, loc)) copy.appendChild(option.cloneNode(true));
                });
                if (copy.children.length) select.appendChild(copy);
            });
        select.value = chosen;
        if (select.value !== chosen) {
            select.value = !restaurantOptions().length || nameInput.value.trim() ? 'new' : '';
        }
        return select.value !== chosen;
    }

    document.getElementById('newRestaurantPick').addEventListener('click', function (e) {
        e.preventDefault();
        if (!match) return;
        select.value = match.value;
        nameInput.value = '';
        select.dispatchEvent(new Event('change'));
    });
    select.addEventListener('change', function () {
        // A restaurant chosen before the location: the order is at its location
        var option = select.selectedOptions[0];
        if (location && !location.value && option && option.dataset.location) {
            location.value = option.dataset.location;
            filterByLocation();
        }
        update();
    });
    nameInput.addEventListener('input', checkExisting);
    if (location) {
        location.addEventListener('change', function () {
            if (filterByLocation()) select.dispatchEvent(new Event('change'));
            else checkExisting();
        });
        filterByLocation();
    }
    update();
})();
