import { Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { forkJoin } from 'rxjs';
import { AccountService } from '../../core/services/account.service';
import { CreditCardService } from '../../core/services/credit-card.service';
import { AuthService } from '../../core/services/auth.service';
import { FinancialAccount, accountTypeOption } from '../../core/models/account.models';
import { CreditCard, cardBankOption, cardTheme } from '../../core/models/credit-card.models';
import { capitalize, dayMonth, formatMoney, parseIsoDate } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';

export interface UpcomingInvoice {
  card: CreditCard;
  logo: string | null;
  color: string;
  closing: string;
  due: string;
  daysUntilDue: number;
  dueLabel: string;
}

const DAY_MS = 24 * 60 * 60 * 1000;

/** Tela inicial: o que vence logo e um resumo da carteira, sempre com dados da API. */
@Component({
  selector: 'app-home',
  standalone: true,
  imports: [MatIconModule, RouterLink],
  templateUrl: './home.component.html',
  styleUrl: './home.component.scss'
})
export class HomeComponent {
  private readonly accountService = inject(AccountService);
  private readonly creditCardService = inject(CreditCardService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);

  readonly loading = signal(true);
  readonly loadError = signal<string | null>(null);
  readonly accounts = signal<FinancialAccount[]>([]);
  readonly cards = signal<CreditCard[]>([]);

  readonly today = signal(this.startOfToday());
  readonly todayLabel = computed(() =>
    capitalize(this.today().toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' }))
  );

  /** Faturas abertas, da que vence primeiro para a última. */
  readonly invoices = computed<UpcomingInvoice[]>(() =>
    this.cards()
      .filter(card => card.active && !!card.openCycle)
      .map(card => {
        const cycle = card.openCycle!;
        const days = Math.floor((parseIsoDate(cycle.dueDate).getTime() - this.today().getTime()) / DAY_MS);
        return {
          card,
          logo: cardBankOption(card.bank)?.logo ?? null,
          color: cardTheme(card.bank, card.color).background,
          closing: dayMonth(cycle.closingDate),
          due: dayMonth(cycle.dueDate),
          daysUntilDue: days,
          dueLabel: days <= 0 ? 'Vence hoje' : days === 1 ? 'Vence amanhã' : `Vence em ${days} dias`
        };
      })
      .sort((a, b) => a.daysUntilDue - b.daysUntilDue)
  );

  readonly totalLimit = computed(() =>
    this.cards().filter(card => card.active).reduce((sum, card) => sum + Number(card.creditLimit), 0)
  );
  readonly totalLimitLabel = computed(() => formatMoney(this.totalLimit()));

  readonly activeAccounts = computed(() => this.accounts().filter(account => account.active));

  /** Quantos itens de cada tipo existem na carteira (só tipos presentes). */
  readonly walletSummary = computed(() => {
    const counts = new Map<string, { label: string; icon: string; type: string; count: number }>();
    for (const account of this.activeAccounts()) {
      const option = accountTypeOption(account.type);
      const entry = counts.get(option.value) ?? { label: option.label, icon: option.icon, type: option.value, count: 0 };
      entry.count++;
      counts.set(option.value, entry);
    }
    return [...counts.values()].sort((a, b) => b.count - a.count);
  });

  readonly isEmpty = computed(() => !this.loading() && !this.loadError() && this.activeAccounts().length === 0);

  constructor() {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set(null);
    forkJoin({ accounts: this.accountService.getAccounts(), cards: this.creditCardService.getCards() }).subscribe({
      next: ({ accounts, cards }) => {
        this.accounts.set(accounts);
        this.cards.set(cards);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        if (isUnauthorized(error)) {
          this.authService.logout();
          this.router.navigate(['/login']);
          return;
        }
        this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar o resumo.'));
      }
    });
  }

  urgency(invoice: UpcomingInvoice): 'soon' | 'week' | 'later' {
    if (invoice.daysUntilDue <= 3) return 'soon';
    if (invoice.daysUntilDue <= 7) return 'week';
    return 'later';
  }

  private startOfToday(): Date {
    const now = new Date();
    return new Date(now.getFullYear(), now.getMonth(), now.getDate());
  }
}
