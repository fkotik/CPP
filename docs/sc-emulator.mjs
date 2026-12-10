// Эмулятор Ситуационного центра.
// Запуск (из папки docs):
//   node sc-emulator.mjs Б-2025-001 48          -> 48 часов температуры/влажности + корм по суткам
//   node sc-emulator.mjs Б-2025-001 48          -> повторный запуск: все записи окажутся дублями
//   node sc-emulator.mjs Б-2025-001 --incident  -> инцидент OPEN
//   node sc-emulator.mjs Б-2025-001 --resolve   -> тот же инцидент, статус RESOLVED
// НЕ запускай на партии DEMO-EVENTS: изменятся её контрольные числа (FCR).

const BASE = process.env.BASE_URL ?? 'http://localhost:8081';
const KEY = process.env.INTEGRATION_API_KEY ?? 'dev-sc-key-change-me';

const args = process.argv.slice(2);
const batchNumber = args.find((a) => !a.startsWith('--') && Number.isNaN(Number(a)));
const hours = Number(args.find((a) => !Number.isNaN(Number(a))) ?? 24);
const wantIncident = args.includes('--incident');
const wantResolve = args.includes('--resolve');

if (!batchNumber) {
  console.error('Укажи номер партии: node sc-emulator.mjs Б-2025-001 [часы] [--incident|--resolve]');
  process.exit(1);
}

// Отправка POST с API-ключом и печать ответа сервера
async function post(path, body) {
  const res = await fetch(BASE + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-API-Key': KEY },
    body: JSON.stringify(body),
  });
  console.log(`POST ${path} -> ${res.status}`, await res.text());
}

const round = (x, digits = 1) => Number(x.toFixed(digits));
const HOUR = 3600 * 1000;
const DAY = 24 * HOUR;

// Время ОКРУГЛЯЕМ до часа (а для корма до суток): так повторный запуск даёт те же
// measuredAt, и бэкенд обязан признать их дублями.
const lastHour = Math.floor(Date.now() / HOUR) * HOUR;
const lastDay = Math.floor(Date.now() / DAY) * DAY;

async function sendIndicators() {
  const items = [];
  for (let i = 0; i < hours; i++) {
    const at = new Date(lastHour - i * HOUR).toISOString();
    items.push({
      batchNumber, indicatorType: 'TEMPERATURE', unit: '°C', measuredAt: at,
      value: round(23 + Math.sin(i / 4) * 1.5 + Math.random() * 0.4),
    });
    items.push({
      batchNumber, indicatorType: 'HUMIDITY', unit: '%', measuredAt: at,
      value: round(60 + Math.cos(i / 5) * 5 + Math.random()),
    });
  }
  const days = Math.max(1, Math.ceil(hours / 24));
  for (let d = 0; d < days; d++) {
    items.push({
      batchNumber, indicatorType: 'FEED_CONSUMPTION', unit: 'kg',
      measuredAt: new Date(lastDay - d * DAY).toISOString(),
      value: 650 + d * 10,
    });
  }
  // Режем на пачки по 500 (лимит сервера 1000)
  for (let i = 0; i < items.length; i += 500) {
    await post('/api/integration/indicators', { items: items.slice(i, i + 500) });
  }
}

async function sendIncident(status) {
  await post('/api/integration/incidents', {
    items: [{
      externalId: `EMU-${batchNumber}-1`, // фиксированный ID: второй вызов обновит статус
      batchNumber,
      incidentType: 'TEMPERATURE_HIGH',
      description: 'Эмулятор: температура в птичнике выше нормы',
      status,
      occurredAt: new Date(lastHour).toISOString(),
    }],
  });
}

if (wantIncident) await sendIncident('OPEN');
else if (wantResolve) await sendIncident('RESOLVED');
else await sendIndicators();