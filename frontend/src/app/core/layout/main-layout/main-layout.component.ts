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

  /** Não lidos primeiro; no máximo 20 no painel. */
  readonly visibleAlerts = computed(() =>
    [...this.alertStore.alerts()]
      .filter(alert => alert.alertStatus !== 'NORMAL')
      .sort((a, b) => Number(a.read) - Number(b.read) || (b.notifiedAt ?? '').localeCompare(a.notifiedAt ?? ''))
      .slice(0, 20)
  );

  constructor() {
    this.alertStore.refresh();
    this.router.events.pipe(
      filter(event => event instanceof NavigationEnd),
      takeUntilDestroyed()
    ).subscribe(() => this.alertStore.refresh());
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
    this.snackBar.open('Sessão finalizada com sucesso.', 'Fechar', {
      duration: 3000,
      horizontalPosition: 'end',
      verticalPosition: 'top'
    });
    this.router.navigate(['/login']);
  }
}
