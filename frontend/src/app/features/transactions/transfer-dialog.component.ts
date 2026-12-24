import { Component, ElementRef, Injector, OnInit, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { FinancialAccount, accountTypeOption, availableBalance } from '../../core/models/account.models';
import { AccountTransfer, AccountTransferRequest } from '../../core/models/transfer.models';
import { TransferService } from '../../core/services/transfer.service';
import { capitalize, formatCurrency, isoDate, parseMoney, formatMoneyInput } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { DatePickerComponent } from '../../shared/components/date-picker/date-picker.component';
import { SelectComponent, SelectOption } from '../../shared/components/select/select.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';

export interface TransferDialogData {
  accounts: FinancialAccount[];
  /** Editar uma transferência existente. */
  transfer?: AccountTransfer;
}

const DESCRIPTION_MAX = 100;

/** Transferência entre contas (#127). Fecha com a transferência salva. */
@Component({
  selector: 'nexo-transfer-dialog',
  standalone: true,
  imports: [MoneyInputDirective, MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule, DatePickerComponent, SelectComponent],
  template: `
    <form class="sheet" (submit)="$event.preventDefault(); save()" novalidate aria-labelledby="transferTitle">
      <header class="sheet-header">
        <div class="sheet-heading">
          <h2 class="sheet-title" id="transferTitle">{{ isEdit ? 'Editar transferência' : 'Nova transferência' }}</h2>
          <p class="sheet-caption">Move dinheiro entre suas contas. Não conta como gasto nem receita.</p>
        </div>
        <button type="button" class="icon-btn" (click)="close()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      @if (usable().length < 2) {
        <div class="empty">
          <mat-icon aria-hidden="true">account_balance</mat-icon>
          <p>Para transferir, você precisa de pelo menos duas contas na Carteira (cartão de crédito não conta).</p>
        </div>
      } @else {
        <label class="amount">
          <span class="sr-only">Valor</span>
          <span class="currency">R$</span>
          <input #amountInput type="text" nexoMoneyInput placeholder="0,00" autocomplete="off" aria-label="Valor"
                 [value]="amountText()" (input)="amountText.set(value($event))" [attr.aria-invalid]="!!amountError()">
        </label>
        @if (amountError()) { <p class="field-error" role="alert">{{ amountError() }}</p> }

        <div class="route">
          <div class="field">
            <label id="trFromLabel" for="trFrom">De</label>
            <nexo-select inputId="trFrom" ariaLabelledBy="trFromLabel trFrom" placeholder="Conta de origem"
                         [options]="fromOptions()" [value]="fromId()" [invalid]="submitted() && !fromId()"
                         (valueChange)="pickFrom($any($event))" />
          </div>
          <button type="button" class="swap-btn" (click)="swap()" aria-label="Trocar origem e destino">
            <mat-icon>swap_vert</mat-icon>
          </button>
          <div class="field">
            <label id="trToLabel" for="trTo">Para</label>
            <nexo-select inputId="trTo" ariaLabelledBy="trToLabel trTo" placeholder="Conta de destino"
                         [options]="toOptions()" [value]="toId()" [invalid]="submitted() && !toId()"
                         (valueChange)="toId.set($any($event))" />
          </div>
        </div>
        @if (routeError()) { <p class="field-error" role="alert">{{ routeError() }}</p> }

        <div class="field">
          <span class="label" id="trDateLabel">Data</span>
          <nexo-date-picker inputId="trDate" ariaLabelledBy="trDateLabel trDate" [value]="date()" (valueChange)="date.set($event)" />
          @if (dateError()) { <p class="field-error" role="alert">{{ dateError() }}</p> }
        </div>

        <div class="field">
          <label for="trDescription">Descrição <span class="optional">(opcional)</span></label>
          <input id="trDescription" type="text" class="text-input" [attr.maxlength]="descriptionMax" placeholder="Ex.: Guardar na poupança, Saque"
                 autocomplete="off" [value]="description()" (input)="description.set(value($event))">
        </div>

        @if (saveError()) { <p class="field-error" role="alert">{{ saveError() }}</p> }

        <button mat-flat-button type="submit" class="submit-btn" [disabled]="saving()">
          @if (saving()) { <mat-spinner diameter="18"></mat-spinner> }
          {{ isEdit ? 'Salvar alterações' : 'Transferir' }}
        </button>
      }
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
    .sheet-caption { margin: 2px 0 0; font-size: 0.82rem; color: var(--nexo-text-muted); }
    .icon-btn {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0;
      width: 36px; height: 36px; border-radius: var(--nexo-radius-full);
      border: none; background: transparent; color: var(--nexo-text-secondary); cursor: pointer;
    }
    .icon-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
    .empty { display: flex; flex-direction: column; gap: 0.5rem; color: var(--nexo-text-secondary); font-size: 0.9rem; }
    .empty mat-icon { color: var(--nexo-primary-text); }
    .empty p { margin: 0; line-height: 1.45; }
    .amount { display: flex; align-items: baseline; gap: 0.4rem; padding: 0.2rem 0 0.5rem; border-bottom: 2px solid var(--nexo-info, #3B82F6); color: var(--nexo-info, #3B82F6); }
    .currency { font-size: 1.1rem; font-weight: 700; }
    .amount input {
      flex: 1; min-width: 0; border: none; outline: none; background: transparent;
      font: inherit; font-size: 1.9rem; font-weight: 800; color: var(--nexo-text-primary);
    }
    .route { display: flex; flex-direction: column; gap: 0.25rem; }
    .swap-btn {
      align-self: center; display: inline-flex; align-items: center; justify-content: center;
      width: 34px; height: 34px; margin: 2px 0 -2px; border-radius: 999px; cursor: pointer;
      border: 1px solid var(--nexo-border); background: var(--nexo-surface-secondary); color: var(--nexo-text-secondary);
    }
    .swap-btn:hover { color: var(--nexo-text-primary); background: var(--nexo-surface-hover); }
    .swap-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .field { display: flex; flex-direction: column; gap: 0.4rem; }
    .field label, .label { font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .optional { font-weight: 500; color: var(--nexo-text-muted); }
    .text-input {
      min-height: 46px; padding: 0 14px; font: inherit; font-size: 0.95rem; color: var(--nexo-text-primary);
      background: var(--nexo-surface-secondary); border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-md); box-sizing: border-box;
    }
    .text-input:focus { outline: none; border-color: var(--nexo-primary); }
    .field-error { margin: 0; font-size: 0.8rem; color: var(--nexo-danger-text); }
    .submit-btn { min-height: 48px; border-radius: 999px !important; font-weight: 700; background: var(--nexo-primary-fill) !important; color: #fff !important; }
    .submit-btn:disabled { opacity: 0.6; }
    .submit-btn mat-spinner { display: inline-block; margin-right: 0.5rem; vertical-align: middle; }
  `]
})
export class TransferDialogComponent implements OnInit {
  private readonly data = inject<TransferDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<TransferDialogComponent>);
  private readonly transferService = inject(TransferService);
  private readonly injector = inject(Injector);
  private readonly amountInput = viewChild<ElementRef<HTMLInputElement>>('amountInput');

  private readonly initial = this.data.transfer;
  readonly isEdit = !!this.initial;
  readonly descriptionMax = DESCRIPTION_MAX;
  readonly today = isoDate(0);

  /** Contas com saldo: ativas (ou já usadas nesta transferência), sem cartões. */
  readonly usable = computed(() => this.data.accounts.filter(a =>
    a.type !== 'CREDIT_CARD' && (a.active || a.id === this.initial?.fromAccountId || a.id === this.initial?.toAccountId)
  ));

  readonly amountText = signal(this.initial ? formatMoneyInput(this.initial.amount) : '');
  readonly fromId = signal<number | null>(this.initial?.fromAccountId ?? null);
  readonly toId = signal<number | null>(this.initial?.toAccountId ?? null);
  readonly date = signal(this.initial?.transferDate ?? this.today);
  readonly description = signal(this.initial?.description ?? '');
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);

  readonly amount = computed(() => {
    const value = parseMoney(this.amountText());
    return value && value > 0 ? value : null;
  });

  readonly fromOptions = computed<SelectOption<number>[]>(() => this.options(null));
  readonly toOptions = computed<SelectOption<number>[]>(() => this.options(this.fromId()));

  readonly amountError = computed(() => (this.submitted() && !this.amount() ? 'Informe um valor maior que zero.' : null));
  readonly routeError = computed(() => {
    if (!this.submitted()) return null;
    if (!this.fromId() || !this.toId()) return 'Escolha de qual conta sai e para qual vai.';
    if (this.fromId() === this.toId()) return 'Escolha contas diferentes.';
    return null;
  });
  readonly dateError = computed(() => (this.submitted() && this.date() > this.today ? 'A data não pode ser no futuro.' : null));

  ngOnInit(): void {
    const list = this.usable();
    if (!this.initial && list.length >= 2) {
      this.fromId.set(list[0].id);
      this.toId.set(list[1].id);
    }
    afterNextRender(() => this.amountInput()?.nativeElement.focus(), { injector: this.injector });
  }

  pickFrom(id: number): void {
    this.fromId.set(id);
    if (this.toId() === id) {
      this.toId.set(this.usable().find(a => a.id !== id)?.id ?? null);
    }
  }

  swap(): void {
    const from = this.fromId();
    this.fromId.set(this.toId());
    this.toId.set(from);
  }

  save(): void {
    this.submitted.set(true);
    this.saveError.set(null);
    const amount = this.amount();
    const fromAccountId = this.fromId();
    const toAccountId = this.toId();
    if (!amount || !fromAccountId || !toAccountId || this.routeError() || this.dateError() || this.saving()) return;

    const description = this.description().trim();
    const request: AccountTransferRequest = {
      fromAccountId,
      toAccountId,
      amount,
      transferDate: this.date(),
      description: description ? capitalize(description) : null
    };
    this.saving.set(true);
    const call = this.initial ? this.transferService.update(this.initial.id, request) : this.transferService.create(request);
    call.subscribe({
      next: saved => {
        this.saving.set(false);
        this.dialogRef.close(saved);
      },
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.saveError.set(resolveHttpErrorMessage(error, 'Não foi possível salvar a transferência.'));
      }
    });
  }

  close(): void {
    if (!this.saving()) this.dialogRef.close();
  }

  value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  private options(exclude: number | null): SelectOption<number>[] {
    return this.usable()
      .filter(a => a.id !== exclude)
      .map(a => ({
        value: a.id,
        label: a.name,
        hint: a.balance != null ? formatCurrency(availableBalance(a)) : null,
        icon: accountTypeOption(a.type).icon
      }));
  }
}
