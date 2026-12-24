import { Component, computed, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { TransactionService } from '../../core/services/transaction.service';
import { Transaction, refundableAmount } from '../../core/models/transaction.models';
import { dayMonth, formatCurrency, isoDate, parseMoney, formatMoneyInput } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { DatePickerComponent } from '../../shared/components/date-picker/date-picker.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';

export interface RefundDialogData {
  purchase: Transaction;
}

/** Registrar estorno de uma compra no cartão (#106): valor total ou parcial e a data. Fecha com o estorno salvo. */
@Component({
  selector: 'nexo-refund-dialog',
  standalone: true,
  imports: [MoneyInputDirective, MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule, DatePickerComponent],
  template: `
    <form class="sheet" (submit)="$event.preventDefault(); save()" novalidate aria-labelledby="refundTitle">
      <header class="sheet-header">
        <div class="sheet-heading">
          <h2 class="sheet-title" id="refundTitle">Registrar estorno</h2>
          <p class="sheet-caption">{{ purchase.description }} · {{ money(purchase.amount) }} em {{ day(purchase.referenceDate) }}</p>
        </div>
        <button type="button" class="icon-btn" (click)="close()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      <div class="quick" role="group" aria-label="Valor">
        <button type="button" class="chip" [class.active]="isFull()" (click)="setFull()">
          Tudo · {{ money(available) }}
        </button>
      </div>

      <div class="field">
        <span class="label" id="refundAmountLabel">Valor estornado</span>
        <label class="amount">
          <span class="currency">R$</span>
          <input type="text" nexoMoneyInput placeholder="0,00" autocomplete="off" aria-labelledby="refundAmountLabel"
                 [value]="amountText()" (input)="amountText.set(value($event))" [attr.aria-invalid]="!!amountError()">
        </label>
        @if (amountError()) { <p class="field-error" role="alert">{{ amountError() }}</p> }
      </div>

      <div class="field">
        <span class="label" id="refundDateLabel">Data do estorno</span>
        <nexo-date-picker inputId="refundDate" ariaLabelledBy="refundDateLabel refundDate" [value]="date()" (valueChange)="date.set($event)" />
        @if (dateError()) { <p class="field-error" role="alert">{{ dateError() }}</p> }
      </div>

      <p class="note">
        <mat-icon aria-hidden="true">info</mat-icon>
        O estorno desconta da fatura e libera o teto da categoria. Se cair depois do fechamento, entra na fatura seguinte.
      </p>
      @if (saveError()) { <p class="field-error" role="alert">{{ saveError() }}</p> }

      <div class="actions">
        <button mat-stroked-button type="button" class="cancel-btn" (click)="close()">Cancelar</button>
        <button mat-flat-button type="submit" class="save-btn" [disabled]="saving()">
          @if (saving()) { <mat-spinner diameter="18"></mat-spinner> }
          Registrar estorno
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
    .quick { display: flex; flex-wrap: wrap; gap: 0.5rem; }
    .chip {
      min-height: 36px; padding: 0 14px; font: inherit; font-size: 0.85rem; font-weight: 600; cursor: pointer;
      color: var(--nexo-text-secondary); background: var(--nexo-surface-secondary);
      border: 1px solid var(--nexo-border); border-radius: 999px;
    }
    .chip.active { color: var(--nexo-primary-text); border-color: var(--nexo-primary); background: var(--nexo-success-bg); }
    .field { display: flex; flex-direction: column; gap: 0.4rem; }
    .label { font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .amount { display: flex; align-items: baseline; gap: 0.4rem; padding: 0.2rem 0 0.5rem; border-bottom: 2px solid var(--nexo-primary); color: var(--nexo-primary-text); }
    .currency { font-size: 1.1rem; font-weight: 700; }
    .amount input {
      flex: 1; min-width: 0; border: none; outline: none; background: transparent;
      font: inherit; font-size: 1.7rem; font-weight: 800; color: var(--nexo-text-primary);
    }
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
export class RefundDialogComponent {
  private readonly data = inject<RefundDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<RefundDialogComponent>);
  private readonly transactionService = inject(TransactionService);

  readonly purchase = this.data.purchase;
  readonly available = refundableAmount(this.purchase);

  readonly amountText = signal(formatMoneyInput(this.available));
  readonly date = signal(isoDate(0) < this.purchase.referenceDate ? this.purchase.referenceDate : isoDate(0));
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);

  readonly amount = computed(() => parseMoney(this.amountText()));
  readonly amountError = computed(() => {
    if (!this.submitted()) return null;
    const amount = this.amount();
    if (!amount || amount <= 0) return 'Informe um valor maior que zero.';
    if (amount > this.available + 0.001) return `O estorno passa do valor da compra. Ainda dá para estornar ${this.money(this.available)}.`;
    return null;
  });
  readonly dateError = computed(() => {
    if (!this.submitted()) return null;
    if (this.date() > isoDate(0)) return 'A data do estorno não pode ser no futuro.';
    if (this.date() < this.purchase.referenceDate) return 'O estorno não pode ser antes da data da compra.';
    return null;
  });

  isFull(): boolean {
    const amount = this.amount();
    return amount !== null && Math.abs(amount - this.available) < 0.001;
  }

  setFull(): void {
    this.amountText.set(formatMoneyInput(this.available));
  }

  save(): void {
    this.submitted.set(true);
    const amount = this.amount();
    if (this.amountError() || this.dateError() || !amount || this.saving()) return;
    this.saving.set(true);
    this.saveError.set(null);
    this.transactionService.refund(this.purchase.id, { amount, refundDate: this.date() }).subscribe({
      next: refund => this.dialogRef.close(refund),
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.saveError.set(resolveHttpErrorMessage(error, 'Não foi possível registrar o estorno.'));
      }
    });
  }

  close(): void {
    this.dialogRef.close();
  }

  money(value: number): string {
    return formatCurrency(Number(value));
  }

  day(iso: string): string {
    return dayMonth(iso);
  }

  value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }
}
