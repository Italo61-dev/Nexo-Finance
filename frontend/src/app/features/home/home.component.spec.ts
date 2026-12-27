import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Subject, of, throwError } from 'rxjs';
import { HomeComponent } from './home.component';
import { AccountService } from '../../core/services/account.service';
import { CreditCardService } from '../../core/services/credit-card.service';
import { TransactionService } from '../../core/services/transaction.service';
import { Transaction } from '../../core/models/transaction.models';
import { FinancialAccount } from '../../core/models/account.models';
import { CreditCard } from '../../core/models/credit-card.models';
import { BudgetService } from '../../core/services/budget.service';
import { BudgetDetail, CommitmentMonth, MonthlyPlanningSummary } from '../../core/models/budget.models';
import { ReportService } from '../../core/services/report.service';
import { ReportOverview } from '../../core/models/report.models';
import { Router } from '@angular/router';

describe('HomeComponent', () => {
  let fixture: ComponentFixture<HomeComponent>;
  let component: HomeComponent;
  let accountSpy: jasmine.SpyObj<AccountService>;
  let cardSpy: jasmine.SpyObj<CreditCardService>;
  let txSpy: jasmine.SpyObj<TransactionService>;
  let budgetSpy: jasmine.SpyObj<BudgetService>;
  let reportSpy: jasmine.SpyObj<ReportService>;
  let plans: Transaction[] = [];
  const emptyMonths = ['2026-07', '2026-08', '2026-09', '2026-10', '2026-11', '2026-12'].map(month => ({ month, income: 0, expense: 0 }));
  let report: ReportOverview | null = null;
  const now = '2026-12-17T10:00:00';

  const account = (id: number, name: string, type: FinancialAccount['type']): FinancialAccount =>
    ({ id, userId: 1, name, institution: null, type, active: true, createdAt: now, updatedAt: now });
  const card = (accountId: number, name: string, closing: string, due: string): CreditCard => ({
    accountId, name, bank: 'NUBANK', bankName: 'Nubank', color: null, lastFourDigits: '1234', creditLimit: 5000,
    dueDay: 10, closingDaysBeforeDue: 7, active: true, createdAt: now, updatedAt: now,
    openCycle: { purchasesFrom: '2026-12-01', purchasesUntil: closing, closingDate: closing, dueDate: due, planningMonth: '2026-12' }
  });

  function setup(accounts: FinancialAccount[], cards: CreditCard[], transactions: Transaction[] = [], budgets: BudgetDetail[] = [], commitments: CommitmentMonth[] = []): void {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 17, 9, 0));
    accountSpy = jasmine.createSpyObj<AccountService>('AccountService', ['getAccounts']);
    cardSpy = jasmine.createSpyObj<CreditCardService>('CreditCardService', ['getCards']);
    accountSpy.getAccounts.and.returnValue(of(accounts));
    cardSpy.getCards.and.returnValue(of(cards));
    txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['getMonth', 'plannedToAsk', 'cancel']);
    txSpy.getMonth.and.returnValue(of(transactions));
    txSpy.plannedToAsk.and.returnValue(of(plans));
    txSpy.cancel.and.returnValue(of(undefined));
    budgetSpy = jasmine.createSpyObj<BudgetService>('BudgetService', ['getSummary', 'getCommitments']);
    budgetSpy.getCommitments.and.returnValue(of(commitments));
    const limit = budgets.reduce((sum, d) => sum + d.budget.limitAmount, 0);
    const spent = budgets.reduce((sum, d) => sum + d.spentAmount, 0);
    budgetSpy.getSummary.and.returnValue(of({
      planningMonth: '2026-12', totalBudgetLimit: limit, totalBudgetCommitted: spent, totalBudgetRemaining: limit - spent, categories: budgets
    } as MonthlyPlanningSummary));
    reportSpy = jasmine.createSpyObj<ReportService>('ReportService', ['getOverview']);
    reportSpy.getOverview.and.returnValue(report ? of(report) : throwError(() => new HttpErrorResponse({ status: 500 })));
    TestBed.configureTestingModule({
      imports: [HomeComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AccountService, useValue: accountSpy },
        { provide: CreditCardService, useValue: cardSpy },
        { provide: TransactionService, useValue: txSpy },
        { provide: BudgetService, useValue: budgetSpy },
        { provide: ReportService, useValue: reportSpy }
      ]
    });
    fixture = TestBed.createComponent(HomeComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  afterEach(() => {
    jasmine.clock().uninstall();
    report = null;
    plans = [];
  });

  describe('fim do mês (#187)', () => {
    const plan = (id: number, released: boolean) => ({
      id, description: 'Corte de cabelo', amount: 60, planningMonth: released ? '2026-11' : '2026-12', referenceDate: '2026-12-28',
      type: 'EXPENSE', status: 'PENDING', categoryId: 1, categoryName: 'Cabelo', planned: true, planReleased: released
    } as Transaction);

    it('pergunta "Você fez esse gasto?" sobre os planejados sem confirmação', () => {
      plans = [plan(70, false), plan(71, true)];
      setup([account(1, 'Roxinho', 'CREDIT_CARD')], [card(1, 'Roxinho', '2027-01-03', '2027-01-11')]);
      const page = text().replace(/\s+/g, ' ');
      expect(page).toContain('Você fez esse gasto?');
      expect(page).toContain('Planejado para dezembro, ainda sem confirmação.');
      expect(page).toContain('Não feito: saiu do teto de novembro.');
      expect(page).toContain('Sim, já comprei');
    });

    it('"Não fiz" tira o planejado da pergunta', () => {
      plans = [plan(70, false)];
      setup([account(1, 'Roxinho', 'CREDIT_CARD')], [card(1, 'Roxinho', '2027-01-03', '2027-01-11')]);
      component.dropPlan(component.plansToAsk()[0]);
      fixture.detectChanges();
      expect(txSpy.cancel).toHaveBeenCalledWith(70);
      expect(text()).not.toContain('Você fez esse gasto?');
    });

    it('sem planejados pendentes, não pergunta nada', () => {
      setup([account(1, 'Roxinho', 'CREDIT_CARD')], [card(1, 'Roxinho', '2027-01-03', '2027-01-11')]);
      expect(text()).not.toContain('Você fez esse gasto?');
    });
  });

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

  it('com mais de um cartão, as faturas viram carrossel com pontos e setas', () => {
    setup(
      [account(1, 'Roxinho', 'CREDIT_CARD'), account(2, 'Viagem', 'CREDIT_CARD')],
      [card(1, 'Roxinho', '2027-01-03', '2027-01-11'), card(2, 'Viagem', '2026-12-12', '2026-12-18')]
    );
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.invoice-list')!.classList).toContain('carousel');
    expect(el.querySelectorAll('.carousel-dots .dot').length).toBe(2);
    expect(el.querySelector<HTMLButtonElement>('[aria-label="Fatura anterior"]')!.disabled).toBeTrue();
    el.querySelector<HTMLButtonElement>('[aria-label="Próxima fatura"]')!.click();
    fixture.detectChanges();
    expect(component.invoiceIndex()).toBe(1);
    expect(el.querySelector<HTMLButtonElement>('[aria-label="Próxima fatura"]')!.disabled).toBeTrue();
    expect(el.querySelectorAll('.carousel-dots .dot')[1].classList).toContain('active');
  });

  it('com um cartão só, não mostra carrossel', () => {
    setup([account(1, 'Roxinho', 'CREDIT_CARD')], [card(1, 'Roxinho', '2027-01-03', '2027-01-11')]);
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.invoice-list')!.classList).not.toContain('carousel');
    expect(el.querySelector('.carousel-nav')).toBeNull();
    expect(el.textContent).toContain('Ver fatura');
  });

  it('separa o dinheiro do dia a dia do guardado, mostra o saldo de cada conta e avisa quando não há cartão (#126)', () => {
    setup([
      { ...account(1, 'Conta', 'CHECKING'), balance: 1200.5 },
      { ...account(2, 'Poupança', 'SAVINGS'), balance: 3000 },
      { ...account(3, 'Salário', 'CHECKING'), balance: -200 }
    ], []);
    expect(component.walletGroups()).toEqual([{ label: 'Dia a dia', amount: 1000.5 }, { label: 'Guardado', amount: 3000 }]);
    expect(component.walletItems().map(i => i.name)).toEqual(['Poupança', 'Conta', 'Salário']);
    expect(text()).toContain('sem descontar o que falta pagar');
    expect(text()).toContain('Nenhum cartão de crédito');
  });

  it('na carteira, o cartão mostra o limite disponível e não entra no total (#126)', () => {
    setup([{ ...account(1, 'Conta', 'CHECKING'), balance: 500 }, account(2, 'Roxinho', 'CREDIT_CARD')],
      [{ ...card(2, 'Roxinho', '2027-01-03', '2027-01-11'), availableLimit: 1800 }]);
    expect(component.walletGroups()).toEqual([{ label: 'Dia a dia', amount: 500 }]);
    const roxinho = component.walletItems().find(i => i.name === 'Roxinho')!;
    expect(roxinho.value).toBe(1800);
    expect(roxinho.caption).toBe('disponível');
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
    expect(text()).toContain('1 conta a pagar');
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

  it('começa por quanto ainda pode gastar e deixa os gráficos no fim', () => {
    report = { month: '2026-12', totalExpense: 0, categories: [], months: emptyMonths };
    setup([account(1, 'Conta', 'CHECKING')], []);
    const titles = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('h2')).map(h => h.textContent?.trim());
    expect(titles).toEqual(['Tetos do mês', 'Dezembro', 'Próximas faturas', 'Próximos meses', 'Sua carteira', 'Gastos por categoria', 'Últimos 6 meses']);
  });

  it('se os tetos não carregam, avisa e busca de novo, sem dizer que não há tetos', () => {
    setup([account(1, 'Conta', 'CHECKING')], []);
    budgetSpy.getSummary.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    component.load();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(text()).toContain('Não deu para carregar seus tetos');
    expect(text()).not.toContain('Definir tetos');

    budgetSpy.getSummary.and.returnValue(of({ categories: [] } as unknown as MonthlyPlanningSummary));
    el.querySelector<HTMLButtonElement>('.budgets .ghost-btn')!.click();
    fixture.detectChanges();
    expect(text()).not.toContain('Não deu para carregar seus tetos');
    expect(text()).toContain('Definir tetos');
    expect(accountSpy.getAccounts).toHaveBeenCalledTimes(2);
  });

  it('mostra as faturas que vencem no mês junto das contas a pagar', () => {
    const invoice = (dueDate: string, remainingAmount: number, status: 'OPEN' | 'CLOSED' | 'PAID') =>
      ({ dueDate, closingDate: '2026-12-10', remainingAmount, totalAmount: remainingAmount, status, overdue: false }) as CreditCard['nextInvoice'];
    setup([account(1, 'Roxinho', 'CREDIT_CARD'), account(2, 'Viagem', 'CREDIT_CARD'), account(3, 'Casa', 'CREDIT_CARD')], [
      { ...card(1, 'Roxinho', '2026-12-10', '2026-12-20'), nextInvoice: invoice('2026-12-20', 642.3, 'CLOSED') },
      { ...card(2, 'Viagem', '2027-01-03', '2027-01-11'), nextInvoice: invoice('2027-01-11', 900, 'OPEN') },
      { ...card(3, 'Casa', '2026-12-10', '2026-12-20'), nextInvoice: invoice('2026-12-20', 0, 'PAID') }
    ]);
    expect(component.dueInvoices()).toEqual(jasmine.objectContaining({ count: 1, amount: 642.3, when: 'vence em 20/12', late: false }));
    expect(text().replace(/\s+/g, ' ')).toContain('1 fatura a pagar vence em 20/12 R$ 642,30');
  });

  it('sem tetos, convida a definir', () => {
    setup([account(1, 'Conta', 'CHECKING')], []);
    expect(text()).toContain('Definir tetos');
  });

  describe('próximos meses (#86)', () => {
    const jan: CommitmentMonth = {
      planningMonth: '2027-01', totalAmount: 1900, installmentCount: 1, itemCount: 3,
      categories: [
        { categoryId: 1, categoryName: 'Casa', amount: 1500 },
        { categoryId: 2, categoryName: 'Eletrônicos', amount: 400 }
      ]
    };
    const feb: CommitmentMonth = {
      planningMonth: '2027-02', totalAmount: 400, installmentCount: 1, itemCount: 1,
      categories: [
        { categoryId: 2, categoryName: 'Eletrônicos', amount: 300 },
        { categoryId: 3, categoryName: 'Lazer', amount: 50 },
        { categoryId: null, categoryName: null, amount: 50 }
      ]
    };
    const mar: CommitmentMonth = {
      planningMonth: '2027-03', totalAmount: 37.5, installmentCount: 1, itemCount: 1,
      categories: [{ categoryId: 4, categoryName: 'Pessoal', amount: 37.5 }]
    };

    it('mostra o total e, em cada mês, só o valor, com link para os tetos do mês', () => {
      setup([account(1, 'Conta', 'CHECKING')], [], undefined, undefined, [jan, feb, mar]);
      const t = text().replace(/\s+/g, ' ');
      expect(budgetSpy.getCommitments).toHaveBeenCalledWith(24);
      expect(t).toContain('R$ 2.337,50 já comprometidos daqui para frente');
      expect(t).toContain('Janeiro de 2027R$ 1.900,00');
      expect(t).toContain('Março de 2027R$ 37,50');
      expect(t).not.toContain('parcela');
      expect(t).not.toContain('Casa');
      const link = (fixture.nativeElement as HTMLElement).querySelector<HTMLAnchorElement>('a.future-month')!;
      expect(link.getAttribute('href')).toBe('/budgets?month=2027-01');
    });

    it('com muitos meses, mostra os 4 primeiros e abre o resto ali mesmo; o total conta todos', () => {
      const months: CommitmentMonth[] = Array.from({ length: 10 }, (_, i) => ({
        planningMonth: `2027-${String(i + 1).padStart(2, '0')}`, totalAmount: 100, installmentCount: 1, itemCount: 1,
        categories: [{ categoryId: 1, categoryName: 'Casa', amount: 100 }]
      }));
      setup([account(1, 'Conta', 'CHECKING')], [], undefined, undefined, months);
      const el = fixture.nativeElement as HTMLElement;
      expect(text().replace(/\s+/g, ' ')).toContain('R$ 1.000,00 já comprometidos daqui para frente');
      expect(el.querySelectorAll('a.future-month').length).toBe(4);
      const more = el.querySelector<HTMLButtonElement>('.future-more')!;
      expect(more.textContent).toContain('Ver mais 6 meses');
      more.click();
      fixture.detectChanges();
      expect(el.querySelectorAll('a.future-month').length).toBe(10);
    });

    it('sem compromissos, explica o que aparece ali', () => {
      setup([account(1, 'Conta', 'CHECKING')], []);
      expect(text()).toContain('Nada comprometido nos próximos meses');
    });

    it('se os compromissos não carregam, o resto da tela continua', () => {
      setup([account(1, 'Conta', 'CHECKING')], []);
      budgetSpy.getCommitments.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
      component.load();
      fixture.detectChanges();
      expect(text()).not.toContain('Próximos meses');
      expect(text()).toContain('Sua carteira');
    });
  });

  describe('gráficos (#128)', () => {
    const accounts = () => [account(1, 'Itaú', 'CHECKING')];

    it('mostra os gastos por categoria, do maior para o menor, e o total do mês', () => {
      report = {
        month: '2026-12', totalExpense: 2000,
        categories: [{ categoryId: 7, categoryName: 'Mercado', amount: 500 }, { categoryId: 3, categoryName: 'Casa', amount: 1500 }],
        months: emptyMonths.map(m => m.month === '2026-12' ? { ...m, income: 5000, expense: 2000 } : m)
      };
      setup(accounts(), []);
      expect(reportSpy.getOverview).toHaveBeenCalledWith('2026-12');
      const names = Array.from(fixture.nativeElement.querySelectorAll('.bar-name')).map(el => (el as HTMLElement).textContent?.trim());
      expect(names).toEqual(['Casa', 'Mercado']);
      expect(text()).toContain('Gastos por categoria');
      expect(text().replace(/\s/g, ' ')).toContain('R$ 2.000,00');
      expect(text()).toContain('75%');
      expect(fixture.nativeElement.querySelectorAll('nexo-month-columns .month').length).toBe(6);
    });

    it('tocar numa categoria abre os lançamentos do mês filtrados por ela', () => {
      report = { month: '2026-12', totalExpense: 100, categories: [{ categoryId: 7, categoryName: 'Mercado', amount: 100 }], months: emptyMonths };
      setup(accounts(), []);
      const router = TestBed.inject(Router);
      spyOn(router, 'navigate').and.resolveTo(true);
      (fixture.nativeElement.querySelector('.bar-row') as HTMLButtonElement).click();
      expect(router.navigate).toHaveBeenCalledWith(['/transactions'], { queryParams: { month: '2026-12', category: 7 } });
    });

    it('mês sem gastos mostra o aviso no lugar dos gráficos', () => {
      report = { month: '2026-12', totalExpense: 0, categories: [], months: emptyMonths };
      setup(accounts(), []);
      expect(text()).toContain('Nenhum gasto em dezembro ainda');
      expect(text()).toContain('Ainda não há entradas nem saídas');
      expect(fixture.nativeElement.querySelector('nexo-category-bars')).toBeNull();
      expect(fixture.nativeElement.querySelector('nexo-month-columns')).toBeNull();
    });

    it('se os gráficos falharem, o resto da tela continua', () => {
      setup(accounts(), []);
      expect(text()).not.toContain('Gastos por categoria');
      expect(text()).toContain('Sua carteira');
    });
  });

  describe('trocar de mês (#169)', () => {
    const tx = (month: string, amount: number, changes: Partial<Transaction> = {}) => ({
      id: amount, type: 'INCOME', amount, status: 'PAID', financialAccountId: null, planningMonth: month, referenceDate: month + '-05', ...changes
    } as Transaction);
    const next = () => (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('[aria-label="Próximo mês"]')!;
    const href = (selector: string) => (fixture.nativeElement as HTMLElement).querySelector(selector)!.getAttribute('href');

    it('recarrega só os painéis do mês; carteira, faturas e próximos meses ficam', () => {
      report = { month: '2027-01', totalExpense: 0, categories: [], months: emptyMonths };
      setup([account(1, 'Conta', 'CHECKING')], [], [tx('2026-12', 100)]);
      txSpy.getMonth.and.returnValue(of([tx('2027-01', 700), tx('2027-01', 50, { type: 'EXPENSE', status: 'PENDING' })]));
      next().click();
      fixture.detectChanges();
      expect(txSpy.getMonth).toHaveBeenCalledWith('2027-01');
      expect(budgetSpy.getSummary).toHaveBeenCalledWith('2027-01');
      expect(reportSpy.getOverview).toHaveBeenCalledWith('2027-01');
      expect(accountSpy.getAccounts).toHaveBeenCalledTimes(1);
      expect(cardSpy.getCards).toHaveBeenCalledTimes(1);
      expect(budgetSpy.getCommitments).toHaveBeenCalledTimes(1);
      expect(component.monthIncome()).toBe(700);
      expect(text()).toContain('Nenhum teto em janeiro');
      expect(text()).toContain('Nenhum gasto em janeiro ainda');
      expect(text()).toContain('6 meses até janeiro');
      expect(href('.month .link')).toBe('/transactions?month=2027-01');
      expect(href('.month a.due-row')).toBe('/transactions?month=2027-01');
      expect(href('.budgets .link')).toBe('/budgets?month=2027-01');
    });

    it('trocando rápido, só vale a resposta do último mês; até lá o título continua com o mês dos números', () => {
      setup([account(1, 'Conta', 'CHECKING')], [], [tx('2026-12', 100)]);
      const jan = new Subject<Transaction[]>();
      const feb = new Subject<Transaction[]>();
      txSpy.getMonth.and.callFake(month => month === '2027-01' ? jan : feb);
      next().click();
      fixture.detectChanges();
      next().click();
      fixture.detectChanges();
      expect(component.month()).toBe('2027-02');
      expect(component.monthTitle()).toBe('Dezembro');
      expect(component.monthIncome()).toBe(100);
      expect(fixture.nativeElement.querySelector('.panel.month').classList).toContain('busy');
      feb.next([tx('2027-02', 200)]);
      feb.complete();
      jan.next([tx('2027-01', 999)]);
      jan.complete();
      fixture.detectChanges();
      expect(component.monthTitle()).toBe('Fevereiro');
      expect(component.monthIncome()).toBe(200);
      expect(fixture.nativeElement.querySelector('.panel.month').classList).not.toContain('busy');
    });

    it('faturas a pagar só no mês atual', () => {
      const invoice = { dueDate: '2026-12-20', closingDate: '2026-12-10', remainingAmount: 50, totalAmount: 50, status: 'CLOSED', overdue: false } as CreditCard['nextInvoice'];
      setup([account(1, 'Roxinho', 'CREDIT_CARD')], [{ ...card(1, 'Roxinho', '2026-12-10', '2026-12-20'), nextInvoice: invoice }]);
      expect(component.dueInvoices()).not.toBeNull();
      component.setMonth('2027-01');
      expect(component.dueInvoices()).toBeNull();
      expect(component.invoices().length).toBe(1);
      component.setMonth('2026-12');
      expect(component.dueInvoices()).not.toBeNull();
    });

    it('falha nos tetos do mês escolhido: "Tentar de novo" busca o mês certo', () => {
      setup([account(1, 'Conta', 'CHECKING')], []);
      budgetSpy.getSummary.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
      component.setMonth('2027-01');
      fixture.detectChanges();
      budgetSpy.getSummary.calls.reset();
      fixture.nativeElement.querySelector('.budgets .ghost-btn').click();
      expect(budgetSpy.getSummary).toHaveBeenCalledOnceWith('2027-01');
    });

    it('falha nos lançamentos avisa no painel, sem mostrar zeros, e tenta de novo', () => {
      setup([account(1, 'Conta', 'CHECKING')], []);
      txSpy.getMonth.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
      component.setMonth('2027-01');
      fixture.detectChanges();
      expect(text()).toContain('Não deu para carregar os lançamentos de janeiro');
      expect(fixture.nativeElement.querySelector('.month-grid')).toBeNull();
      txSpy.getMonth.and.returnValue(of([tx('2027-01', 700)]));
      fixture.nativeElement.querySelector('.month .ghost-btn').click();
      fixture.detectChanges();
      expect(component.monthIncome()).toBe(700);
      expect(text()).toContain('Sua carteira');
    });
  });
});
