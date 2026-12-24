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

/** Valor para um campo de dinheiro: "1.234,50"; negativo com "-" só se permitido. */
export function formatMoneyInput(value: number | string | null | undefined): string {
  const number = Number(value);
  if (value == null || value === '' || !Number.isFinite(number)) return '';
  const text = Math.abs(number).toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  return number < 0 ? `-${text}` : text;
}

/**
 * Campo de dinheiro estilo app de banco: fica só com os números e os lê como centavos
 * ("1234" vira "12,34"). Com allowNegative, um número ímpar de "-" deixa o valor negativo.
 */
export function maskMoneyInput(raw: string, allowNegative = false, maxDigits = 11): string {
  const digits = raw.replace(/\D/g, '').replace(/^0+/, '').slice(0, maxDigits);
  if (!digits) return '';
  const negative = allowNegative && (raw.match(/-/g)?.length ?? 0) % 2 === 1;
  return formatMoneyInput((negative ? -1 : 1) * Number(digits) / 100);
}

export function formatMoney(value: number): string {
  return value.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL', maximumFractionDigits: value % 1 ? 2 : 0 });
}

/** Valor em reais sempre com centavos: "R$ 120,50", "R$ 50,00". */
export function formatCurrency(value: number): string {
  return value.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL', minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

/** Data local de hoje (ou deslocada em dias) em "AAAA-MM-DD". */
export function isoDate(offsetDays = 0, from: Date = new Date()): string {
  const date = new Date(from.getFullYear(), from.getMonth(), from.getDate() + offsetDays);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

/** Soma meses a um "AAAA-MM". */
export function addMonths(month: string, delta: number): string {
  const [year, m] = month.split('-').map(Number);
  const date = new Date(year, m - 1 + delta, 1);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
}

/** "Dezembro de 2026" */
export function monthLabel(month: string): string {
  return `${capitalize(monthName(month))} de ${month.split('-')[0]}`;
}

/** "Quinta, 17 de dezembro" */
export function longDay(iso: string): string {
  const label = parseIsoDate(iso).toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' });
  return capitalize(label.replace('-feira', ''));
}
