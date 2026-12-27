import { Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatDialog } from '@angular/material/dialog';
import { Observable, Subscription, catchError, forkJoin, of, throwError } from 'rxjs';
import { AccountService } from '../../core/services/account.service';
import { CreditCardService } from '../../core/services/credit-card.service';
import { TransactionService } from '../../core/services/transaction.service';
import { BudgetService } from '../../core/services/budget.service';
import { ALERT_LABEL, DEFAULT_ALERT_PERCENTAGE, BudgetDetail, CommitmentMonth, MonthlyPlanningSummary } from '../../core/models/budget.models';
import { Transaction, expenseValue } from '../../core/models/transaction.models';
import { AuthService } from '../../core/services/auth.service';
import { AccountType, FinancialAccount, accountTypeOption } from '../../core/models/account.models';
import { CreditCard, cardBankOption, cardTheme, invoiceStatusLabel } from '../../core/models/credit-card.models';
import { capitalize, dayMonth, formatCurrency, formatMoney, isoDate, monthLabel, monthName, parseIsoDate } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { CategoryBarsComponent } from '../../shared/components/charts/category-bars.component';
import { MonthColumnsComponent } from '../../shared/components/charts/month-columns.component';
import { MonthSwitchComponent } from '../../shared/components/month-switch/month-switch.component';
import { ReportService } from '../../core/services/report.service';
import { ReportOverview } from '../../core/models/report.models';
import { InvoiceTileComponent } from '../../shared/components/invoice-tile/invoice-tile.component';
import { InvoicesDialogComponent, InvoicesDialogData } from '../accounts/invoices-dialog.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { ConfirmPlannedDialogComponent, ConfirmPlannedDialogData } from '../transactions/confirm-planned-dialog.component';

export interface UpcomingInvoice {
  card: CreditCard;
  logo: string | null;
  color: string;
  closing: string;
  due: string;
  daysUntilDue: number;
  dueLabel: string;
  /** Valor a pagar (aberta: total até agora; fechada: o que falta). */
  amount: string;
  status: string;
  overdue: boolean;
  /** Cor do texto sobre o cartão desenhado. */
  ink: string;
  /** Melhor dia de compra: o fechamento da fatura aberta (a partir dele, a compra cai na próxima). */
  bestDay: string;
  tone: 'open' | 'closed' | 'overdue' | 'paid';
}

/** Dados que mudam com o mês escolhido (#169); null no que não carregou. */
interface MonthData {
  transactions: Transaction[] | null;
  budgets: MonthlyPlanningSummary | null;
  report: ReportOverview | null;
}

const DAY_MS = 24 * 60 * 60 * 1000;

const WALLET_GROUPS: readonly { label: string; types: readonly AccountType[] }[] = [
  { label: 'Dia a dia', types: ['CHECKING', 'WALLET'] },
  { label: 'Guardado', types: ['SAVINGS', 'INVESTMENT'] },
  { label: 'Outros', types: ['OTHER'] }
];

/** Tela inicial: quanto ainda dá para gastar, o que vence logo e um resumo da carteira, sempre com dados da API. */
@Component({
  selector: 'app-home',
  standalone: true,
  imports: [MatIconModule, RouterLink, InvoiceTileComponent, CategoryBarsComponent, MonthColumnsComponent, MonthSwitchComponent],
  templateUrl: './home.component.html',
  styleUrl: './home.component.scss'
})
export class HomeComponent {
  private readonly accountService = inject(AccountService);
  private readonly creditCardService = inject(CreditCardService);
  private readonly transactionService = inject(TransactionService);
  private readonly budgetService = inject(BudgetService);
  private readonly reportService = inject(ReportService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);

  /** Mês escolhido nas setas (#169); abre sempre no atual. */
  readonly month = signal(isoDate(0).slice(0, 7));
  /** Mês dos dados na tela: só muda quando os novos chegam, para o título nunca ficar com números de outro mês. */
  readonly shownMonth = signal(this.month());
  readonly monthLoading = signal(false);
  readonly monthFailed = signal(false);
  readonly isCurrentMonth = computed(() => this.shownMonth() === isoDate(0).slice(0, 7));
  readonly isPastMonth = computed(() => this.shownMonth() < isoDate(0).slice(0, 7));
  private request?: Subscription;
  private budgetsRequest?: Subscription;

