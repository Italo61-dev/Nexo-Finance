import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { of, throwError } from 'rxjs';
import { HomeComponent } from './home.component';
import { AccountService } from '../../core/services/account.service';
import { CreditCardService } from '../../core/services/credit-card.service';
import { TransactionService } from '../../core/services/transaction.service';
import { Transaction } from '../../core/models/transaction.models';
import { FinancialAccount } from '../../core/models/account.models';
import { CreditCard } from '../../core/models/credit-card.models';
import { BudgetService } from '../../core/services/budget.service';
import { BudgetDetail, MonthlyPlanningSummary } from '../../core/models/budget.models';

describe('HomeComponent', () => {
  let fixture: ComponentFixture<HomeComponent>;
  let component: HomeComponent;
  let accountSpy: jasmine.SpyObj<AccountService>;
  let cardSpy: jasmine.SpyObj<CreditCardService>;
  let txSpy: jasmine.SpyObj<TransactionService>;
  let budgetSpy: jasmine.SpyObj<BudgetService>;
  const now = '2026-12-17T10:00:00';

  const account = (id: number, name: string, type: FinancialAccount['type']): FinancialAccount =>
    ({ id, userId: 1, name, institution: null, type, active: true, createdAt: now, updatedAt: now });
  const card = (accountId: number, name: string, closing: string, due: string): CreditCard => ({
    accountId, name, bank: 'NUBANK', bankName: 'Nubank', color: null, lastFourDigits: '1234', creditLimit: 5000,
    dueDay: 10, closingDaysBeforeDue: 7, active: true, createdAt: now, updatedAt: now,
    openCycle: { purchasesFrom: '2026-12-01', purchasesUntil: closing, closingDate: closing, dueDate: due, planningMonth: '2026-12' }
  });

  function setup(accounts: FinancialAccount[], cards: CreditCard[], transactions: Transaction[] = [], budgets: BudgetDetail[] = []): void {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 17, 9, 0));
    accountSpy = jasmine.createSpyObj<AccountService>('AccountService', ['getAccounts']);
    cardSpy = jasmine.createSpyObj<CreditCardService>('CreditCardService', ['getCards']);
    accountSpy.getAccounts.and.returnValue(of(accounts));
    cardSpy.getCards.and.returnValue(of(cards));
    txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['getMonth']);
    txSpy.getMonth.and.returnValue(of(transactions));
    budgetSpy = jasmine.createSpyObj<BudgetService>('BudgetService', ['getSummary']);
    const limit = budgets.reduce((sum, d) => sum + d.budget.limitAmount, 0);
    const spent = budgets.reduce((sum, d) => sum + d.spentAmount, 0);
    budgetSpy.getSummary.and.returnValue(of({
      planningMonth: '2026-12', totalBudgetLimit: limit, totalBudgetCommitted: spent, totalBudgetRemaining: limit - spent, categories: budgets
    } as MonthlyPlanningSummary));
    TestBed.configureTestingModule({
      imports: [HomeComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AccountService, useValue: accountSpy },
        { provide: CreditCardService, useValue: cardSpy },
        { provide: TransactionService, useValue: txSpy },
        { provide: BudgetService, useValue: budgetSpy }
      ]
    });
    fixture = TestBed.createComponent(HomeComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  afterEach(() => jasmine.clock().uninstall());

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  it('sem nada na carteira, convida a adicionar', () => {
    setup([], []);
    expect(text()).toContain('Comece pela sua carteira');
    expect(text()).not.toContain('Próximas faturas');
  });

  it('lista faturas da que vence primeiro, com dias até o vencimento', () => {
    setup(
      [account(1, 'Roxinho', 'CREDIT_CARD'), account(2, 'Viagem', 'CREDIT_CARD')],
      [card(1, 'Roxinho', '2027-01-03', '2027-01-11'), card(2, 'Viagem', '2026-12-12', '2026-12-18')]
    );
    expect(component.invoices().map(i => i.card.name)).toEqual(['Viagem', 'Roxinho']);
    expect(component.invoices()[0].dueLabel).toBe('Vence amanhã');
    expect(component.invoices()[1].dueLabel).toBe('Vence em 25 dias');
    expect(text().replace(/\s/g, ' ')).toContain('FaturaAbertaR$ 0,00Viagem•••• •••• •••• 1234Melhor dia de compra12/12Vence em18/12');
    expect(text().replace(/\s/g, ' ')).toContain('Limite total R$ 10.000');
  });

  it('resume a carteira por tipo e avisa quando não há cartão', () => {
    setup([account(1, 'Conta', 'CHECKING'), account(2, 'Poupança', 'SAVINGS'), account(3, 'Salário', 'CHECKING')], []);
    expect(component.walletSummary().map(s => [s.label, s.count])).toEqual([['Conta corrente', 2], ['Poupança', 1]]);
    expect(text()).toContain('3 itens ativos');
    expect(text()).toContain('Nenhum cartão de crédito');
  });

  it('mostra erro e permite tentar de novo', () => {
    setup([], []);
    accountSpy.getAccounts.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    component.load();
    fixture.detectChanges();
    expect(text()).toContain('Não foi possível carregar');
  });

  it('mostra entradas, saídas e saldo do mês, sem contar cancelados', () => {
    const tx = (id: number, type: Transaction['type'], amount: number, status: Transaction['status']) =>
      ({ id, type, amount, status, financialAccountId: null, planningMonth: '2026-12' } as Transaction);
    setup([account(1, 'Conta', 'CHECKING')], [], [
      tx(1, 'INCOME', 5000, 'PAID'), tx(2, 'EXPENSE', 1200.5, 'PAID'), tx(3, 'EXPENSE', 300, 'PENDING'), tx(4, 'EXPENSE', 999, 'CANCELED')
    ]);
    expect(txSpy.getMonth).toHaveBeenCalledWith('2026-12');
    expect(component.monthIncome()).toBe(5000);
    expect(component.monthExpense()).toBe(1500.5);
    expect(component.monthBalance()).toBe(3499.5);
    expect(text()).toContain('1 conta a pagar neste mês');
  });

  it('mostra os tetos mais perto do limite e quanto ainda pode gastar', () => {
    const detail = (id: number, name: string, limit: number, spent: number, status: BudgetDetail['alertStatus']): BudgetDetail => ({
      budget: { id, categoryName: name, limitAmount: limit } as BudgetDetail['budget'],
      spentAmount: spent, remainingAmount: limit - spent, reachedPercentage: Math.round((spent / limit) * 100), alertStatus: status, alert: null
    });
    setup([account(1, 'Conta', 'CHECKING')], [], [], [
      detail(1, 'Lazer', 200, 20, 'NORMAL'),
      detail(2, 'Mercado', 1000, 850, 'WARNING'),
      detail(3, 'Transporte', 300, 360, 'EXCEEDED')
    ]);
    expect(budgetSpy.getSummary).toHaveBeenCalledWith('2026-12');
    expect(component.topBudgets().map(d => d.budget.categoryName)).toEqual(['Transporte', 'Mercado', 'Lazer']);
    const content = text().replace(/\s/g, ' ');
    expect(content).toContain('Ainda pode gastar R$ 270,00');
    expect(content).toContain('Passou R$ 60,00');
    expect(content).toContain('Estourado');
  });

  it('sem tetos, convida a definir', () => {
    setup([account(1, 'Conta', 'CHECKING')], []);
    expect(text()).toContain('Definir tetos');
  });
});
