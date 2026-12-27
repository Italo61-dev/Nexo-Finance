import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { catchError, forkJoin, map, of } from 'rxjs';
import { AuthService } from '../../core/services/auth.service';
import { BudgetService } from '../../core/services/budget.service';
import { BudgetAlertStore } from '../../core/services/budget-alert.store';
import { CategoryService } from '../../core/services/category.service';
import { TransactionService } from '../../core/services/transaction.service';
import { ALERT_LABEL, AlertStatus, BudgetDetail, DEFAULT_ALERT_PERCENTAGE, MonthlyPlanningSummary } from '../../core/models/budget.models';
import { Category } from '../../core/models/category.models';
import { Transaction } from '../../core/models/transaction.models';
import { addMonths, formatCurrency, isoDate, monthLabel, monthName } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { EmptyStateComponent } from '../../shared/components/empty-state/empty-state.component';
import { MonthSwitchComponent } from '../../shared/components/month-switch/month-switch.component';
import { SkeletonLoaderComponent } from '../../shared/components/skeleton-loader/skeleton-loader.component';
import { SwipeAction, SwipeRowComponent } from '../../shared/components/swipe-row/swipe-row.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { BudgetFormDialogComponent, BudgetFormDialogData } from './budget-form-dialog.component';

export interface UnbudgetedCategory {
  category: Category;
  spent: number;
}

const EDIT: SwipeAction = { id: 'edit', label: 'Editar', icon: 'edit', tone: 'primary' };
const REMOVE: SwipeAction = { id: 'delete', label: 'Remover', icon: 'delete', tone: 'danger' };

/** Tetos de gasto por categoria no mês, com a faixa de alerta de cada um. */
@Component({
  selector: 'app-budgets',
  standalone: true,
  imports: [MatIconModule, MatButtonModule, MatSnackBarModule, MatDialogModule, EmptyStateComponent, MonthSwitchComponent, SkeletonLoaderComponent, SwipeRowComponent],
  templateUrl: './budgets.component.html',
  styleUrl: './budgets.component.scss'
})
export class BudgetsComponent implements OnInit {
  private readonly budgetService = inject(BudgetService);
  private readonly alertStore = inject(BudgetAlertStore);
  private readonly categoryService = inject(CategoryService);
  private readonly transactionService = inject(TransactionService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);

  readonly actions = [EDIT, REMOVE];
  readonly month = signal(this.initialMonth());
  readonly summary = signal<MonthlyPlanningSummary | null>(null);
  readonly categories = signal<Category[]>([]);
  readonly transactions = signal<Transaction[]>([]);
  readonly defaultAlertPercentage = signal(DEFAULT_ALERT_PERCENTAGE);
  /** Quantos tetos o mês anterior tem (para oferecer a cópia). */
  readonly previousCount = signal(0);
  readonly loading = signal(false);
  readonly copying = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly isFuture = computed(() => this.month() > isoDate(0).slice(0, 7));
  readonly previousMonthName = computed(() => monthName(addMonths(this.month(), -1)));
  readonly spentLabel = computed(() => (this.isFuture() ? 'Comprometido' : 'Gasto'));

  /** Mais perto do limite primeiro. */
  readonly budgets = computed<BudgetDetail[]>(() =>
    [...(this.summary()?.categories ?? [])].sort((a, b) => Number(b.reachedPercentage) - Number(a.reachedPercentage)
      || a.budget.categoryName.localeCompare(b.budget.categoryName, 'pt-BR'))
  );

  readonly totalLimit = computed(() => Number(this.summary()?.totalBudgetLimit ?? 0));
  readonly totalSpent = computed(() => Number(this.summary()?.totalBudgetCommitted ?? 0));
  readonly totalRemaining = computed(() => this.totalLimit() - this.totalSpent());
  readonly totalPercent = computed(() => (this.totalLimit() ? Math.round((this.totalSpent() / this.totalLimit()) * 100) : 0));
  readonly totalStatus = computed<AlertStatus>(() => {
    const percent = this.totalPercent();
    if (percent > 100) return 'EXCEEDED';
    if (percent === 100) return 'LIMIT_REACHED';
    return percent >= this.defaultAlertPercentage() ? 'WARNING' : 'NORMAL';
  });

  /** Gasto do mês por categoria de despesa (sem cancelados). */
  readonly spentByCategory = computed<Record<number, number>>(() => {
    const totals: Record<number, number> = {};
    for (const t of this.transactions()) {
      if (t.type !== 'EXPENSE' || t.status === 'CANCELED') continue;
      totals[t.categoryId] = (totals[t.categoryId] ?? 0) + Number(t.amount);
    }
    return totals;
  });

  /** Categorias de despesa ativas sem teto no mês, as que mais gastaram primeiro. */
  readonly unbudgeted = computed<UnbudgetedCategory[]>(() => {
    const withBudget = new Set(this.budgets().map(d => d.budget.categoryId));
    const spent = this.spentByCategory();
    return this.categories()
      .filter(c => c.type === 'EXPENSE' && c.active && !withBudget.has(c.id))
      .map(category => ({ category, spent: spent[category.id] ?? 0 }))
      .sort((a, b) => b.spent - a.spent || a.category.name.localeCompare(b.category.name, 'pt-BR'));
  });

  readonly isEmpty = computed(() => !this.loading() && !this.loadError() && this.budgets().length === 0);

  ngOnInit(): void {
    this.budgetService.getDefaultAlertPercentage().subscribe(value => this.defaultAlertPercentage.set(value));
    this.load();
  }

