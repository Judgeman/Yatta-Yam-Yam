// Options editor of the add/edit item forms (fragments/item-options.html).
// The item's price field decides what the options are:
//   price entered  → optional extras on top, guests can add any of them  (+ €3.00)
//   price empty    → choices, guests pick exactly one at its full price  (€11.50)
(function () {
    const HINTS = {
        none: 'Optional. Add extras (e.g. salad + chicken), or leave the price empty and add choices (e.g. curry with chicken, beef or tofu).',
        extrasOnly: 'Optional. Add extras on top of the price, e.g. salad + chicken + €3.00.',
        extras: 'Extras on top of the price: guests can add any of them, e.g. salad + chicken + €3.00.',
        choices: 'No price: guests have to choose exactly one option, each with its full price, e.g. red curry with chicken €11.50.',
        missing: 'Enter a price, or leave it empty and add options to choose from.'
    };

    function filled(row) {
        return row.querySelector('[name="optionName"]').value.trim() !== ''
            || row.querySelector('[name="optionPrice"]').value.trim() !== '';
    }

    function init(editor) {
        const form = editor.closest('form');
        const priceInput = form.querySelector('input[name="price"]');
        const rows = editor.querySelector('.option-rows');
        const template = editor.querySelector('template');
        const hint = editor.querySelector('[data-option-hint]');

        function update() {
            const hasPrice = priceInput.value.trim() !== '';
            const options = Array.from(rows.children).filter(filled);

            editor.classList.toggle('options-extras', hasPrice);
            editor.querySelectorAll('.option-price-prefix').forEach(function (prefix) {
                prefix.textContent = hasPrice ? '+ €' : '€';
            });
            // A row someone started needs both a name and a price
            Array.from(rows.children).forEach(function (row) {
                const used = filled(row);
                row.querySelector('[name="optionName"]').required = used;
                row.querySelector('[name="optionPrice"]').required = used;
            });

            // Already ordered items keep their price (the field is required then)
            const priceLocked = priceInput.required;
            const missing = !hasPrice && !priceLocked && !priceInput.disabled && options.length === 0;
            priceInput.setCustomValidity(missing ? HINTS.missing : '');
            hint.textContent = options.length === 0
                ? (missing && priceInput.dataset.touched ? HINTS.missing : priceLocked ? HINTS.extrasOnly : HINTS.none)
                : (hasPrice || priceLocked ? HINTS.extras : HINTS.choices);
        }

        editor.querySelector('[data-add-option]').addEventListener('click', function () {
            rows.appendChild(template.content.firstElementChild.cloneNode(true));
            update();
            rows.lastElementChild.querySelector('[name="optionName"]').focus();
        });
        rows.addEventListener('click', function (e) {
            const remove = e.target.closest('[data-remove-option]');
            if (!remove) return;
            remove.closest('.option-row').remove();
            update();
        });
        rows.addEventListener('input', update);
        priceInput.addEventListener('input', function () {
            priceInput.dataset.touched = 'true';
            update();
        });
        update();
    }

    document.querySelectorAll('[data-option-editor]').forEach(init);
})();
