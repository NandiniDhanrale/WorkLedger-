// WorkLedger UI helpers — vanilla JS only.

// Generic confirmation dialog: any form with data-confirm="message" asks before submitting.
document.addEventListener('DOMContentLoaded', () => {
  document.querySelectorAll('form[data-confirm]').forEach((form) => {
    form.addEventListener('submit', (event) => {
      if (!window.confirm(form.getAttribute('data-confirm'))) {
        event.preventDefault();
      }
    });
  });

  // Live elapsed-time ticker for the open attendance session.
  const clockEl = document.querySelector('[data-clock-in-at]');
  if (clockEl) {
    const start = new Date(clockEl.getAttribute('data-clock-in-at')).getTime();
    const breakMinutes = parseInt(clockEl.getAttribute('data-break-minutes') || '0', 10);
    const render = () => {
      const elapsed = Math.max(0, Date.now() - start - breakMinutes * 60000);
      const hours = Math.floor(elapsed / 3600000);
      const minutes = Math.floor((elapsed % 3600000) / 60000);
      clockEl.textContent = hours + 'h ' + String(minutes).padStart(2, '0') + 'm';
    };
    render();
    setInterval(render, 30000);
  }
});

// Render a bar chart from labels/minutes datasets embedded in the page.
function renderHoursChart(canvasId, labels, minutes, label) {
  const canvas = document.getElementById(canvasId);
  if (!canvas || typeof Chart === 'undefined') {
    return;
  }
  const hours = minutes.map((m) => Math.round((m / 60) * 100) / 100);
  new Chart(canvas, {
    type: 'bar',
    data: {
      labels: labels,
      datasets: [{
        label: label || 'Hours',
        data: hours,
        backgroundColor: '#2563EB',
        borderRadius: 4,
        maxBarThickness: 42
      }]
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: { legend: { display: false } },
      scales: {
        y: { beginAtZero: true, title: { display: true, text: 'Hours' } },
        x: { ticks: { autoSkip: true, maxTicksLimit: 15 } }
      }
    }
  });
}
