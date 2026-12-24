import { Directive, ElementRef, inject, input, OnInit } from '@angular/core';
import { maskMoneyInput } from '../../core/utils/date-format.util';

/**
 * Campo de valor em reais: só aceita números, digitados da direita para a esquerda
 * (1-2-3-4 vira 12,34), com teclado numérico no celular.
 *
 * Arruma o texto antes dos outros ouvintes de "input" do campo, então quem lê o valor
 * (o próprio componente ou um formControlName) já recebe "12,34".
 */
@Directive({
  selector: 'input[nexoMoneyInput]',
  standalone: true,
  host: {
    '[attr.inputmode]': 'allowNegative() ? "text" : "numeric"',
    '(focus)': 'moveCaretToEnd()',
    '(click)': 'moveCaretToEnd()',
    '(keydown)': 'onKeydown($event)'
  }
})
export class MoneyInputDirective implements OnInit {
  /** Aceita "-" para deixar o valor negativo (ex.: saldo de conta). */
  readonly allowNegative = input(false);

  private readonly el = inject<ElementRef<HTMLInputElement>>(ElementRef).nativeElement;

  ngOnInit(): void {
    // Captura no próprio campo: roda antes dos ouvintes do template e do formulário.
    this.el.addEventListener('input', () => this.mask(), { capture: true });
  }

  onKeydown(event: KeyboardEvent): void {
    if (event.ctrlKey || event.metaKey || event.altKey || event.key.length !== 1) return;
    const allowed = /\d/.test(event.key) || (this.allowNegative() && event.key === '-');
    if (!allowed) event.preventDefault();
  }

  moveCaretToEnd(): void {
    const end = this.el.value.length;
    // Espera o navegador posicionar o cursor do clique e depois manda para o fim.
    setTimeout(() => this.el.setSelectionRange?.(end, end));
  }

  private mask(): void {
    const masked = maskMoneyInput(this.el.value, this.allowNegative());
    if (masked !== this.el.value) this.el.value = masked;
    const end = masked.length;
    this.el.setSelectionRange?.(end, end);
  }
}
