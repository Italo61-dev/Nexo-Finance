import { Component, OnInit, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Category } from '../../core/models/category.models';
import { FinancialAccount } from '../../core/models/account.models';
import { RecurringTransaction, isRecurringSaved } from '../../core/models/recurring-transaction.models';
import { RecurringTransactionService } from '../../core/services/recurring-transaction.service';
import { dayMonth, formatCurrency, monthLabel } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { TransactionFormDialogComponent, TransactionFormDialogData } from './transaction-form-dialog.component';
import { openOver } from '../../shared/dialogs/open-over';

export interface RecurringDialogData {
  categories: Category[];
  accounts: FinancialAccount[];
}

/** Repetições (#125): ver, editar e encerrar os lançamentos que se repetem. Fecha com true se algo mudou. */
@Component({
  selector: 'nexo-recurring-dialog',
  standalone: true,
  imports: [MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule],
  template: `
    <section class="sheet" aria-labelledby="recurringTitle">
      <header class="sheet-header">
        <div class="sheet-heading">
          <h2 class="sheet-title" id="recurringTitle">Repetições</h2>
          <p class="sheet-caption">Lançamentos que entram sozinhos todo mês</p>
        </div>
        <button type="button" class="icon-btn" (click)="close()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      @if (loading()) {
        <div class="state" aria-busy="true"><mat-spinner diameter="24"></mat-spinner></div>
      } @else if (loadError()) {
        <p class="error" role="alert">{{ loadError() }}</p>
      } @else if (items().length === 0) {
        <div class="empty">
          <mat-icon aria-hidden="true">event_repeat</mat-icon>
          <p>Nenhuma repetição. Ao lançar aluguel, salário ou uma assinatura, ligue <strong>Repetir todo mês</strong>.</p>
        </div>
      } @else {
        <ul class="list" role="list">
          @for (item of items(); track item.id) {
            <li class="item">
              <div class="item-main">
                <span class="item-title">{{ item.description }}</span>
                <span class="item-meta">{{ schedule(item) }}</span>
                <span class="item-meta">{{ item.categoryName }}{{ item.financialAccountName ? ' · ' + item.financialAccountName : '' }}</span>
              </div>
              <div class="item-side">
                <strong class="item-amount" [class.income]="item.type === 'INCOME'">{{ item.type === 'INCOME' ? '+ ' : '' }}{{ money(item.amount) }}</strong>
                @if (confirming() === item.id) {
                  <div class="confirm" role="group" [attr.aria-label]="'Encerrar ' + item.description + '?'">
                    <button type="button" class="link-btn" (click)="confirming.set(null)">Voltar</button>
                    <button type="button" class="danger-btn" (click)="end(item)" [disabled]="saving()">Encerrar</button>
                  </div>
                } @else {
                  <div class="actions">
                    <button type="button" class="icon-btn small" (click)="edit(item)" [attr.aria-label]="'Editar ' + item.description">
                      <mat-icon>edit</mat-icon>
                    </button>
                    <button type="button" class="icon-btn small" (click)="confirming.set(item.id)" [attr.aria-label]="'Encerrar ' + item.description">
                      <mat-icon>event_busy</mat-icon>
                    </button>
                  </div>
                }
              </div>
              @if (confirming() === item.id) {
                <p class="confirm-note">Os próximos lançamentos ainda a pagar serão excluídos. Os já pagos ficam.</p>
              }
            </li>
          }
        </ul>
      }
    </section>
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
    .icon-btn.small { width: 32px; height: 32px; }
    .icon-btn.small mat-icon { font-size: 19px; width: 19px; height: 19px; }
    .icon-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .state { display: flex; justify-content: center; padding: 1.5rem 0; }
    .error { margin: 0; color: var(--nexo-danger-text); font-size: 0.9rem; }
    .empty { display: flex; flex-direction: column; align-items: flex-start; gap: 0.5rem; color: var(--nexo-text-secondary); font-size: 0.9rem; }
    .empty mat-icon { color: var(--nexo-primary-text); }
    .empty p { margin: 0; line-height: 1.45; }
    .list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
    .item {
      display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 0.25rem 0.75rem;
      padding: 0.85rem 0; border-top: 1px solid var(--nexo-border);
    }
    .item:first-child { border-top: none; padding-top: 0.25rem; }
    .item-main { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
    .item-title { font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .item-meta { font-size: 0.8rem; color: var(--nexo-text-muted); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .item-side { display: flex; flex-direction: column; align-items: flex-end; gap: 4px; }
    .item-amount { font-variant-numeric: tabular-nums; white-space: nowrap; }
    .item-amount.income { color: var(--nexo-primary-text); }
    .actions, .confirm { display: flex; gap: 2px; align-items: center; }
    .confirm { gap: 6px; }
    .link-btn, .danger-btn {
      min-height: 32px; padding: 0 12px; border-radius: 999px; font: inherit; font-size: 0.82rem; font-weight: 700; cursor: pointer;
    }
    .link-btn { border: 1px solid var(--nexo-border); background: transparent; color: var(--nexo-text-secondary); }
    .danger-btn { border: none; background: var(--nexo-danger-fill); color: #fff; }
    .danger-btn:disabled { opacity: 0.6; }
    .confirm-note { grid-column: 1 / -1; margin: 0; font-size: 0.8rem; color: var(--nexo-text-secondary); }
  `]
})
export class RecurringDialogComponent implements OnInit {
  private readonly data = inject<RecurringDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<RecurringDialogComponent>);
  private readonly dialog = inject(MatDialog);
  private readonly recurringService = inject(RecurringTransactionService);

  readonly items = signal<RecurringTransaction[]>([]);
  readonly loading = signal(true);
  readonly loadError = signal<string | null>(null);
  readonly confirming = signal<number | null>(null);
  readonly saving = signal(false);
  private changed = false;

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.recurringService.list().subscribe({
      next: items => {
        this.items.set(items);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar as repetições.'));
      }
    });
  }

  edit(item: RecurringTransaction): void {
    const data: TransactionFormDialogData = { recurring: item, categories: this.data.categories, accounts: this.data.accounts };
    // Uma janela por vez: o formulário toma o lugar da lista enquanto está aberto.
    openOver(this.dialog, this.dialogRef, TransactionFormDialogComponent, {
      data,
      width: '480px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'transactionFormTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
      if (!isRecurringSaved(result)) return;
      this.changed = true;
      this.load();
    });
  }

  end(item: RecurringTransaction): void {
    if (this.saving()) return;
    this.saving.set(true);
    this.recurringService.end(item.id).subscribe({
      next: () => {
        this.saving.set(false);
        this.confirming.set(null);
        this.changed = true;
        this.items.update(list => list.filter(i => i.id !== item.id));
      },
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível encerrar a repetição.'));
      }
    });
  }

  /** "Todo dia 5 · próxima 05/01 · conta para o mês anterior · até março de 2027" */
  schedule(item: RecurringTransaction): string {
    const parts = [`Todo dia ${item.dayOfMonth}`];
    if (item.nextDate) parts.push(`próxima ${dayMonth(item.nextDate)}`);
    if (item.countsForPreviousMonth) parts.push(item.type === 'EXPENSE' ? 'conta no teto do mês anterior' : 'conta para o mês anterior');
    if (item.endMonth) parts.push(`até ${monthLabel(item.endMonth).toLocaleLowerCase('pt-BR')}`);
    return parts.join(' · ');
  }

  money(value: number): string {
    return formatCurrency(Number(value));
  }

  close(): void {
    this.dialogRef.close(this.changed);
  }
}
