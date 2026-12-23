import { Injectable, computed, inject, signal } from '@angular/core';
import { catchError, of } from 'rxjs';
import { DueAlert, dueAlertKey } from '../models/due-alert.models';
import { DueAlertService } from './due-alert.service';

/**
 * Avisos de vencimento do sino (#129): faturas e contas a pagar que vencem em até 3 dias ou já venceram.
 * O servidor calcula; quando a conta ou a fatura é paga, o aviso some no próximo refresh.
 */
@Injectable({ providedIn: 'root' })
export class DueAlertStore {
  private readonly service = inject(DueAlertService);

  readonly alerts = signal<DueAlert[]>([]);
  readonly unread = computed(() => this.alerts().filter(alert => !alert.read));
  readonly unreadCount = computed(() => this.unread().length);

  refresh(): void {
    this.service.getAlerts().pipe(catchError(() => of(null))).subscribe(alerts => {
      if (alerts) this.alerts.set(alerts);
    });
  }

  markRead(alert: DueAlert): void {
    this.markMany([alert]);
  }

  markAllRead(): void {
    this.markMany(this.unread());
  }

  clear(): void {
    this.alerts.set([]);
  }

  private markMany(list: DueAlert[]): void {
    if (!list.length) return;
    const keys = new Set(list.map(dueAlertKey));
    this.alerts.update(all => all.map(a => (keys.has(dueAlertKey(a)) ? { ...a, read: true } : a)));
    this.service.markRead(list).subscribe({ error: () => this.refresh() });
  }
}
