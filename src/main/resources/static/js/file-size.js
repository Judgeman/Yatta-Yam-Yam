// Upload size check for image fields (onchange="checkFileSize(this, 100)"): a file over
// maxMB is cleared again, the form's #fileSizeError message shown and its submit button
// disabled until a smaller file is picked. Used on the order page and the item and
// contact forms.
function checkFileSize(input, maxMB) {
    const form = input.closest('form');
    const error = form.querySelector('#fileSizeError') || document.getElementById('fileSizeError');
    const submitBtn = form.querySelector('button[type="submit"]');
    if (input.files.length > 0) {
        const sizeMB = input.files[0].size / (1024 * 1024);
        if (sizeMB > maxMB) {
            if (error) error.style.display = 'block';
            input.value = '';
            if (submitBtn) submitBtn.disabled = true;
        } else {
            if (error) error.style.display = 'none';
            if (submitBtn) submitBtn.disabled = false;
        }
    }
}
