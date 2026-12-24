import { Component, computed, input, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { addMonths, capitalize, isoDate, monthName } from '../../../core/utils/date-format.util';

/** Seletor de mês (AAAA-MM) com setas e atalho para voltar ao mês atual. */
@Component({
  selector: 'nexo-month-switch',
  standalone: true,
  imports: [MatIconModule],
  template: `
    <div class="month-row">
      <div class="month-switch" role="group" aria-label="Mês">
        <button type="button" class="month-btn" (click)="go(-1)" aria-label="Mês anterior">
          <mat-icon>chevron_left</mat-icon>
        </button>
        <span class="month-label" aria-live="polite">
          <span class="month-name">{{ name() }}</span>
          <span class="month-year">{{ year() }}</span>
        </span>
        <button type="button" class="month-btn" (click)="go(1)" aria-label="Próximo mês">
          <mat-icon>chevron_right</mat-icon>
        </button>
      </div>
      @if (!isCurrent()) {
        <button type="button" class="today-btn" (click)="monthChange.emit(current())" aria-label="Voltar para o mês atual">
          <mat-icon aria-hidden="true">today</mat-icon>
          Hoje
        </button>
      }
    </div>
  `,
  styles: [`
    :host { display: block; }
    .month-row {
      display: flex;
      align-items: center;
      gap: 8px;
    }

    .month-switch {
      display: inline-flex;
      align-items: center;
      padding: 3px;
      border-radius: 999px;
      background: var(--nexo-surface);
      border: 1px solid var(--nexo-border);
    }

    .month-btn {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      width: 34px;
      height: 34px;
      border: none;
      border-radius: 999px;
      background: transparent;
      color: var(--nexo-text-secondary);
      cursor: pointer;
      transition: background 0.15s, color 0.15s;

      mat-icon {
        font-size: 22px;
        width: 22px;
        height: 22px;
      }

      &:hover {
        background: var(--nexo-surface-hover);
        color: var(--nexo-text-primary);
      }

      &:active {
        transform: scale(0.94);
      }

      &:focus-visible {
        outline: 2px solid var(--nexo-primary);
        outline-offset: 1px;
      }
    }

    .month-label {
      display: inline-flex;
      align-items: baseline;
      justify-content: center;
      gap: 6px;
      min-width: 128px;
      padding: 0 6px;
      font-variant-numeric: tabular-nums;
    }

    .month-name {
      font-size: 15px;
      font-weight: 700;
      color: var(--nexo-text-primary);
    }

    .month-year {
      font-size: 13px;
      font-weight: 500;
      color: var(--nexo-text-muted);
    }

    .today-btn {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      height: 34px;
      padding: 0 12px 0 10px;
      border: none;
      border-radius: 999px;
      background: var(--nexo-primary-glow);
      color: var(--nexo-primary-text);
      font: inherit;
      font-size: 13px;
      font-weight: 700;
      cursor: pointer;
      animation: today-in 0.18s ease-out;

      mat-icon {
        font-size: 17px;
        width: 17px;
        height: 17px;
      }

      &:focus-visible {
        outline: 2px solid var(--nexo-primary);
        outline-offset: 1px;
      }
    }

    @keyframes today-in {
      from {
        opacity: 0;
        transform: translateX(-4px);
      }
    }
  `]
})
export class MonthSwitchComponent {
  readonly month = input.required<string>();
  readonly monthChange = output<string>();

  readonly name = computed(() => capitalize(monthName(this.month())));
  readonly year = computed(() => this.month().slice(0, 4));
  readonly current = () => isoDate(0).slice(0, 7);
  readonly isCurrent = computed(() => this.month() === this.current());

  go(delta: number): void {
    this.monthChange.emit(addMonths(this.month(), delta));
  }
}
