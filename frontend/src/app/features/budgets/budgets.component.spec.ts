import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { of } from 'rxjs';
import { BudgetsComponent } from './budgets.component';
import { BudgetService } from '../../core/services/budget.service';
import { CategoryService } from '../../core/services/category.service';
import { TransactionService } from '../../core/services/transaction.service';
import { BudgetDetail, MonthlyPlanningSummary } from '../../core/models/budget.models';
import { Category } from '../../core/models/category.models';
import { Transaction } from '../../core/models/transaction.models';
import { BudgetFormDialogComponent } from './budget-form-dialog.component';

describe('BudgetsComponent', () => {
  let fixture: ComponentFixture<BudgetsComponent>;
  let component: BudgetsComponent;
  let budgetSpy: jasmine.SpyObj<BudgetService>;
  let dialogSpy: jasmine.SpyObj<MatDialog>;
  let snackSpy: jasmine.SpyObj<MatSnackBar>;

  const category = (id: number, name: string): Category =>
    ({ id, userId: 1, name, type: 'EXPENSE', global: false, active: true, createdAt: '', updatedAt: '' });
  const detail = (id: number, categoryId: number, name: string, limit: number, spent: number, status: BudgetDetail['alertStatus']): BudgetDetail => ({
    budget: {
      id, userId: 1, categoryId, categoryName: name, referenceMonth: '2026-12', limitAmount: limit,
      alertPercentage: 80, inheritedAlertPercentage: true, createdAt: '', updatedAt: ''
    },
    spentAmount: spent, remainingAmount: limit - spent, reachedPercentage: Math.round((spent / limit) * 100), alertStatus: status, alert: null
  });
  const summary = (categories: BudgetDetail[]): MonthlyPlanningSummary => ({
    planningMonth: '2026-12', totalIncome: 0, totalExpenses: 0, globalBalance: 0,
    totalBudgetLimit: categories.reduce((s, d) => s + d.budget.limitAmount, 0),
    totalBudgetCommitted: categories.reduce((s, d) => s + d.spentAmount, 0),
    totalBudgetRemaining: categories.reduce((s, d) => s + d.remainingAmount, 0),
    activeAlertCount: 0, unreadAlertCount: 0, categories
  });
  const expense = (id: number, categoryId: number, amount: number, status: Transaction['status'] = 'PAID') =>
    ({ id, type: 'EXPENSE', categoryId, amount, status, planningMonth: '2026-12' } as Transaction);

  const market = detail(1, 1, 'Mercado', 1000, 850, 'WARNING');
  const fun = detail(2, 2, 'Lazer', 200, 260, 'EXCEEDED');

  function setup(budgets: BudgetDetail[], previous: BudgetDetail[] = []): void {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 17, 9, 0));
    budgetSpy = jasmine.createSpyObj<BudgetService>('BudgetService',
      ['getSummary', 'create', 'remove', 'copy', 'getDefaultAlertPercentage', 'getAlerts']);
    budgetSpy.getSummary.and.callFake(month => of(summary(month === '2026-12' ? budgets : previous)));
    budgetSpy.getDefaultAlertPercentage.and.returnValue(of(75));
    budgetSpy.getAlerts.and.returnValue(of([]));
    const categorySpy = jasmine.createSpyObj<CategoryService>('CategoryService', ['getCategories']);
    categorySpy.getCategories.and.returnValue(of([category(1, 'Mercado'), category(2, 'Lazer'), category(3, 'Transporte'), category(4, 'Pets')]));
    const txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['getMonth']);
    txSpy.getMonth.and.returnValue(of([expense(1, 3, 120), expense(2, 3, 30), expense(3, 3, 500, 'CANCELED'), expense(4, 1, 850)]));
    dialogSpy = jasmine.createSpyObj<MatDialog>('MatDialog', ['open']);
    snackSpy = jasmine.createSpyObj<MatSnackBar>('MatSnackBar', ['open']);
    snackSpy.open.and.returnValue({ onAction: () => of(undefined) } as never);

    TestBed.configureTestingModule({
      imports: [BudgetsComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideNoopAnimations(),
        { provide: BudgetService, useValue: budgetSpy },
        { provide: CategoryService, useValue: categorySpy },
        { provide: TransactionService, useValue: txSpy }
      ]
    });
    TestBed.overrideProvider(MatDialog, { useValue: dialogSpy });
    TestBed.overrideProvider(MatSnackBar, { useValue: snackSpy });
    fixture = TestBed.createComponent(BudgetsComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  afterEach(() => jasmine.clock().uninstall());

  function text(): string {
    return ((fixture.nativeElement as HTMLElement).textContent ?? '').replace(/\s/g, ' ');
  }

  it('separa o gasto do planejado no cartão (#187)', () => {
    setup([{ ...detail(1, 10, 'Cabelo', 200, 140, 'NORMAL'), plannedAmount: 60 }, detail(2, 11, 'Mercado', 500, 100, 'NORMAL')]);
    expect(text()).toContain('Gasto R$ 80,00 · Planejado R$ 60,00');
  });

  it('lista os tetos do mais perto do limite, com quanto falta e a faixa', () => {
    setup([market, fun]);
    expect(budgetSpy.getSummary).toHaveBeenCalledWith('2026-12');
    expect(component.budgets().map(d => d.budget.categoryName)).toEqual(['Lazer', 'Mercado']);
    expect(text()).toContain('Passou R$ 60,00');
    expect(text()).toContain('Faltam R$ 150,00');
    expect(text()).toContain('Estourado');
    expect(text()).toContain('Atenção');
    expect(text()).toContain('Ainda pode gastar');
    expect(component.totalRemaining()).toBe(90);
  });

  it('mostra as categorias sem teto com o gasto do mês, sem cancelados', () => {
    setup([market, fun]);
    expect(component.unbudgeted().map(u => [u.category.name, u.spent])).toEqual([['Transporte', 150], ['Pets', 0]]);
    expect(text()).toContain('Gasto R$ 150,00');
  });

  it('abre o formulário com a categoria escolhida e o padrão do perfil', () => {
    setup([market]);
    dialogSpy.open.and.returnValue({ afterClosed: () => of(undefined) } as never);
    component.openCreate(3);
    const [componentType, config] = dialogSpy.open.calls.mostRecent().args;
    expect(componentType).toBe(BudgetFormDialogComponent);
    expect(config!.data).toEqual(jasmine.objectContaining({ month: '2026-12', categoryId: 3, defaultAlertPercentage: 75 }));
    expect((config!.data as { categories: Category[] }).categories.map(c => c.name)).toEqual(['Transporte', 'Lazer', 'Pets']);
  });

  it('remove e oferece desfazer', () => {
    setup([market]);
    budgetSpy.remove.and.returnValue(of(undefined));
    budgetSpy.create.and.returnValue(of(market));
    component.onAction(market, 'delete');
    expect(budgetSpy.remove).toHaveBeenCalledWith(1);
    expect(snackSpy.open.calls.mostRecent().args[1]).toBe('Desfazer');
    expect(budgetSpy.create).toHaveBeenCalledWith({ categoryId: 1, referenceMonth: '2026-12', limitAmount: 1000, alertPercentage: null });
  });

  it('mês vazio oferece copiar do mês anterior', () => {
    setup([], [market, fun]);
    expect(budgetSpy.getSummary).toHaveBeenCalledWith('2026-11');
    expect(text()).toContain('Copiar de novembro (2)');
    budgetSpy.copy.and.returnValue(of([market, fun]));
    component.copyPrevious();
    expect(budgetSpy.copy).toHaveBeenCalledWith('2026-11', '2026-12');
    expect(snackSpy.open.calls.mostRecent().args[0]).toBe('2 tetos copiados de novembro.');
  });

  it('em mês futuro, chama o gasto de comprometido', () => {
    setup([market]);
    component.setMonth('2027-01');
    fixture.detectChanges();
    expect(text()).toContain('Mês futuro');
    expect(component.spentLabel()).toBe('Comprometido');
  });
});
