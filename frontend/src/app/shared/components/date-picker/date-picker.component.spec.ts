import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { DatePickerComponent } from './date-picker.component';

@Component({
  standalone: true,
  imports: [DatePickerComponent],
  template: `<nexo-date-picker inputId="d" [value]="value()" (valueChange)="value.set($event)" />`
})
class HostComponent {
  value = signal('2026-12-17');
}

describe('DatePickerComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  let host: HostComponent;

  beforeEach(() => {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 17, 9, 0));
    TestBed.configureTestingModule({ imports: [HostComponent], providers: [provideNoopAnimations()] });
    fixture = TestBed.createComponent(HostComponent);
    host = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => {
    document.querySelectorAll('.cdk-overlay-container').forEach(e => (e.innerHTML = ''));
    jasmine.clock().uninstall();
  });

  const trigger = () => (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('#d')!;
  const panel = () => document.querySelector<HTMLElement>('.nexo-date-panel');
  const open = () => { trigger().click(); fixture.detectChanges(); };
  const dayButton = (iso: string) => document.querySelector<HTMLButtonElement>(`.nexo-date-panel [data-iso="${iso}"]`)!;
  const key = (k: string) => {
    panel()!.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true }));
    fixture.detectChanges();
  };

  it('mostra a data por extenso', () => {
    expect(trigger().textContent).toContain('Hoje, 17 de dezembro');
    host.value.set('2026-12-16');
    fixture.detectChanges();
    expect(trigger().textContent).toContain('Ontem, 16 de dezembro');
    host.value.set('2027-01-05');
    fixture.detectChanges();
    expect(trigger().textContent).toContain('Terça, 5 de janeiro de 2027');
  });

  it('abre o mês da data, com 6 semanas, e escolhe um dia', () => {
    open();
    expect(panel()!.textContent).toContain('Dezembro 2026');
    expect(document.querySelectorAll('.nexo-date-panel .day').length).toBe(42);
    expect(dayButton('2026-12-17').classList).toContain('selected');
    dayButton('2026-12-03').click();
    fixture.detectChanges();
    expect(host.value()).toBe('2026-12-03');
    expect(panel()).toBeNull();
  });

  it('atalho Ontem e troca de mês', () => {
    open();
    (document.querySelector('[aria-label="Próximo mês"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(panel()!.textContent).toContain('Janeiro 2027');
    [...document.querySelectorAll<HTMLButtonElement>('.shortcut')].find(b => b.textContent!.includes('Ontem'))!.click();
    fixture.detectChanges();
    expect(host.value()).toBe('2026-12-16');
  });

  it('funciona pelo teclado', () => {
    open();
    key('ArrowRight');
    key('ArrowDown');
    expect(dayButton('2026-12-25').getAttribute('tabindex')).toBe('0');
    key('PageDown');
    expect(panel()!.textContent).toContain('Janeiro 2027');
    key('Escape');
    expect(panel()).toBeNull();
    expect(host.value()).toBe('2026-12-17');
  });
});
