// Comfort only: every page also works without JavaScript.
// Booking page: the summary follows the date and time fields.
(function () {
    const summary = document.getElementById("slot-summary");
    const date = document.getElementById("date");
    const start = document.getElementById("start");
    const end = document.getElementById("end");
    if (!summary || !date || !start || !end) {
        return;
    }
    function update() {
        if (date.value && start.value && end.value) {
            const [year, month, day] = date.value.split("-");
            summary.textContent = `${day}/${month}/${year}, de ${start.value} à ${end.value}`;
        }
    }
    [date, start, end].forEach(field => field.addEventListener("change", update));
})();
