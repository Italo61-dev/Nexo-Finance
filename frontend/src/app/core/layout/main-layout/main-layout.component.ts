import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { AuthService } from '../../services/auth.service';
import { ThemeService } from '../../services/theme.service';
import { BudgetAlertStore, alertMessage } from '../../services/budget-alert.store';
import { BudgetAlert } from '../../models/budget.models';
import { monthLabel } from '../../utils/date-format.util';
import { BadgeComponent } from '../../../shared/components/badge/badge.component';
import { MatDialog } from '@angular/material/dialog';
import { DueAlertStore } from '../../services/due-alert.store';
import { ProfileStore } from '../../services/profile.store';
import { initials } from '../../models/profile.models';
import { DueAlert, dueAlertKey, dueWhen } from '../../models/due-alert.models';
import { CreditCardService } from '../../services/credit-card.service';
import { formatCurrency } from '../../utils/date-format.util';
import { InvoicesDialogComponent, InvoicesDialogData } from '../../../features/accounts/invoices-dialog.component';
import { DIALOG_UNAUTHORIZED } from '../../../features/categories/category-form-dialog.component';

@Component({
  selector: 'nexo-main-layout',
  standalone: true,
  imports: [
    CommonModule,
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatIconModule,
    MatButtonModule,
    MatTooltipModule,
    MatSnackBarModule,
    MatMenuModule,
    BadgeComponent
  ],
  templateUrl: './main-layout.component.html',
  styleUrl: './main-layout.component.scss'
})
export class MainLayoutComponent {
  readonly authService = inject(AuthService);
  readonly themeService = inject(ThemeService);
  private readonly router = inject(Router);
  private readonly snackBar = inject(MatSnackBar);

  readonly isSidebarCollapsed = signal<boolean>(false);
  readonly isMobileMenuOpen = signal<boolean>(false);
  readonly alertStore = inject(BudgetAlertStore);
  readonly dueStore = inject(DueAlertStore);
  readonly profileStore = inject(ProfileStore);
  readonly initials = initials;
  private readonly dialog = inject(MatDialog);
  private readonly cardService = inject(CreditCardService);

  /** Sino: tetos e vencimentos (#129) somados. */
  readonly unreadTotal = computed(() => this.alertStore.unreadCount() + this.dueStore.unreadCount());
  /** Vencidos primeiro, depois os mais próximos; não lidos antes dos lidos. */
  readonly visibleDue = computed(() =>
    [...this.dueStore.alerts()].sort((a, b) => Number(a.read) - Number(b.read) || a.daysUntilDue - b.daysUntilDue).slice(0, 20)
  );
  readonly dueKey = dueAlertKey;

  /** Não lidos primeiro; no máximo 20 no painel. */
  readonly visibleAlerts = computed(() =>
    [...this.alertStore.alerts()]
      .filter(alert => alert.alertStatus !== 'NORMAL')
      .sort((a, b) => Number(a.read) - Number(b.read) || (b.notifiedAt ?? '').localeCompare(a.notifiedAt ?? ''))
      .slice(0, 20)
  );

  constructor() {
    this.profileStore.load();
    this.refreshAlerts();
    this.router.events.pipe(
      filter(event => event instanceof NavigationEnd),
      takeUntilDestroyed()
    ).subscribe(() => this.refreshAlerts());
  }

  refreshAlerts(): void {
    this.alertStore.refresh();
    this.dueStore.refresh();
  }

  markAllRead(): void {
    this.alertStore.markAllRead();
    this.dueStore.markAllRead();
  }

  /** "Fatura Roxinho vence amanhã" */
  dueMessage(alert: DueAlert): string {
    return `${alert.title} ${dueWhen(alert.daysUntilDue)}`;
  }

  dueMeta(alert: DueAlert): string {
    return `${alert.kind === 'INVOICE' ? 'Fatura' : 'Conta a pagar'} · ${formatCurrency(Number(alert.amount))}`;
  }

  /** Fatura abre o detalhe dela; conta a pagar abre os lançamentos do mês. */
  openDue(alert: DueAlert): void {
    if (!alert.read) this.dueStore.markRead(alert);
    if (alert.kind === 'BILL') {
      this.router.navigate(['/transactions'], { queryParams: { month: alert.planningMonth } });
      return;
    }
    this.cardService.getCards().subscribe({
      next: cards => {
        const card = cards.find(c => c.accountId === alert.accountId);
        if (!card) return;
        this.dialog.open(InvoicesDialogComponent, {
          data: { card, dueMonth: alert.dueMonth ?? undefined } satisfies InvoicesDialogData,
          width: '520px',
          maxWidth: '100vw',
          panelClass: 'nexo-sheet',
          autoFocus: 'dialog',
          ariaLabelledBy: 'invoicesTitle'
        }).afterClosed().subscribe(result => {
          if (result === DIALOG_UNAUTHORIZED) {
            this.onLogout();
            return;
          }
          this.dueStore.refresh();
        });
      }
    });
  }

  message(alert: BudgetAlert): string {
    return alertMessage(alert);
  }

  alertMonth(alert: BudgetAlert): string {
    return monthLabel(alert.referenceMonth);
  }

  openAlert(alert: BudgetAlert): void {
    if (!alert.read) this.alertStore.markRead(alert);
    this.router.navigate(['/budgets'], { queryParams: { month: alert.referenceMonth } });
  }

  toggleSidebarCollapse(): void {
    this.isSidebarCollapsed.update(collapsed => !collapsed);
  }

  toggleMobileMenu(): void {
    this.isMobileMenuOpen.update(open => !open);
  }

  closeMobileMenu(): void {
    this.isMobileMenuOpen.set(false);
  }

  onToggleTheme(): void {
    this.themeService.toggleTheme();
  }

  onLogout(): void {
    this.authService.logout();
    this.alertStore.clear();
    this.dueStore.clear();
    this.profileStore.clear();
    this.snackBar.open('Sessão finalizada com sucesso.', 'Fechar', {
      duration: 3000,
      horizontalPosition: 'end',
      verticalPosition: 'top'
    });
    this.router.navigate(['/login']);
  }
}
