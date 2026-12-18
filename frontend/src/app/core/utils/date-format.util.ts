const MONTHS = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
const WEEKDAYS = ['dom', 'seg', 'ter', 'qua', 'qui', 'sex', 'sáb'];

/** Lê "AAAA-MM-DD" sem passar por fuso horário. */
export function parseIsoDate(iso: string): Date {
  const [year, month, day] = iso.split('-').map(Number);
  return new Date(year, month - 1, day, 12);
}

/** "05/01" */
export function dayMonth(iso: string): string {
  const date = parseIsoDate(iso);
  return `${String(date.getDate()).padStart(2, '0')}/${String(date.getMonth() + 1).padStart(2, '0')}`;
}

/** "seg, 05/01" */
export function weekdayDayMonth(iso: string): string {
  return `${WEEKDAYS[parseIsoDate(iso).getDay()]}, ${dayMonth(iso)}`;
}

/** Nome do mês de uma data "AAAA-MM-DD" ou de um mês "AAAA-MM" ("janeiro"). */
export function monthName(iso: string): string {
  return MONTHS[Number(iso.split('-')[1]) - 1];
}

export function capitalize(value: string): string {
  return value.charAt(0).toUpperCase() + value.slice(1);
}

/** Converte "5.000,50" ou "5000.5" em número; null se vazio ou inválido. */
export function parseMoney(raw: string): number | null {
  const value = raw.trim();
  if (!value) return null;
  const normalized = value.includes(',') ? value.replace(/\./g, '').replace(',', '.') : value.replace(/\.(?=\d{3}(\D|$))/g, '');
  const number = Number(normalized);
  return Number.isFinite(number) ? Math.round(number * 100) / 100 : null;
}

export function formatMoney(value: number): string {
  return value.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL', maximumFractionDigits: value % 1 ? 2 : 0 });
}
