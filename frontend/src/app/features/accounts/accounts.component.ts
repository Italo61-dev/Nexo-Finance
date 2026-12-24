import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { forkJoin } from 'rxjs';
import { AccountService } from '../../core/services/account.service';
import { CreditCardService } from '../../core/services/credit-card.service';
import { CreditCard, cardBankOption, invoiceStatusLabel } from '../../core/models/credit-card.models';
import { dayMonth, formatCurrency } from '../../core/utils/date-format.util';
import { AuthService } from '../../core/services/auth.service';
import {
  ACCOUNT_TYPE_OPTIONS,
  AccountType,
  FinancialAccount,
  FinancialAccountRequest,
  accountTypeOption,
  availableBalance,
  savedBalance
} from '../../core/models/account.models';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { ConfirmDialogComponent } from '../../shared/components/confirm-dialog/confirm-dialog.component';
import { EmptyStateComponent } from '../../shared/components/empty-state/empty-state.component';
import { SkeletonLoaderComponent } from '../../shared/components/skeleton-loader/skeleton-loader.component';
import { SwipeAction, SwipeRowComponent } from '../../shared/components/swipe-row/swipe-row.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { AccountFormDialogComponent, AccountFormDialogData, isOpenCardWizardResult } from './account-form-dialog.component';
import { BalanceDialogComponent, BalanceDialogData } from './balance-dialog.component';
import { PotsDialogComponent, PotsDialogData } from './pots-dialog.component';
import { InvoicesDialogComponent, InvoicesDialogData } from './invoices-dialog.component';
import { CARD_WIZARD_BACK, CardWizardDialogComponent, CardWizardDialogData } from './card-wizard-dialog.component';

export type AccountsView = 'ACTIVE' | 'ARCHIVED';
export type AccountTypeFilter = 'ALL' | AccountType;

const ACTIVE_ACTIONS: SwipeAction[] = [
  { id: 'edit', label: 'Editar', icon: 'edit', tone: 'primary' },
  { id: 'archive', label: 'Arquivar', icon: 'archive', tone: 'warning' },
  { id: 'delete', label: 'Excluir', icon: 'delete_forever', tone: 'danger' }
];

/** Conta com saldo (#126): também dá para ajustar o saldo. */
const BALANCE_ACTIONS: SwipeAction[] = [
  { id: 'balance', label: 'Saldo', icon: 'account_balance_wallet', tone: 'success' },
  { id: 'edit', label: 'Editar', icon: 'edit', tone: 'primary' },
  { id: 'archive', label: 'Arquivar', icon: 'archive', tone: 'warning' },
  { id: 'delete', label: 'Excluir', icon: 'delete_forever', tone: 'danger' }
];

const ARCHIVED_ACTIONS: SwipeAction[] = [
  { id: 'restore', label: 'Restaurar', icon: 'unarchive', tone: 'success' },
  { id: 'delete', label: 'Excluir', icon: 'delete_forever', tone: 'danger' }
];


@Component({
  selector: 'app-accounts',
  standalone: true,
  imports: [
    CommonModule,
    MatIconModule,
    MatButtonModule,
    MatSnackBarModule,
    MatDialogModule,
    EmptyStateComponent,
    SkeletonLoaderComponent,
    SwipeRowComponent
  ],
  templateUrl: './accounts.component.html',
  styleUrl: './accounts.component.scss'
})
export class AccountsComponent implements OnInit {
  private readonly accountService = inject(AccountService);
  private readonly creditCardService = inject(CreditCardService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);

  readonly activeActions = ACTIVE_ACTIONS;
  readonly archivedActions = ARCHIVED_ACTIONS;
  readonly balanceActions = BALANCE_ACTIONS;

  /** Todas as contas do usuário (ativas e arquivadas), vindas da API. */
  readonly accounts = signal<FinancialAccount[]>([]);
  /** Dados de cartão por id da conta (só contas do tipo cartão de crédito). */
  readonly cards = signal<Record<number, CreditCard>>({});

  readonly loading = signal(false);
  readonly loadError = signal<string | null>(null);
  readonly view = signal<AccountsView>('ACTIVE');
  readonly search = signal('');
  readonly typeFilter = signal<AccountTypeFilter>('ALL');

  private readonly query = computed(() => this.normalize(this.search().trim()));

  readonly activeAccounts = computed(() => this.accounts().filter(account => account.active));
  readonly archivedAccounts = computed(() => this.accounts().filter(account => !account.active));
  private readonly viewAccounts = computed(() => this.view() === 'ACTIVE' ? this.activeAccounts() : this.archivedAccounts());

