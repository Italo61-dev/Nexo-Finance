/** Dados dos gráficos (#128); mesma base dos Lançamentos e dos Tetos. */
export interface CategorySpend {
  categoryId: number;
  categoryName: string;
  amount: number;
}

export interface MonthTotals {
  month: string;
  income: number;
  expense: number;
}

export interface ReportOverview {
  month: string;
  totalExpense: number;
  categories: CategorySpend[];
  months: MonthTotals[];
}
