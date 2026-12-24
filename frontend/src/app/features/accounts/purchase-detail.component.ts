import { Component, computed, input, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { CreditCard, InvoicePurchase } from '../../core/models/credit-card.models';
import { Transaction, installmentLabel, isRefund, refundLabel } from '../../core/models/transaction.models';
import { formatCurrency } from '../../core/utils/date-format.util';
import { SwipeAction } from '../../shared/components/swipe-row/swipe-row.component';

/**
 * Detalhe de uma compra da fatura (#158), mostrado dentro da própria janela da fatura (sem abrir outra por cima):
 * tudo da compra e as mesmas ações do deslizar.
 */
@Component({
  selector: 'nexo-purchase-detail',
  standalone: true,
  imports: [MatIconModule],
  template: `
    <section class="detail" aria-labelledby="purchaseTitle">
      <div class="title-row">
        <span class="avatar" [class.refund]="refund()" aria-hidden="true">
          <mat-icon>{{ refund() ? 'undo' : 'credit_card' }}</mat-icon>
        </span>
        <div class="heading">
          <h3 class="title" id="purchaseTitle">{{ purchase().description }}</h3>
          <p class="caption">{{ card().name }} •••• {{ card().lastFourDigits }}</p>
        </div>
      </div>

      <div class="hero">
        <span class="hero-amount" [class.refund]="refund()">{{ refund() ? '+ ' : '' }}{{ hidden(money(purchase().amount)) }}</span>
        @if (installment()) { <span class="badge">{{ installment() }}</span> }
        @else if (!refund()) { <span class="badge">À vista</span> }
        @if (tag()) { <span class="badge">{{ tag() }}</span> }
      </div>

      <dl class="facts">
        <div class="fact">
          <dt>{{ installment() ? 'Data da parcela' : 'Data da compra' }}</dt>
          <dd>{{ longDate(purchase().referenceDate) }}</dd>
        </div>
        @if (full().installmentPurchaseDate && installment()) {
          <div class="fact">
            <dt>Comprado em</dt>
            <dd>{{ longDate(full().installmentPurchaseDate!) }}</dd>
          </div>
        }
        @if (full().installmentTotalAmount && installment()) {
          <div class="fact">
            <dt>Total da compra</dt>
            <dd>{{ hidden(money(full().installmentTotalAmount!)) }} em {{ full().installmentCount }}x</dd>
          </div>
        }
        @if (purchase().categoryName) {
          <div class="fact">
            <dt>Categoria</dt>
            <dd>{{ purchase().categoryName }}@if (purchase().subcategoryName) { › {{ purchase().subcategoryName }} }</dd>
          </div>
        }
        @if (!refund() && refunded() > 0) {
          <div class="fact">
            <dt>Já estornado</dt>
            <dd class="positive">{{ hidden(money(refunded())) }}</dd>
          </div>
        }
      </dl>

      @if (actions().length) {
        <div class="actions" role="group" aria-label="Ações da compra">
          @for (action of actions(); track action.id) {
            <button type="button" [class]="'action tone-' + action.tone" (click)="choose.emit(action.id)">
              <mat-icon aria-hidden="true">{{ action.icon }}</mat-icon>
              <span>{{ action.label === 'Excluir' ? 'Excluir estorno' : action.label }}</span>
            </button>
          }
        </div>
      }
    </section>
  `,
  styles: [`
    :host { display: block; animation: enter 0.22s cubic-bezier(0.2, 0.8, 0.2, 1); }
    @keyframes enter { from { opacity: 0; transform: translateX(16px); } }
    @media (prefers-reduced-motion: reduce) { :host { animation: none; } }
    .detail { display: flex; flex-direction: column; gap: 1.1rem; }
    .title-row { display: flex; align-items: center; gap: 0.75rem; }
    .avatar {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0;
      width: 44px; height: 44px; border-radius: 14px;
      color: var(--nexo-text-secondary); background: var(--nexo-surface-secondary);
    }
    .avatar.refund { color: var(--nexo-primary-text); background: var(--nexo-success-bg); }
    .heading { flex: 1; min-width: 0; }
    .title { margin: 0; font-size: 1.05rem; font-weight: 700; overflow-wrap: anywhere; }
    .caption { margin: 2px 0 0; font-size: 0.82rem; color: var(--nexo-text-muted); }
    .hero { display: flex; align-items: center; flex-wrap: wrap; gap: 0.6rem; }
    .hero-amount { font-size: 1.9rem; font-weight: 800; letter-spacing: -0.01em; }
    .hero-amount.refund { color: var(--nexo-primary-text); }
    .badge {
      padding: 3px 10px; font-size: 0.75rem; font-weight: 700; border-radius: 999px;
      color: var(--nexo-text-secondary); background: var(--nexo-surface-secondary); border: 1px solid var(--nexo-border-subtle);
    }
    .facts {
      margin: 0; padding: 0 0.9rem; border-radius: 16px;
      background: var(--nexo-surface-secondary); border: 1px solid var(--nexo-border-subtle);
    }
    .fact { display: flex; justify-content: space-between; gap: 1rem; padding: 0.7rem 0; }
    .fact + .fact { border-top: 1px solid var(--nexo-border-subtle); }
    dt { font-size: 0.85rem; color: var(--nexo-text-muted); }
    dd { margin: 0; font-size: 0.88rem; font-weight: 600; text-align: right; }
    dd.positive { color: var(--nexo-primary-text); }
    .actions { display: grid; grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)); gap: 0.6rem; }
    .action {
      display: inline-flex; align-items: center; justify-content: center; gap: 6px; min-height: 48px; padding: 0 14px;
      font: inherit; font-size: 0.9rem; font-weight: 700; cursor: pointer;
      border-radius: 999px; border: 1px solid var(--nexo-border); background: transparent; color: var(--nexo-text-primary);
    }
    .action mat-icon { font-size: 20px; width: 20px; height: 20px; }
    .action:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .action.tone-primary { border-color: transparent; background: var(--nexo-primary-fill); color: #fff; }
    .action.tone-primary:hover { filter: brightness(1.08); }
    .action.tone-warning:hover { color: var(--nexo-warning-text); background: var(--nexo-warning-bg); }
    .action.tone-danger { color: var(--nexo-danger-text); }
    .action.tone-danger:hover { background: var(--nexo-danger-bg); }
  `]
})
export class PurchaseDetailComponent {
  readonly purchase = input.required<InvoicePurchase>();
  readonly card = input.required<CreditCard>();
  readonly actions = input<SwipeAction[]>([]);
  readonly hideValues = input(false);
  /** Ação escolhida (editar, estornar, excluir estorno). */
  readonly choose = output<string>();

  /** A API manda o lançamento completo; o tipo da fatura só lista o que a lista usa. */
  readonly full = computed(() => this.purchase() as unknown as Transaction);
  readonly refund = computed(() => isRefund(this.full()));
  readonly tag = computed(() => refundLabel(this.full()));
  readonly installment = computed(() => installmentLabel(this.full()));
  readonly refunded = computed(() => Number(this.purchase().refundedAmount ?? 0));

  money(value: number | string): string {
    return formatCurrency(Number(value));
  }

  hidden(text: string): string {
    return this.hideValues() ? 'R$ ••••' : text;
  }

  longDate(iso: string): string {
    const [y, m, d] = iso.split('-').map(Number);
    return new Date(y, m - 1, d).toLocaleDateString('pt-BR', { day: 'numeric', month: 'long', year: 'numeric' });
  }
}
