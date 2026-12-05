// Restaurant select of the order forms (fragments/restaurant-select.html): the name field
// for a new restaurant, a hint when that name is already in the list, and the restaurants
// of the chosen location listed first.
(function () {
    var select = document.getElementById('restaurantId');
    if (!select) return;
    var section = document.getElementById('newRestaurantSection');
    var nameInput = document.getElementById('newRestaurantName');
    var exists = document.getElementById('newRestaurantExists');
    var existsText = document.getElementById('newRestaurantExistsText');
    var location = document.querySelector('select[name="location"]');
    var match = null;

    function norm(text) {
        return (text || '').trim().replace(/\s+/g, ' ').toLowerCase();
    }

    function update() {
        var isNew = select.value === 'new';
        section.hidden = !isNew;
        nameInput.required = isNew;
        checkExisting();
    }

    // A name that is already in the list (preferably at the chosen location): pick that
    // one instead of adding a second "Pizza Palace"
    function checkExisting() {
        var name = norm(nameInput.value);
        var loc = location ? location.value : '';
        match = null;
        if (select.value === 'new' && name) {
            select.querySelectorAll('option[data-location]').forEach(function (option) {
                if (norm(option.textContent) === name && (!match || option.dataset.location === loc)) match = option;
            });
        }
        exists.hidden = !match;
        if (match) {
            existsText.textContent = '"' + match.textContent.trim() + '" (' + match.dataset.locationName
                + ') is already in the list.';
        }
    }

    function sortByLocation() {
        if (!location || !location.value) return;
        var group = select.querySelector('optgroup[data-location="' + location.value + '"]');
        var first = select.querySelector('optgroup');
        if (group && first && group !== first) select.insertBefore(group, first);
    }

    document.getElementById('newRestaurantPick').addEventListener('click', function (e) {
        e.preventDefault();
        if (!match) return;
        select.value = match.value;
        nameInput.value = '';
        update();
    });
    select.addEventListener('change', update);
    nameInput.addEventListener('input', checkExisting);
    if (location) {
        location.addEventListener('change', function () {
            sortByLocation();
            checkExisting();
        });
        sortByLocation();
    }
    update();
})();