  setMonth(month: string): void {
    this.month.set(month);
    this.router.navigate([], { relativeTo: this.route, queryParams: { month }, replaceUrl: true });
    this.load();
  }

  load(): void {
    const month = this.month();
    this.loading.set(true);
    this.loadError.set(null);
    forkJoin({
      summary: this.budgetService.getSummary(month),
      transactions: this.transactionService.getMonth(month),
      categories: this.categoryService.getCategories({ type: 'EXPENSE' })
    }).subscribe({
      next: ({ summary, transactions, categories }) => {
        if (month !== this.month()) return;
        this.summary.set(summary);
        this.transactions.set(transactions);
        this.categories.set(categories);
        this.alertStore.remember(summary.categories.filter(d => d.alert).map(d => d.alert!));
        this.loading.set(false);
        if (summary.categories.length === 0) this.loadPreviousCount(month);
      },
      error: error => this.onLoadError(error)
    });
  }

  onAction(detail: BudgetDetail, action: string): void {
    if (action === 'edit') this.openForm({ detail });
    if (action === 'delete') this.remove(detail);
  }

  openCreate(categoryId?: number): void {
    this.openForm({ categoryId });
  }

  copyPrevious(): void {
    if (this.copying()) return;
    const from = addMonths(this.month(), -1);
    this.copying.set(true);
    this.budgetService.copy(from, this.month()).subscribe({
      next: created => {
        this.copying.set(false);
        this.notify(created.length
          ? `${created.length} ${created.length === 1 ? 'teto copiado' : 'tetos copiados'} de ${monthName(from)}.`
          : `Nenhum teto novo para copiar de ${monthName(from)}.`);
        this.afterChange();
      },
      error: error => {
        this.copying.set(false);
        this.handleActionError(error);
      }
    });
  }

  status(detail: BudgetDetail): string {
    return ALERT_LABEL[detail.alertStatus];
  }

  width(detail: BudgetDetail): number {
    return Math.min(100, Number(detail.reachedPercentage));
  }

  /** Onde fica o aviso na barra (ex.: 80%). */
  marker(detail: BudgetDetail): number {
    return Math.min(100, Number(detail.budget.alertPercentage));
  }

  /** Quanto do gasto ainda é planejado no cartão (#187). */
  planned(detail: BudgetDetail): number {
    return Number(detail.plannedAmount ?? 0);
  }

  remaining(detail: BudgetDetail): string {
    const value = Number(detail.remainingAmount);
    return value < 0 ? `Passou ${this.money(-value)}` : `Faltam ${this.money(value)}`;
  }

  money(value: number): string {
    return formatCurrency(Number(value));
  }

  monthTitle(): string {
    return monthLabel(this.month());
  }

  private openForm(options: { detail?: BudgetDetail; categoryId?: number }): void {
    const data: BudgetFormDialogData = {
      month: this.month(),
      detail: options.detail,
      categoryId: options.categoryId,
      categories: this.unbudgeted().map(u => u.category),
      spent: this.spentByCategory(),
      defaultAlertPercentage: this.defaultAlertPercentage()
    };
    this.dialog.open(BudgetFormDialogComponent, {
      data,
      width: '460px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'dialog',
      ariaLabelledBy: 'budgetFormTitle'
    }).afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) return this.redirectToLogin();
      if (!result || typeof result !== 'object') return;
      const saved = result as BudgetDetail;
      this.notify(options.detail ? 'Teto atualizado.' : `Teto de ${saved.budget.categoryName} definido.`);
      this.afterChange();
    });
  }

  private remove(detail: BudgetDetail): void {
    const { budget } = detail;
    this.budgetService.remove(budget.id).subscribe({
      next: () => {
        this.summary.update(s => s && { ...s, categories: s.categories.filter(d => d.budget.id !== budget.id) });
        this.notify(`Teto de ${budget.categoryName} removido deste mês em diante.`, 'Desfazer', () => this.undoRemove(detail));
        this.afterChange();
      },
      error: error => this.handleActionError(error)
    });
  }

  private undoRemove(detail: BudgetDetail): void {
    const { budget } = detail;
    this.budgetService.create({
      categoryId: budget.categoryId,
      referenceMonth: budget.referenceMonth,
      limitAmount: Number(budget.limitAmount),
      alertPercentage: budget.inheritedAlertPercentage ? null : Number(budget.alertPercentage)
    }).subscribe({
      next: () => this.afterChange(),
      error: error => this.handleActionError(error)
    });
  }

  private afterChange(): void {
    this.alertStore.refresh();
    this.load();
  }

  private loadPreviousCount(month: string): void {
    this.previousCount.set(0);
    this.budgetService.getSummary(addMonths(month, -1)).pipe(
      map(summary => summary.categories.length),
      catchError(() => of(0))
    ).subscribe(count => {
      if (month === this.month()) this.previousCount.set(count);
    });
  }

  private initialMonth(): string {
    const month = this.route.snapshot.queryParamMap.get('month');
    return month && /^\d{4}-(0[1-9]|1[0-2])$/.test(month) ? month : isoDate(0).slice(0, 7);
  }

  private onLoadError(error: unknown): void {
    this.loading.set(false);
    if (isUnauthorized(error)) return this.redirectToLogin();
    this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar os tetos.'));
  }

  private handleActionError(error: unknown): void {
    if (isUnauthorized(error)) return this.redirectToLogin();
    this.notify(resolveHttpErrorMessage(error), undefined, undefined, true);
    this.load();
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
