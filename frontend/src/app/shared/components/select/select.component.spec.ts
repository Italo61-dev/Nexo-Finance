import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { SelectComponent, SelectOption } from './select.component';

@Component({
  standalone: true,
  imports: [SelectComponent],
  template: `<nexo-select inputId="s" placeholder="Escolha" [options]="options" [value]="value()" (valueChange)="value.set($event)" />`
})
class HostComponent {
  options: SelectOption<number | null>[] = [
    { value: null, label: 'Sem conta' },
    { value: 1, label: 'Conta salário', hint: 'Itaú', icon: 'account_balance' },
    { value: 2, label: 'Poupança', disabled: true },
    { value: 3, label: 'Roxinho', icon: 'credit_card' }
  ];
  value = signal<number | null>(1);
}

describe('SelectComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  let host: HostComponent;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [HostComponent], providers: [provideNoopAnimations()] });
    fixture = TestBed.createComponent(HostComponent);
    host = fixture.componentInstance;
    fixture.detectChanges();
  });

  const trigger = () => (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('#s')!;
  const options = () => [...document.querySelectorAll<HTMLElement>('.nexo-select-option')];
  const key = (k: string) => {
    trigger().dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true }));
    fixture.detectChanges();
  };

  afterEach(() => document.querySelectorAll('.cdk-overlay-container').forEach(e => (e.innerHTML = '')));

  it('mostra o valor escolhido com a dica', () => {
    expect(trigger().textContent).toContain('Conta salário');
    expect(trigger().textContent).toContain('Itaú');
    expect(trigger().getAttribute('aria-expanded')).toBe('false');
  });

  it('abre ao clicar, marca a opção atual e escolhe outra', () => {
    trigger().click();
    fixture.detectChanges();
    expect(trigger().getAttribute('aria-expanded')).toBe('true');
    expect(options().length).toBe(4);
    expect(options()[1].getAttribute('aria-selected')).toBe('true');
    options()[3].click();
    fixture.detectChanges();
    expect(host.value()).toBe(3);
    expect(options().length).toBe(0);
  });

  it('não escolhe opção desativada', () => {
    trigger().click();
    fixture.detectChanges();
    options()[2].click();
    expect(host.value()).toBe(1);
  });

  it('funciona pelo teclado e pula as desativadas', () => {
    key('ArrowDown');
    expect(options().length).toBe(4);
    key('ArrowDown');
    key('Enter');
    expect(host.value()).toBe(3);
    key('Enter');
    key('Escape');
    expect(options().length).toBe(0);
    expect(host.value()).toBe(3);
  });

  it('pula para a opção pela letra digitada', () => {
    key('Enter');
    key('s');
    key('Enter');
    expect(host.value()).toBeNull();
  });
});
