import { Component, computed, input, output } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { CategorySpend } from '../../../core/models/report.models';
import { formatCurrency } from '../../../core/utils/date-format.util';

export interface CategoryBar {
  /** Nulo em "Outras", que junta as menores e não abre filtro. */
  categoryId: number | null;
  name: string;
  amount: number;
  share: number;
  /** Largura da barra, relativa à maior (0–100). */
  width: number;
}

/**
 * Gastos do mês por categoria (#128): barras horizontais ordenadas, numa cor só.
 * Cada linha mostra nome, valor e participação; tocar abre os lançamentos da categoria.
 */
@Component({
  selector: 'nexo-category-bars',
  standalone: true,
  template: `
    <ol class="bars" role="list" [attr.aria-label]="ariaLabel()">
      @for (bar of bars(); track bar.name) {
        <li>
          @if (bar.categoryId !== null) {
            <button type="button" class="bar-row" (click)="pick.emit(bar.categoryId)"
                    [attr.aria-label]="bar.name + ': ' + money(bar.amount) + ', ' + percent(bar.share) + ' dos gastos. Ver lançamentos'">
              <ng-container *ngTemplateOutlet="row; context: { $implicit: bar }" />
            </button>
          } @else {
            <div class="bar-row static" [attr.aria-label]="bar.name + ': ' + money(bar.amount) + ', ' + percent(bar.share) + ' dos gastos'">
              <ng-container *ngTemplateOutlet="row; context: { $implicit: bar }" />
            </div>
          }
        </li>
      }
    </ol>

    <ng-template #row let-bar>
      <span class="bar-head">
        <span class="bar-name">{{ bar.name }}</span>
        <span class="bar-value">{{ money(bar.amount) }}</span>
        <span class="bar-share">{{ percent(bar.share) }}</span>
      </span>
      <span class="bar-track" aria-hidden="true">
        <span class="bar-fill" [class.other]="bar.categoryId === null" [style.width.%]="bar.width"></span>
      </span>
    </ng-template>
  `,
  imports: [NgTemplateOutlet],
  styles: [`
    :host { display: block; }
    .bars { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 2px; }
    .bar-row {
      display: flex; flex-direction: column; gap: 6px; width: 100%; padding: 8px 6px; margin: 0 -6px;
      box-sizing: content-box; font: inherit; color: inherit; text-align: left;
      background: transparent; border: none; border-radius: var(--nexo-radius-md); cursor: pointer;
      transition: background var(--nexo-transition-fast);
    }
    .bar-row.static { cursor: default; }
    .bar-row:not(.static):hover { background: var(--nexo-surface-hover); }
    .bar-row:not(.static):hover .bar-fill { filter: brightness(1.12); }
    .bar-row:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 0; }
    .bar-head { display: flex; align-items: baseline; gap: 8px; min-width: 0; }
    .bar-name { flex: 1; min-width: 0; font-size: 14px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .bar-value { font-size: 14px; font-weight: 700; white-space: nowrap; font-variant-numeric: tabular-nums; }
    .bar-share { width: 40px; text-align: right; font-size: 12px; color: var(--nexo-text-muted); font-variant-numeric: tabular-nums; }
    .bar-track { display: block; height: 10px; }
    .bar-fill {
      display: block; height: 100%; min-width: 4px; border-radius: 0 4px 4px 0;
      background: var(--chart-expense);
    }
    .bar-fill.other { background: var(--chart-muted); }
  `]
})
export class CategoryBarsComponent {
  readonly categories = input.required<CategorySpend[]>();
  /** Quantas categorias aparecem antes de juntar o resto em "Outras". */
  readonly limit = input(5);
  readonly ariaLabel = input('Gastos por categoria');
  readonly pick = output<number>();

  readonly total = computed(() => this.categories().reduce((sum, c) => sum + Number(c.amount), 0));

  readonly bars = computed<CategoryBar[]>(() => {
    const list = [...this.categories()].sort((a, b) => Number(b.amount) - Number(a.amount));
    const total = this.total();
    if (!total) return [];
    const limit = this.limit();
    const shown = list.length > limit + 1 ? list.slice(0, limit) : list;
    const rest = list.slice(shown.length);
    const rows = shown.map(c => ({ categoryId: c.categoryId as number | null, name: c.categoryName, amount: Number(c.amount) }));
    if (rest.length) {
      rows.push({ categoryId: null, name: `Outras (${rest.length})`, amount: rest.reduce((sum, c) => sum + Number(c.amount), 0) });
    }
    const max = Math.max(...rows.map(r => r.amount));
    return rows.map(r => ({ ...r, share: r.amount / total, width: (r.amount / max) * 100 }));
  });

  money(value: number): string {
    return formatCurrency(value);
  }

  percent(share: number): string {
    const value = share * 100;
    return value > 0 && value < 1 ? '<1%' : `${Math.round(value)}%`;
  }
}
