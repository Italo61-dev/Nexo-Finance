import { Component, ElementRef, computed, input, output, signal, viewChild } from '@angular/core';
import { CdkConnectedOverlay, CdkOverlayOrigin, ConnectedPosition } from '@angular/cdk/overlay';
import { MatIconModule } from '@angular/material/icon';
import { capitalize, isoDate, monthName } from '../../../core/utils/date-format.util';

interface CalendarDay {
  iso: string;
  day: number;
  outside: boolean;
}

const WEEKDAYS = ['D', 'S', 'T', 'Q', 'Q', 'S', 'S'];
const WEEKDAY_NAMES = ['domingo', 'segunda', 'terça', 'quarta', 'quinta', 'sexta', 'sábado'];

/** Converte 'AAAA-MM-DD' em Date local (sem fuso). */
function toDate(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, m - 1, d);
}

function toIso(date: Date): string {
  return isoDate(0, date);
}

/**
 * Campo de data padrão do app: botão com a data e um calendário com a mesma largura do campo.
 * Teclado: setas mudam o dia, PageUp/PageDown o mês, Enter escolhe, Esc fecha.
 */
@Component({
  selector: 'nexo-date-picker',
  standalone: true,
  imports: [CdkConnectedOverlay, CdkOverlayOrigin, MatIconModule],
  template: `
    <button
      #trigger
      type="button"
      class="trigger"
      cdkOverlayOrigin
      #origin="cdkOverlayOrigin"
      [id]="inputId()"
      [class.open]="open()"
      aria-haspopup="dialog"
      [attr.aria-expanded]="open()"
      [attr.aria-labelledby]="ariaLabelledBy()"
      (click)="toggle()"
      (keydown)="onTriggerKey($event)"
    >
      <span class="lead" aria-hidden="true"><mat-icon>event</mat-icon></span>
      <span class="value">{{ display() }}</span>
      <mat-icon class="chevron" aria-hidden="true">expand_more</mat-icon>
    </button>

    <ng-template
      cdkConnectedOverlay
      [cdkConnectedOverlayOrigin]="origin"
      [cdkConnectedOverlayOpen]="open()"
      [cdkConnectedOverlayPositions]="positions"
      [cdkConnectedOverlayWidth]="width() + 'px'"
      [cdkConnectedOverlayHasBackdrop]="true"
      [cdkConnectedOverlayViewportMargin]="12"
      cdkConnectedOverlayBackdropClass="cdk-overlay-transparent-backdrop"
      (backdropClick)="close()"
      (detach)="close(false)"
      (overlayKeydown)="onPanelKey($event)"
    >
      <div class="nexo-date-panel" role="dialog" aria-label="Escolher data">
        <div class="shortcuts">
          <button type="button" class="shortcut" [class.active]="value() === today" (click)="choose(today)">Hoje</button>
          <button type="button" class="shortcut" [class.active]="value() === yesterday" (click)="choose(yesterday)">Ontem</button>
        </div>
        <div class="cal-head">
          <button type="button" class="cal-nav" (click)="shiftMonth(-1)" aria-label="Mês anterior"><mat-icon>chevron_left</mat-icon></button>
          <span class="cal-title" aria-live="polite">{{ viewTitle() }}</span>
          <button type="button" class="cal-nav" (click)="shiftMonth(1)" aria-label="Próximo mês"><mat-icon>chevron_right</mat-icon></button>
        </div>
        <div class="cal-grid" role="grid" [attr.aria-label]="viewTitle()">
          @for (w of weekdays; track $index) {
            <span class="weekday" role="columnheader" aria-hidden="true">{{ w }}</span>
          }
          @for (day of days(); track day.iso) {
            <button
              type="button"
              role="gridcell"
              class="day"
              [class.outside]="day.outside"
              [class.today]="day.iso === today"
              [class.selected]="day.iso === value()"
              [class.focused]="day.iso === focusIso()"
              [attr.aria-selected]="day.iso === value()"
              [attr.aria-label]="ariaDay(day.iso)"
              [attr.data-iso]="day.iso"
              [tabindex]="day.iso === focusIso() ? 0 : -1"
              (click)="choose(day.iso)"
            >{{ day.day }}</button>
          }
        </div>
      </div>
    </ng-template>
  `,
  styles: [`
    :host { display: block; }
    .trigger {
      display: flex; align-items: center; gap: 0.6rem; width: 100%; min-height: 48px;
      padding: 0.45rem 0.75rem 0.45rem 0.9rem; border-radius: var(--nexo-radius-md);
      border: 1px solid var(--nexo-border); background: var(--nexo-surface-secondary);
      color: var(--nexo-text-primary); font: inherit; font-size: 0.95rem; text-align: left; cursor: pointer;
      transition: border-color .15s, box-shadow .15s;
    }
    .trigger:hover { border-color: var(--nexo-text-muted); }
    .trigger:focus-visible, .trigger.open { outline: none; border-color: var(--nexo-primary); box-shadow: 0 0 0 3px var(--nexo-primary-glow); }
    .lead {
      display: inline-flex; align-items: center; justify-content: center; width: 30px; height: 30px; flex-shrink: 0;
      border-radius: 9px; background: var(--nexo-primary-glow); color: var(--nexo-primary-text);
    }
    .lead mat-icon { font-size: 18px; width: 18px; height: 18px; }
    .value { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .chevron { color: var(--nexo-text-muted); transition: transform .2s ease; }
    .open .chevron { transform: rotate(180deg); color: var(--nexo-primary-text); }
  `]
})
export class DatePickerComponent {
  readonly value = input.required<string>();
  readonly inputId = input<string | null>(null);
  readonly ariaLabelledBy = input<string | null>(null);
  readonly valueChange = output<string>();

