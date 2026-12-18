import { dayMonth, formatMoney, monthName, parseMoney, weekdayDayMonth } from './date-format.util';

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
