import { Component, ElementRef, Injector, OnInit, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { FinancialAccount, availableBalance, savedBalance } from '../../core/models/account.models';
import { AccountService } from '../../core/services/account.service';
import { formatCurrency, parseMoney, formatMoneyInput } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';

export interface BalanceDialogData {
  account: FinancialAccount;
}

/** Ajustar saldo (#126): a pessoa digita quanto tem hoje na conta. Fecha com a conta atualizada. */
@Component({
  selector: 'nexo-balance-dialog',
  standalone: true,
  imports: [MoneyInputDirective, MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule],
  template: `
    <form class="sheet" (submit)="$event.preventDefault(); save()" novalidate aria-labelledby="balanceTitle">
      <header class="sheet-header">
        <div class="sheet-heading">
          <h2 class="sheet-title" id="balanceTitle">Ajustar saldo</h2>
          <p class="sheet-caption">{{ account.name }} · hoje no app: {{ money(current) }}</p>
        </div>
        <button type="button" class="icon-btn" (click)="close()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      <div class="field">
        <span class="label" id="balanceAmountLabel">{{ saved > 0 ? 'Quanto tem na conta hoje, fora os cofrinhos?' : 'Quanto tem na conta hoje?' }}</span>
        <label class="amount" [class.negative]="negative()">
          <span class="currency">{{ negative() ? '−R$' : 'R$' }}</span>
          <input #amountInput type="text" nexoMoneyInput placeholder="0,00" autocomplete="off" aria-labelledby="balanceAmountLabel"
                 [value]="amountText()" (input)="amountText.set(value($event))" [attr.aria-invalid]="!!amountError()">
        </label>
        <div class="sign" role="group" aria-label="Saldo positivo ou negativo">
          <button type="button" class="chip" [class.active]="!negative()" (click)="negative.set(false)">Positivo</button>
          <button type="button" class="chip" [class.active]="negative()" (click)="negative.set(true)">Negativo</button>
        </div>
        @if (amountError()) { <p class="field-error" role="alert">{{ amountError() }}</p> }
      </div>

      <p class="note">
        <mat-icon aria-hidden="true">info</mat-icon>
        Confira no app do banco e digite o mesmo valor. Não cria lançamento: só acerta o ponto de partida.
      </p>
      @if (saveError()) { <p class="field-error" role="alert">{{ saveError() }}</p> }

      <div class="actions">
        <button mat-stroked-button type="button" class="cancel-btn" (click)="close()">Cancelar</button>
        <button mat-flat-button type="submit" class="save-btn" [disabled]="saving()">
          @if (saving()) { <mat-spinner diameter="18"></mat-spinner> }
          Salvar saldo
        </button>
      </div>
    </form>
  `,
  styles: [`
    :host { display: block; }
    .sheet {
      display: flex; flex-direction: column; gap: 1rem; padding: 1.25rem 1.25rem 1.5rem;
      background: var(--nexo-surface); color: var(--nexo-text-primary); font-family: var(--nexo-font-family); box-sizing: border-box;
    }
    .sheet-header { display: flex; align-items: flex-start; gap: 0.75rem; }
    .sheet-heading { flex: 1; min-width: 0; }
    .sheet-title { margin: 0; font-size: 1.1rem; font-weight: 700; }
    .sheet-caption { margin: 2px 0 0; font-size: 0.82rem; color: var(--nexo-text-muted); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .icon-btn {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0;
      width: 36px; height: 36px; border-radius: var(--nexo-radius-full);
      border: none; background: transparent; color: var(--nexo-text-secondary); cursor: pointer;
    }
    .icon-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .field { display: flex; flex-direction: column; gap: 0.5rem; }
    .label { font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .amount { display: flex; align-items: baseline; gap: 0.4rem; padding: 0.2rem 0 0.5rem; border-bottom: 2px solid var(--nexo-primary); color: var(--nexo-primary-text); }
    .amount.negative { border-color: var(--nexo-danger); color: var(--nexo-danger-text); }
    .currency { font-size: 1.1rem; font-weight: 700; }
    .amount input {
      flex: 1; min-width: 0; border: none; outline: none; background: transparent;
      font: inherit; font-size: 1.7rem; font-weight: 800; color: var(--nexo-text-primary);
    }
    .sign { display: flex; gap: 0.5rem; }
    .chip {
      min-height: 34px; padding: 0 14px; font: inherit; font-size: 0.82rem; font-weight: 600; cursor: pointer;
      color: var(--nexo-text-secondary); background: var(--nexo-surface-secondary);
      border: 1px solid var(--nexo-border); border-radius: 999px;
    }
    .chip.active { color: var(--nexo-primary-text); border-color: var(--nexo-primary); background: var(--nexo-success-bg); }
    .sign .chip:last-child.active { color: var(--nexo-danger-text); border-color: var(--nexo-danger); background: var(--nexo-danger-bg); }
    .note { display: flex; align-items: flex-start; gap: 6px; margin: 0; font-size: 0.8rem; color: var(--nexo-text-muted); line-height: 1.4; }
    .note mat-icon { font-size: 17px; width: 17px; height: 17px; flex-shrink: 0; margin-top: 1px; }
    .field-error { margin: 0; font-size: 0.8rem; color: var(--nexo-danger-text); }
    .actions { display: flex; gap: 0.6rem; justify-content: flex-end; }
    .cancel-btn, .save-btn { min-height: 46px; border-radius: 999px !important; font-weight: 700; }
    .cancel-btn { color: var(--nexo-text-secondary) !important; }
    .save-btn { background: var(--nexo-primary-fill) !important; color: #fff !important; }
    .save-btn:disabled { opacity: 0.6; }
    .save-btn mat-spinner { display: inline-block; margin-right: 0.5rem; vertical-align: middle; }
  `]
})
export class BalanceDialogComponent implements OnInit {
  private readonly data = inject<BalanceDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<BalanceDialogComponent>);
  private readonly accountService = inject(AccountService);
  private readonly injector = inject(Injector);
  private readonly amountInput = viewChild<ElementRef<HTMLInputElement>>('amountInput');

  readonly account = this.data.account;
  /** O saldo da conta inclui os cofrinhos (#177); aqui a pessoa informa só o disponível. */
  readonly saved = savedBalance(this.account);
  readonly current = availableBalance(this.account);

  readonly amountText = signal(formatMoneyInput(Math.abs(this.current)));
  readonly negative = signal(this.current < 0);
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);

  readonly amount = computed(() => {
    const value = parseMoney(this.amountText().replace('-', ''));
    return value === null ? null : (this.negative() ? -value : value);
  });
  readonly amountError = computed(() => (this.submitted() && this.amount() === null ? 'Digite um valor, ex.: 1.250,00' : null));

  ngOnInit(): void {
    afterNextRender(() => this.amountInput()?.nativeElement.select(), { injector: this.injector });
  }

  save(): void {
    this.submitted.set(true);
    const amount = this.amount();
    if (amount === null || this.saving()) return;
    this.saving.set(true);
    this.saveError.set(null);
    this.accountService.adjustBalance(this.account.id, Math.round((amount + this.saved) * 100) / 100).subscribe({
      next: account => this.dialogRef.close(account),
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.saveError.set(resolveHttpErrorMessage(error, 'Não foi possível salvar o saldo.'));
      }
    });
  }

  close(): void {
    this.dialogRef.close();
  }

  money(value: number): string {
    return formatCurrency(value);
  }

  value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }
}
