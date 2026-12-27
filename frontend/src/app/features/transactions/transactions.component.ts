import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { CdkConnectedOverlay, CdkOverlayOrigin, ConnectedPosition } from '@angular/cdk/overlay';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { forkJoin } from 'rxjs';
import { CdkDrag, CdkDragDrop, CdkDragHandle, CdkDragPlaceholder, CdkDropList, moveItemInArray } from '@angular/cdk/drag-drop';
import { AuthService } from '../../core/services/auth.service';
import { AccountService } from '../../core/services/account.service';
import { CategoryService } from '../../core/services/category.service';
import { TransactionService } from '../../core/services/transaction.service';
import { BudgetAlertStore, alertMessage } from '../../core/services/budget-alert.store';
import { DueAlertStore } from '../../core/services/due-alert.store';
import { FinancialAccount } from '../../core/models/account.models';
import { Category } from '../../core/models/category.models';
import { RefundResult, Transaction, TransactionType, compareWithinDay, countsInAnotherMonth, expenseValue, paymentDateFor, installmentLabel, isRefund, isStandaloneRefund, refundLabel, refundableAmount, toTransactionRequest } from '../../core/models/transaction.models';
import { dayMonth, formatCurrency, isoDate, longDay, monthLabel, monthName } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { EmptyStateComponent } from '../../shared/components/empty-state/empty-state.component';
import { ConfirmDialogComponent, ConfirmDialogData } from '../../shared/components/confirm-dialog/confirm-dialog.component';
import { SkeletonLoaderComponent } from '../../shared/components/skeleton-loader/skeleton-loader.component';
import { MonthSwitchComponent } from '../../shared/components/month-switch/month-switch.component';
import { SwipeAction, SwipeRowComponent } from '../../shared/components/swipe-row/swipe-row.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { RefundDialogComponent, RefundDialogData, RefundDialogResult } from './refund-dialog.component';
import { ConfirmPlannedDialogComponent, ConfirmPlannedDialogData } from './confirm-planned-dialog.component';
import { OPEN_CATEGORIES, OPEN_TRANSFER, TransactionFormDialogComponent, TransactionFormDialogData } from './transaction-form-dialog.component';
import { TransferDialogComponent, TransferDialogData } from './transfer-dialog.component';
import { TransferService } from '../../core/services/transfer.service';
import { AccountTransfer } from '../../core/models/transfer.models';
import { CategoryFilter, filterLabel, matchesCategoryFilters, normalizeText } from './category-filter';
import { CategoryFilterDropdownComponent, CategoryFilterDropdownData } from './category-filter-dropdown.component';
import { RecurringDialogComponent, RecurringDialogData } from './recurring-dialog.component';
import { isRecurringSaved } from '../../core/models/recurring-transaction.models';

export type TransactionTypeFilter = 'ALL' | TransactionType;

export interface DayGroup {
  date: string;
  label: string;
  total: number;
  items: Transaction[];
  /** Transferências do dia (#127): ficam fora do total. */
  transfers: AccountTransfer[];
}

const TRANSFER_ACTIONS: SwipeAction[] = [
  { id: 'edit', label: 'Editar', icon: 'edit', tone: 'primary' },
  { id: 'delete', label: 'Excluir', icon: 'delete', tone: 'danger' }
];

/** Mais filtros do que isso viram "+N" (#167). */
const MAX_PILLS = 4;
/** Altura, em pixels, para o dropdown de filtros mostrar a lista com folga. */
const FILTER_ROOM = 400;

const EDIT: SwipeAction = { id: 'edit', label: 'Editar', icon: 'edit', tone: 'primary' };
const MARK_PAID: SwipeAction = { id: 'paid', label: 'Pago', icon: 'check_circle', tone: 'success' };
const MARK_PENDING: SwipeAction = { id: 'pending', label: 'Pendente', icon: 'schedule', tone: 'warning' };
const REFUND: SwipeAction = { id: 'refund', label: 'Estornar', icon: 'undo', tone: 'warning' };
const REMOVE: SwipeAction = { id: 'delete', label: 'Excluir', icon: 'delete', tone: 'danger' };
const CONFIRM_PLANNED: SwipeAction = { id: 'confirm', label: 'Já comprei', icon: 'shopping_bag', tone: 'success' };
const SKIP_MONTH: SwipeAction = { id: 'skip', label: 'Pular mês', icon: 'event_busy', tone: 'warning' };

