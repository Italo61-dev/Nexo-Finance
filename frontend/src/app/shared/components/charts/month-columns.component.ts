import { Component, computed, input, signal } from '@angular/core';
import { MonthTotals } from '../../../core/models/report.models';
import { formatCurrency, monthLabel, monthName } from '../../../core/utils/date-format.util';

/** Passo "redondo" do eixo: 1, 2, 2,5 ou 5 × 10ⁿ, para no máximo 4 linhas. */
function niceStep(max: number): number {
  if (max <= 0) return 1;
  const raw = max / 4;
  const power = 10 ** Math.floor(Math.log10(raw));
  const unit = raw / power;
  const nice = unit <= 1 ? 1 : unit <= 2 ? 2 : unit <= 2.5 ? 2.5 : unit <= 5 ? 5 : 10;
  return nice * power;
}

/**
 * Entradas e saídas dos últimos meses (#128): colunas lado a lado por mês, um eixo só.
 * Tocar ou passar o mouse num mês mostra os valores; "Ver em tabela" mostra tudo sem depender da cor.
 */
@Component({
  selector: 'nexo-month-columns',
  standalone: true,
  template: `
    <div class="head">
      <ul class="legend" aria-label="Legenda">
        <li><span class="swatch income" aria-hidden="true"></span>Entradas</li>
        <li><span class="swatch expense" aria-hidden="true"></span>Saídas</li>
      </ul>
      <button type="button" class="table-toggle" (click)="showTable.set(!showTable())" [attr.aria-pressed]="showTable()">
        {{ showTable() ? 'Ver gráfico' : 'Ver em tabela' }}
      </button>
    </div>

    @if (showTable()) {
      <div class="table-wrap">
      <table class="table">
        <thead>
          <tr><th scope="col">Mês</th><th scope="col">Entradas</th><th scope="col">Saídas</th><th scope="col">Saldo</th></tr>
        </thead>
        <tbody>
          @for (m of months(); track m.month) {
            <tr>
              <th scope="row" [attr.aria-label]="longMonth(m.month)">{{ tableMonth(m.month) }}</th>
              <td>{{ money(m.income) }}</td>
              <td>{{ money(m.expense) }}</td>
              <td [class.negative]="m.income - m.expense < 0">{{ money(m.income - m.expense) }}</td>
            </tr>
          }
        </tbody>
      </table>
      </div>
    } @else {
      <div class="chart" role="group" aria-label="Entradas e saídas por mês">
        <div class="plot">
          @for (tick of ticks(); track tick) {
            <div class="grid-line" [class.base]="tick === 0" [style.bottom.%]="(tick / scaleMax()) * 100">
              <span class="tick">{{ compact(tick) }}</span>
            </div>
          }
          <div class="columns">
            @for (m of months(); track m.month; let i = $index) {
              <button type="button" class="month" [class.active]="active() === i" [class.current]="i === months().length - 1"
                      (pointerenter)="onHover($event, i)" (pointerleave)="onHover($event, null)" (focus)="active.set(i)" (blur)="active.set(null)"
                      (click)="active.set(i)"
                      [attr.aria-label]="longMonth(m.month) + ': entradas ' + money(m.income) + ', saídas ' + money(m.expense)">
                <span class="pair" aria-hidden="true">
                  <span class="col income" [style.height.%]="height(m.income)"></span>
                  <span class="col expense" [style.height.%]="height(m.expense)"></span>
                </span>
                @if (active() === i) {
                  <span class="tip" role="status" [class.left]="i >= months().length - 2" [class.right]="i <= 1">
                    <span class="tip-title">{{ longMonth(m.month) }}</span>
                    <span class="tip-row"><span class="key income"></span><strong>{{ money(m.income) }}</strong> entradas</span>
                    <span class="tip-row"><span class="key expense"></span><strong>{{ money(m.expense) }}</strong> saídas</span>
                    <span class="tip-row balance" [class.negative]="m.income - m.expense < 0">Saldo <strong>{{ money(m.income - m.expense) }}</strong></span>
                  </span>
                }
              </button>
            }
          </div>
        </div>
        <div class="labels" aria-hidden="true">
          @for (m of months(); track m.month; let i = $index) {
            <span [class.current]="i === months().length - 1">{{ shortMonth(m.month) }}</span>
          }
        </div>
      </div>
    }
  `,
  styles: [`
    :host { display: block; }
    .head { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 12px; }
    .legend { display: flex; gap: 14px; list-style: none; margin: 0; padding: 0; font-size: 12px; color: var(--nexo-text-secondary); }
    .legend li { display: inline-flex; align-items: center; gap: 6px; }
    .swatch { width: 10px; height: 10px; border-radius: 3px; }
    .swatch.income, .key.income, .col.income { background: var(--chart-income); }
    .swatch.expense, .key.expense, .col.expense { background: var(--chart-expense); }
    .table-toggle {
      padding: 4px 10px; font: inherit; font-size: 12px; font-weight: 600; cursor: pointer;
      color: var(--nexo-primary-text); background: transparent; border: 1px solid var(--nexo-border); border-radius: 999px;
    }
    .table-toggle:hover { background: var(--nexo-surface-hover); }
    .table-toggle:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }

    .chart { padding-left: 40px; }
    .plot { position: relative; height: var(--plot-height, 170px); }
    .grid-line { position: absolute; left: 0; right: 0; height: 0; border-top: 1px solid var(--chart-grid); }
    .grid-line.base { border-top-color: var(--chart-axis); }
    .tick {
      position: absolute; right: calc(100% + 8px); top: -7px; font-size: 11px; line-height: 14px;
      color: var(--nexo-text-muted); white-space: nowrap; font-variant-numeric: tabular-nums;
    }
    .columns { position: absolute; inset: 0; display: grid; grid-auto-flow: column; grid-auto-columns: 1fr; }
    .month {
      position: relative; display: flex; align-items: flex-end; justify-content: center; height: 100%; padding: 0;
      font: inherit; color: inherit; background: transparent; border: none; border-radius: 6px 6px 0 0; cursor: pointer;
    }
    .month.active { background: var(--chart-hover); }
    .month:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: -2px; }
    .pair { display: flex; align-items: flex-end; gap: 2px; height: 100%; }
    .col { display: block; width: clamp(8px, 2.6vw, 18px); min-height: 0; border-radius: 4px 4px 0 0; transition: filter var(--nexo-transition-fast); }
    .month.active .col { filter: brightness(1.12); }
    .labels { display: grid; grid-auto-flow: column; grid-auto-columns: 1fr; margin-top: 6px; }
    .labels span { text-align: center; font-size: 11px; color: var(--nexo-text-muted); text-transform: capitalize; }
    .labels span.current { color: var(--nexo-text-primary); font-weight: 700; }

    .tip {
      position: absolute; top: 4px; left: 50%; transform: translateX(-50%); z-index: 2;
      display: flex; flex-direction: column; gap: 3px; min-width: 150px; padding: 8px 10px; text-align: left;
      background: var(--nexo-surface); border: 1px solid var(--nexo-border); border-radius: 10px;
      box-shadow: 0 8px 24px rgba(0, 0, 0, 0.22); pointer-events: none;
      background: var(--nexo-surface-secondary);
      font-size: 12px; color: var(--nexo-text-secondary); white-space: nowrap;
    }
    .tip.left { left: auto; right: 0; transform: none; }
    .tip.right { left: 0; transform: none; }
    .tip-title { font-weight: 700; color: var(--nexo-text-primary); }
    .tip-row { display: flex; align-items: center; gap: 6px; }
    .tip-row strong { color: var(--nexo-text-primary); font-variant-numeric: tabular-nums; }
    .tip-row.balance { margin-top: 2px; padding-top: 4px; border-top: 1px solid var(--nexo-border); }
    .tip-row.balance.negative strong { color: var(--nexo-danger-text); }
    .key { width: 10px; height: 2px; border-radius: 1px; }

    .table-wrap { overflow-x: auto; }
    .table { width: 100%; border-collapse: collapse; font-size: 12px; }
    .table th, .table td { padding: 7px 3px; text-align: right; border-bottom: 1px solid var(--nexo-border); font-variant-numeric: tabular-nums; white-space: nowrap; }
    .table thead th { font-size: 11px; font-weight: 600; color: var(--nexo-text-muted); }
    .table th[scope='row'], .table thead th:first-child { text-align: left; font-weight: 600; }
    .table td.negative { color: var(--nexo-danger-text); }
  `]
})
export class MonthColumnsComponent {
  readonly months = input.required<MonthTotals[]>();
  readonly showTable = signal(false);
  readonly active = signal<number | null>(null);

