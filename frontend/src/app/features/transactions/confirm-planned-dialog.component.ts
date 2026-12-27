import { Component, computed, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { TransactionService } from '../../core/services/transaction.service';
import { Transaction } from '../../core/models/transaction.models';
import { formatCurrency, formatMoneyInput, isoDate, monthName, parseMoney } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { DatePickerComponent } from '../../shared/components/date-picker/date-picker.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';

export interface ConfirmPlannedDialogData {
  planned: Transaction;
}

/**
 * "Já comprei" (#187): pede a data e o valor real do gasto planejado. Ao salvar, ele vira compra na fatura
 * dessa data, e o teto troca o planejado pelo real. Fecha com o lançamento confirmado.
 */
@Component({
  selector: 'nexo-confirm-planned-dialog',
  standalone: true,
  imports: [MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule, DatePickerComponent, MoneyInputDirective],
  template: `
    <form class="sheet" (submit)="$event.preventDefault(); save()" novalidate aria-labelledby="confirmPlannedTitle">
      <header class="sheet-header">
        <div class="sheet-heading">
          <h2 class="sheet-title" id="confirmPlannedTitle">Já comprei</h2>
          <p class="sheet-caption">{{ planned.description }} · planejado {{ money(planned.amount) }} em {{ month }}</p>
        </div>
        <button type="button" class="icon-btn" (click)="close()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      <div class="field">
        <span class="label" id="confirmAmountLabel">Valor real</span>
        <label class="amount">
          <span class="currency">R$</span>
          <input type="text" nexoMoneyInput placeholder="0,00" autocomplete="off" aria-labelledby="confirmAmountLabel"
                 [value]="amountText()" (input)="amountText.set(value($event))" [attr.aria-invalid]="!!amountError()">
        </label>
        @if (amountError()) { <p class="field-error" role="alert">{{ amountError() }}</p> }
      </div>

      <div class="field">
        <span class="label" id="confirmDateLabel">Data da compra</span>
        <nexo-date-picker inputId="confirmDate" ariaLabelledBy="confirmDateLabel confirmDate" [value]="date()" (valueChange)="date.set($event)" />
        @if (dateError()) { <p class="field-error" role="alert">{{ dateError() }}</p> }
      </div>

      <p class="note">
        <mat-icon aria-hidden="true">info</mat-icon>
        A compra entra na fatura da data e conta no teto no lugar do planejado, sem contar duas vezes.
      </p>
      @if (saveError()) { <p class="field-error" role="alert">{{ saveError() }}</p> }

      <div class="actions">
        <button mat-stroked-button type="button" class="cancel-btn" (click)="close()">Cancelar</button>
        <button mat-flat-button type="submit" class="save-btn" [disabled]="saving()">
          @if (saving()) { <mat-spinner diameter="18"></mat-spinner> }
          Confirmar compra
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
    .loading { display: flex; align-items: center; gap: 0.5rem; margin: 0; font-size: 0.85rem; color: var(--nexo-text-muted); }
    .scopes { display: flex; flex-direction: column; gap: 0.5rem; }
    .scope {
      display: flex; align-items: center; justify-content: space-between; gap: 0.75rem; min-height: 52px; padding: 0.55rem 0.9rem;
      font: inherit; text-align: left; cursor: pointer; color: var(--nexo-text-primary);
      background: var(--nexo-surface-secondary); border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-md);
    }
    .scope.active { border-color: var(--nexo-primary); background: var(--nexo-success-bg); }
    .scope:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .scope-text { display: flex; flex-direction: column; min-width: 0; }
    .scope-label { font-size: 0.92rem; font-weight: 600; }
    .scope-meta { font-size: 0.78rem; color: var(--nexo-text-muted); }
    .scope-amount { font-weight: 700; white-space: nowrap; }
    .scope.active .scope-amount { color: var(--nexo-primary-text); }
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
export class ConfirmPlannedDialogComponent {
  private readonly data = inject<ConfirmPlannedDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<ConfirmPlannedDialogComponent>);
  private readonly transactionService = inject(TransactionService);

  readonly planned = this.data.planned;
  readonly month = monthName(this.planned.planningMonth);
  readonly amountText = signal(formatMoneyInput(this.planned.amount));
  /** O dia planejado, se já passou; senão, hoje. */
  readonly date = signal(this.planned.referenceDate <= isoDate(0) ? this.planned.referenceDate : isoDate(0));
  readonly saving = signal(false);
  readonly submitted = signal(false);
  readonly saveError = signal<string | null>(null);

  readonly amount = computed(() => parseMoney(this.amountText()));
  readonly amountError = computed(() => {
    if (!this.submitted()) return null;
    const amount = this.amount();
    return !amount || amount <= 0 ? 'Informe o valor da compra.' : null;
  });
  readonly dateError = computed(() => {
    if (!this.date()) return 'Informe a data da compra.';
    return this.date() > isoDate(0) ? 'A data da compra não pode ser no futuro.' : null;
  });

  value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  money(value: number): string {
    return formatCurrency(Number(value));
  }

  save(): void {
    this.submitted.set(true);
    this.saveError.set(null);
    const amount = this.amount();
    if (this.amountError() || this.dateError() || !amount || this.saving()) return;
    this.saving.set(true);
    this.transactionService.confirmPlanned(this.planned.id, { referenceDate: this.date(), amount }).subscribe({
      next: confirmed => {
        this.saving.set(false);
        this.dialogRef.close(confirmed);
      },
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) {
          this.dialogRef.close(DIALOG_UNAUTHORIZED);
          return;
        }
        this.saveError.set(resolveHttpErrorMessage(error));
      }
    });
  }

  close(): void {
    if (!this.saving()) this.dialogRef.close();
  }
}