  readonly visibleAccounts = computed(() => {
    const type = this.typeFilter();
    const query = this.query();
    return this.viewAccounts().filter(account => {
      if (type !== 'ALL' && account.type !== type) return false;
      if (!query) return true;
      return [account.name, account.institution ?? '', this.typeLabel(account.type)]
        .some(value => this.normalize(value).includes(query));
    });
  });

  /** Chips só dos tipos que existem na aba atual; sem chips quando há um tipo só. */
  readonly typeChips = computed(() => {
    const present = new Set(this.viewAccounts().map(account => account.type));
    if (present.size < 2) return [];
    return [
      { value: 'ALL' as AccountTypeFilter, label: 'Todas' },
      ...ACCOUNT_TYPE_OPTIONS.filter(option => present.has(option.value)).map(option => ({ value: option.value as AccountTypeFilter, label: option.label }))
    ];
  });

  readonly caption = computed(() => {
    const active = this.activeAccounts().length;
    const archived = this.archivedAccounts().length;
    const base = `${active} ${active === 1 ? 'ativa' : 'ativas'}`;
    return archived ? `${base} · ${archived} ${archived === 1 ? 'arquivada' : 'arquivadas'}` : base;
  });

  /** Quanto tem hoje (#126): soma dos saldos das contas ativas; cartão não entra. */
  readonly totalBalance = computed(() =>
    this.activeAccounts().filter(a => a.type !== 'CREDIT_CARD').reduce((sum, a) => sum + Number(a.balance ?? 0), 0)
  );
  /** Parte do total que está em cofrinhos (#177). */
  readonly totalSaved = computed(() => this.activeAccounts().reduce((sum, a) => sum + savedBalance(a), 0));
  readonly hasBalanceAccounts = computed(() => this.activeAccounts().some(a => a.type !== 'CREDIT_CARD'));

  readonly hasActiveFilters = computed(() => !!this.query() || this.typeFilter() !== 'ALL');
  /** Carteira vazia: o botão de adicionar aparece dentro da caixa vazia, e não no topo. */
  readonly showsFirstItemInvite = computed(
    () => !this.loading() && !this.loadError() && this.view() === 'ACTIVE' && this.activeAccounts().length === 0 && !this.hasActiveFilters()
  );

  ngOnInit(): void {
    this.loadAll();
  }

  loadAll(): void {
    this.loading.set(true);
    this.loadError.set(null);
    forkJoin({
      accounts: this.accountService.getAccounts({ includeArchived: true }),
      cards: this.creditCardService.getCards({ includeArchived: true })
    }).subscribe({
      next: ({ accounts, cards }) => {
        this.accounts.set(this.sortByName(accounts));
        this.cards.set(Object.fromEntries(cards.map(card => [card.accountId, card])));
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        if (this.handleUnauthorized(error)) return;
        this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar as contas.'));
      }
    });
  }

  setView(view: AccountsView): void {
    this.view.set(view);
    this.typeFilter.set('ALL');
  }

  onSearch(event: Event): void {
    this.search.set((event.target as HTMLInputElement).value);
  }

  clearFilters(): void {
    this.search.set('');
    this.typeFilter.set('ALL');
  }

  typeLabel(type: AccountType): string {
    return accountTypeOption(type).label;
  }

  typeIcon(type: AccountType): string {
    return accountTypeOption(type).icon;
  }

  cardOf(account: FinancialAccount): CreditCard | undefined {
    return account.type === 'CREDIT_CARD' ? this.cards()[account.id] : undefined;
  }

  /** Logo do banco do cartão (só bancos da lista; "Outro banco" usa o ícone do tipo). */
  bankLogo(account: FinancialAccount): string | null {
    const card = this.cardOf(account);
    return card ? cardBankOption(card.bank)?.logo ?? null : null;
  }

  meta(account: FinancialAccount): string {
    const card = this.cardOf(account);
    if (card) {
      return `${card.bankName} · final ${card.lastFourDigits}`;
    }
    if (account.type === 'CREDIT_CARD' && account.active) {
      return 'Complete os dados do cartão';
    }
    return account.institution ? `${account.institution} · ${this.typeLabel(account.type)}` : this.typeLabel(account.type);
  }

  /** Linha da fatura a pagar no cartão: valor, vencimento e estado. */
  invoiceLine(account: FinancialAccount): { text: string; tone: string } | null {
    const invoice = account.active ? this.cardOf(account)?.nextInvoice : null;
    if (!invoice) return null;
    const status = invoiceStatusLabel(invoice);
    const value = invoice.status === 'OPEN' ? Number(invoice.totalAmount) : Number(invoice.remainingAmount);
    const tone = invoice.overdue ? 'danger' : invoice.status === 'CLOSED' ? 'warning' : 'normal';
    return { text: `Fatura ${status.toLowerCase()} · ${formatCurrency(value)} · vence ${dayMonth(invoice.dueDate)}`, tone };
  }