  readonly loading = signal(true);
  readonly loadError = signal<string | null>(null);
  readonly accounts = signal<FinancialAccount[]>([]);
  readonly cards = signal<CreditCard[]>([]);
  readonly transactions = signal<Transaction[]>([]);
  /** Planejados para a pergunta "Você fez esse gasto?" do fim do mês (#187). */
  readonly plansToAsk = signal<Transaction[]>([]);
  readonly planBusy = signal<number | null>(null);
  readonly budgetSummary = signal<MonthlyPlanningSummary | null>(null);
  /** Próximos meses já comprometidos (#86); null se não carregou. */
  readonly commitments = signal<CommitmentMonth[] | null>(null);
  /** Busca tudo o que está à frente (parcelas vão até 24x) e mostra os primeiros meses. */
  readonly commitmentMonths = 24;
  readonly commitmentVisible = 4;
  readonly showAllCommitments = signal(false);
  readonly visibleCommitments = computed(() => {
    const months = this.commitments() ?? [];
    return this.showAllCommitments() ? months : months.slice(0, this.commitmentVisible);
  });
  readonly commitmentTotal = computed(() =>
    (this.commitments() ?? []).reduce((sum, month) => sum + Number(month.totalAmount), 0)
  );

  /** Os 4 tetos mais perto do limite. */
  readonly topBudgets = computed<BudgetDetail[]>(() =>
    [...(this.budgetSummary()?.categories ?? [])]
      .sort((a, b) => Number(b.reachedPercentage) - Number(a.reachedPercentage))
      .slice(0, 4)
  );
  readonly budgetCount = computed(() => this.budgetSummary()?.categories.length ?? 0);
  readonly budgetRemaining = computed(() => Number(this.budgetSummary()?.totalBudgetRemaining ?? 0));
  readonly budgetLimit = computed(() => Number(this.budgetSummary()?.totalBudgetLimit ?? 0));
  readonly budgetUsed = computed(() => Number(this.budgetSummary()?.totalBudgetCommitted ?? 0));
  /** Uso de todos os tetos juntos (0–100). */
  readonly budgetTotalWidth = computed(() =>
    this.budgetLimit() > 0 ? Math.min(100, Math.max(0, Math.round((this.budgetUsed() / this.budgetLimit()) * 100))) : 0
  );
  readonly budgetTone = computed(() =>
    this.budgetRemaining() < 0 ? 'EXCEEDED' : this.budgetTotalWidth() >= DEFAULT_ALERT_PERCENTAGE ? 'WARNING' : 'NORMAL'
  );
  /** Falha ao buscar os tetos: não pode parecer que a pessoa não tem nenhum. */
  readonly budgetsFailed = signal(false);
  readonly budgetsLoading = signal(false);
  readonly monthTitle = computed(() => capitalize(monthName(this.shownMonth())));

  readonly today = signal(this.startOfToday());
  readonly todayLabel = computed(() =>
    capitalize(this.today().toLocaleDateString('pt-BR', { weekday: 'long', day: 'numeric', month: 'long' }))
  );

  /** Faturas abertas, da que vence primeiro para a última. */
  readonly invoices = computed<UpcomingInvoice[]>(() =>
    this.cards()
      .filter(card => card.active && (!!card.nextInvoice || !!card.openCycle))
      .map(card => {
        const invoice = card.nextInvoice ?? null;
        const cycle = invoice ?? card.openCycle!;
        const days = Math.floor((parseIsoDate(cycle.dueDate).getTime() - this.today().getTime()) / DAY_MS);
        return {
          card,
          logo: cardBankOption(card.bank)?.logo ?? null,
          color: cardTheme(card.bank, card.color).background,
          closing: dayMonth(cycle.closingDate),
          due: dayMonth(cycle.dueDate),
          daysUntilDue: days,
          dueLabel: invoice?.overdue ? 'Vencida' : days <= 0 ? 'Vence hoje' : days === 1 ? 'Vence amanhã' : `Vence em ${days} dias`,
          amount: formatCurrency(invoice ? Number(invoice.status === 'OPEN' ? invoice.totalAmount : invoice.remainingAmount) : 0),
          status: invoice ? invoiceStatusLabel(invoice) : 'Aberta',
          overdue: !!invoice?.overdue,
          ink: cardTheme(card.bank, card.color).ink,
          bestDay: dayMonth((card.openCycle ?? cycle).closingDate),
          tone: (invoice?.overdue ? 'overdue' : invoice?.status === 'CLOSED' ? 'closed' : invoice?.status === 'PAID' ? 'paid' : 'open') as UpcomingInvoice['tone']
        };
      })
      .sort((a, b) => a.daysUntilDue - b.daysUntilDue)
  );

