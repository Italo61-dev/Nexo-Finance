import { A11yModule } from '@angular/cdk/a11y';
import { Component, OnInit, computed, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { Transaction } from '../../core/models/transaction.models';
import { formatCurrency } from '../../core/utils/date-format.util';
import {
  CategoryFilter, CategoryOption, SubcategoryOption, categoryOptions, matchesCategoryFilters, normalizeText, toggleCategory, toggleSubcategory
} from './category-filter';

export interface CategoryFilterDropdownData {
  /** O que está valendo além das categorias, ex.: "Dezembro de 2026 · só despesas". */
  caption: string;
  /** Lançamentos do mês e do tipo escolhido: de onde saem as categorias e os totais. */
  transactions: Transaction[];
  /** Os mesmos, já com a busca da tela: é o que "Ver N lançamentos" conta. */
  searched: Transaction[];
  selected: CategoryFilter[];
}

/** Escolha das categorias e subcategorias que aparecem na lista (#167). Abre logo abaixo do botão "Filtrar" e vale na hora, a cada escolha. */
@Component({
  selector: 'nexo-category-filter-dropdown',
  standalone: true,
  imports: [A11yModule, MatButtonModule, MatIconModule],
  template: `
    <section class="panel" id="categoryFilterPanel" role="dialog" aria-labelledby="categoryFilterTitle" cdkTrapFocus cdkTrapFocusAutoCapture>
      <header class="header">
        <div class="heading">
          <h2 class="title" id="categoryFilterTitle" tabindex="-1" cdkFocusInitial>Filtrar por categoria</h2>
          <p class="caption">{{ data().caption }}</p>
        </div>
        <button type="button" class="icon-btn" (click)="closed.emit()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      @if (options().length > 0) {
        <label class="search">
          <mat-icon aria-hidden="true">search</mat-icon>
          <input type="search" placeholder="Buscar categoria ou subcategoria" aria-label="Buscar categoria ou subcategoria"
                 autocomplete="off" [value]="search()" (input)="search.set($any($event.target).value)">
        </label>
      }

      <div class="body">
        @for (section of sections(); track section.title) {
          <h3 class="section-title">{{ section.title }}</h3>
          <ul class="list" role="list">
            @for (option of section.options; track option.id) {
              <li class="item">
                <div class="line">
                  <label class="check">
                    <input type="checkbox" [checked]="isWhole(option)" [indeterminate]="isPartial(option)" (change)="toggle(option)">
                    <span class="name">{{ option.name }}</span>
                    <span class="value">{{ money(option.total) }}</span>
                  </label>
                  @if (option.subcategories.length > 0) {
                    <button type="button" class="icon-btn" (click)="toggleOpen(option)" [attr.aria-expanded]="isOpen(option)"
                            [attr.aria-label]="'Subcategorias de ' + option.name">
                      <mat-icon class="chevron" [class.open]="isOpen(option)">expand_more</mat-icon>
                    </button>
                  } @else {
                    <span class="icon-space" aria-hidden="true"></span>
                  }
                </div>
                @if (isOpen(option)) {
                  <ul class="subs" role="list" [attr.aria-label]="'Subcategorias de ' + option.name">
                    @for (sub of shownSubcategories(option); track sub.scope) {
                      <li class="line">
                        <label class="check">
                          <input type="checkbox" [checked]="isSubSelected(option, sub)" (change)="toggleSub(option, sub)">
                          <span class="name">{{ sub.name }}</span>
                          <span class="value">{{ money(sub.total) }}</span>
                        </label>
                        <span class="icon-space" aria-hidden="true"></span>
                      </li>
                    }
                  </ul>
                }
              </li>
            }
          </ul>
        } @empty {
          <p class="empty">{{ options().length ? 'Nenhuma categoria com esse nome.' : 'Nenhum lançamento para filtrar.' }}</p>
        }
      </div>

      <footer class="footer">
        <button type="button" class="clear-btn" (click)="choose([])" [disabled]="selected().length === 0">Limpar</button>
        <button mat-flat-button type="button" class="apply-btn" (click)="closed.emit()">
          Ver {{ count() }} {{ count() === 1 ? 'lançamento' : 'lançamentos' }}
        </button>
      </footer>
    </section>
  `,
  styles: [`
    :host { display: flex; flex-direction: column; width: 100%; min-height: 0; }
    .panel {
      display: flex; flex-direction: column; gap: 0.75rem; min-height: 0; max-height: 560px; padding: 1rem 0 0; overflow: hidden;
      background: var(--nexo-surface); border: 1px solid var(--nexo-border); border-radius: 20px; box-shadow: 0 16px 40px rgb(0 0 0 / 28%); color: var(--nexo-text-primary); font-family: var(--nexo-font-family); box-sizing: border-box;
    }
    .header { display: flex; align-items: flex-start; gap: 0.75rem; padding: 0 1.25rem; }
    .heading { flex: 1; min-width: 0; }
    .title { margin: 0; outline: none; font-size: 1.1rem; font-weight: 700; }
    .caption { margin: 2px 0 0; font-size: 0.82rem; color: var(--nexo-text-muted); overflow-wrap: anywhere; }
    .icon-btn {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0;
      width: 40px; height: 40px; border-radius: var(--nexo-radius-full);
      border: none; background: transparent; color: var(--nexo-text-secondary); cursor: pointer;
    }
    .icon-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:focus-visible, .clear-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .icon-space { flex-shrink: 0; width: 40px; }
    .search {
      display: flex; align-items: center; gap: 8px; flex-shrink: 0; height: 46px; margin: 0 1.25rem; padding: 0 14px;
      background: var(--nexo-surface-secondary); border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-full);
    }
    .search:focus-within { border-color: var(--nexo-primary); }
    .search mat-icon { flex-shrink: 0; color: var(--nexo-text-muted); }
    .search input {
      flex: 1; min-width: 0; border: none; outline: none; background: transparent;
      font: inherit; font-size: 0.95rem; color: var(--nexo-text-primary);
    }
    .search input::placeholder { color: var(--nexo-text-muted); }
    .body { flex: 1 1 auto; min-height: 0; overflow-y: auto; padding: 0 1.25rem 0.5rem; }
    .section-title { margin: 0.75rem 0 0.25rem; font-size: 0.82rem; font-weight: 700; color: var(--nexo-text-muted); }
    .section-title:first-child { margin-top: 0; }
    .list, .subs { list-style: none; margin: 0; padding: 0; }
    .item + .item { border-top: 1px solid var(--nexo-border-subtle); }
    .line { display: flex; align-items: center; gap: 4px; }
    .check { flex: 1; min-width: 0; display: flex; align-items: center; gap: 12px; min-height: 48px; cursor: pointer; }
    .check input {
      appearance: none; flex-shrink: 0; display: grid; place-content: center; width: 20px; height: 20px; margin: 0; cursor: pointer;
      background: transparent; border: 2px solid var(--nexo-text-muted); border-radius: 6px; box-sizing: border-box;
    }
    .check input:checked, .check input:indeterminate { background: var(--nexo-primary-fill); border-color: var(--nexo-primary-fill); }
    .check input:checked::before {
      content: ''; width: 5px; height: 9px; margin-top: -2px; border: solid #fff; border-width: 0 2px 2px 0; transform: rotate(45deg);
    }
    .check input:indeterminate::before { content: ''; width: 10px; height: 2px; margin: 0; border: none; background: #fff; transform: none; }
    .check input:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .name { flex: 1; min-width: 0; font-size: 0.95rem; font-weight: 600; overflow-wrap: anywhere; }
    .value { flex-shrink: 0; font-size: 0.88rem; color: var(--nexo-text-secondary); font-variant-numeric: tabular-nums; }
    .subs { padding: 0 0 6px 32px; }
    .subs .check { min-height: 44px; }
    .subs .name { font-size: 0.9rem; font-weight: 500; }
    .chevron { transition: transform var(--nexo-transition-fast); }
    .chevron.open { transform: rotate(180deg); }
    .empty { margin: 0; padding: 1rem 0; font-size: 0.9rem; color: var(--nexo-text-secondary); }
    .footer {
      display: flex; align-items: center; gap: 0.75rem; flex-shrink: 0;
      padding: 0.9rem 1.25rem 0.9rem; border-top: 1px solid var(--nexo-border);
    }
    .clear-btn {
      min-height: 48px; padding: 0 18px; font: inherit; font-size: 0.9rem; font-weight: 700; cursor: pointer;
      color: var(--nexo-text-secondary); background: transparent; border: 1px solid var(--nexo-border); border-radius: 999px;
    }
    .clear-btn:disabled { opacity: 0.5; cursor: default; }
    .apply-btn { flex: 1; min-height: 48px; border-radius: 999px !important; font-weight: 700; background: var(--nexo-primary-fill) !important; color: #fff !important; }
    @media (prefers-reduced-motion: reduce) { .chevron { transition: none; } }
  `]
})
export class CategoryFilterDropdownComponent implements OnInit {
  readonly data = input.required<CategoryFilterDropdownData>();
  readonly selectedChange = output<CategoryFilter[]>();
  readonly closed = output<void>();

  /** Montadas uma vez: a lista não muda de lugar enquanto a pessoa marca e desmarca. */
  readonly options = computed(() => categoryOptions(this.data().transactions, this.data().selected));
  readonly selected = signal<CategoryFilter[]>([]);
  readonly search = signal('');
  private readonly query = computed(() => normalizeText(this.search().trim()));
  /** Abre já mostrando as categorias em que só parte está marcada. */
  private readonly open = signal(new Set<number>());

  readonly sections = computed(() => {
    const shown = this.options().filter(option => this.matchesQuery(option.name) || this.foundSubcategories(option).length > 0);
    return [
      { title: 'Despesas', options: shown.filter(o => o.type === 'EXPENSE') },
      { title: 'Receitas', options: shown.filter(o => o.type === 'INCOME') },
      { title: 'Sem lançamentos nesta lista', options: shown.filter(o => o.type === null) }
    ].filter(section => section.options.length > 0);
  });

  readonly count = computed(() => this.data().searched.filter(t => matchesCategoryFilters(t, this.selected())).length);

  ngOnInit(): void {
    const selected = this.data().selected;
    this.selected.set(selected);
    this.open.set(new Set(selected.filter(f => f.subcategory !== 'ALL').map(f => f.categoryId)));
  }

  choose(filters: CategoryFilter[]): void {
    this.selected.set(filters);
    this.selectedChange.emit(filters);
  }

  isWhole(option: CategoryOption): boolean {
    return this.selected().some(f => f.categoryId === option.id && f.subcategory === 'ALL');
  }

  isPartial(option: CategoryOption): boolean {
    return this.selected().some(f => f.categoryId === option.id && f.subcategory !== 'ALL');
  }

  isSubSelected(option: CategoryOption, sub: SubcategoryOption): boolean {
    return this.selected().some(f => f.categoryId === option.id && (f.subcategory === 'ALL' || f.subcategory === sub.scope));
  }

  /** Quando a busca acha uma subcategoria, a categoria já aparece aberta. */
  isOpen(option: CategoryOption): boolean {
    return option.subcategories.length > 0 && (this.open().has(option.id) || this.foundSubcategories(option).length > 0);
  }

  shownSubcategories(option: CategoryOption): SubcategoryOption[] {
    const found = this.foundSubcategories(option);
    return found.length > 0 && !this.matchesQuery(option.name) ? found : option.subcategories;
  }

  toggleOpen(option: CategoryOption): void {
    this.open.update(ids => {
      const next = new Set(ids);
      if (!next.delete(option.id)) next.add(option.id);
      return next;
    });
  }

  toggle(option: CategoryOption): void {
    this.choose(toggleCategory(this.selected(), option));
  }

  toggleSub(option: CategoryOption, sub: SubcategoryOption): void {
    this.choose(toggleSubcategory(this.selected(), option, sub));
  }

  money(value: number): string {
    return formatCurrency(value);
  }

  private matchesQuery(name: string): boolean {
    return normalizeText(name).includes(this.query());
  }

  private foundSubcategories(option: CategoryOption): SubcategoryOption[] {
    return this.query() ? option.subcategories.filter(s => this.matchesQuery(s.name)) : [];
  }
}
