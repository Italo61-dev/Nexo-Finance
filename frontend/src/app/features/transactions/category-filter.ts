import { Transaction, TransactionType, expenseValue } from '../../core/models/transaction.models';

/** 'ALL': a categoria inteira (com e sem subcategoria); 'NONE': só o que está sem subcategoria. */
export type SubcategoryScope = number | 'ALL' | 'NONE';

/** Um filtro ligado na tela de lançamentos (#167). Guarda os nomes para continuar visível em meses sem a categoria. */
export interface CategoryFilter {
  categoryId: number;
  /** Nulo quando veio só o número pelo link do gráfico. */
  categoryName: string | null;
  subcategory: SubcategoryScope;
  subcategoryName: string | null;
}

export interface SubcategoryOption {
  scope: SubcategoryScope;
  name: string;
  total: number;
}

export interface CategoryOption {
  id: number;
  name: string;
  /** Nulo: está no filtro, mas não tem lançamentos na lista atual. */
  type: TransactionType | null;
  total: number;
  subcategories: SubcategoryOption[];
}

type Categorized = Pick<Transaction, 'categoryId' | 'subcategoryId'>;

export const NO_SUBCATEGORY = 'Sem subcategoria';

/** Sem filtros, tudo passa; com vários, basta um deles. */
export function matchesCategoryFilters(transaction: Categorized, filters: CategoryFilter[]): boolean {
  return filters.length === 0 || filters.some(f =>
    f.categoryId === transaction.categoryId && (f.subcategory === 'ALL' || f.subcategory === scopeOf(transaction)));
}

export function filterLabel(filter: CategoryFilter): string {
  const category = filter.categoryName ?? 'Categoria';
  return filter.subcategory === 'ALL' ? category : `${category} › ${filter.subcategoryName ?? NO_SUBCATEGORY}`;
}

/**
 * Categorias dos lançamentos, da de maior valor para a de menor, com as subcategorias de cada uma.
 * O que já está no filtro entra mesmo sem lançamentos, para dar para desmarcar.
 */
export function categoryOptions(transactions: Transaction[], selected: CategoryFilter[]): CategoryOption[] {
  const options = new Map<number, CategoryOption>();
  const add = (id: number, name: string, type: TransactionType | null) => {
    const option = options.get(id) ?? { id, name, type, total: 0, subcategories: [] };
    options.set(id, option);
    return option;
  };
  const addSub = (option: CategoryOption, scope: SubcategoryScope, name: string) => {
    let sub = option.subcategories.find(s => s.scope === scope);
    if (!sub) option.subcategories.push(sub = { scope, name, total: 0 });
    return sub;
  };

  for (const t of transactions) {
    const value = t.type === 'INCOME' ? Number(t.amount) : expenseValue(t);
    const option = add(t.categoryId, t.categoryName, t.type);
    option.total += value;
    addSub(option, scopeOf(t), t.subcategoryName ?? NO_SUBCATEGORY).total += value;
  }
  for (const f of selected) {
    const option = add(f.categoryId, f.categoryName ?? 'Categoria', null);
    if (f.subcategory !== 'ALL') addSub(option, f.subcategory, f.subcategoryName ?? NO_SUBCATEGORY);
  }

  const byTotal = (a: { total: number; name: string }, b: { total: number; name: string }) =>
    b.total - a.total || a.name.localeCompare(b.name, 'pt-BR');
  return [...options.values()].sort(byTotal).map(option => ({
    ...option,
    // Só "Sem subcategoria" não é uma escolha: é a própria categoria.
    subcategories: option.subcategories.some(s => s.scope !== 'NONE') || selected.some(f => f.categoryId === option.id && f.subcategory === 'NONE')
      ? option.subcategories.sort(byTotal)
      : []
  }));
}

/** Marca ou desmarca a categoria inteira; se só parte dela estava marcada, marca tudo. */
export function toggleCategory(filters: CategoryFilter[], option: CategoryOption): CategoryFilter[] {
  const others = filters.filter(f => f.categoryId !== option.id);
  return filters.some(f => f.categoryId === option.id && f.subcategory === 'ALL')
    ? others
    : [...others, { categoryId: option.id, categoryName: option.name, subcategory: 'ALL', subcategoryName: null }];
}

/** Marca ou desmarca uma subcategoria; tirar uma da categoria inteira deixa as outras marcadas. */
export function toggleSubcategory(filters: CategoryFilter[], option: CategoryOption, sub: SubcategoryOption): CategoryFilter[] {
  const toFilter = (s: SubcategoryOption): CategoryFilter =>
    ({ categoryId: option.id, categoryName: option.name, subcategory: s.scope, subcategoryName: s.name });
  if (filters.some(f => f.categoryId === option.id && f.subcategory === 'ALL')) {
    return [
      ...filters.filter(f => f.categoryId !== option.id),
      ...option.subcategories.filter(s => s.scope !== sub.scope).map(toFilter)
    ];
  }
  const isThis = (f: CategoryFilter) => f.categoryId === option.id && f.subcategory === sub.scope;
  return filters.some(isThis) ? filters.filter(f => !isThis(f)) : [...filters, toFilter(sub)];
}

/** Para buscar sem diferenciar acento nem maiúscula. */
export function normalizeText(value: string): string {
  return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('pt-BR');
}

function scopeOf(transaction: Categorized): SubcategoryScope {
  return transaction.subcategoryId ?? 'NONE';
}