  openInvoices(account: FinancialAccount): void {
    const card = this.cardOf(account);
    if (!card) return;
    this.dialog.open(InvoicesDialogComponent, {
      data: { card } satisfies InvoicesDialogData,
      width: '520px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'invoicesTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.redirectToLogin();
      this.creditCardService.getCards({ includeArchived: true }).subscribe({
        next: cards => this.cards.set(Object.fromEntries(cards.map(c => [c.accountId, c]))),
        error: () => undefined
      });
    });
  }

  /** Tocar na linha: faturas do cartão ou cofrinhos da conta. */
  canOpen(account: FinancialAccount): boolean {
    return account.active && (account.type !== 'CREDIT_CARD' || !!this.cardOf(account));
  }

  openDetails(account: FinancialAccount): void {
    if (account.type === 'CREDIT_CARD') this.openInvoices(account);
    else this.openPots(account);
  }

  /** "R$ 500,00 em 2 cofrinhos" */
  savedLine(account: FinancialAccount): string | null {
    const count = account.active ? account.pots?.length ?? 0 : 0;
    return count ? `${formatCurrency(savedBalance(account))} em ${count} ${count === 1 ? 'cofrinho' : 'cofrinhos'}` : null;
  }

  openPots(account: FinancialAccount, potId?: number): void {
    this.dialog.open(PotsDialogComponent, {
      data: { account, potId, onChange: updated => this.upsert(updated) } satisfies PotsDialogData,
      width: '480px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'potsTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) this.redirectToLogin();
    });
  }

  /** Valor à direita da linha: saldo da conta, ou limite disponível do cartão. */
  rowValue(account: FinancialAccount): { text: string; caption: string; negative: boolean } | null {
    if (!account.active) return null;
    const card = this.cardOf(account);
    if (card) {
      if (card.availableLimit == null) return null;
      const available = Number(card.availableLimit);
      return { text: formatCurrency(available), caption: 'disponível', negative: available < 0 };
    }
    if (account.type === 'CREDIT_CARD' || account.balance == null) return null;
    // Com cofrinhos (#177), o valor da linha é o que dá para usar; o guardado aparece logo abaixo.
    const balance = availableBalance(account);
    return { text: formatCurrency(balance), caption: account.pots?.length ? 'disponível' : 'saldo', negative: balance < 0 };
  }

  actionsFor(account: FinancialAccount): SwipeAction[] {
    if (!account.active) return ARCHIVED_ACTIONS;
    return account.type === 'CREDIT_CARD' ? ACTIVE_ACTIONS : BALANCE_ACTIONS;
  }

  money(value: number): string {
    return formatCurrency(value);
  }

  openBalance(account: FinancialAccount): void {
    this.dialog.open(BalanceDialogComponent, {
      data: { account } satisfies BalanceDialogData,
      width: '440px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'balanceTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.redirectToLogin();
      if (!result || typeof result !== 'object') return;
      const updated = result as FinancialAccount;
      this.upsert(updated);
      this.notify(`Saldo de "${updated.name}" ajustado para ${formatCurrency(availableBalance(updated))}.`);
    });
  }

  onAction(account: FinancialAccount, actionId: string): void {
    switch (actionId) {
      case 'balance': return this.openBalance(account);
      case 'edit': return this.openEdit(account);
      case 'archive': return this.archive(account);
      case 'restore': return this.restore(account);
      case 'delete': return this.confirmDelete(account);
    }
  }

  openCreate(): void {
    const type = this.typeFilter();
    this.openForm({
      mode: 'create',
      initial: { type: type === 'ALL' ? 'CHECKING' : type },
      save: value => this.accountService.createAccount(value),
      onOpenCardWizard: name => this.openCardWizard({ initialName: name, fromTypePicker: true })
    }, created => {
      this.upsert(created);
      this.view.set('ACTIVE');
      this.notify(`"${created.name}" está na sua carteira.`);
    });
  }

  openEdit(account: FinancialAccount): void {
    if (account.type === 'CREDIT_CARD') {
      this.openCardWizard({ accountId: account.id, card: this.cards()[account.id], initialName: account.name });
      return;
    }
    this.openForm({
      mode: 'edit',
      initial: { name: account.name, institution: account.institution, type: account.type },
      save: (value: FinancialAccountRequest) => this.accountService.updateAccount(account.id, value)
    }, updated => {
      this.upsert(updated);
      this.notify(`Alterações em "${updated.name}" salvas.`);
    });
  }

  archive(account: FinancialAccount): void {
    this.accountService.archiveAccount(account.id).subscribe({
      next: () => {
        const archived = { ...account, active: false };
        this.upsert(archived);
        this.notify(`"${account.name}" foi arquivada.`, 'Desfazer', () => this.restore(archived));
      },
      error: error => this.handleActionError(error)
    });
  }

  restore(account: FinancialAccount): void {
    this.accountService.restoreAccount(account.id).subscribe({
      next: restored => {
        this.upsert(restored);
        this.notify(`"${restored.name}" foi restaurada.`);
      },
      error: error => this.handleActionError(error)
    });
  }

  confirmDelete(account: FinancialAccount): void {
    this.dialog.open(ConfirmDialogComponent, {
      data: {
        title: `Excluir "${account.name}"?`,
        message: 'Será apagado de vez. Só é possível excluir o que nunca foi usado em lançamentos; caso contrário, arquive.',
        confirmText: 'Excluir',
        cancelText: 'Cancelar',
        variant: 'danger',
        icon: 'delete_forever'
      },
      width: '440px',
      maxWidth: '95vw'
    }).afterClosed().subscribe(confirmed => {
      if (!confirmed) return;
      this.accountService.deleteAccountPermanently(account.id).subscribe({
        next: () => {
          this.accounts.update(list => list.filter(item => item.id !== account.id));
          this.notify(`"${account.name}" foi excluída.`);
        },
        error: error => {
          if (error instanceof HttpErrorResponse && error.status === 409 && account.active) {
            this.notify(resolveHttpErrorMessage(error), 'Arquivar', () => this.archive(account), true);
            return;
          }
          this.handleActionError(error);
        }
      });
    });
  }

  openCardWizard(data: CardWizardDialogData): void {
    this.dialog.open(CardWizardDialogComponent, {
      data,
      width: '480px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet-full',
      autoFocus: 'dialog',
      ariaLabelledBy: 'cardWizardTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) {
        this.redirectToLogin();
        return;
      }
      if (result === CARD_WIZARD_BACK) {
        this.openCreate();
        return;
      }
      if (result && typeof result === 'object') {
        const card = result as CreditCard;
        this.view.set('ACTIVE');
        this.notify(data.card ? `Cartão "${card.name}" atualizado.` : `Cartão "${card.name}" cadastrado.`);
        this.loadAll();
      }
    });
  }

  private openForm(
    data: AccountFormDialogData & { onOpenCardWizard?: (name: string) => void },
    onSaved: (result: FinancialAccount) => void
  ): void {
    this.dialog.open(AccountFormDialogComponent, {
      data,
      width: '460px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'accountFormTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) {
        this.redirectToLogin();
        return;
      }
      if (isOpenCardWizardResult(result)) {
        data.onOpenCardWizard?.(result.name);
        return;
      }
      if (result && typeof result === 'object') {
        onSaved(result as FinancialAccount);
      }
    });
  }

  private upsert(account: FinancialAccount): void {
    this.accounts.update(list => this.sortByName([...list.filter(item => item.id !== account.id), account]));
  }

  /** Busca sem diferenciar maiúsculas e acentos ("poupanca" encontra "Poupança"). */
  private normalize(value: string): string {
    return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('pt-BR');
  }

  private handleActionError(error: unknown): void {
    if (this.handleUnauthorized(error)) return;
    this.notify(resolveHttpErrorMessage(error), undefined, undefined, true);
    if (error instanceof HttpErrorResponse && error.status === 404) {
      this.loadAll();
    }
  }

  private handleUnauthorized(error: unknown): boolean {
    if (!isUnauthorized(error)) return false;
    this.redirectToLogin();
    return true;
  }

  private redirectToLogin(): void {
    this.authService.logout();
    this.notify('Sua sessão expirou. Entre novamente para continuar.', undefined, undefined, true);
    this.router.navigate(['/login']);
  }

  private sortByName<T extends { name: string }>(items: T[]): T[] {
    return [...items].sort((a, b) => a.name.localeCompare(b.name, 'pt-BR', { sensitivity: 'base' }));
  }

  private notify(message: string, actionLabel?: string, onAction?: () => void, isError = false): void {
    const ref = this.snackBar.open(message, actionLabel ?? 'OK', {
      duration: actionLabel ? 6000 : 3500,
      horizontalPosition: 'center',
      verticalPosition: 'bottom',
      panelClass: [isError ? 'snackbar-danger' : 'snackbar-success']
    });
    if (onAction) {
      ref.onAction().subscribe(() => onAction());
    }
  }
}
