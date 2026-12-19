// Infrastructure status: polls Spring Actuator and colours the DB / Redis / Kafka dots.
// (Health is the one thing we poll; live booking data will come over SSE.)
const HEALTH_INTERVAL_MS = 5000;

async function refreshHealth() {
  let components = {};
  try {
    // Actuator answers 503 when anything is DOWN, but the body still has the details.
    const res = await fetch('/actuator/health');
    components = (await res.json()).components ?? {};
  } catch {
    // App itself unreachable: every dependency shows as down.
  }
  document.querySelectorAll('#health li').forEach(li => {
    const status = components[li.dataset.component]?.status;
    li.classList.toggle('up', status === 'UP');
    li.classList.toggle('down', status !== 'UP');
    li.title = status ?? 'unreachable';
  });
}

refreshHealth();
setInterval(refreshHealth, HEALTH_INTERVAL_MS);
