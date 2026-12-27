import { BudgetAlertStore } from '../../core/services/budget-alert.store';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, convertToParamMap, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { of, NEVER, throwError } from 'rxjs';
import { CdkDragDrop } from '@angular/cdk/drag-drop';
import { HttpErrorResponse } from '@angular/common/http';
import { DayGroup, TransactionsComponent } from './transactions.component';
import { CategoryFilter } from './category-filter';
import { CategoryFilterDropdownData } from './category-filter-dropdown.component';
import { TransactionFormDialogComponent, TransactionFormDialogData } from './transaction-form-dialog.component';
import { TransferService } from '../../core/services/transfer.service';
import { AccountTransfer } from '../../core/models/transfer.models';
import { TransferDialogComponent } from './transfer-dialog.component';
import { OPEN_TRANSFER } from './transaction-form-dialog.component';
import { TransactionService } from '../../core/services/transaction.service';
import { CategoryService } from '../../core/services/category.service';
import { AccountService } from '../../core/services/account.service';
import { Transaction } from '../../core/models/transaction.models';
import { FinancialAccount } from '../../core/models/account.models';

describe('TransactionsComponent', () => {
  let fixture: ComponentFixture<TransactionsComponent>;
  let component: TransactionsComponent;
  let txSpy: jasmine.SpyObj<TransactionService>;
  let dialogSpy: jasmine.SpyObj<MatDialog>;
  let snackSpy: jasmine.SpyObj<MatSnackBar>;
  const now = '2026-12-17T10:00:00';

  const card: FinancialAccount = { id: 9, userId: 1, name: 'Roxinho', institution: 'Nubank', type: 'CREDIT_CARD', active: true, createdAt: now, updatedAt: now };
  const checking: FinancialAccount = { id: 8, userId: 1, name: 'Conta salário', institution: null, type: 'CHECKING', active: true, createdAt: now, updatedAt: now };

  const tx = (id: number, changes: Partial<Transaction>): Transaction => ({
    id, userId: 1, type: 'EXPENSE', description: 'Item ' + id, amount: 10, referenceDate: '2026-12-10', planningMonth: '2026-12',
    paymentDate: null, categoryId: 1, categoryName: 'Alimentação', subcategoryId: null, subcategoryName: null,
    financialAccountId: 8, financialAccountName: 'Conta salário', paymentMethod: null, status: 'PAID', createdAt: now, updatedAt: now,
    ...changes
  });

  const salary = tx(1, { type: 'INCOME', description: 'Salário', amount: 5000, categoryName: 'Salário', referenceDate: '2026-12-05' });
  const rent = tx(2, { description: 'Aluguel', amount: 1800, referenceDate: '2026-12-10' });
  const market = tx(3, { description: 'Mercado', amount: 312.45, referenceDate: '2026-12-10', financialAccountId: 9, financialAccountName: 'Roxinho', status: 'PENDING', planningMonth: '2027-01' });
  const light = tx(4, { description: 'Conta de luz', amount: 189.9, referenceDate: '2026-12-15', status: 'PENDING' });
  const canceled = tx(5, { description: 'Cancelado', amount: 999, status: 'CANCELED' });
  const saving: AccountTransfer = {
    id: 70, fromAccountId: 8, fromAccountName: 'Conta salário', toAccountId: 6, toAccountName: 'Poupança',
    amount: 500, transferDate: '2026-12-15', description: 'Guardar'
  };
  let transferSpy: jasmine.SpyObj<TransferService>;

  beforeEach(() => {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 17, 9, 0));
    txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['getMonth', 'create', 'update', 'cancel', 'reorderDay']);
    txSpy.getMonth.and.returnValue(of([salary, rent, market, light, canceled]));
    const categorySpy = jasmine.createSpyObj<CategoryService>('CategoryService', ['getCategories']);
    categorySpy.getCategories.and.returnValue(of([]));
    transferSpy = jasmine.createSpyObj<TransferService>('TransferService', ['getMonth', 'create', 'delete']);
    transferSpy.getMonth.and.returnValue(of([saving]));
    transferSpy.delete.and.returnValue(of(void 0));
    transferSpy.create.and.returnValue(of(saving));
    const accountSpy = jasmine.createSpyObj<AccountService>('AccountService', ['getAccounts']);
    accountSpy.getAccounts.and.returnValue(of([checking, card]));
    dialogSpy = jasmine.createSpyObj<MatDialog>('MatDialog', ['open']);
    snackSpy = jasmine.createSpyObj<MatSnackBar>('MatSnackBar', ['open']);
    snackSpy.open.and.returnValue({ onAction: () => of(undefined) } as never);

    TestBed.configureTestingModule({
      imports: [TransactionsComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideNoopAnimations(),
        { provide: TransactionService, useValue: txSpy },
        { provide: CategoryService, useValue: categorySpy },
        { provide: AccountService, useValue: accountSpy },
        { provide: TransferService, useValue: transferSpy }
      ]
    });
    TestBed.overrideProvider(MatDialog, { useValue: dialogSpy });
    TestBed.overrideProvider(MatSnackBar, { useValue: snackSpy });
    fixture = TestBed.createComponent(TransactionsComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => jasmine.clock().uninstall());

  function text(): string {
    return ((fixture.nativeElement as HTMLElement).textContent ?? '').replace(/\s/g, ' ');
  }

  it('carrega o mês atual e soma entradas e saídas sem os cancelados', () => {
    expect(txSpy.getMonth).toHaveBeenCalledWith('2026-12');
    expect(component.totalIncome()).toBe(5000);
    expect(component.totalExpense()).toBeCloseTo(2302.35, 2);
    expect(component.balance()).toBeCloseTo(2697.65, 2);
    expect(text()).toContain('Dezembro');
    expect(text()).not.toContain('Cancelado');
  });

  it('agrupa por dia, do mais recente para o mais antigo', () => {
    expect(component.groups().map(g => g.date)).toEqual(['2026-12-15', '2026-12-10', '2026-12-05']);
    expect(component.groups()[1].total).toBeCloseTo(-2112.45, 2);
  });

  describe('ordem dentro do dia (#160)', () => {
    const drop = (previousIndex: number, currentIndex: number) => ({ previousIndex, currentIndex }) as CdkDragDrop<DayGroup>;
    const day10 = () => component.groups().find(g => g.date === '2026-12-10')!;

    it('sem ordem escolhida, o mais novo vem antes; com ordem, segue a posição salva', () => {
      expect(day10().items.map(t => t.id)).toEqual([3, 2]);
      component.transactions.update(list => list.map(t =>
        t.id === 2 ? { ...t, dayPosition: 0 } : t.id === 3 ? { ...t, dayPosition: 1 } : t));
      expect(day10().items.map(t => t.id)).toEqual([2, 3]);
    });

    it('soltar em outra posição mostra na hora e salva a ordem do dia', () => {
      txSpy.reorderDay.and.returnValue(of(void 0));
      component.onDrop(day10(), drop(0, 1));
      expect(day10().items.map(t => t.id)).toEqual([2, 3]);
      expect(txSpy.reorderDay).toHaveBeenCalledWith('2026-12-10', [2, 3]);
    });

    it('se o servidor recusar, volta para a ordem de antes e avisa', () => {
      txSpy.reorderDay.and.returnValue(throwError(() => new HttpErrorResponse({ status: 400 })));
      component.onDrop(day10(), drop(0, 1));
      expect(day10().items.map(t => t.id)).toEqual([3, 2]);
      expect(snackSpy.open).toHaveBeenCalled();
    });

    it('soltar no mesmo lugar não chama o servidor; com busca ou filtro não reordena', () => {
      component.onDrop(day10(), drop(1, 1));
      expect(txSpy.reorderDay).not.toHaveBeenCalled();
      expect(component.canReorder()).toBeTrue();
      component.typeFilter.set('EXPENSE');
      expect(component.canReorder()).toBeFalse();
    });
  });

  it('mostra a fatura nas compras no cartão e "A pagar" nas pendentes', () => {
    expect(component.badge(market)).toBe('Fatura de janeiro');
    expect(component.badge(light)).toBe('A pagar');
    expect(component.badge(rent)).toBeNull();
    expect(component.actionsFor(market).map(a => a.id)).toEqual(['edit', 'refund', 'delete']);
    expect(component.actionsFor(light).map(a => a.id)).toEqual(['edit', 'paid', 'delete']);
  });

  it('entrada que conta em outro mês mostra o dia em que cai e não perde o mês ao marcar como paga (#168)', () => {
    const early = tx(6, { type: 'INCOME', description: 'Salário', referenceDate: '2027-01-05', planningMonth: '2026-12', status: 'PENDING' });
    expect(component.badge(early)).toBe('Recebe em 05/01');
    expect(component.badge({ ...early, status: 'PAID' })).toBe('Recebido em 05/01');
    expect(component.badge({ ...early, recurringTransactionId: 3 })).toBe('Todo mês · recebe em 05/01');
    txSpy.update.and.returnValue(of({ ...early, status: 'PAID' }));
    component.onAction(early, 'paid');
    expect(txSpy.update).toHaveBeenCalledWith(6, jasmine.objectContaining({ status: 'PAID', planningMonth: '2026-12' }));
  });

  it('filtra por tipo e busca sem acento', () => {
    component.typeFilter.set('INCOME');
    expect(component.visible().map(t => t.description)).toEqual(['Salário']);
    component.typeFilter.set('ALL');
    component.search.set('salario');
    expect(component.visible().map(t => t.description).sort()).toEqual(['Aluguel', 'Conta de luz', 'Salário']);
  });

  it('troca de mês e volta para o atual', () => {
    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('[aria-label="Mês anterior"]')!.click();
    expect(txSpy.getMonth).toHaveBeenCalledWith('2026-11');
    fixture.detectChanges();
    expect(text()).toContain('Novembro');
    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('[aria-label="Voltar para o mês atual"]')!.click();
    expect(component.month()).toBe('2026-12');
  });

  it('excluir cancela e oferece desfazer', () => {
    txSpy.cancel.and.returnValue(of(undefined));
    txSpy.update.and.returnValue(of(light));
    component.onAction(light, 'delete');
    expect(txSpy.cancel).toHaveBeenCalledWith(4);
    expect(snackSpy.open.calls.mostRecent().args[1]).toBe('Desfazer');
    expect(txSpy.update).toHaveBeenCalledWith(4, jasmine.objectContaining({ status: 'PENDING' }));
  });

  it('marcar como pago envia o status e a data de pagamento', () => {
    txSpy.update.and.returnValue(of({ ...light, status: 'PAID' }));
    component.onAction(light, 'paid');
    expect(txSpy.update).toHaveBeenCalledWith(4, jasmine.objectContaining({ status: 'PAID', paymentDate: '2026-12-15' }));
  });

  it('novo lançamento abre o formulário com categorias e contas; se cair em outro mês, avisa', () => {
    dialogSpy.open.and.returnValue({ afterClosed: () => of(tx(10, { planningMonth: '2027-01', description: 'Tênis' })) } as never);
    component.openCreate();
    const [type, config] = dialogSpy.open.calls.mostRecent().args;
    expect(type).toBe(TransactionFormDialogComponent);
    expect((config!.data as TransactionFormDialogData).accounts.length).toBe(2);
    expect(snackSpy.open.calls.mostRecent().args[0]).toBe('Despesa salva em janeiro de 2027.');
    expect(component.transactions().some(t => t.id === 10)).toBeFalse();
  });

  describe('estorno (#106)', () => {
    const purchase = tx(20, { description: 'Posto', amount: 10, financialAccountId: 9, financialAccountName: 'Roxinho', refundedAmount: 0 });
    const refund = tx(21, { description: 'Estorno: Posto', amount: 10, financialAccountId: 9, financialAccountName: 'Roxinho', refundOfId: 20, referenceDate: '2026-12-12' });

    it('o estorno desconta das saídas, aparece com + e só pode ser excluído', () => {
      component.transactions.set([{ ...purchase, refundedAmount: 10 }, refund]);
      expect(component.totalExpense()).toBe(0);
      expect(component.signedAmount(refund)).toContain('+');
      expect(component.badge(refund)).toBe('Estorno');
      expect(component.badge({ ...purchase, refundedAmount: 10 })).toBe('Estornada');
      expect(component.badge({ ...purchase, refundedAmount: 4 })).toBe('Estorno parcial');
      expect(component.actionsFor(refund).map(a => a.id)).toEqual(['delete']);
      expect(component.actionsFor(tx(22, { refund: true, financialAccountId: 9 })).map(a => a.id)).toEqual(['edit', 'delete']);
      expect(component.totalExpense()).toBe(0);
      expect(component.actionsFor({ ...purchase, refundedAmount: 10 }).map(a => a.id)).toEqual(['edit', 'delete']);
    });

    it('registrar estorno abre a janela e, ao salvar, mostra o estorno e o total estornado', () => {
      component.transactions.set([purchase]);
      dialogSpy.open.and.returnValue({ afterClosed: () => of({ refund: { ...refund, amount: 4 }, parcels: 1 }) } as never);
      component.onAction(purchase, 'refund');
      expect(component.transactions().find(t => t.id === 20)!.refundedAmount).toBe(4);
      expect(component.transactions().some(t => t.id === 21)).toBeTrue();
      expect(component.totalExpense()).toBe(6);
    });

    it('excluir o estorno devolve o valor à compra, sem desfazer', () => {
      component.transactions.set([{ ...purchase, refundedAmount: 10 }, refund]);
      txSpy.cancel.and.returnValue(of(undefined));
      component.onAction(refund, 'delete');
      expect(component.transactions().map(t => t.id)).toEqual([20]);
      expect(component.transactions()[0].refundedAmount).toBe(0);
      expect(snackSpy.open.calls.mostRecent().args[0]).toBe('Estorno excluído.');
    });
  });

  describe('gasto planejado (#187)', () => {
    const plan = tx(60, {
      description: 'Corte de cabelo', amount: 60, financialAccountId: 9, financialAccountName: 'Roxinho', status: 'PENDING',
      planningMonth: '2026-12', referenceDate: '2026-12-28', planned: true
    });

    it('mostra o selo e oferece "Já comprei"; o que se repete também pode pular o mês', () => {
      expect(component.badge(plan)).toBe('Planejado');
      expect(component.badge({ ...plan, recurringTransactionId: 4 })).toBe('Todo mês · planejado');
      expect(component.badge({ ...plan, planReleased: true })).toBe('Não feito');
      expect(component.actionsFor(plan).map(a => a.id)).toEqual(['confirm', 'edit', 'delete']);
      expect(component.actionsFor({ ...plan, recurringTransactionId: 4 }).map(a => a.id)).toEqual(['confirm', 'edit', 'skip', 'delete']);
    });

    it('"Já comprei" recarrega o mês e avisa a fatura da compra', () => {
      component.transactions.set([plan]);
      const alerts = spyOn(TestBed.inject(BudgetAlertStore), 'checkChanges').and.returnValue(of([]));
      const loads = txSpy.getMonth.calls.count();
      dialogSpy.open.and.returnValue({ afterClosed: () => of({ ...plan, planned: false, amount: 75, planningMonth: '2027-01' }) } as never);
      component.onAction(plan, 'confirm');
      expect(txSpy.getMonth.calls.count()).toBe(loads + 1);
      expect(snackSpy.open.calls.mostRecent().args[0]).toBe('Compra confirmada na fatura de janeiro.');
      const months = (alerts.calls.mostRecent().args[0] as { month: string }[]).map(c => c.month).sort();
      expect(months).toEqual(['2026-12', '2027-01']);
    });

    it('pular o mês tira só este planejado e avisa que a repetição continua', () => {
      const repeated = { ...plan, recurringTransactionId: 4 };
      component.transactions.set([repeated, rent]);
      txSpy.cancel.and.returnValue(of(undefined));
      component.onAction(repeated, 'skip');
      expect(txSpy.cancel).toHaveBeenCalledWith(60);
      expect(component.transactions().map(t => t.id)).toEqual([2]);
      expect(snackSpy.open.calls.mostRecent().args[0]).toBe('"Corte de cabelo" pulado em dezembro. A repetição continua nos próximos meses.');
    });
  });

  describe('compra parcelada (#112)', () => {
    const parcel = tx(30, {
      description: 'TV', amount: 400, financialAccountId: 9, financialAccountName: 'Roxinho', status: 'PENDING', planningMonth: '2026-12',
      installmentPurchaseId: 5, installmentNumber: 2, installmentCount: 3, installmentTotalAmount: 1200, installmentPurchaseDate: '2026-11-10'
    });

    it('mostra o número da parcela e a fatura; parcela de fatura futura também pode ser estornada (#183)', () => {
      expect(component.badge(parcel)).toBe('2/3 · fatura de dezembro');
      expect(component.actionsFor(parcel).map(a => a.id)).toEqual(['edit', 'refund', 'delete']);
      expect(component.actionsFor({ ...parcel, referenceDate: '2099-01-10' }).map(a => a.id)).toEqual(['edit', 'refund', 'delete']);
      expect(component.actionsFor({ ...parcel, refundedAmount: 400 }).map(a => a.id)).toEqual(['edit', 'delete']);
      // Compra parcelada lançada para o futuro ainda não pode ser estornada.
      expect(component.actionsFor({ ...parcel, referenceDate: '2099-02-10', installmentPurchaseDate: '2099-01-10' }).map(a => a.id))
        .toEqual(['edit', 'delete']);
    });

    it('estorno de várias parcelas recarrega o mês e diz quantas foram (#183)', () => {
      component.transactions.set([parcel]);
      const alerts = spyOn(TestBed.inject(BudgetAlertStore), 'checkChanges').and.returnValue(of([]));
      const loads = txSpy.getMonth.calls.count();
      // O fechamento pulou janeiro: os meses vêm do back-end, não da contagem mês a mês (#192)
      const refund = { ...tx(40, { ...parcel, id: 40, refundOfId: 30 }), refundMonths: ['2026-12', '2027-02', '2027-03'] };
      dialogSpy.open.and.returnValue({ afterClosed: () => of({ refund, parcels: 3 }) } as never);
      component.onAction(parcel, 'refund');
      expect(txSpy.getMonth.calls.count()).toBe(loads + 1);
      expect(snackSpy.open.calls.mostRecent().args[0]).toBe('Estorno registrado em 3 parcelas.');
      const months = (alerts.calls.mostRecent().args[0] as { month: string }[]).map(c => c.month).sort();
      expect(months).toEqual(['2026-12', '2027-02', '2027-03']);
    });

    it('excluir uma parcela pede confirmação com o número de parcelas; cancelar não apaga (#183)', () => {
      dialogSpy.open.and.returnValue({ afterClosed: () => of(false) } as never);
      component.onAction(parcel, 'delete');
      const data = dialogSpy.open.calls.mostRecent().args[1]!.data as { message: string; confirmText: string };
      expect(data.message.replace(/\s/g, ' ')).toContain('as 3 parcelas (R$ 1.200,00) serão apagadas');
      expect(data.confirmText).toBe('Excluir 3 parcelas');
      expect(txSpy.cancel).not.toHaveBeenCalled();
    });

    it('excluir uma parcela tira a compra inteira e o desfazer manda a compra inteira de volta', () => {
      component.transactions.set([parcel, tx(31, { ...parcel, id: 31, installmentNumber: 3 }), rent]);
      txSpy.cancel.and.returnValue(of(undefined));
      txSpy.update.and.returnValue(of(parcel));
      snackSpy.open.and.returnValue({ onAction: () => of(undefined) } as never);
      dialogSpy.open.and.returnValue({ afterClosed: () => of(true) } as never);
      component.onAction(parcel, 'delete');
      expect(snackSpy.open.calls.first().args[0]).toBe('"TV" foi excluída (3 parcelas).');
      expect(txSpy.update).toHaveBeenCalledWith(30, jasmine.objectContaining({ amount: 1200, referenceDate: '2026-11-10', installments: 3 }));
    });
  });

  describe('transferências (#127)', () => {
    it('aparecem no dia, com origem e destino, e não mudam os totais', () => {
      expect(transferSpy.getMonth).toHaveBeenCalledWith('2026-12');
      const day = component.groups().find(g => g.date === '2026-12-15')!;
      expect(day.transfers.map(t => t.id)).toEqual([70]);
      expect(day.total).toBeCloseTo(-189.9, 2);
      expect(text()).toContain('Conta salário → Poupança');
      expect(text()).toContain('Transferência');
      const before = [component.totalIncome(), component.totalExpense()];
      expect([component.totalIncome(), component.totalExpense()]).toEqual(before);
    });

    it('somem no filtro de despesas ou receitas e entram na busca pelo nome da conta', () => {
      component.typeFilter.set('EXPENSE');
      expect(component.visibleTransfers().length).toBe(0);
      component.typeFilter.set('ALL');
      component.search.set('poupanca');
      expect(component.visibleTransfers().length).toBe(1);
      expect(component.visible().length).toBe(0);
    });

    it('excluir tira da lista', () => {
      snackSpy.open.and.returnValue({ onAction: () => NEVER } as never);
      component.onTransferAction(saving, 'delete');
      expect(transferSpy.delete).toHaveBeenCalledWith(70);
      expect(component.transfers().length).toBe(0);
      expect(transferSpy.create).not.toHaveBeenCalled();
    });

    it('o desfazer da exclusão cria a transferência de novo', () => {
      component.onTransferAction(saving, 'delete');
      expect(transferSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ fromAccountId: 8, toAccountId: 6, amount: 500, transferDate: '2026-12-15' }));
    });

    it('"Transferência" no novo lançamento abre a janela de transferência', () => {
      dialogSpy.open.and.returnValues(
        { afterClosed: () => of(OPEN_TRANSFER) } as never,
        { afterClosed: () => of(undefined) } as never
      );
      component.openCreate();
      expect(dialogSpy.open.calls.mostRecent().args[0]).toBe(TransferDialogComponent);
    });
  });

  describe('filtro de categoria vindo do gráfico (#128)', () => {
    const food = tx(6, { description: 'Feira', amount: 80, categoryId: 4, categoryName: 'Feira e mercado' });

    beforeEach(() => {
      component.applyQueryParams(convertToParamMap({ month: '2026-11', category: '4' }));
      component.transactions.set([salary, rent, food]);
      fixture.detectChanges();
    });

    it('abre no mês e na categoria pedidos, só com despesas e sem transferências', () => {
      expect(component.month()).toBe('2026-11');
      expect(component.typeFilter()).toBe('EXPENSE');
      expect(component.visible().map(t => t.id)).toEqual([6]);
      expect(component.visibleTransfers()).toEqual([]);
      expect(text()).toContain('Feira e mercado');
      expect(text()).not.toContain('Aluguel');
    });

    it('a pill da categoria tira o filtro', () => {
      const router = TestBed.inject(Router);
      spyOn(router, 'navigate').and.resolveTo(true);
      (fixture.nativeElement.querySelector('.pill') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(component.categoryFilters()).toEqual([]);
      expect(router.navigate).toHaveBeenCalledWith([], jasmine.objectContaining({ queryParams: { category: null } }));
      component.typeFilter.set('ALL');
      expect(component.visible().map(t => t.id).sort()).toEqual([1, 2, 6]);
    });

    it('ignora mês ou categoria inválidos', () => {
      component.clearCategories();
      component.applyQueryParams(convertToParamMap({ month: '2026-13', category: 'abc' }));
      expect(component.month()).toBe('2026-11');
      expect(component.categoryFilters()).toEqual([]);
    });
  });

  describe('filtro por categoria e subcategoria (#167)', () => {
    const market = tx(40, { amount: 100, categoryId: 4, categoryName: 'Alimentação', subcategoryId: 41, subcategoryName: 'Mercado' });
    const refund = tx(41, { ...market, id: 41, amount: 30, refund: true });
    const snack = tx(42, { amount: 20, categoryId: 4, categoryName: 'Alimentação' });
    const fuel = tx(43, { amount: 60, categoryId: 5, categoryName: 'Transporte', subcategoryId: 51, subcategoryName: 'Combustível' });
    const filter = (changes: Partial<CategoryFilter>): CategoryFilter =>
      ({ categoryId: 4, categoryName: 'Alimentação', subcategory: 'ALL', subcategoryName: null, ...changes });
    const onlyMarket = filter({ subcategory: 41, subcategoryName: 'Mercado' });
    const transport = filter({ categoryId: 5, categoryName: 'Transporte' });

    const panel = () => document.querySelector('nexo-category-filter-dropdown');
    const filterButton = () => fixture.nativeElement.querySelector('.filter-btn') as HTMLButtonElement;

    function choose(filters: CategoryFilter[]): void {
      component.setCategories(filters);
      fixture.detectChanges();
    }

    beforeEach(() => component.transactions.set([salary, market, refund, snack, fuel]));

    it('combina categoria inteira e subcategoria, com total descontando estorno; os totais do mês não mudam', () => {
      choose([onlyMarket, transport]);
      expect(component.visible().map(t => t.id).sort()).toEqual([40, 41, 43]);
      expect(component.visibleTotal()).toBe(-130);
      expect(component.totalExpense()).toBe(150);
      expect(text()).toContain('3 lançamentos');
      expect(text()).toContain('Alimentação › Mercado');
      expect(component.canReorder()).toBeFalse();
    });

    it('a categoria inteira inclui o que está sem subcategoria e soma com busca e tipo', () => {
      choose([filter({})]);
      expect(component.visible().map(t => t.id).sort()).toEqual([40, 41, 42]);
      component.search.set('mercado');
      expect(component.visible().map(t => t.id).sort()).toEqual([40, 41]);
      component.typeFilter.set('INCOME');
      expect(component.visible()).toEqual([]);
    });

    it('o dropdown recebe o mês, o tipo, a busca e os filtros atuais', () => {
      choose([onlyMarket]);
      component.typeFilter.set('EXPENSE');
      component.search.set('mercado');
      component.openFilters();
      const data = component.filterData() as CategoryFilterDropdownData;
      expect(data.caption).toBe('Dezembro de 2026 · só despesas · busca "mercado"');
      expect(data.transactions.length).toBe(4);
      expect(data.searched.length).toBe(2);
      expect(data.selected).toEqual([onlyMarket]);
    });

    it('abre no botão, filtra na hora e fecha ao clicar fora ou com Esc, mantendo a escolha', () => {
      filterButton().click();
      fixture.detectChanges();
      expect(panel()).not.toBeNull();
      expect(filterButton().getAttribute('aria-expanded')).toBe('true');
      (panel()!.querySelector('.check input') as HTMLInputElement).click();
      fixture.detectChanges();
      expect(component.categoryFilters().length).toBe(1);
      (document.querySelector('.cdk-overlay-backdrop') as HTMLElement).click();
      fixture.detectChanges();
      expect(panel()).toBeNull();
      expect(component.categoryFilters().length).toBe(1);

      filterButton().click();
      fixture.detectChanges();
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true } as KeyboardEventInit));
      fixture.detectChanges();
      expect(panel()).toBeNull();
      expect(component.filterData()).toBeNull();
    });

    it('tirar uma pill atualiza a lista e "Limpar" tira todas', () => {
      choose([onlyMarket, transport]);
      (fixture.nativeElement.querySelector('.pill') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(component.visible().map(t => t.id)).toEqual([43]);
      (fixture.nativeElement.querySelector('.clear-pills') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(component.visible().length).toBe(5);
      expect(fixture.nativeElement.querySelector('.pills')).toBeNull();
    });

    it('continua ligado e visível ao trocar para um mês sem a categoria', () => {
      choose([transport]);
      txSpy.getMonth.and.returnValue(of([rent]));
      component.setMonth('2026-11');
      fixture.detectChanges();
      expect(component.visible()).toEqual([]);
      expect(fixture.nativeElement.querySelector('.pill').textContent).toContain('Transporte');
      expect(text()).toContain('Nada encontrado');
    });

    it('com muitos filtros mostra os primeiros e "+N"', () => {
      choose([1, 2, 3, 4, 5, 6].map(id => filter({ categoryId: id, categoryName: `C${id}` })));
      expect(fixture.nativeElement.querySelectorAll('.pill:not(.more)').length).toBe(4);
      expect(fixture.nativeElement.querySelector('.pill.more').textContent).toContain('+2');
    });
  });
});