/** Lançamentos de um mês: totais, busca, filtros por tipo e categoria e lista agrupada por dia. */
@Component({
  selector: 'app-transactions',
  standalone: true,
  imports: [CdkOverlayOrigin, CdkConnectedOverlay, CategoryFilterDropdownComponent, MatIconModule, MatButtonModule, MatSnackBarModule, MatDialogModule, EmptyStateComponent, SkeletonLoaderComponent, SwipeRowComponent, MonthSwitchComponent, CdkDropList, CdkDrag, CdkDragHandle, CdkDragPlaceholder],
  templateUrl: './transactions.component.html',
  styleUrl: './transactions.component.scss'
})
export class TransactionsComponent implements OnInit {
  private readonly transactionService = inject(TransactionService);
  private readonly transferService = inject(TransferService);
  private readonly categoryService = inject(CategoryService);
  private readonly accountService = inject(AccountService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly alertStore = inject(BudgetAlertStore);
  private readonly dueStore = inject(DueAlertStore);

  readonly month = signal(isoDate(0).slice(0, 7));
  readonly transactions = signal<Transaction[]>([]);
  /** Transferências do mês (#127). */
  readonly transfers = signal<AccountTransfer[]>([]);
  readonly categories = signal<Category[]>([]);
  readonly accounts = signal<FinancialAccount[]>([]);
  readonly loading = signal(false);
  readonly loadError = signal<string | null>(null);
  readonly search = signal('');
  readonly typeFilter = signal<TransactionTypeFilter>('ALL');
  private readonly chosenCategories = signal<CategoryFilter[]>([]);
  /** Categorias e subcategorias filtradas (#167); as do link do gráfico (#128) ganham o nome quando os dados chegam. */
  readonly categoryFilters = computed(() => this.chosenCategories().map(f => f.categoryName !== null ? f : {
    ...f,
    categoryName: this.categories().find(c => c.id === f.categoryId)?.name
      ?? this.transactions().find(t => t.categoryId === f.categoryId)?.categoryName
      ?? null
  }));
  readonly pills = computed(() => this.categoryFilters().slice(0, MAX_PILLS));
  readonly hiddenPills = computed(() => this.categoryFilters().length - this.pills().length);
  readonly filterLabel = filterLabel;
  /** Dados do dropdown de filtros enquanto está aberto; nulo = fechado. */
  readonly filterData = signal<CategoryFilterDropdownData | null>(null);
  /** Sempre abaixo do botão, alinhado à direita. */
  readonly filterPositions: ConnectedPosition[] = [
    { originX: 'end', originY: 'bottom', overlayX: 'end', overlayY: 'top', offsetY: 8 }
  ];

  /** Cancelados não aparecem nem contam. */
  private readonly valid = computed(() => this.transactions().filter(t => t.status !== 'CANCELED'));

  readonly totalIncome = computed(() => this.sum(this.valid().filter(t => t.type === 'INCOME')));
  /** Estornos descontam das saídas (#106). */
  readonly totalExpense = computed(() => this.valid().filter(t => t.type === 'EXPENSE').reduce((total, t) => total + expenseValue(t), 0));
  readonly balance = computed(() => this.totalIncome() - this.totalExpense());

  private readonly query = computed(() => normalizeText(this.search().trim()));
  readonly hasActiveFilters = computed(() => !!this.query() || this.typeFilter() !== 'ALL' || this.chosenCategories().length > 0);

  /** Mês e tipo escolhidos, sem a busca: é de onde o dropdown de filtros tira as categorias. */
  private readonly ofType = computed(() => {
    const type = this.typeFilter();
    return this.valid().filter(t => type === 'ALL' || t.type === type);
  });

  private readonly searched = computed(() => {
    const query = this.query();
    return this.ofType().filter(t =>
      !query || [t.description, t.categoryName, t.subcategoryName, t.financialAccountName]
        .some(text => text && normalizeText(text).includes(query))
    );
  });

  readonly visible = computed(() => this.searched().filter(t => matchesCategoryFilters(t, this.chosenCategories())));
  /** Entradas menos saídas do que está filtrado, com estornos descontados. */
  readonly visibleTotal = computed(() => this.net(this.visible()));

  /** Transferências aparecem só em "Todos" e entram na busca pelo nome das contas. */
  readonly visibleTransfers = computed(() => {
    if (this.typeFilter() !== 'ALL' || this.chosenCategories().length > 0) return [];
    const query = this.query();
    return this.transfers().filter(t =>
      !query || [t.description, t.fromAccountName, t.toAccountName, 'transferencia'].some(text => text && normalizeText(text).includes(query))
    );
  });

  readonly groups = computed<DayGroup[]>(() => {
    const byDay = new Map<string, { items: Transaction[]; transfers: AccountTransfer[] }>();
    const day = (date: string) => {
      const entry = byDay.get(date) ?? { items: [], transfers: [] };
      byDay.set(date, entry);
      return entry;
    };
    for (const t of this.visible()) day(t.referenceDate).items.push(t);
    for (const t of this.visibleTransfers()) day(t.transferDate).transfers.push(t);
    return [...byDay.entries()]
      .sort(([a], [b]) => b.localeCompare(a))
      .map(([date, { items, transfers }]) => ({
        date,
        label: this.dayLabel(date),
        total: this.net(items),
        items: [...items].sort(compareWithinDay),
        transfers: [...transfers].sort((a, b) => b.id - a.id)
      }));
  });

  /** Tela de toque: segura a linha e arrasta; com mouse, arrasta pela alça (#160). */
  readonly touchScreen = typeof window !== 'undefined' && !!window.matchMedia
    && window.matchMedia('(hover: none) and (pointer: coarse)').matches;
  /** Segurar antes de arrastar no toque, para não brigar com o deslizar das ações nem com a rolagem. */
  readonly dragDelay = { touch: 400, mouse: 0 };
  /** Com busca ou filtro a lista do dia está incompleta: reordenar só com tudo à vista. */
  readonly canReorder = computed(() => !this.hasActiveFilters());

  readonly transferActions = TRANSFER_ACTIONS;
  readonly Number = Number;

  /** Carteira vazia de lançamentos no mês: o botão fica dentro da caixa vazia (computador). */
  readonly showsFirstInvite = computed(() => !this.loading() && !this.loadError() && this.valid().length === 0
    && this.transfers().length === 0 && !this.hasActiveFilters());

  readonly cardAccountIds = computed(() => new Set(this.accounts().filter(a => a.type === 'CREDIT_CARD').map(a => a.id)));

  ngOnInit(): void {
    this.applyQueryParams(this.route.snapshot.queryParamMap);
    this.loadAll();
  }

  /** ?month=AAAA-MM e ?category=ID, vindos do gráfico da tela inicial (#128). */
  applyQueryParams(params: ParamMap): void {
    const month = params.get('month');
    if (month && /^\d{4}-(0[1-9]|1[0-2])$/.test(month)) this.month.set(month);
    const category = Number(params.get('category'));
    if (Number.isInteger(category) && category > 0) {
      this.chosenCategories.set([{ categoryId: category, categoryName: null, subcategory: 'ALL', subcategoryName: null }]);
      this.typeFilter.set('EXPENSE');
    }
  }

  loadAll(): void {
    this.alertStore.rememberMonth(this.month());
    this.loading.set(true);
    this.loadError.set(null);
    forkJoin({
      transactions: this.transactionService.getMonth(this.month()),
      transfers: this.transferService.getMonth(this.month()),
      categories: this.categoryService.getCategories(),
      accounts: this.accountService.getAccounts({ includeArchived: true })
    }).subscribe({
      next: ({ transactions, transfers, categories, accounts }) => {
        this.transactions.set(transactions);
        this.transfers.set(transfers);
        this.categories.set(categories);
        this.accounts.set(accounts);
        this.loading.set(false);
      },
      error: error => this.onLoadError(error)
    });
  }

  setMonth(month: string): void {
    this.month.set(month);
    this.loadMonth();
  }

  onSearch(event: Event): void {
    this.search.set((event.target as HTMLInputElement).value);
  }

  clearFilters(): void {
    this.search.set('');
    this.typeFilter.set('ALL');
    this.clearCategories();
  }

  clearCategories(): void {
    if (this.chosenCategories().length > 0) this.setCategories([]);
  }

  removeCategory(filter: CategoryFilter): void {
    this.setCategories(this.categoryFilters().filter(f => f !== filter));
  }

  /** Com pouco espaço embaixo do botão (celular), sobe a tela para o dropdown caber. */
  openFilters(button?: HTMLElement): void {
    if (button && window.innerHeight - button.getBoundingClientRect().bottom < FILTER_ROOM) {
      button.scrollIntoView({ block: 'start', behavior: 'instant' });
    }
    const type = this.typeFilter();
    const search = this.search().trim();
    this.filterData.set({
      caption: [
        monthLabel(this.month()),
        ...(type === 'ALL' ? [] : [type === 'EXPENSE' ? 'só despesas' : 'só receitas']),
        ...(search ? [`busca "${search}"`] : [])
      ].join(' · '),
      transactions: this.ofType(),
      searched: this.searched(),
      selected: this.categoryFilters()
    });
  }

  closeFilters(): void {
    this.filterData.set(null);
  }

  /** Mudou o filtro: tira do endereço a categoria do gráfico, para ela não voltar ao recarregar a página. */
  setCategories(filters: CategoryFilter[]): void {
    this.chosenCategories.set(filters);
    this.router.navigate([], { relativeTo: this.route, queryParams: { category: null }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  actionsFor(transaction: Transaction): SwipeAction[] {
    // Estorno de compra não se edita (exclua e registre de novo); o avulso, sim (#116).
    if (isRefund(transaction)) return isStandaloneRefund(transaction) ? [EDIT, REMOVE] : [REMOVE];
    // Planejado (#187): "Já comprei"; o que se repete pode pular só este mês.
    if (transaction.planned) {
      return transaction.recurringTransactionId != null ? [CONFIRM_PLANNED, EDIT, SKIP_MONTH, REMOVE] : [CONFIRM_PLANNED, EDIT, REMOVE];
    }
    if (this.isCardPurchase(transaction)) {
      return transaction.type === 'EXPENSE' && refundableAmount(transaction) > 0 ? [EDIT, REFUND, REMOVE] : [EDIT, REMOVE];
    }
    return [EDIT, transaction.status === 'PAID' ? MARK_PENDING : MARK_PAID, REMOVE];
  }

  onAction(transaction: Transaction, action: string): void {
    switch (action) {
      case 'edit': return this.openForm(transaction);
      case 'paid': return this.setStatus(transaction, 'PAID');
      case 'pending': return this.setStatus(transaction, 'PENDING');
      case 'refund': return this.openRefund(transaction);
      case 'delete': return this.remove(transaction);
      case 'confirm': return this.openConfirmPlanned(transaction);
      case 'skip': return this.skipMonth(transaction);
    }
  }

  /** "Já comprei" (#187): pede data e valor reais; a compra pode ir para outro mês, então recarrega. */
  openConfirmPlanned(planned: Transaction): void {
    this.dialog.open(ConfirmPlannedDialogComponent, {
      data: { planned } satisfies ConfirmPlannedDialogData,
      width: '440px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'confirmPlannedTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.redirectToLogin();
      if (!result || typeof result !== 'object') return;
      const confirmed = result as Transaction;
      this.loadMonth();
      this.notify(`Compra confirmada na fatura de ${monthName(confirmed.planningMonth)}.`);
      const months = new Set([planned.planningMonth, confirmed.planningMonth]);
      this.alertStore.checkChanges([...months].map(month => ({ categoryId: confirmed.categoryId, month }))).subscribe();
    });
  }

  /** Pular este mês (#187): tira o planejado deste mês sem encerrar a repetição. */
  private skipMonth(planned: Transaction): void {
    this.transactionService.cancel(planned.id).subscribe({
      next: () => {
        this.transactions.update(list => list.filter(t => t.id !== planned.id));
        this.notify(`"${planned.description}" pulado em ${monthName(planned.planningMonth)}. A repetição continua nos próximos meses.`,
          'Desfazer', () => this.undoRemove(planned));
        this.alertStore.checkChanges([{ categoryId: planned.categoryId, month: planned.planningMonth }]).subscribe();
      },
      error: error => this.handleActionError(error)
    });
  }

  /** Abre a janela de estorno; ao salvar, mostra o estorno e atualiza o total estornado da compra. */
  openRefund(purchase: Transaction): void {
    this.dialog.open(RefundDialogComponent, {
      data: { purchase } satisfies RefundDialogData,
      width: '440px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'refundTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.redirectToLogin();
      if (!result || typeof result !== 'object') return;
      const { refund, parcels } = result as RefundDialogResult;
      if (parcels > 1) {
        // Estorno de várias parcelas (#183): cada uma ganha o seu, em faturas diferentes; recarrega o mês.
        this.loadMonth();
        this.notify(`Estorno registrado em ${parcels} parcelas.`);
        this.alertStore.checkChanges(this.refundMonths(refund)).subscribe();
        return;
      }
      const refunded = Math.round((Number(purchase.refundedAmount ?? 0) + Number(refund.amount)) * 100) / 100;
      this.transactions.update(list => {
        const updated = list.map(t => (t.id === purchase.id ? { ...t, refundedAmount: refunded } : t));
        return refund.planningMonth === this.month() ? [...updated, refund] : updated;
      });
      if (refund.planningMonth === this.month()) {
        this.notify('Estorno registrado.');
      } else {
        this.notify(`Estorno registrado na fatura de ${monthName(refund.planningMonth)}.`, 'Ver', () => {
          this.month.set(refund.planningMonth);
          this.loadMonth();
        });
      }
      this.alertStore.checkChanges([{ categoryId: refund.categoryId, month: refund.planningMonth }]).subscribe();
    });
  }

  isRefund(transaction: Transaction): boolean {
    return isRefund(transaction);
  }

  openCreate(type?: TransactionType): void {
    this.openForm(undefined, type);
  }

  money(value: number): string {
    return formatCurrency(value);
  }

  signedAmount(transaction: Transaction): string {
    const minus = transaction.type === 'EXPENSE' && !isRefund(transaction);
    return `${minus ? '−' : '+'} ${formatCurrency(transaction.amount)}`;
  }

  meta(transaction: Transaction): string {
    const parts = [transaction.subcategoryName ? `${transaction.categoryName} › ${transaction.subcategoryName}` : transaction.categoryName];
    if (transaction.financialAccountName) parts.push(transaction.financialAccountName);
    return parts.join(' · ');
  }

  /** Selo ao lado do valor: fatura do cartão ou pendente. */
  badge(transaction: Transaction): string | null {
    const refund = refundLabel(transaction);
    if (refund) return refund;
    if (transaction.planned) {
      if (transaction.planReleased) return 'Não feito';
      return transaction.recurringTransactionId != null ? 'Todo mês · planejado' : 'Planejado';
    }
    if (this.isCardPurchase(transaction)) {
      const installment = installmentLabel(transaction);
      if (installment) return `${transaction.installmentNumber}/${transaction.installmentCount} · fatura de ${monthName(transaction.planningMonth)}`;
      return transaction.recurringTransactionId != null
        ? `Todo mês · fatura de ${monthName(transaction.planningMonth)}`
        : `Fatura de ${monthName(transaction.planningMonth)}`;
    }
    // Conta em outro mês (#168, #178): mostra o dia em que o dinheiro cai ou a conta vence.
    if (countsInAnotherMonth(transaction)) {
      const isPending = transaction.status === 'PENDING';
      const when = transaction.type === 'INCOME'
        ? `${isPending ? 'Recebe' : 'Recebido'} em ${dayMonth(transaction.referenceDate)}`
        : isPending ? `Vence em ${dayMonth(transaction.referenceDate)}` : `Pago em ${dayMonth(transaction.paymentDate ?? transaction.referenceDate)}`;
      return transaction.recurringTransactionId != null ? `Todo mês · ${when.toLocaleLowerCase('pt-BR')}` : when;
    }
    const pending = transaction.status === 'PENDING' ? (transaction.type === 'EXPENSE' ? 'A pagar' : 'A receber') : null;
    if (transaction.recurringTransactionId != null) return pending ? `Todo mês · ${pending.toLocaleLowerCase('pt-BR')}` : 'Todo mês';
    return pending;
  }

  isCardPurchase(transaction: Transaction): boolean {
    return transaction.financialAccountId !== null && this.cardAccountIds().has(transaction.financialAccountId);
  }

  /** Transferência entre contas (#127): nova ou editar. Ao salvar, recarrega o mês. */
  openTransfer(transfer?: AccountTransfer): void {
    const data: TransferDialogData = { accounts: this.accounts(), transfer };
    this.dialog.open(TransferDialogComponent, {
      data,
      width: '480px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'transferTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.redirectToLogin();
      if (!result || typeof result !== 'object') return;
      const saved = result as AccountTransfer;
      const month = saved.transferDate.slice(0, 7);
      if (month === this.month()) {
        this.loadMonth();
        this.notify(transfer ? 'Transferência atualizada.' : `Transferido ${formatCurrency(Number(saved.amount))} de ${saved.fromAccountName} para ${saved.toAccountName}.`);
      } else {
        this.notify(`Transferência salva em ${monthLabel(month).toLocaleLowerCase('pt-BR')}.`, 'Ver', () => {
          this.month.set(month);
          this.loadMonth();
        });
      }
    });
  }

  onTransferAction(transfer: AccountTransfer, actionId: string): void {
    if (actionId === 'edit') return this.openTransfer(transfer);
    if (actionId === 'delete') this.deleteTransfer(transfer);
  }

  /** Excluir desfaz a transferência inteira; dá para desfazer pelo aviso. */
  private deleteTransfer(transfer: AccountTransfer): void {
    this.transferService.delete(transfer.id).subscribe({
      next: () => {
        this.transfers.update(list => list.filter(t => t.id !== transfer.id));
        this.notify('Transferência excluída.', 'Desfazer', () => {
          this.transferService.create({
            fromAccountId: transfer.fromAccountId,
            toAccountId: transfer.toAccountId,
            amount: Number(transfer.amount),
            transferDate: transfer.transferDate,
            description: transfer.description
          }).subscribe({ next: () => this.loadMonth(), error: error => this.handleTransferError(error) });
        });
      },
      error: error => this.handleTransferError(error)
    });
  }

  private handleTransferError(error: unknown): void {
    if (isUnauthorized(error)) return this.redirectToLogin();
    this.notify(resolveHttpErrorMessage(error, 'Não foi possível concluir.'), undefined, undefined, true);
    if (error instanceof HttpErrorResponse && error.status === 404) this.loadMonth();
  }

  transferMeta(transfer: AccountTransfer): string {
    return `${transfer.fromAccountName} → ${transfer.toAccountName}`;
  }

  /** Repetições (#125): ao fechar, recarrega o mês se algo mudou. */
  openRecurring(): void {
    const data: RecurringDialogData = { categories: this.categories(), accounts: this.accounts() };
    this.dialog.open(RecurringDialogComponent, {
      data,
      width: '520px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'recurringTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.redirectToLogin();
      if (result === true) this.loadMonth();
    });
  }

  private openForm(transaction?: Transaction, type?: TransactionType): void {
    const data: TransactionFormDialogData = { transaction, type, categories: this.categories(), accounts: this.accounts() };
    this.dialog.open(TransactionFormDialogComponent, {
      data,
      width: '480px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'transactionFormTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.redirectToLogin();
      if (result === OPEN_CATEGORIES) {
        this.router.navigate(['/categories']);
        return;
      }
      if (result === OPEN_TRANSFER) {
        this.openTransfer();
        return;
      }
      if (!result || typeof result !== 'object') return;
      if (isRecurringSaved(result)) {
        this.loadMonth();
        this.notify(`Repetição salva: todo dia ${result.recurring.dayOfMonth}.`, 'Ver', () => this.openRecurring());
        return;
      }
      const saved = result as Transaction;
      this.applySaved(saved, transaction);
    });
  }

  private applySaved(saved: Transaction, previous?: Transaction): void {
    const created = !previous;
    const inThisMonth = saved.planningMonth === this.month();
    this.transactions.update(list => {
      const others = list.filter(t => t.id !== saved.id);
      return inThisMonth ? [...others, saved] : others;
    });
    const label = isRefund(saved) ? 'Estorno' : saved.type === 'EXPENSE' ? 'Despesa' : 'Receita';
    if (inThisMonth) {
      this.notify(created ? `${label} ${isRefund(saved) ? 'lançado' : 'lançada'}.` : 'Alterações salvas.');
    } else {
      this.notify(`${label} ${isRefund(saved) ? 'salvo' : 'salva'} em ${monthLabel(saved.planningMonth).toLocaleLowerCase('pt-BR')}.`, 'Ver', () => {
        this.month.set(saved.planningMonth);
        this.loadMonth();
      });
    }
    if (saved.type === 'EXPENSE' && saved.status !== 'CANCELED') this.warnIfBudgetChanged(saved, previous);
  }

  /** Se a despesa mudou a faixa do teto, avisa na hora (ex.: "Alimentação chegou a 85% do teto"). */
  private warnIfBudgetChanged(saved: Transaction, previous?: Transaction): void {
    const contexts = [{ categoryId: saved.categoryId, month: saved.planningMonth }];
    // Mudou de mês: o teto do mês antigo também muda (#178).
    if (previous && previous.planningMonth !== saved.planningMonth) {
      contexts.push({ categoryId: previous.categoryId, month: previous.planningMonth });
    }
    this.alertStore.checkChanges(contexts).subscribe(changed => {
      const alert = changed[0];
      if (!alert) return;
      const ref = this.snackBar.open(alertMessage(alert), 'Ver tetos', {
        duration: 7000,
        horizontalPosition: 'center',
        verticalPosition: 'bottom',
        panelClass: [alert.alertStatus === 'EXCEEDED' ? 'snackbar-danger-alert' : 'snackbar-warning']
      });
      ref.onAction().subscribe(() => this.router.navigate(['/budgets'], { queryParams: { month: alert.referenceMonth } }));
    });
  }

  private setStatus(transaction: Transaction, status: 'PAID' | 'PENDING'): void {
    const request = toTransactionRequest(transaction, { status, paymentDate: status === 'PAID' ? transaction.paymentDate ?? paymentDateFor(transaction.referenceDate) : null });
    this.transactionService.update(transaction.id, request).subscribe({
      next: saved => {
        this.transactions.update(list => list.map(t => (t.id === saved.id ? saved : t)));
        this.notify(status === 'PAID' ? 'Marcado como pago.' : 'Marcado como pendente.');
      },
      error: error => this.handleActionError(error)
    });
  }

  /**
   * Meses em que entraram os estornos de várias parcelas (#183), como o back-end gravou (#192): o fechamento
   * pode pular ou repetir um mês, então contar mês a mês deixaria alerta velho.
   */
  private refundMonths(refund: RefundResult): { categoryId: number; month: string }[] {
    const months = new Set<string>([refund.planningMonth, ...(refund.refundMonths ?? [])]);
    return [...months].map(month => ({ categoryId: refund.categoryId, month }));
  }

  /** Excluir uma parcela apaga a compra inteira (#112): pede confirmação dizendo quantas parcelas saem (#183). */
  private remove(transaction: Transaction): void {
    const count = transaction.installmentPurchaseId != null ? transaction.installmentCount ?? 1 : 1;
    if (count <= 1 || isRefund(transaction)) return this.confirmedRemove(transaction);
    const total = transaction.installmentTotalAmount != null ? ` (${formatCurrency(Number(transaction.installmentTotalAmount))})` : '';
    this.dialog.open(ConfirmDialogComponent, {
      data: {
        title: `Excluir "${transaction.description}"?`,
        message: `É uma compra parcelada: as ${count} parcelas${total} serão apagadas, com os estornos delas.`,
        confirmText: `Excluir ${count} parcelas`,
        cancelText: 'Cancelar',
        variant: 'danger',
        icon: 'delete'
      } satisfies ConfirmDialogData,
      width: '440px',
      maxWidth: '95vw'
    }).afterClosed().subscribe(confirmed => {
      if (confirmed) this.confirmedRemove(transaction);
    });
  }

  private confirmedRemove(transaction: Transaction): void {
    this.transactionService.cancel(transaction.id).subscribe({
      next: () => {
        if (isRefund(transaction)) {
          // Excluir o estorno devolve o valor à compra; estorno não volta com "Desfazer" (registre de novo).
          // Excluir o estorno devolve o valor (à compra, se ligado); não tem "Desfazer": registre de novo.
          this.transactions.update(list => list
            .filter(t => t.id !== transaction.id)
            .map(t => t.id === transaction.refundOfId
              ? { ...t, refundedAmount: Math.max(0, Math.round((Number(t.refundedAmount ?? 0) - Number(transaction.amount)) * 100) / 100) }
              : t));
          this.notify('Estorno excluído.');
          return;
        }
        // Excluir a compra exclui também os estornos dela; na parcelada, todas as parcelas (#112).
        const group = transaction.installmentPurchaseId ?? null;
        this.transactions.update(list => list.filter(t =>
          t.id !== transaction.id && t.refundOfId !== transaction.id && (group === null || t.installmentPurchaseId !== group)));
        const message = group !== null
          ? `"${transaction.description}" foi excluída (${transaction.installmentCount} parcelas).`
          : `"${transaction.description}" foi excluído.`;
        this.notify(message, 'Desfazer', () => this.undoRemove(transaction));
      },
      error: error => this.handleActionError(error)
    });
  }

  /** Excluir só cancela; desfazer devolve o status anterior. */
  private undoRemove(transaction: Transaction): void {
    this.transactionService.update(transaction.id, toTransactionRequest(transaction)).subscribe({
      next: restored => {
        if (restored.planningMonth === this.month()) {
          this.transactions.update(list => [...list.filter(t => t.id !== restored.id), restored]);
        }
      },
      error: error => this.handleActionError(error)
    });
  }

  /** Vibra de leve ao "pegar" a linha no celular. */
  onDragStarted(): void {
    if (this.touchScreen) navigator.vibrate?.(15);
  }

  /** Soltou um lançamento em outra posição do mesmo dia (#160): mostra na hora e guarda no servidor. */
  onDrop(group: DayGroup, event: CdkDragDrop<DayGroup>): void {
    if (event.previousIndex === event.currentIndex) return;
    const ordered = [...group.items];
    moveItemInArray(ordered, event.previousIndex, event.currentIndex);
    const positions = new Map(ordered.map((t, index) => [t.id, index]));
    const before = this.transactions();
    this.transactions.set(before.map(t => positions.has(t.id) ? { ...t, dayPosition: positions.get(t.id)! } : t));
    this.transactionService.reorderDay(group.date, ordered.map(t => t.id)).subscribe({
      error: error => {
        this.transactions.set(before);
        this.handleActionError(error);
      }
    });
  }

  private loadMonth(): void {
    // Pagou, mudou a data ou excluiu: o sino de vencimentos (#129) acompanha.
    this.dueStore.refresh();
    this.alertStore.rememberMonth(this.month());
    this.loading.set(true);
    this.loadError.set(null);
    const month = this.month();
    forkJoin({
      transactions: this.transactionService.getMonth(month),
      transfers: this.transferService.getMonth(month)
    }).subscribe({
      next: ({ transactions, transfers }) => {
        if (month !== this.month()) return;
        this.transactions.set(transactions);
        this.transfers.set(transfers);
        this.loading.set(false);
      },
      error: error => this.onLoadError(error)
    });
  }

  private onLoadError(error: unknown): void {
    this.loading.set(false);
    if (isUnauthorized(error)) return this.redirectToLogin();
    this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar os lançamentos.'));
  }

  private dayLabel(date: string): string {
    if (date === isoDate(0)) return 'Hoje';
    if (date === isoDate(-1)) return 'Ontem';
    return longDay(date);
  }

  private sum(items: Transaction[]): number {
    return items.reduce((total, t) => total + Number(t.amount), 0);
  }

  private net(items: Transaction[]): number {
    return items.reduce((total, t) => total + (t.type === 'INCOME' ? Number(t.amount) : -expenseValue(t)), 0);
  }

  private handleActionError(error: unknown): void {
    if (isUnauthorized(error)) return this.redirectToLogin();
    this.notify(resolveHttpErrorMessage(error), undefined, undefined, true);
    if (error instanceof HttpErrorResponse && error.status === 404) this.loadMonth();
  }

  private redirectToLogin(): void {
    this.authService.logout();
    this.notify('Sua sessão expirou. Entre novamente para continuar.', undefined, undefined, true);
    this.router.navigate(['/login']);
  }

  private notify(message: string, actionLabel?: string, onAction?: () => void, isError = false): void {
    const ref = this.snackBar.open(message, actionLabel ?? 'OK', {
      duration: actionLabel ? 6000 : 3500,
      horizontalPosition: 'center',
      verticalPosition: 'bottom',
      panelClass: [isError ? 'snackbar-danger' : 'snackbar-success']
    });
    if (onAction) ref.onAction().subscribe(() => onAction());
  }
}