  readonly open = signal(false);
  readonly width = signal(0);
  /** Dia com foco do teclado; o mês mostrado acompanha ele. */
  readonly focusIso = signal(isoDate(0));
  readonly weekdays = WEEKDAYS;
  readonly today = isoDate(0);
  readonly yesterday = isoDate(-1);

  private readonly trigger = viewChild.required<ElementRef<HTMLButtonElement>>('trigger');

  readonly positions: ConnectedPosition[] = [
    { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top', offsetY: 6 },
    { originX: 'start', originY: 'top', overlayX: 'start', overlayY: 'bottom', offsetY: -6 }
  ];

  readonly display = computed(() => {
    const iso = this.value();
    const date = toDate(iso);
    const label = `${date.getDate()} de ${monthName(iso)}${date.getFullYear() !== toDate(this.today).getFullYear() ? ` de ${date.getFullYear()}` : ''}`;
    if (iso === this.today) return `Hoje, ${label}`;
    if (iso === this.yesterday) return `Ontem, ${label}`;
    return `${capitalize(WEEKDAY_NAMES[date.getDay()])}, ${label}`;
  });

  readonly viewTitle = computed(() => {
    const iso = this.focusIso();
    return `${capitalize(monthName(iso))} ${iso.slice(0, 4)}`;
  });

  readonly days = computed<CalendarDay[]>(() => {
    const focus = toDate(this.focusIso());
    const first = new Date(focus.getFullYear(), focus.getMonth(), 1);
    const start = new Date(first);
    start.setDate(1 - first.getDay());
    return Array.from({ length: 42 }, (_, i) => {
      const date = new Date(start.getFullYear(), start.getMonth(), start.getDate() + i);
      return { iso: toIso(date), day: date.getDate(), outside: date.getMonth() !== focus.getMonth() };
    });
  });

  toggle(): void {
    if (this.open()) this.close();
    else this.openPanel();
  }

  openPanel(): void {
    this.width.set(Math.max(this.trigger().nativeElement.getBoundingClientRect().width, 280));
    this.focusIso.set(this.value());
    this.open.set(true);
    this.focusDay();
  }

  close(refocus = true): void {
    if (!this.open()) return;
    this.open.set(false);
    if (refocus) this.trigger().nativeElement.focus();
  }

  choose(iso: string): void {
    if (iso !== this.value()) this.valueChange.emit(iso);
    this.close();
  }

  shiftMonth(delta: number): void {
    const date = toDate(this.focusIso());
    const target = new Date(date.getFullYear(), date.getMonth() + delta, 1);
    const lastDay = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate();
    target.setDate(Math.min(date.getDate(), lastDay));
    this.focusIso.set(toIso(target));
  }

  ariaDay(iso: string): string {
    const date = toDate(iso);
    return `${WEEKDAY_NAMES[date.getDay()]}, ${date.getDate()} de ${monthName(iso)} de ${date.getFullYear()}`;
  }

  onTriggerKey(event: KeyboardEvent): void {
    if (!this.open() && ['ArrowDown', 'ArrowUp'].includes(event.key)) {
      event.preventDefault();
      this.openPanel();
    }
  }

  onPanelKey(event: KeyboardEvent): void {
    const moves: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 };
    if (event.key in moves) {
      event.preventDefault();
      const date = toDate(this.focusIso());
      date.setDate(date.getDate() + moves[event.key]);
      this.focusIso.set(toIso(date));
      this.focusDay();
    } else if (event.key === 'PageUp' || event.key === 'PageDown') {
      event.preventDefault();
      this.shiftMonth(event.key === 'PageUp' ? -1 : 1);
      this.focusDay();
    } else if (event.key === 'Escape') {
      event.preventDefault();
      this.close();
    } else if (event.key === 'Tab') {
      this.close(false);
    }
  }

  private focusDay(): void {
    setTimeout(() => document.querySelector<HTMLElement>(`.nexo-date-panel [data-iso="${this.focusIso()}"]`)?.focus());
  }
}
