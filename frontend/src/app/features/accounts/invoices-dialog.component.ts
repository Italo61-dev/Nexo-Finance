import { Component, ElementRef, computed, inject, signal } from '@angular/core';
import { ComponentType } from '@angular/cdk/portal';
import { MAT_DIALOG_DATA, MatDialog, MatDialogConfig, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { DueAlertStore } from '../../core/services/due-alert.store';
import { CreditCardService } from '../../core/services/credit-card.service';
import {
  CreditCard,
  Invoice,
  InvoiceDetail,
  InvoicePayment,
  InvoicePurchase
} from '../../core/models/credit-card.models';
import { Transaction, installmentLabel, isRefund, isStandaloneRefund, refundLabel, refundableAmount } from '../../core/models/transaction.models';
import { TransactionService } from '../../core/services/transaction.service';
import { CategoryService } from '../../core/services/category.service';
import { AccountService } from '../../core/services/account.service';
import { OPEN_CATEGORIES, TransactionFormDialogComponent, TransactionFormDialogData } from '../transactions/transaction-form-dialog.component';
import { forkJoin } from 'rxjs';
import { RefundDialogComponent, RefundDialogData } from '../transactions/refund-dialog.component';
import { dayMonth, formatCurrency, isoDate, monthLabel, parseMoney, formatMoneyInput } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { SelectComponent, SelectOption } from '../../shared/components/select/select.component';
import { FinancialAccount, accountTypeOption } from '../../core/models/account.models';
import { DatePickerComponent } from '../../shared/components/date-picker/date-picker.component';
import { InvoiceTileComponent } from '../../shared/components/invoice-tile/invoice-tile.component';
import { SwipeAction, SwipeRowComponent } from '../../shared/components/swipe-row/swipe-row.component';
import { PurchaseDetailComponent } from './purchase-detail.component';
import { Router } from '@angular/router';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';
import { openOver } from '../../shared/dialogs/open-over';

export interface InvoicesDialogData {
  card: CreditCard;
  /** Fatura a abrir (AAAA-MM do vencimento); sem ela, abre a próxima a vencer. */
  dueMonth?: string;
}

/** Faturas de um cartão: total, compras, pagamentos e o pagamento da fatura (Issue #105). */
const EDIT_ACTION: SwipeAction = { id: 'edit', label: 'Editar', icon: 'edit', tone: 'primary' };
const REFUND_ACTION: SwipeAction = { id: 'refund', label: 'Estornar', icon: 'undo', tone: 'warning' };
const REMOVE_REFUND_ACTION: SwipeAction = { id: 'delete-refund', label: 'Excluir', icon: 'delete', tone: 'danger' };

@Component({
  selector: 'nexo-invoices-dialog',
  standalone: true,
  imports: [MoneyInputDirective, MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule, DatePickerComponent, InvoiceTileComponent, SelectComponent, SwipeRowComponent, PurchaseDetailComponent],
  template: `
    <section class="sheet" aria-labelledby="invoicesTitle">
      <header class="sheet-header">
        <button type="button" class="icon-btn" (click)="back()" [attr.aria-label]="viewing() ? 'Voltar para a fatura' : 'Voltar'">
          <mat-icon>arrow_back</mat-icon>
        </button>
        <h2 class="sheet-title" id="invoicesTitle">{{ viewing() ? 'Detalhes da compra' : data.card.name }}</h2>
        <button type="button" class="icon-btn" (click)="hideValues.set(!hideValues())"
                [attr.aria-label]="hideValues() ? 'Mostrar valores' : 'Esconder valores'" [attr.aria-pressed]="hideValues()">
          <mat-icon>{{ hideValues() ? 'visibility_off' : 'visibility' }}</mat-icon>
        </button>
      </header>

      @if (viewing(); as purchase) {
        <nexo-purchase-detail [purchase]="purchase" [card]="data.card" [actions]="actionsFor(purchase)"
                              [hideValues]="hideValues()" (choose)="chooseFromDetail(purchase, $event)" />
      } @else {
      @if (loadError()) {
        <div class="state" role="alert">
          <mat-icon>cloud_off</mat-icon>
          <p>{{ loadError() }}</p>
          <button mat-stroked-button type="button" (click)="load()">Tentar novamente</button>
        </div>
      } @else if (!selected()) {
        <div class="state" aria-busy="true"><mat-spinner diameter="28"></mat-spinner></div>
      } @else {
        @let invoice = selected()!;
        <div class="hero">
          <p class="position" aria-live="polite">{{ position() }} · vence em {{ dueMonthTitle(invoice) }}</p>
          <nexo-invoice-tile [card]="data.card" [invoice]="invoice" [hideValues]="hideValues()" />

          @if (invoice.paidAmount > 0 || credit(invoice) > 0) {
            <div class="paid">
              <div class="bar" aria-hidden="true"><span [style.width.%]="paidPercent(invoice)"></span></div>
              <p class="paid-line">
                @if (invoice.paidAmount > 0) { <span>Pago {{ money(invoice.paidAmount) }}</span> }
                @if (invoice.remainingAmount > 0) { <span>Falta {{ money(invoice.remainingAmount) }}</span> }
              </p>
              @if (credit(invoice) > 0) {
                <p class="credit-line">Crédito da fatura anterior: − {{ money(credit(invoice)) }}</p>
              }
            </div>
          }
          @if (creditLeft(invoice) > 0) {
            <p class="credit-left">
              <mat-icon aria-hidden="true">savings</mat-icon>
              Sobrou {{ money(creditLeft(invoice)) }} de crédito, que desconta da próxima fatura.
            </p>
          }
          @if (invoice.upcoming) {
            <p class="note">Previsão: as datas podem mudar se você alterar o vencimento ou o fechamento do cartão.</p>
          }
          @if (canPay(invoice) && !paying()) {
            <button mat-flat-button type="button" class="pay-btn" (click)="startPayment()">Pagar</button>
          }
        </div>

        @if (paying()) {
          <form class="pay-form" (submit)="$event.preventDefault(); pay()" novalidate aria-labelledby="payTitle">
            <h3 id="payTitle">{{ invoice.status === 'OPEN' ? 'Adiantar pagamento' : 'Pagar fatura' }}</h3>
            <div class="quick" role="group" aria-label="Valor">
              <button type="button" class="chip" [class.active]="isFullAmount()" (click)="setFullAmount()">
                Tudo · {{ money(invoice.remainingAmount) }}
              </button>
            </div>
            <div class="field">
              <span class="label" id="payAmountLabel">Valor pago</span>
              <label class="amount">
                <span class="currency">R$</span>
                <input type="text" nexoMoneyInput placeholder="0,00" autocomplete="off" aria-labelledby="payAmountLabel"
                       [value]="amountText()" (input)="amountText.set(value($event))" [attr.aria-invalid]="!!amountError()">
              </label>
              @if (amountError()) { <p class="field-error" role="alert">{{ amountError() }}</p> }
            </div>
            <div class="field">
              <span class="label" id="payDateLabel">Data do pagamento</span>
              <nexo-date-picker inputId="payDate" ariaLabelledBy="payDateLabel payDate" [value]="payDate()" (valueChange)="payDate.set($event)" />
              @if (dateError()) { <p class="field-error" role="alert">{{ dateError() }}</p> }
            </div>
            <div class="field">
              <label class="label" id="paySourceLabel" for="paySource">Pago com</label>
              <nexo-select inputId="paySource" ariaLabelledBy="paySourceLabel paySource" [options]="sourceOptions()"
                           [value]="sourceAccountId()" (valueChange)="sourceAccountId.set($any($event))" />
            </div>
            <p class="note">
              <mat-icon aria-hidden="true">info</mat-icon>
              @if (sourceAccountId()) {
                O valor sai do saldo da conta escolhida. Não entra nos tetos, porque a compra já entrou.
              } @else {
                Sem conta, o pagamento não mexe em nenhum saldo. Não entra nos tetos, porque a compra já entrou.
              }
            </p>
            @if (saveError()) { <p class="field-error" role="alert">{{ saveError() }}</p> }
            <div class="actions">
              <button mat-stroked-button type="button" class="cancel-btn" (click)="paying.set(false)">Cancelar</button>
              <button mat-flat-button type="submit" class="pay-btn" [disabled]="saving()">
                @if (saving()) { <mat-spinner diameter="18"></mat-spinner> }
                Confirmar
              </button>
            </div>
          </form>
        }

        <nav class="shortcuts" aria-label="Atalhos da fatura">
          <button type="button" class="shortcut" (click)="startPayment()" [disabled]="!canPay(invoice)">
            <span class="shortcut-icon" aria-hidden="true"><mat-icon>payments</mat-icon></span>
            <span class="shortcut-label">Pagar fatura</span>
          </button>
          <button type="button" class="shortcut" (click)="move(-1)" [disabled]="index() === 0">
            <span class="shortcut-icon" aria-hidden="true"><mat-icon>history</mat-icon></span>
            <span class="shortcut-label">Fatura anterior</span>
          </button>
          <button type="button" class="shortcut" (click)="move(1)" [disabled]="index() === invoices().length - 1">
            <span class="shortcut-icon" aria-hidden="true"><mat-icon>update</mat-icon></span>
            <span class="shortcut-label">Próxima fatura</span>
          </button>
          <button type="button" class="shortcut" (click)="openNewTransaction()">
            <span class="shortcut-icon" aria-hidden="true"><mat-icon>add_card</mat-icon></span>
            <span class="shortcut-label">Novo lançamento</span>
          </button>
        </nav>

        @if (detail(); as d) {
          @if (d.payments.length) {
            <section aria-labelledby="paymentsTitle">
              <h3 class="group-title" id="paymentsTitle">Pagamentos</h3>
              <ul class="list" role="list">
                @for (payment of d.payments; track payment.id) {
                  <li class="item">
                    <span class="item-text">
                      <span class="item-title">Pagamento da fatura</span>
                      <span class="item-meta">Pago em {{ day(payment.paymentDate) }}{{ payment.sourceAccountName ? ' · ' + payment.sourceAccountName : '' }}</span>
                    </span>
                    <span class="item-side">
                      <span class="item-amount paid">{{ hidden(money(payment.amount)) }}</span>
                      <button type="button" class="icon-btn small" (click)="removePayment(payment)" [disabled]="saving()"
                              [attr.aria-label]="'Desfazer pagamento de ' + money(payment.amount)">
                        <mat-icon>delete</mat-icon>
                      </button>
                    </span>
                  </li>
                }
              </ul>
            </section>
          }

          <section aria-labelledby="purchasesTitle">
            <h3 class="section-title" id="purchasesTitle">{{ showAll() ? 'Lançamentos da fatura' : 'Últimos lançamentos' }}</h3>
            @if (d.purchases.length === 0) {
              <p class="empty">Nenhuma compra nesta fatura.</p>
            } @else {
              <ul class="list" role="list">
                @for (purchase of visiblePurchases(); track purchase.id; let first = $first) {
                  @let refund = isRefund(purchase);
                  @let tag = refundTag(purchase);
                  <li class="list-item">
                    <nexo-swipe-row [actions]="actionsFor(purchase)" [label]="purchase.description" [hint]="first" [hoverActions]="false"
                                    [disabled]="saving()" (action)="onPurchaseAction(purchase, $event)">
                      <button type="button" class="item item-btn" (click)="openDetail(purchase)"
                              [attr.aria-label]="'Ver detalhes de ' + purchase.description">
                        <span class="item-text">
                          <span class="item-title">{{ purchase.description }}</span>
                          <span class="item-meta">{{ data.card.name }} {{ data.card.lastFourDigits }}</span>
                          @if (purchase.categoryName) {
                            <span class="item-meta">{{ purchase.categoryName }}@if (purchase.subcategoryName) { · {{ purchase.subcategoryName }} }</span>
                          }
                          <span class="item-meta">{{ longDay(purchase.referenceDate) }}</span>
                        </span>
                        <span class="item-end">
                          <span class="item-amount" [class.paid]="refund">{{ refund ? '+ ' : '' }}{{ hidden(money(purchase.amount)) }}</span>
                          @if (tag) { <span class="item-tag">{{ tag }}</span> }
                          @else if (!refund) { <span class="item-meta">{{ installment(purchase) }}</span> }
                        </span>
                        <mat-icon class="item-chevron" aria-hidden="true">chevron_right</mat-icon>
                      </button>
                    </nexo-swipe-row>
                  </li>
                }
              </ul>
              @if (d.purchases.length > recentLimit) {
                <button type="button" class="all-link" (click)="showAll.set(!showAll())" [attr.aria-expanded]="showAll()">
                  @if (showAll()) {
                    Mostrar só os últimos <mat-icon aria-hidden="true">expand_less</mat-icon>
                  } @else {
                    Ver todos os {{ d.purchases.length }} lançamentos da fatura <mat-icon aria-hidden="true">expand_more</mat-icon>
                  }
                </button>
              }
            }
          </section>
          @if (d.planned?.length) {
            <section aria-labelledby="plannedTitle">
              <h3 class="section-title" id="plannedTitle">Planejados</h3>
              <p class="planned-note">Fora do total a pagar e do limite: contam só no teto até você confirmar a compra.</p>
              <ul class="list" role="list">
                @for (item of d.planned; track item.id) {
                  <li class="list-item">
                    <div class="item planned-item">
                      <span class="item-text">
                        <span class="item-title">{{ item.description }}</span>
                        <span class="item-meta">{{ longDay(item.referenceDate) }}</span>
                      </span>
                      <span class="item-end">
                        <span class="item-amount planned-amount">{{ hidden(money(item.amount)) }}</span>
                        <span class="item-tag planned-tag">{{ item.planReleased ? 'Não feito' : 'Planejado' }}</span>
                      </span>
                    </div>
                  </li>
                }
              </ul>
            </section>
          }
        } @else if (!detailError()) {
          <div class="state small" aria-busy="true"><mat-spinner diameter="22"></mat-spinner></div>
        } @else {
          <p class="field-error" role="alert">{{ detailError() }}</p>
        }
      }
      }
    </section>
  `,
  styles: [`
    :host { display: block; }
    .sheet {
      display: flex; flex-direction: column; gap: 1.1rem; padding: 0.75rem 1rem 1.5rem;
      background: var(--nexo-background, var(--nexo-surface)); color: var(--nexo-text-primary); font-family: var(--nexo-font-family);
      box-sizing: border-box; max-height: 92dvh; overflow-y: auto;
    }
    .sheet-header { display: flex; align-items: center; gap: 0.5rem; }
    .sheet-title { flex: 1; min-width: 0; margin: 0; font-size: 1.05rem; font-weight: 700; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .icon-btn {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0;
      width: 40px; height: 40px; border-radius: var(--nexo-radius-full);
      border: none; background: transparent; color: var(--nexo-text-secondary); cursor: pointer;
    }
    .icon-btn:hover:not(:disabled) { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:disabled { opacity: 0.35; cursor: default; }
    .icon-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .icon-btn.small { width: 32px; height: 32px; }
    .icon-btn.small mat-icon { font-size: 19px; width: 19px; height: 19px; }
    .state { display: flex; flex-direction: column; align-items: center; gap: 0.6rem; padding: 2rem 0; color: var(--nexo-text-secondary); text-align: center; }
    .state.small { padding: 1rem 0; }
    .state p { margin: 0; }

    .hero {
      display: flex; flex-direction: column; gap: 0.75rem; padding: 0.9rem;
      border-radius: 18px; background: var(--nexo-surface); border: 1px solid var(--nexo-border-subtle);
    }
    .position { margin: 0; font-size: 0.78rem; font-weight: 600; color: var(--nexo-text-muted); }
    .paid { display: flex; flex-direction: column; gap: 0.35rem; }
    .bar { height: 6px; border-radius: 999px; background: var(--nexo-border); overflow: hidden; }
    .bar span { display: block; height: 100%; border-radius: inherit; background: var(--nexo-primary); }
    .paid-line { display: flex; justify-content: space-between; margin: 0; font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .credit-line { margin: 0; font-size: 0.85rem; font-weight: 600; color: var(--nexo-primary-text); }
    .credit-left {
      display: flex; align-items: center; gap: 6px; margin: 0; padding: 0.55rem 0.75rem; font-size: 0.85rem; font-weight: 600;
      color: var(--nexo-primary-text); background: var(--nexo-success-bg); border-radius: var(--nexo-radius-md);
    }
    .credit-left mat-icon { font-size: 18px; width: 18px; height: 18px; flex-shrink: 0; }
    .note { display: flex; align-items: flex-start; gap: 6px; margin: 0; font-size: 0.8rem; color: var(--nexo-text-muted); line-height: 1.4; }
    .note mat-icon { font-size: 17px; width: 17px; height: 17px; flex-shrink: 0; margin-top: 1px; }
    .pay-btn {
      min-height: 44px; border-radius: 999px !important; font-weight: 700; font-size: 0.95rem;
      background: var(--nexo-primary-fill) !important; color: #fff !important;
    }
    .pay-btn:disabled { opacity: 0.6; }
    .pay-btn mat-spinner { display: inline-block; margin-right: 0.5rem; vertical-align: middle; }

    .shortcuts { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 0.5rem; }
    .shortcut {
      display: flex; flex-direction: column; align-items: center; justify-content: flex-start; gap: 0.4rem;
      min-height: 86px; padding: 0.7rem 0.25rem; font: inherit; font-size: 0.72rem; font-weight: 600; line-height: 1.2; text-align: center;
      color: var(--nexo-text-primary); background: var(--nexo-surface); border: 1px solid var(--nexo-border-subtle);
      border-radius: 14px; cursor: pointer;
    }
    .shortcut:hover:not(:disabled) { background: var(--nexo-surface-hover); }
    .shortcut:disabled { opacity: 0.4; cursor: default; }
    .shortcut:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .shortcut-icon { display: flex; color: var(--nexo-primary-text); }
    .shortcut-icon mat-icon { font-size: 24px; width: 24px; height: 24px; }

    .pay-form {
      display: flex; flex-direction: column; gap: 0.9rem; padding: 1rem;
      border-radius: 18px; background: var(--nexo-surface); border: 1px solid var(--nexo-primary);
    }
    .pay-form h3 { margin: 0; font-size: 1rem; }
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
    .field-error { margin: 0; font-size: 0.8rem; color: var(--nexo-danger-text); }
    .actions { display: flex; gap: 0.6rem; justify-content: flex-end; }
    .cancel-btn { min-height: 44px; border-radius: 999px !important; color: var(--nexo-text-secondary) !important; }

    .section-title { margin: 0.25rem 0 0.6rem; font-size: 1.1rem; font-weight: 700; }
    .group-title {
      margin: 0 0 0.4rem; font-size: 0.75rem; font-weight: 700;
      letter-spacing: 0.06em; text-transform: uppercase; color: var(--nexo-text-muted);
    }
    .list { list-style: none; margin: 0; padding: 0 0.9rem; border-radius: 18px; background: var(--nexo-surface); border: 1px solid var(--nexo-border-subtle); }
    .item { display: flex; align-items: flex-start; gap: 0.75rem; padding: 0.85rem 0; }
    .item + .item { border-top: 1px solid var(--nexo-border-subtle); }
    /* Compras com deslizar (#158): a linha ocupa a largura toda para as ações saírem da borda. */
    .list:has(> .list-item) { padding: 0; overflow: hidden; }
    .list-item + .list-item { border-top: 1px solid var(--nexo-border-subtle); }
    .list-item .item { padding: 0.85rem 0.9rem; }
    .item-btn {
      width: 100%; margin: 0; border: none; background: transparent; color: inherit;
      font: inherit; text-align: left; cursor: pointer;
    }
    .item-btn:hover { background: var(--nexo-surface-hover); }
    /* Computador: a setinha mostra que a compra abre o detalhe (com Editar e Estornar). */
    .item-chevron { display: none; align-self: center; flex-shrink: 0; margin-left: -0.35rem; color: var(--nexo-text-muted); }
    @media (hover: hover) and (pointer: fine) {
      .item-chevron { display: inline-block; }
      .item-btn:hover .item-chevron { color: var(--nexo-text-primary); }
    }
    .item-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: -2px; }
    .item-text { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 1px; }
    .item-title { font-size: 0.92rem; font-weight: 700; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .item-meta { font-size: 0.78rem; color: var(--nexo-text-muted); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .item-side { display: flex; align-items: center; gap: 0.25rem; }
    .item-amount { font-weight: 700; font-size: 0.92rem; white-space: nowrap; }
    .item-amount.paid { color: var(--nexo-primary-text); }
    .item-end { display: flex; flex-direction: column; align-items: flex-end; gap: 4px; flex-shrink: 0; }
    .planned-note { margin: 0 0 8px; font-size: 12px; color: var(--nexo-text-secondary); }
    .planned-item { cursor: default; }
    .planned-amount { color: var(--nexo-text-secondary); }
    .planned-tag { color: var(--nexo-info-text) !important; background: var(--nexo-info-bg) !important; }
    .item-tag {
      padding: 1px 8px; font-size: 0.7rem; font-weight: 700; border-radius: 999px;
      color: var(--nexo-primary-text); background: var(--nexo-success-bg);
    }
    .all-link {
      display: inline-flex; align-items: center; gap: 2px; margin-top: 0.75rem; padding: 0;
      font: inherit; font-size: 0.9rem; font-weight: 700; color: var(--nexo-primary-text);
      background: none; border: none; cursor: pointer;
    }
    .all-link mat-icon { font-size: 20px; width: 20px; height: 20px; }
    .empty { margin: 0; padding: 0.9rem; font-size: 0.88rem; color: var(--nexo-text-muted); text-align: center; border: 1px dashed var(--nexo-border); border-radius: 18px; }
  `]
})
export class InvoicesDialogComponent {
  readonly data = inject<InvoicesDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<InvoicesDialogComponent>);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly cardService = inject(CreditCardService);
  private readonly dueStore = inject(DueAlertStore);

  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly transactionService = inject(TransactionService);
  private readonly categoryService = inject(CategoryService);
  private readonly accountService = inject(AccountService);

  /** Olho do topo: esconde os valores (útil em lugar público). */
  readonly hideValues = signal(false);

  readonly invoices = signal<Invoice[]>([]);
  readonly index = signal(0);
  readonly detail = signal<InvoiceDetail | null>(null);
  readonly loadError = signal<string | null>(null);
  readonly detailError = signal<string | null>(null);

  readonly paying = signal(false);
  readonly amountText = signal('');
  readonly payDate = signal(isoDate(0));
  /** Conta que paga a fatura (#126). */
  readonly sourceAccountId = signal<number | null>(null);
  readonly payAccounts = signal<FinancialAccount[]>([]);
  readonly sourceOptions = computed<SelectOption<number | null>[]>(() => [
    { value: null, label: 'Não informar', icon: 'block' },
    ...this.payAccounts().map(account => ({
      value: account.id,
      label: account.name,
      hint: account.balance != null ? formatCurrency(Number(account.balance)) : null,
      icon: accountTypeOption(account.type).icon
    }))
  ]);
  readonly saving = signal(false);
  readonly submitted = signal(false);
  readonly saveError = signal<string | null>(null);
  /** Houve pagamento ou remoção: quem abriu recarrega os cartões. */
  private changed = false;

  readonly selected = computed(() => this.invoices()[this.index()] ?? null);
  readonly position = computed(() => {
    const invoice = this.selected();
    if (!invoice) return '';
    if (invoice.current) return 'Fatura atual';
    return invoice.upcoming ? 'Próxima fatura' : 'Fatura anterior';
  });
  readonly amount = computed(() => parseMoney(this.amountText()));
  readonly amountError = computed(() => {
    if (!this.submitted()) return null;
    const amount = this.amount();
    if (!amount || amount <= 0) return 'Informe um valor maior que zero.';
    const remaining = Number(this.selected()?.remainingAmount ?? 0);
    if (amount > remaining + 0.001) return `O valor passa do que falta pagar (${this.money(remaining)}).`;
    return null;
  });
  readonly dateError = computed(() =>
    this.submitted() && this.payDate() > isoDate(0) ? 'A data do pagamento não pode ser no futuro.' : null
  );

  constructor() {
    this.load();
  }

  load(): void {
    this.loadError.set(null);
    this.cardService.getInvoices(this.data.card.accountId).subscribe({
      next: list => {
        this.invoices.set(list);
        const preferred = this.data.dueMonth ?? this.data.card.nextInvoice?.dueMonth;
        const at = list.findIndex(i => i.dueMonth === preferred);
        const current = list.findIndex(i => i.current);
        this.select(at >= 0 ? at : current >= 0 ? current : Math.max(0, list.length - 1));
      },
      error: error => {
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar as faturas.'));
      }
    });
  }

  move(delta: number): void {
    const next = this.index() + delta;
    if (next < 0 || next >= this.invoices().length) return;
    this.select(next);
  }

  canPay(invoice: Invoice): boolean {
    return invoice.id !== null && Number(invoice.remainingAmount) > 0;
  }

  startPayment(): void {
    this.setFullAmount();
    this.payDate.set(isoDate(0));
    this.loadPayAccounts();
    this.submitted.set(false);
    this.saveError.set(null);
    this.paying.set(true);
  }

  setFullAmount(): void {
    const remaining = Number(this.selected()?.remainingAmount ?? 0);
    this.amountText.set(formatMoneyInput(remaining));
  }

  isFullAmount(): boolean {
    const amount = this.amount();
    return amount !== null && Math.abs(amount - Number(this.selected()?.remainingAmount ?? 0)) < 0.001;
  }

  pay(): void {
    this.submitted.set(true);
    const invoice = this.selected();
    const amount = this.amount();
    if (!invoice || this.amountError() || this.dateError() || !amount || this.saving()) return;
    this.saving.set(true);
    this.saveError.set(null);
    this.cardService.payInvoice(this.data.card.accountId, invoice.dueMonth,
      { amount, paymentDate: this.payDate(), sourceAccountId: this.sourceAccountId() }).subscribe({
      next: detail => {
        this.dueStore.refresh();
        this.saving.set(false);
        this.paying.set(false);
        this.changed = true;
        this.applyDetail(detail);
      },
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.saveError.set(resolveHttpErrorMessage(error, 'Não foi possível registrar o pagamento.'));
      }
    });
  }

  /** Contas ativas que podem pagar (sem cartões). Sugere a última usada, ou a única que houver. */
  private loadPayAccounts(): void {
    this.accountService.getAccounts().subscribe({
      next: accounts => {
        const list = accounts.filter(a => a.active && a.type !== 'CREDIT_CARD');
        this.payAccounts.set(list);
        const last = [...(this.detail()?.payments ?? [])].reverse().find(p => p.sourceAccountId != null)?.sourceAccountId;
        const suggested = last != null && list.some(a => a.id === last) ? last : list.length === 1 ? list[0].id : null;
        this.sourceAccountId.set(suggested);
      },
      error: () => this.payAccounts.set([])
    });
  }

  removePayment(payment: InvoicePayment): void {
    const invoice = this.selected();
    if (!invoice || this.saving()) return;
    this.saving.set(true);
    this.cardService.deletePayment(this.data.card.accountId, payment.id).subscribe({
      next: () => {
        this.dueStore.refresh();
        this.saving.set(false);
        this.changed = true;
        this.refreshSelected();
      },
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.detailError.set(resolveHttpErrorMessage(error, 'Não foi possível desfazer o pagamento.'));
      }
    });
  }

  isRefund(purchase: InvoicePurchase): boolean {
    return isRefund(purchase);
  }

  /** Novo lançamento já neste cartão: Despesa ou Estorno (#116). Ao salvar, recarrega a fatura. */
  openNewTransaction(): void {
    this.openForm();
  }

  /** Editar a compra pelo mesmo formulário da tela de lançamentos (#158); parcelada edita a compra inteira. */
  openEdit(purchase: InvoicePurchase): void {
    this.openForm(purchase as Transaction);
  }

  /** Como na tela de lançamentos: estorno de compra não se edita (exclua e registre de novo); o avulso, sim. */
  canEdit(purchase: InvoicePurchase): boolean {
    return !this.isRefund(purchase) || isStandaloneRefund(purchase as Transaction);
  }

  /** Ações ao deslizar a compra (no computador, ao passar o mouse), como na tela de lançamentos (#158). */
  actionsFor(purchase: InvoicePurchase): SwipeAction[] {
    const actions: SwipeAction[] = [];
    if (this.canEdit(purchase)) actions.push(EDIT_ACTION);
    if (this.canRefund(purchase)) actions.push(REFUND_ACTION);
    if (this.isRefund(purchase)) actions.push(REMOVE_REFUND_ACTION);
    return actions;
  }

  /** Compra aberta no detalhe, dentro desta mesma janela (#158): sem abrir outra por cima. */
  readonly viewing = signal<InvoicePurchase | null>(null);
  private listScroll = 0;

  /** Tocar na compra mostra o detalhe aqui mesmo, com as mesmas ações do deslizar (#158). */
  openDetail(purchase: InvoicePurchase): void {
    const surface = this.scrollContainer();
    this.listScroll = surface?.scrollTop ?? 0;
    // A janela mantém a altura da fatura ao trocar para o detalhe: sem pulo de tamanho na troca (#158).
    if (surface) surface.style.minHeight = `${surface.offsetHeight}px`;
    this.viewing.set(purchase);
    if (surface) surface.scrollTop = 0;
  }

  /** A seta volta do detalhe para a fatura, no mesmo ponto da lista; na fatura, fecha. */
  back(): void {
    if (!this.viewing()) return this.close();
    this.showList();
  }

  private showList(): void {
    this.viewing.set(null);
    const surface = this.scrollContainer();
    if (!surface) return;
    surface.style.minHeight = '';
    setTimeout(() => (surface.scrollTop = this.listScroll));
  }

  /** Editar e estornar abrem por cima do detalhe; ao fechar, volta para a fatura. */
  chooseFromDetail(purchase: InvoicePurchase, action: string): void {
    if (action === 'delete-refund') this.showList();
    this.onPurchaseAction(purchase, action);
  }

  private scrollContainer(): HTMLElement | null {
    return this.host.nativeElement.querySelector<HTMLElement>('.sheet');
  }

  /** Formulários abertos daqui tomam o lugar da fatura em vez de ficar empilhados (#158). */
  private openOver<T, R = unknown>(component: ComponentType<T>, config: MatDialogConfig): MatDialogRef<T, R> {
    return openOver<T, R>(this.dialog, this.dialogRef, component, config, () => {
      if (this.viewing()) this.showList();
    });
  }

  onPurchaseAction(purchase: InvoicePurchase, action: string): void {
    if (action === 'edit') return this.openEdit(purchase);
    if (action === 'refund') return this.openRefund(purchase);
    if (action === 'delete-refund') return this.removeRefund(purchase);
  }

  private openForm(transaction?: Transaction): void {
    forkJoin({
      categories: this.categoryService.getCategories(),
      accounts: this.accountService.getAccounts({ includeArchived: true })
    }).subscribe({
      next: ({ categories, accounts }) => {
        const data: TransactionFormDialogData = transaction
          ? { transaction, categories, accounts }
          : { categories, accounts, cardAccountId: this.data.card.accountId };
        this.openOver(TransactionFormDialogComponent, {
          data,
          width: '480px',
          maxWidth: '100vw',
          panelClass: 'nexo-sheet',
          autoFocus: 'dialog',
          ariaLabelledBy: 'transactionFormTitle'
        }).afterClosed().subscribe(result => {
          if (result === DIALOG_UNAUTHORIZED) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
          if (result === OPEN_CATEGORIES) {
            this.dialogRef.close(this.changed);
            this.router.navigate(['/categories']);
            return;
          }
          if (!result || typeof result !== 'object') return;
          this.changed = true;
          this.reloadAll();
        });
      },
      error: error => {
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.detailError.set(resolveHttpErrorMessage(error, 'Não foi possível abrir o lançamento.'));
      }
    });
  }

  /** Excluir (cancelar) um estorno pela fatura: o valor volta para a fatura e para o teto. */
  removeRefund(purchase: InvoicePurchase): void {
    if (this.saving()) return;
    this.saving.set(true);
    this.transactionService.cancel(purchase.id).subscribe({
      next: () => {
        this.saving.set(false);
        this.changed = true;
        this.reloadAll();
      },
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.detailError.set(resolveHttpErrorMessage(error, 'Não foi possível excluir o estorno.'));
      }
    });
  }

  /** "Parcela 2 de 3" ou "à vista", como no extrato do banco. */
  installment(purchase: InvoicePurchase): string {
    return installmentLabel(purchase as Transaction) ?? 'à vista';
  }

  refundTag(purchase: InvoicePurchase): string | null {
    return refundLabel(purchase as Transaction);
  }

  canRefund(purchase: InvoicePurchase): boolean {
    return !this.isRefund(purchase) && refundableAmount(purchase as Transaction) > 0;
  }

  /** Estorno direto da fatura; ao salvar, recarrega a fatura (o estorno pode cair na seguinte). */
  openRefund(purchase: InvoicePurchase): void {
    this.openOver(RefundDialogComponent, {
      data: { purchase: purchase as Transaction } satisfies RefundDialogData,
      width: '440px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'refundTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
      if (!result || typeof result !== 'object') return;
      this.changed = true;
      this.reloadAll();
    });
  }

  /** Quantos lançamentos aparecem antes de "Ver todos"; a lista completa abre aqui mesmo. */
  readonly recentLimit = 5;
  readonly showAll = signal(false);
  private shownMonth: string | null = null;
  readonly visiblePurchases = computed(() => {
    const purchases = this.detail()?.purchases ?? [];
    return this.showAll() ? purchases : purchases.slice(0, this.recentLimit);
  });

  hidden(text: string): string {
    return this.hideValues() ? 'R$ ••••' : text;
  }

  longDay(iso: string): string {
    const [y, m, d] = iso.split('-').map(Number);
    const month = new Date(y, m - 1, d).toLocaleDateString('pt-BR', { month: 'short' }).replace('.', '');
    return `${d}/${month}`;
  }

  close(): void {
    this.dialogRef.close(this.changed);
  }

  /** Pago mais o crédito das faturas anteriores (#188), sobre o total. */
  paidPercent(invoice: Invoice): number {
    const total = Number(invoice.totalAmount);
    return total > 0 ? Math.min(100, ((Number(invoice.paidAmount) + this.credit(invoice)) / total) * 100) : 100;
  }

  /** Crédito de faturas anteriores usado nesta (#188). */
  credit(invoice: Invoice): number {
    return Number(invoice.previousCredit ?? 0);
  }

  /** O que sobrou desta fatura como crédito para a seguinte (#188). */
  creditLeft(invoice: Invoice): number {
    return Number(invoice.creditLeft ?? 0);
  }

  dueMonthTitle(invoice: Invoice): string {
    return monthLabel(invoice.dueMonth).toLocaleLowerCase('pt-BR');
  }

  day(iso: string): string {
    return dayMonth(iso);
  }

  money(value: number): string {
    return formatCurrency(Number(value));
  }

  value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  /** Recarrega a lista (os totais mudam) mantendo a fatura escolhida. */
  private reloadAll(): void {
    const month = this.selected()?.dueMonth;
    this.cardService.getInvoices(this.data.card.accountId).subscribe({
      next: list => {
        this.invoices.set(list);
        const at = list.findIndex(i => i.dueMonth === month);
        this.select(at >= 0 ? at : this.index());
      },
      error: error => {
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.detailError.set(resolveHttpErrorMessage(error, 'Não foi possível atualizar a fatura.'));
      }
    });
  }

  private select(index: number): void {
    this.index.set(index);
    this.paying.set(false);
    this.refreshSelected();
  }

  private refreshSelected(): void {
    const invoice = this.selected();
    if (!invoice) return;
    // Trocar de fatura volta a mostrar só os últimos; recarregar a mesma mantém a lista aberta.
    if (invoice.dueMonth !== this.shownMonth) this.showAll.set(false);
    this.shownMonth = invoice.dueMonth;
    this.detail.set(null);
    this.detailError.set(null);
    this.cardService.getInvoice(this.data.card.accountId, invoice.dueMonth).subscribe({
      next: detail => {
        if (this.selected()?.dueMonth === invoice.dueMonth) this.applyDetail(detail);
      },
      error: error => {
        if (isUnauthorized(error)) return this.dialogRef.close(DIALOG_UNAUTHORIZED);
        this.detailError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar a fatura.'));
      }
    });
  }

  private applyDetail(detail: InvoiceDetail): void {
    this.detail.set(detail);
    this.invoices.update(list => list.map(i => i.dueMonth === detail.invoice.dueMonth ? detail.invoice : i));
  }
}
