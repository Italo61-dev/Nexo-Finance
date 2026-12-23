import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MonthSwitchComponent } from './month-switch.component';

describe('MonthSwitchComponent', () => {
  let fixture: ComponentFixture<MonthSwitchComponent>;
  let emitted: string[];

  beforeEach(() => {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 17, 9, 0));
    fixture = TestBed.createComponent(MonthSwitchComponent);
    emitted = [];
    fixture.componentInstance.monthChange.subscribe(month => emitted.push(month));
  });

  afterEach(() => jasmine.clock().uninstall());

  function button(label: string): HTMLButtonElement | null {
    return (fixture.nativeElement as HTMLElement).querySelector(`[aria-label="${label}"]`);
  }

  it('mostra o mês e troca com as setas, virando o ano', () => {
    fixture.componentRef.setInput('month', '2026-12');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Dezembro');
    expect(button('Voltar para o mês atual')).toBeNull();
    button('Próximo mês')!.click();
    button('Mês anterior')!.click();
    expect(emitted).toEqual(['2027-01', '2026-11']);
  });

  it('fora do mês atual, oferece voltar para hoje', () => {
    fixture.componentRef.setInput('month', '2027-03');
    fixture.detectChanges();
    button('Voltar para o mês atual')!.click();
    expect(emitted).toEqual(['2026-12']);
  });
});
