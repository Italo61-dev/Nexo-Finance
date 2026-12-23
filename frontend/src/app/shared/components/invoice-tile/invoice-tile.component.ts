import { Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { CreditCard, Invoice, cardBankOption, cardTheme, invoiceStatusLabel } from '../../../core/models/credit-card.models';
import { dayMonth, formatCurrency, isoDate, parseIsoDate } from '../../../core/utils/date-format.util';

const DAY_MS = 24 * 60 * 60 * 1000;

/**
 * Fatura de um cartão: o cartão desenhado à esquerda e, à direita, estado, valor,
 * nome, número, melhor dia de compra e vencimento. Usada no Início e no detalhe da fatura.
 */
@Component({
  selector: 'nexo-invoice-tile',
  standalone: true,
  imports: [MatIconModule],
  template: `
    @let v = view();
    <div class="tile" [attr.data-urgency]="v.urgency" [attr.data-tone]="v.tone">
      <span class="card-art" [style.background]="v.color" [style.color]="v.ink" aria-hidden="true">
        @if (v.logo) { <img [src]="v.logo" alt=""> } @else { <mat-icon>credit_card</mat-icon> }
        <span class="card-art-digits">{{ card().lastFourDigits }}</span>
      </span>
      <span class="invoice-body">
        <span class="invoice-head">
          <span class="invoice-label">Fatura</span>
          <span class="status-pill">{{ v.status }}</span>
        </span>
        <strong class="invoice-amount" [class.hidden-value]="hideValues()">{{ hideValues() ? 'R$ ••••••' : v.amount }}</strong>
        <span class="invoice-name">{{ card().name }}</span>
        <span class="invoice-number">•••• •••• •••• {{ card().lastFourDigits }}</span>
        <span class="invoice-row"><span>Melhor dia de compra</span><strong>{{ v.bestDay }}</strong></span>
        <span class="invoice-row">
          <span>{{ v.overdue ? 'Venceu em' : 'Vence em' }}</span>
          <strong class="due-date" [attr.title]="v.dueLabel">{{ v.due }}</strong>
        </span>
      </span>
    </div>
  `,
  styleUrl: './invoice-tile.component.scss'
})
export class InvoiceTileComponent {
  readonly card = input.required<CreditCard>();
  /** Fatura a mostrar; sem ela, usa o ciclo aberto do cartão (valor zero). */
  readonly invoice = input<Invoice | null>(null);
  readonly hideValues = input(false);

  readonly view = computed(() => {
    const card = this.card();
    const invoice = this.invoice();
    const cycle = invoice ?? card.openCycle!;
    const theme = cardTheme(card.bank, card.color);
    const today = parseIsoDate(isoDate(0));
    const days = Math.floor((parseIsoDate(cycle.dueDate).getTime() - today.getTime()) / DAY_MS);
    const overdue = !!invoice?.overdue;
    const settled = invoice?.status === 'PAID';
    return {
      logo: cardBankOption(card.bank)?.logo ?? null,
      color: theme.background,
      ink: theme.ink,
      status: invoice ? invoiceStatusLabel(invoice) : 'Aberta',
      amount: formatCurrency(invoice ? Number(invoice.status === 'OPEN' || settled || invoice.upcoming ? invoice.totalAmount : invoice.remainingAmount) : 0),
      bestDay: dayMonth((card.openCycle ?? cycle).closingDate),
      due: dayMonth(cycle.dueDate),
      overdue,
      dueLabel: overdue ? 'Vencida' : days <= 0 ? 'Vence hoje' : days === 1 ? 'Vence amanhã' : `Vence em ${days} dias`,
      urgency: settled || invoice?.upcoming ? 'later' : days <= 3 ? 'soon' : days <= 7 ? 'week' : 'later',
      tone: overdue ? 'overdue' : invoice?.upcoming ? 'upcoming' : invoice?.status === 'CLOSED' ? 'closed' : settled ? 'paid' : 'open'
    };
  });
}