  readonly totalLimit = computed(() =>
    this.cards().filter(card => card.active).reduce((sum, card) => sum + Number(card.creditLimit), 0)
  );
  readonly totalLimitLabel = computed(() => formatMoney(this.totalLimit()));

  readonly activeAccounts = computed(() => this.accounts().filter(account => account.active));

  /** Saldo de hoje separado pelo uso (#126), para o dinheiro guardado não parecer livre para gastar; cartão não entra. */
  readonly walletGroups = computed(() =>
    WALLET_GROUPS
      .map(group => ({ label: group.label, accounts: this.activeAccounts().filter(a => group.types.includes(a.type)) }))
      .filter(group => group.accounts.length > 0)
      .map(group => ({ label: group.label, amount: group.accounts.reduce((sum, a) => sum + Number(a.balance ?? 0), 0) }))
  );

  /** Cada item da carteira com o saldo, ou o limite disponível no cartão. Contas primeiro, maior saldo antes. */
  readonly walletItems = computed(() => {
    const cards = new Map(this.cards().map(card => [card.accountId, card]));
    return this.activeAccounts()
      .map(account => {
        const option = accountTypeOption(account.type);
        const card = cards.get(account.id);
        const isCard = account.type === 'CREDIT_CARD';
        const value = isCard ? (card?.availableLimit != null ? Number(card.availableLimit) : null) : Number(account.balance ?? 0);
        return { id: account.id, name: account.name, icon: option.icon, type: account.type, isCard, value, caption: isCard ? 'disponível' : null };
      })
      .sort((a, b) => Number(a.isCard) - Number(b.isCard) || (b.value ?? 0) - (a.value ?? 0));
  });

  private readonly validTransactions = computed(() => this.transactions().filter(t => t.status !== 'CANCELED'));
  readonly monthIncome = computed(() => this.sumOf('INCOME'));
  readonly monthExpense = computed(() => this.sumOf('EXPENSE'));
  readonly monthBalance = computed(() => this.monthIncome() - this.monthExpense());
  /** Contas do mês ainda não pagas; compra no cartão fica de fora porque entra na fatura. */
  readonly pendingBills = computed(() => {
    const bills = this.validTransactions()
      .filter(t => t.status === 'PENDING' && t.type === 'EXPENSE' && !this.isCardAccount(t.financialAccountId))
      .sort((a, b) => (a.referenceDate ?? '').localeCompare(b.referenceDate ?? ''));
    if (!bills.length) return null;
    return { count: bills.length, amount: bills.reduce((sum, t) => sum + expenseValue(t), 0), ...this.dueWhen(bills[0].referenceDate, bills.length) };
  });

  /** Faturas que vencem até o fim do mês (ou já venceram) e ainda têm valor a pagar; só no mês atual (#169). */
  readonly dueInvoices = computed(() => {
    if (!this.isCurrentMonth()) return null;
    const month = isoDate(0).slice(0, 7);
    const due = this.cards()
      .flatMap(card => (card.active && card.nextInvoice ? [{ card, invoice: card.nextInvoice }] : []))
      .filter(({ invoice }) => invoice.status !== 'PAID' && Number(invoice.remainingAmount) > 0 && invoice.dueDate.slice(0, 7) <= month)
      .sort((a, b) => a.invoice.dueDate.localeCompare(b.invoice.dueDate));
    if (!due.length) return null;
    return {
      count: due.length,
      amount: due.reduce((sum, { invoice }) => sum + Number(invoice.remainingAmount), 0),
      first: due[0].card,
      ...this.dueWhen(due[0].invoice.dueDate, due.length)
    };
  });