  private readonly max = computed(() => Math.max(0, ...this.months().flatMap(m => [Number(m.income), Number(m.expense)])));
  private readonly step = computed(() => niceStep(this.max()));
  readonly scaleMax = computed(() => Math.max(this.step(), Math.ceil(this.max() / this.step()) * this.step()));
  readonly ticks = computed(() => {
    const list: number[] = [];
    for (let v = 0; v <= this.scaleMax() + 1e-9; v += this.step()) list.push(Math.round(v * 100) / 100);
    return list;
  });

  /** Só o mouse mostra ao passar; no toque, quem decide é o clique (senão um anula o outro). */
  onHover(event: PointerEvent, index: number | null): void {
    if (event.pointerType === 'mouse') this.active.set(index);
  }

  height(value: number): number {
    return (Number(value) / this.scaleMax()) * 100;
  }

  money(value: number): string {
    return formatCurrency(Number(value));
  }

  /** Eixo: "0", "500", "2 mil", "1,5 mi". */
  compact(value: number): string {
    if (value >= 1_000_000) return `${(value / 1_000_000).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} mi`;
    if (value >= 1_000) return `${(value / 1_000).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} mil`;
    return value.toLocaleString('pt-BR');
  }

  shortMonth(month: string): string {
    return monthName(month).slice(0, 3);
  }

  /** "Jul 2026" */
  tableMonth(month: string): string {
    const short = this.shortMonth(month);
    return `${short.charAt(0).toUpperCase()}${short.slice(1)} ${month.slice(0, 4)}`;
  }

  longMonth(month: string): string {
    return monthLabel(month);
  }
}
