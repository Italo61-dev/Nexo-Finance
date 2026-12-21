import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, catchError, forkJoin, map, of, tap } from 'rxjs';
import { ALERT_SEVERITY, AlertStatus, BudgetAlert } from '../models/budget.models';
import { BudgetService } from './budget.service';


/**
 * Alertas de teto compartilhados pelo app: o sino do topo, a tela de tetos e o aviso rápido
 * depois de lançar uma despesa. Guarda a última faixa vista de cada categoria/mês para saber
 * quando ela piorou.
 */
@Injectable({ providedIn: 'root' })
export class BudgetAlertStore {
  private readonly budgetService = inject(BudgetService);
  private readonly lastStatus = new Map<string, AlertStatus>();

  readonly alerts = signal<BudgetAlert[]>([]);
  readonly unread = computed(() => this.alerts().filter(alert => !alert.read && alert.alertStatus !== 'NORMAL'));
  readonly unreadCount = computed(() => this.unread().length);

  /** Recarrega a lista do sino (alertas disparados de todos os meses). */
  refresh(): void {
    this.budgetService.getAlerts().pipe(catchError(() => of(null))).subscribe(alerts => {
      if (alerts) this.alerts.set(alerts);
    });
  }

  /** Anota a faixa atual de cada teto (ex.: ao abrir um mês na tela de lançamentos). */
  remember(alerts: Pick<BudgetAlert, 'categoryId' | 'referenceMonth' | 'alertStatus'>[]): void {
    for (const alert of alerts) this.lastStatus.set(this.key(alert.categoryId, alert.referenceMonth), alert.alertStatus);
  }

  /** Busca e anota as faixas de um mês. */
  rememberMonth(month: string): void {
    this.budgetService.getAlerts({ month, includeNormal: true })
      .pipe(catchError(() => of([] as BudgetAlert[])))
      .subscribe(alerts => this.remember(alerts));
  }

  /**
   * Depois de salvar despesas, devolve os alertas que mudaram para uma faixa pior.
   * Sem faixa anotada, avisa só se o alerta está disparado e ainda não foi lido.
   */
  checkChanges(contexts: { categoryId: number; month: string }[]): Observable<BudgetAlert[]> {
    const months = [...new Set(contexts.map(context => context.month))];
    if (months.length === 0) return of([]);
    return forkJoin(months.map(month =>
      this.budgetService.getAlerts({ month, includeNormal: true }).pipe(catchError(() => of([] as BudgetAlert[])))
    )).pipe(
      map(lists => lists.flat()),
      map(alerts => {
        const changed = contexts
          .map(context => alerts.find(a => a.categoryId === context.categoryId && a.referenceMonth === context.month))
          .filter((alert): alert is BudgetAlert => !!alert)
          .filter(alert => {
            const before = this.lastStatus.get(this.key(alert.categoryId, alert.referenceMonth));
            return before === undefined
              ? alert.alertStatus !== 'NORMAL' && !alert.read
              : ALERT_SEVERITY[alert.alertStatus] > ALERT_SEVERITY[before];
          });
        this.remember(alerts);
        return [...new Map(changed.map(alert => [alert.id, alert])).values()];
      }),
      tap(changed => { if (changed.length) this.refresh(); })
    );
  }

  markRead(alert: BudgetAlert): void {
    this.alerts.update(list => list.map(a => (a.id === alert.id ? { ...a, read: true } : a)));
    this.budgetService.markAlertRead(alert.id).subscribe({ error: () => this.refresh() });
  }

  markAllRead(): void {
    const ids = this.unread().map(alert => alert.id);
    if (!ids.length) return;
    this.alerts.update(list => list.map(a => (ids.includes(a.id) ? { ...a, read: true } : a)));
    forkJoin(ids.map(id => this.budgetService.markAlertRead(id))).subscribe({ error: () => this.refresh() });
  }

  clear(): void {
    this.alerts.set([]);
    this.lastStatus.clear();
  }

  private key(categoryId: number, month: string): string {
    return `${month}:${categoryId}`;
  }
}

/** Texto do aviso: "Alimentação chegou a 85% do teto". */
export function alertMessage(alert: Pick<BudgetAlert, 'categoryName' | 'alertStatus' | 'reachedPercentage'>): string {
  const percent = Math.round(Number(alert.reachedPercentage));
  if (alert.alertStatus === 'EXCEEDED') return `${alert.categoryName} passou do teto (${percent}%)`;
  if (alert.alertStatus === 'LIMIT_REACHED') return `${alert.categoryName} chegou ao teto`;
  return `${alert.categoryName} chegou a ${percent}% do teto`;
}