  readonly isEmpty = computed(() => !this.loading() && !this.loadError() && this.activeAccounts().length === 0);

  /** Gráficos (#128); se falhar, os painéis só não aparecem. */
  readonly report = signal<ReportOverview | null>(null);
  readonly hasHistory = computed(() => (this.report()?.months ?? []).some(m => Number(m.income) > 0 || Number(m.expense) > 0));

  constructor() {
    this.load();
    this.loadPlans();
  }

  private loadPlans(): void {
    this.transactionService.plannedToAsk().pipe(catchError(() => of([] as Transaction[])))
      .subscribe(list => this.plansToAsk.set(list));
  }

  planText(plan: Transaction): string {
    return plan.planReleased
      ? `Não feito: saiu do teto de ${monthName(plan.planningMonth)}.`
      : `Planejado para ${monthName(plan.planningMonth)}, ainda sem confirmação.`;
  }

  /** "Sim, já comprei": pede data e valor reais; a compra entra na fatura da data. */
  confirmPlan(plan: Transaction): void {
    this.dialog.open(ConfirmPlannedDialogComponent, {
      data: { planned: plan } satisfies ConfirmPlannedDialogData,
      width: '440px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'confirmPlannedTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.toLogin();
      if (!result || typeof result !== 'object') return;
      this.plansToAsk.update(list => list.filter(p => p.id !== plan.id));
      this.loadMonth();
    });
  }

  /** "Não fiz": tira o planejado; na repetição, só deste mês. */
  dropPlan(plan: Transaction): void {
    if (this.planBusy() !== null) return;
    this.planBusy.set(plan.id);
    this.transactionService.cancel(plan.id).subscribe({
      next: () => {
        this.planBusy.set(null);
        this.plansToAsk.update(list => list.filter(p => p.id !== plan.id));
        this.loadMonth();
      },
      error: error => {
        this.planBusy.set(null);
        if (isUnauthorized(error)) this.toLogin();
      }
    });
  }

  /** Troca o mês: só os painéis do mês recarregam, e a resposta de um mês já deixado para trás é ignorada. */
  setMonth(month: string): void {
    this.month.set(month);
    if (this.loading()) return this.load();
    this.loadMonth();
  }

  loadMonth(): void {
    this.cancelRequests();
    this.monthLoading.set(true);
    const month = this.month();
    this.request = this.monthData(month, true).subscribe({
      next: data => this.showMonth(month, data),
      error: () => this.toLogin()
    });
  }

  private monthData(month: string, keepGoing: boolean): Observable<MonthData> {
    const transactions: Observable<Transaction[] | null> = this.transactionService.getMonth(month);
    return forkJoin({
      transactions: keepGoing
        ? transactions.pipe(catchError(error => isUnauthorized(error) ? throwError(() => error) : of(null)))
        : transactions,
      budgets: this.budgetService.getSummary(month).pipe(catchError(() => of(null))),
      report: this.reportService.getOverview(month).pipe(catchError(() => of(null)))
    });
  }

  private showMonth(month: string, { transactions, budgets, report }: MonthData): void {
    this.shownMonth.set(month);
    this.transactions.set(transactions ?? []);
    this.monthFailed.set(!transactions);
    this.budgetSummary.set(budgets);
    this.budgetsFailed.set(!budgets);
    this.report.set(report);
    this.monthLoading.set(false);
  }

  private cancelRequests(): void {
    this.request?.unsubscribe();
    this.budgetsRequest?.unsubscribe();
    this.budgetsLoading.set(false);
    this.monthLoading.set(false);
  }

  private toLogin(): void {
    this.authService.logout();
    this.router.navigate(['/login']);
  }

  load(): void {
    this.cancelRequests();
    const month = this.month();
    this.loading.set(true);
    this.loadError.set(null);
    this.request = forkJoin({
      accounts: this.accountService.getAccounts(),
      cards: this.creditCardService.getCards(),
      monthData: this.monthData(month, false),
      commitments: this.budgetService.getCommitments(this.commitmentMonths).pipe(catchError(() => of(null)))
    }).subscribe({
      next: ({ accounts, cards, monthData, commitments }) => {
        this.commitments.set(commitments);
        this.accounts.set(accounts);
        this.cards.set(cards);
        this.showMonth(month, monthData);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        if (isUnauthorized(error)) return this.toLogin();
        this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar o resumo.'));
      }
    });
  }

