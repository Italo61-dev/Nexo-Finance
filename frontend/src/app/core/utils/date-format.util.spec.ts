import { dayMonth, formatMoney, formatMoneyInput, maskMoneyInput, monthName, parseMoney, weekdayDayMonth } from './date-format.util';

describe('date-format.util', () => {
  it('formata datas ISO sem erro de fuso', () => {
    expect(dayMonth('2027-01-01')).toBe('01/01');
    expect(weekdayDayMonth('2027-01-11')).toBe('seg, 11/01');
    expect(monthName('2027-03')).toBe('março');
  });

  it('entende valores em reais digitados de vários jeitos', () => {
    expect(parseMoney('5.000')).toBe(5000);
    expect(parseMoney('5.000,50')).toBe(5000.5);
    expect(parseMoney('1.234.567')).toBe(1234567);
    expect(parseMoney('2500.5')).toBe(2500.5);
    expect(parseMoney('')).toBeNull();
    expect(parseMoney('abc')).toBeNull();
  });

  it('formata reais sem centavos quando inteiros', () => {
    expect(formatMoney(5000).replace(/\s/g, ' ')).toBe('R$ 5.000');
    expect(formatMoney(5000.5).replace(/\s/g, ' ')).toBe('R$ 5.000,50');
  });
});

describe('date-format.util (lançamentos)', () => {
  it('soma meses atravessando o ano', async () => {
    const { addMonths, monthLabel, isoDate, formatCurrency } = await import('./date-format.util');
    expect(addMonths('2026-12', 1)).toBe('2027-01');
    expect(addMonths('2027-01', -1)).toBe('2026-12');
    expect(monthLabel('2027-03')).toBe('Março de 2027');
    expect(isoDate(-1, new Date(2027, 0, 1))).toBe('2026-12-31');
    expect(formatCurrency(50).replace(/\s/g, ' ')).toBe('R$ 50,00');
  });
});

describe('formatMoneyInput', () => {
  it('formata com milhar e centavos', () => {
    expect(formatMoneyInput(1234.5)).toBe('1.234,50');
    expect(formatMoneyInput('89.9')).toBe('89,90');
    expect(formatMoneyInput(-10)).toBe('-10,00');
  });

  it('fica vazio sem valor', () => {
    expect(formatMoneyInput(null)).toBe('');
    expect(formatMoneyInput('')).toBe('');
    expect(formatMoneyInput('abc')).toBe('');
  });
});

describe('maskMoneyInput', () => {
  it('lê os números como centavos, da direita para a esquerda', () => {
    expect(maskMoneyInput('1')).toBe('0,01');
    expect(maskMoneyInput('1234')).toBe('12,34');
    expect(maskMoneyInput('123456')).toBe('1.234,56');
  });

  it('ignora letras e símbolos', () => {
    expect(maskMoneyInput('12a3,4b')).toBe('12,34');
    expect(maskMoneyInput('abc')).toBe('');
    expect(maskMoneyInput('R$ 1.234,56')).toBe('1.234,56');
  });

  it('continua de onde estava ao digitar ou apagar', () => {
    expect(maskMoneyInput('12,345')).toBe('123,45');
    expect(maskMoneyInput('12,3')).toBe('1,23');
    expect(maskMoneyInput('0,0')).toBe('');
  });

  it('só aceita negativo quando permitido', () => {
    expect(maskMoneyInput('-1234')).toBe('12,34');
    expect(maskMoneyInput('-1234', true)).toBe('-12,34');
    expect(maskMoneyInput('-12,34-', true)).toBe('12,34');
  });

  it('limita o tamanho do valor', () => {
    expect(maskMoneyInput('1234567890123')).toBe('123.456.789,01');
  });
});
