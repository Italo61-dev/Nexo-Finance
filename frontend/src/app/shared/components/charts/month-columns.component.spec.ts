import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MonthColumnsComponent } from './month-columns.component';
import { MonthTotals } from '../../../core/models/report.models';

describe('MonthColumnsComponent', () => {
  let fixture: ComponentFixture<MonthColumnsComponent>;
  const months: MonthTotals[] = [
    { month: '2026-11', income: 4000, expense: 3200 },
    { month: '2026-12', income: 5000, expense: 6100 }
  ];

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [MonthColumnsComponent] });
    fixture = TestBed.createComponent(MonthColumnsComponent);
    fixture.componentRef.setInput('months', months);
    fixture.detectChanges();
  });

  const el = () => fixture.nativeElement as HTMLElement;

  it('usa um eixo só, com passos redondos até acima do maior valor', () => {
    const component = fixture.componentInstance;
    expect(component.ticks()).toEqual([0, 2000, 4000, 6000, 8000]);
    expect(component.height(6100)).toBeCloseTo(76.25);
    expect(Array.from(el().querySelectorAll('.tick')).map(t => t.textContent?.trim())).toEqual(['0', '2 mil', '4 mil', '6 mil', '8 mil']);
  });

  it('mostra os meses com legenda e destaca o atual', () => {
    expect(Array.from(el().querySelectorAll('.labels span')).map(t => t.textContent?.trim())).toEqual(['nov', 'dez']);
    expect(el().querySelector('.labels span.current')?.textContent?.trim()).toBe('dez');
    expect(el().textContent).toContain('Entradas');
    expect(el().textContent).toContain('Saídas');
  });

  it('tocar num mês mostra entradas, saídas e saldo', () => {
    (el().querySelectorAll('.month')[1] as HTMLButtonElement).click();
    fixture.detectChanges();
    const tip = (el().querySelector('.tip')?.textContent ?? '').replace(/\s/g, ' ');
    expect(tip).toContain('Dezembro de 2026');
    expect(tip).toContain('R$ 5.000,00');
    expect(tip).toContain('R$ 6.100,00');
    expect(el().querySelector('.tip-row.balance.negative')).not.toBeNull();
  });

  it('"Ver em tabela" mostra todos os valores sem depender da cor', () => {
    (el().querySelector('.table-toggle') as HTMLButtonElement).click();
    fixture.detectChanges();
    const rows = Array.from(el().querySelectorAll('tbody tr')).map(r => (r.textContent ?? '').replace(/\s+/g, ' ').trim());
    expect(rows[0]).toContain('Nov 2026');
    expect(rows[0]).toContain('R$ 800,00');
    expect(el().querySelector('.plot')).toBeNull();
  });
});
