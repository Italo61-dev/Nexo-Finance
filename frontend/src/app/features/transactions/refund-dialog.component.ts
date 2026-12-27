import { Component, computed, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { TransactionService } from '../../core/services/transaction.service';
import { RefundOptions, RefundResult, RefundScope, Transaction, installmentLabel, refundableAmount } from '../../core/models/transaction.models';
import { dayMonth, formatCurrency, isoDate, parseMoney, formatMoneyInput } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { DatePickerComponent } from '../../shared/components/date-picker/date-picker.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';

export interface RefundDialogData {
  purchase: Transaction;
}

/** O estorno salvo e quantas parcelas ele cobriu (1 na compra à vista ou na parcela única). */
export interface RefundDialogResult {
  refund: RefundResult;
  parcels: number;
}

interface ScopeChoice {
  scope: RefundScope;
  label: string;
  amount: number;
  count: number;
}

/**
 * Registrar estorno de uma compra no cartão (#106): valor total ou parcial e a data.
 * Na parcelada (#183), escolhe o alcance: só esta parcela, esta e as próximas, ou a compra inteira.
 * Fecha com o estorno salvo.
 */
@Component({
  selector: 'nexo-refund-dialog',
  standalone: true,
  imports: [MoneyInputDirective, MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule, DatePickerComponent],
  template: `
    <form class="sheet" (submit)="$event.preventDefault(); save()" novalidate aria-labelledby="refundTitle">
      <header class="sheet-header">
        <div class="sheet-heading">
          <h2 class="sheet-title" id="refundTitle">Registrar estorno</h2>
          @if (installment) {
            <p class="sheet-caption">{{ purchase.description }} · {{ parcelLabel }} · {{ money(purchase.amount) }}</p>
          } @else {
            <p class="sheet-caption">{{ purchase.description }} · {{ money(purchase.amount) }} em {{ day(purchase.referenceDate) }}</p>
          }
        </div>
        <button type="button" class="icon-btn" (click)="close()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      @if (installment) {
        <div class="field">
          <span class="label" id="refundScopeLabel">O que estornar</span>
          @if (loadingOptions()) {
            <p class="loading"><mat-spinner diameter="18"></mat-spinner> Calculando as parcelas…</p>
          } @else {
            <div class="scopes" role="radiogroup" aria-labelledby="refundScopeLabel">
              @for (choice of choices(); track choice.scope) {
                <button type="button" class="scope" role="radio" [class.active]="scope() === choice.scope"
                        [attr.aria-checked]="scope() === choice.scope" (click)="chooseScope(choice.scope)">
                  <span class="scope-text">
                    <span class="scope-label">{{ choice.label }}</span>
                    @if (choice.scope !== 'INSTALLMENT') {
                      <span class="scope-meta">{{ choice.count }} parcelas</span>
                    }
                  </span>
                  <span class="scope-amount">{{ money(choice.amount) }}</span>
                </button>
              }
            </div>
          }
        </div>
      }

      @if (scope() === 'INSTALLMENT') {
        @if (!installment) {
          <div class="quick" role="group" aria-label="Valor">
            <button type="button" class="chip" [class.active]="isFull()" (click)="setFull()">
              Tudo · {{ money(available()) }}
            </button>
          </div>
        }

        <div class="field">
          <span class="label" id="refundAmountLabel">Valor estornado</span>
          <label class="amount">
            <span class="currency">R$</span>
            <input type="text" nexoMoneyInput placeholder="0,00" autocomplete="off" aria-labelledby="refundAmountLabel"
                   [value]="amountText()" (input)="amountText.set(value($event))" [attr.aria-invalid]="!!amountError()">
          </label>
          @if (amountError()) { <p class="field-error" role="alert">{{ amountError() }}</p> }
        </div>
      }

      <div class="field">
        <span class="label" id="refundDateLabel">Data do estorno</span>
        <nexo-date-picker inputId="refundDate" ariaLabelledBy="refundDateLabel refundDate" [value]="date()" (valueChange)="date.set($event)" />
        @if (dateError()) { <p class="field-error" role="alert">{{ dateError() }}</p> }
      </div>

      <p class="note">
        <mat-icon aria-hidden="true">info</mat-icon>
        @if (installment) {
          O estorno desconta da fatura, libera o teto e devolve o limite. Parcela de fatura futura é estornada na própria fatura.
        } @else {
          O estorno desconta da fatura e libera o teto da categoria. Se cair depois do fechamento, entra na fatura seguinte.
        }
      </p>
      @if (saveError()) { <p class="field-error" role="alert">{{ saveError() }}</p> }

      <div class="actions">
        <button mat-stroked-button type="button" class="cancel-btn" (click)="close()">Cancelar</button>
        <button mat-flat-button type="submit" class="save-btn" [disabled]="saving() || loadingOptions()">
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
export class RefundDialogComponent {
  private readonly data = inject<RefundDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<RefundDialogComponent>);
  private readonly transactionService = inject(TransactionService);

  readonly purchase = this.data.purchase;
  /** Compra parcelada: estorna por parcela, com alcance escolhido (#183). */
  readonly installment = this.purchase.installmentPurchaseId != null && (this.purchase.installmentCount ?? 1) > 1;
  readonly parcelLabel = installmentLabel(this.purchase) ?? '';
  /** O estorno não pode ser antes da compra; na parcelada, vale a data da compra, não a da parcela. */
  private readonly minDate = this.installment ? this.purchase.installmentPurchaseDate ?? this.purchase.referenceDate : this.purchase.referenceDate;

  readonly options = signal<RefundOptions | null>(null);
  readonly loadingOptions = signal(this.installment);
  readonly scope = signal<RefundScope>('INSTALLMENT');
  readonly choices = computed<ScopeChoice[]>(() => {
    const options = this.options();
    if (!options) return [];
    const list: ScopeChoice[] = [];
    if (options.installment > 0) list.push({ scope: 'INSTALLMENT', label: 'Só esta parcela', amount: options.installment, count: 1 });
    // "Esta e as próximas" só quando é diferente das outras opções.
    if (options.remainingCount > 1 && options.remainingCount < options.purchaseCount) {
      list.push({ scope: 'REMAINING', label: 'Esta e as próximas', amount: options.remaining, count: options.remainingCount });
    }
    if (options.purchaseCount > 1) list.push({ scope: 'PURCHASE', label: 'Compra inteira', amount: options.purchase, count: options.purchaseCount });
    return list;
  });

  readonly available = computed(() => this.options()?.installment ?? refundableAmount(this.purchase));
  readonly amountText = signal(formatMoneyInput(refundableAmount(this.purchase)));
  readonly date = signal(isoDate(0) < this.minDate ? this.minDate : isoDate(0));
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);

  readonly amount = computed(() => parseMoney(this.amountText()));
  readonly amountError = computed(() => {
    if (!this.submitted() || this.scope() !== 'INSTALLMENT') return null;
    const amount = this.amount();
    const what = this.installment ? 'parcela' : 'compra';
    if (!amount || amount <= 0) return 'Informe um valor maior que zero.';
    if (amount > this.available() + 0.001) return `O estorno passa do valor da ${what}. Ainda dá para estornar ${this.money(this.available())}.`;
    return null;
  });
  readonly dateError = computed(() => {
    if (!this.submitted()) return null;
    if (this.date() > isoDate(0)) return 'A data do estorno não pode ser no futuro.';
    if (this.date() < this.minDate) return 'O estorno não pode ser antes da data da compra.';
    return null;
  });

  constructor() {
    if (this.installment) this.loadOptions();
  }

  private loadOptions(): void {
    this.transactionService.refundOptions(this.purchase.id).subscribe({
      next: options => {
        this.options.set(options);
        this.amountText.set(formatMoneyInput(options.installment));
        // Começa pela compra inteira: é o caso mais comum (devolveu o produto).
        const choices = this.choices();
        const preferred = choices.find(c => c.scope === 'PURCHASE') ?? choices[0];
        if (preferred) this.scope.set(preferred.scope);
        this.loadingOptions.set(false);
      },
      error: error => {
        this.loadingOptions.set(false);
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.saveError.set(resolveHttpErrorMessage(error, 'Não foi possível calcular as parcelas.'));
      }
    });
  }

  chooseScope(scope: RefundScope): void {
    this.scope.set(scope);
  }

  isFull(): boolean {
    const amount = this.amount();
    return amount !== null && Math.abs(amount - this.available()) < 0.001;
  }

  setFull(): void {
    this.amountText.set(formatMoneyInput(this.available()));
  }

  save(): void {
    this.submitted.set(true);
    const scope = this.scope();
    const single = scope === 'INSTALLMENT';
    const amount = single ? this.amount() : null;
    if (this.amountError() || this.dateError() || (single && !amount) || this.saving() || this.loadingOptions()) return;
    this.saving.set(true);
    this.saveError.set(null);
    const parcels = this.choices().find(c => c.scope === scope)?.count ?? 1;
    const request = this.installment ? { amount, refundDate: this.date(), scope } : { amount, refundDate: this.date() };
    this.transactionService.refund(this.purchase.id, request).subscribe({
      next: refund => this.dialogRef.close({ refund, parcels } satisfies RefundDialogResult),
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
