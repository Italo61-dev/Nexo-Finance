import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MoneyInputDirective } from './money-input.directive';

@Component({
  standalone: true,
  imports: [MoneyInputDirective, ReactiveFormsModule],
  template: `
    <input id="plain" type="text" nexoMoneyInput [value]="text()" (input)="text.set($any($event.target).value)">
    <input id="form" type="text" nexoMoneyInput [allowNegative]="true" [formControl]="control">
  `
})
class HostComponent {
  readonly text = signal('');
  readonly control = new FormControl('', { nonNullable: true });
}

describe('MoneyInputDirective', () => {
  let fixture: ComponentFixture<HostComponent>;

  function type(id: string, value: string): HTMLInputElement {
    const input = fixture.nativeElement.querySelector(`#${id}`) as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    return input;
  }

  beforeEach(() => {
    fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();
  });

  it('entrega o valor já arrumado para o componente', () => {
    const input = type('plain', '12a34');
    expect(input.value).toBe('12,34');
    expect(fixture.componentInstance.text()).toBe('12,34');
  });

  it('entrega o valor já arrumado para o formulário', () => {
    type('form', '-123456');
    expect(fixture.componentInstance.control.value).toBe('-1.234,56');
  });

  it('usa teclado numérico no celular', () => {
    const input = fixture.nativeElement.querySelector('#plain') as HTMLInputElement;
    expect(input.getAttribute('inputmode')).toBe('numeric');
  });

  it('bloqueia letras no teclado', () => {
    const input = fixture.nativeElement.querySelector('#plain') as HTMLInputElement;
    const letter = new KeyboardEvent('keydown', { key: 'a', cancelable: true });
    const digit = new KeyboardEvent('keydown', { key: '5', cancelable: true });
    input.dispatchEvent(letter);
    input.dispatchEvent(digit);
    expect(letter.defaultPrevented).toBeTrue();
    expect(digit.defaultPrevented).toBeFalse();
  });
});
