const HEALTH_INTERVAL_MS = 5000;
const SEAT_CLASS = { FREE: 'free', BOOKED: 'booked', DOUBLE_BOOKED: 'double' };

let eventId = null;

async function refreshHealth() {
  let components = {};
  try {
    const res = await fetch('/actuator/health');
    components = (await res.json()).components ?? {};
  } catch {
  }
  document.querySelectorAll('#health li').forEach(li => {
    const status = components[li.dataset.component]?.status;
    li.classList.toggle('up', status === 'UP');
    li.classList.toggle('down', status !== 'UP');
    li.title = status ?? 'unreachable';
  });
}

async function api(path, options = {}) {
  const res = await fetch(path, {
    ...options,
    headers: { 'Content-Type': 'application/json', ...options.headers },
  });
  const body = await res.json().catch(() => null);
  if (!res.ok) {
    throw new Error(body?.detail ?? body?.message ?? `${res.status} ${res.statusText}`);
  }
  return body;
}

function renderSummary(summary) {
  document.getElementById('event-name').textContent = summary.name;
  document.getElementById('sum-capacity').textContent = summary.capacity;
  document.getElementById('sum-available').textContent = summary.available;
  document.getElementById('sum-sold').textContent = summary.sold;
  const oversold = document.getElementById('sum-oversold');
  oversold.textContent = summary.oversold;
  oversold.classList.toggle('bad', summary.oversold > 0);
  const capacity = document.getElementById('capacity');
  if (document.activeElement !== capacity) {
    capacity.value = summary.capacity;
  }
  const stat = document.getElementById('stat-oversold');
  stat.textContent = summary.oversold;
  stat.classList.toggle('bad', summary.oversold > 0);
}

function renderSeats(seats) {
  const grid = document.getElementById('seat-grid');
  grid.replaceChildren(...seats.map(seat => {
    const el = document.createElement('div');
    el.className = `seat ${SEAT_CLASS[seat.status]}`;
    el.textContent = seat.number;
    el.title = `Seat ${seat.number}: ${seat.bookings} booking(s)`;
    if (seat.bookings > 1) {
      const badge = document.createElement('span');
      badge.className = 'badge';
      badge.textContent = `×${seat.bookings}`;
      el.append(badge);
    }
    return el;
  }));
}

async function loadEvent() {
  const [summary, seats] = await Promise.all([
    api(`/api/events/${eventId}`),
    api(`/api/events/${eventId}/seats`),
  ]);
  renderSummary(summary);
  renderSeats(seats);
}

async function onReset(e) {
  e.preventDefault();
  const button = e.target.querySelector('button');
  const error = document.getElementById('reset-error');
  const capacity = Number(document.getElementById('capacity').value);
  button.disabled = true;
  error.hidden = true;
  try {
    await api(`/api/events/${eventId}/reset`, {
      method: 'POST',
      body: JSON.stringify({ capacity }),
    });
    await loadEvent();
  } catch (err) {
    error.textContent = err.message;
    error.hidden = false;
  } finally {
    button.disabled = false;
  }
}

async function onBuy(e) {
  e.preventDefault();
  const button = e.target.querySelector('button');
  const message = document.getElementById('buy-message');
  const qty = Number(document.getElementById('qty').value);
  button.disabled = true;
  message.hidden = true;
  try {
    const { seats } = await api('/api/bookings', {
      method: 'POST',
      body: JSON.stringify({ eventId, qty, strategy: document.getElementById('strategy').value }),
    });
    message.textContent = `Booked seat ${seats.join(', ')}`;
    message.classList.remove('error');
  } catch (err) {
    message.textContent = err.message;
    message.classList.add('error');
  }
  message.hidden = false;
  try {
    await loadEvent();
  } finally {
    button.disabled = false;
  }
}

function renderMetrics(status) {
  const values = {
    rps: status.requestsPerSecond,
    avg: `${status.avgLatencyMs} ms`,
    p95: `${status.p95LatencyMs} ms`,
    'in-flight': status.inFlight,
    booked: status.booked,
    rejected: status.rejected,
    failed: status.failed,
    retries: status.retries,
    'gave-up': status.gaveUp,
  };
  Object.entries(values).forEach(([name, value]) => {
    document.getElementById(`stat-${name}`).textContent = status.users ? value : '—';
  });
  document.getElementById('stat-failed').classList.toggle('bad', status.failed > 0);
  document.querySelectorAll('.controls button').forEach(button => {
    button.disabled = status.running;
  });
  if (status.users) {
    const message = document.getElementById('simulation-message');
    message.textContent = `${status.running ? 'Running' : 'Finished'}: ${status.completed} / ${status.users} requests`;
    message.classList.remove('error');
    message.hidden = false;
  }
}

async function onSimulate(e) {
  e.preventDefault();
  const button = e.target.querySelector('button');
  const value = id => Number(document.getElementById(id).value);
  button.disabled = true;
  try {
    await api('/api/simulations', {
      method: 'POST',
      body: JSON.stringify({
        eventId,
        users: value('users'),
        qty: value('sim-qty'),
        spreadSeconds: value('spread'),
        strategy: document.getElementById('strategy').value,
      }),
    });
  } catch (err) {
    const message = document.getElementById('simulation-message');
    message.textContent = err.message;
    message.classList.add('error');
    message.hidden = false;
    button.disabled = false;
  }
}

function openStream() {
  const stream = new EventSource(`/api/stream?eventId=${eventId}`);
  stream.addEventListener('open', loadEvent);
  stream.addEventListener('metrics', e => renderMetrics(JSON.parse(e.data)));
  stream.addEventListener('board', e => {
    const { summary, seats } = JSON.parse(e.data);
    renderSummary(summary);
    renderSeats(seats);
  });
}

async function init() {
  refreshHealth();
  setInterval(refreshHealth, HEALTH_INTERVAL_MS);
  document.getElementById('reset-form').addEventListener('submit', onReset);
  document.getElementById('buy-form').addEventListener('submit', onBuy);
  document.getElementById('simulation-form').addEventListener('submit', onSimulate);

  const events = await api('/api/events');
  if (events.length === 0) {
    return;
  }
  eventId = events[0].id;
  await loadEvent();
  openStream();
}

init();