  /** Busca só os tetos de novo, sem recarregar a tela inteira. */
  retryBudgets(): void {
    this.budgetsLoading.set(true);
    this.budgetsRequest = this.budgetService.getSummary(this.month()).pipe(catchError(() => of(null))).subscribe(budgets => {
      this.budgetsLoading.set(false);
      this.budgetSummary.set(budgets);
      this.budgetsFailed.set(!budgets);
    });
  }

  /** Gráfico de categorias: abre os lançamentos do mês só daquela categoria. */
  openCategory(categoryId: number): void {
    this.router.navigate(['/transactions'], { queryParams: { month: this.report()?.month ?? this.month(), category: categoryId } });
  }

  /** "Janeiro de 2027" */
  commitmentMonthLabel(month: string): string {
    return monthLabel(month);
  }

  /** Carrossel de faturas: qual cartão está à vista. */
  readonly invoiceIndex = signal(0);

  onInvoiceScroll(track: HTMLElement): void {
    const item = track.querySelector<HTMLElement>('.invoice');
    if (!item) return;
    const step = item.offsetWidth + this.trackGap(track);
    this.invoiceIndex.set(Math.min(this.invoices().length - 1, Math.max(0, Math.round(track.scrollLeft / step))));
  }

  scrollInvoices(track: HTMLElement, direction: 1 | -1): void {
    const item = track.querySelector<HTMLElement>('.invoice');
    if (!item) return;
    const next = Math.min(this.invoices().length - 1, Math.max(0, this.invoiceIndex() + direction));
    track.scrollTo({ left: next * (item.offsetWidth + this.trackGap(track)), behavior: 'smooth' });
    this.invoiceIndex.set(next);
  }

  private trackGap(track: HTMLElement): number {
    return parseFloat(getComputedStyle(track).columnGap) || 0;
  }

  /** Abre o detalhe da fatura; ao fechar, recarrega o resumo (pode ter havido pagamento). */
  openInvoice(card: CreditCard): void {
    this.dialog.open(InvoicesDialogComponent, {
      data: { card } satisfies InvoicesDialogData,
      width: '520px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'invoicesTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.toLogin();
      if (result) this.load();
    });
  }

  urgency(invoice: UpcomingInvoice): 'soon' | 'week' | 'later' {
    if (invoice.daysUntilDue <= 3) return 'soon';
    if (invoice.daysUntilDue <= 7) return 'week';
    return 'later';
  }

  money(value: number): string {
    return formatCurrency(Number(value));
  }

  budgetWidth(detail: BudgetDetail): number {
    return Math.min(100, Number(detail.reachedPercentage));
  }

  budgetStatus(detail: BudgetDetail): string {
    return ALERT_LABEL[detail.alertStatus];
  }

  budgetLeft(detail: BudgetDetail): string {
    const value = Number(detail.remainingAmount);
    return value < 0 ? `Passou ${formatCurrency(-value)}` : `Faltam ${formatCurrency(value)}`;
  }

  /** "vence hoje", "vence em 26/12", "a primeira venceu em 10/12". */
  private dueWhen(date: string | undefined, count: number): { when: string; late: boolean } {
    if (!date) return { when: '', late: false };
    const today = isoDate(0);
    const verb = date < today ? `venceu em ${dayMonth(date)}` : date === today ? 'vence hoje' : `vence em ${dayMonth(date)}`;
    return { when: count > 1 ? `a primeira ${verb}` : verb, late: date < today };
  }

  private sumOf(type: Transaction['type']): number {
    return this.validTransactions().filter(t => t.type === type).reduce((sum, t) => sum + (type === 'EXPENSE' ? expenseValue(t) : Number(t.amount)), 0);
  }

  private isCardAccount(id: number | null): boolean {
    return id !== null && this.cards().some(card => card.accountId === id);
  }

  private startOfToday(): Date {
    const now = new Date();
    return new Date(now.getFullYear(), now.getMonth(), now.getDate());
  }
}
