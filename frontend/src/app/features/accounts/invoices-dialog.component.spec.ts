import { DueAlertStore } from '../../core/services/due-alert.store';
import { TestBed, ComponentFixture } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Subject, of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { InvoicesDialogComponent } from './invoices-dialog.component';
import { CreditCardService } from '../../core/services/credit-card.service';
import { CreditCard, Invoice, InvoiceDetail } from '../../core/models/credit-card.models';
import { isoDate } from '../../core/utils/date-format.util';
import { provideRouter } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { TransactionService } from '../../core/services/transaction.service';
import { CategoryService } from '../../core/services/category.service';
import { AccountService } from '../../core/services/account.service';

describe('InvoicesDialogComponent', () => {
  let dueStoreSpy: jasmine.SpyObj<DueAlertStore>;
  let accountSpy: jasmine.SpyObj<AccountService>;
  let fixture: ComponentFixture<InvoicesDialogComponent>;
  let component: InvoicesDialogComponent;
  let cardSpy: jasmine.SpyObj<CreditCardService>;
  let dialogRef: jasmine.SpyObj<MatDialogRef<InvoicesDialogComponent>>;
  let txSpy: jasmine.SpyObj<TransactionService>;
  let dialogSpy: jasmine.SpyObj<MatDialog>;

  const invoice = (over: Partial<Invoice>): Invoice => ({
    id: 1, dueMonth: '2026-12', purchasesFrom: '2026-10-20', purchasesUntil: '2026-11-19', closingDate: '2026-11-20',
    dueDate: '2026-12-01', planningMonth: '2026-11', totalAmount: 300, paidAmount: 0, remainingAmount: 300, purchaseCount: 2,
    status: 'CLOSED', current: false, upcoming: false, overdue: true, ...over
  });
  const closed = invoice({});
  const open = invoice({ id: 2, dueMonth: '2027-01', status: 'OPEN', current: true, overdue: false, totalAmount: 80, remainingAmount: 80, closingDate: '2026-12-24', dueDate: '2027-01-04' });
  const next = invoice({ id: null, dueMonth: '2027-02', status: 'OPEN', upcoming: true, overdue: false, totalAmount: 0, remainingAmount: 0, purchaseCount: 0 });
  const card = { accountId: 7, name: 'Roxinho', bank: 'NUBANK', bankName: 'Nubank', color: null, lastFourDigits: '1234', nextInvoice: closed } as unknown as CreditCard;
  const detailOf = (i: Invoice): InvoiceDetail => ({
    invoice: i,
    purchases: i.purchaseCount ? [{ id: 9, description: 'Mercado', amount: 200, referenceDate: '2026-11-02', categoryName: 'Alimentação', subcategoryName: null }] : [],
    payments: Number(i.paidAmount) ? [{ id: 5, amount: Number(i.paidAmount), paymentDate: '2026-12-01' }] : []
  });

  beforeEach(() => {
    cardSpy = jasmine.createSpyObj<CreditCardService>('CreditCardService', ['getInvoices', 'getInvoice', 'payInvoice', 'deletePayment']);
    cardSpy.getInvoices.and.returnValue(of([closed, open, next]));
    cardSpy.getInvoice.and.callFake((_id, month) => of(detailOf([closed, open, next].find(i => i.dueMonth === month)!)));
    dialogRef = jasmine.createSpyObj('MatDialogRef', ['close', 'addPanelClass', 'removePanelClass']);
    txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['cancel']);
    dialogSpy = jasmine.createSpyObj<MatDialog>('MatDialog', ['open']);
    const categorySpy = jasmine.createSpyObj<CategoryService>('CategoryService', ['getCategories']);
    categorySpy.getCategories.and.returnValue(of([]));
    accountSpy = jasmine.createSpyObj<AccountService>('AccountService', ['getAccounts']);
    accountSpy.getAccounts.and.returnValue(of([]));
    dueStoreSpy = jasmine.createSpyObj<DueAlertStore>('DueAlertStore', ['refresh']);
    TestBed.configureTestingModule({
      imports: [InvoicesDialogComponent],
      providers: [
        provideNoopAnimations(),
        provideRouter([]),
        { provide: MAT_DIALOG_DATA, useValue: { card } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: CreditCardService, useValue: cardSpy },
        { provide: TransactionService, useValue: txSpy },
        { provide: CategoryService, useValue: categorySpy },
        { provide: AccountService, useValue: accountSpy },
        { provide: DueAlertStore, useValue: dueStoreSpy }
      ]
    });
    TestBed.overrideProvider(MatDialog, { useValue: dialogSpy });
    fixture = TestBed.createComponent(InvoicesDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  it('abre na fatura a pagar e mostra total, estado e compras', () => {
    expect(component.selected()?.dueMonth).toBe('2026-12');
    expect(text()).toContain('Vencida');
    expect(text()).toContain('R$ 300,00');
    expect(text()).toContain('Mercado');
    expect(text()).toContain('Pagar fatura');
  });

  it('mostra o crédito da fatura anterior e o que sobrou de crédito (#188)', () => {
    const paidMore = invoice({ totalAmount: 0, paidAmount: 300, remainingAmount: 0, status: 'PAID', overdue: false, creditLeft: 300, purchaseCount: 0 });
    const covered = invoice({ id: 2, dueMonth: '2027-01', totalAmount: 100, remainingAmount: 0, status: 'PAID', overdue: false,
      previousCredit: 100, creditLeft: 200, closingDate: '2026-12-24', dueDate: '2027-01-04' });
    const showOnly = (i: Invoice) => {
      cardSpy.getInvoices.and.returnValue(of([i]));
      cardSpy.getInvoice.and.returnValue(of(detailOf(i)));
      component.load();
      fixture.detectChanges();
      return text().replace(/\u00a0/g, ' ');
    };
    expect(showOnly(paidMore)).toContain('Sobrou R$ 300,00 de crédito');
    const coveredText = showOnly(covered);
    expect(coveredText).toContain('Crédito da fatura anterior: − R$ 100,00');
    expect(coveredText).toContain('Sobrou R$ 200,00 de crédito');
    expect(component.paidPercent(covered)).toBe(100);
    expect(component.credit(covered)).toBe(100);
    expect(component.creditLeft(covered)).toBe(200);
  });

  it('navega entre as faturas; a próxima é previsão e não pode ser paga', () => {
    component.move(1);
    fixture.detectChanges();
    expect(text()).toContain('Fatura atual');
    expect(component.canPay(component.selected()!)).toBeTrue();
    component.move(1);
    fixture.detectChanges();
    expect(text()).toContain('Previsão');
    expect(component.canPay(component.selected()!)).toBeFalse();
    expect(text()).toContain('Nenhuma compra nesta fatura');
  });

  it('pagar com a única conta: já vem escolhida, sem cartões, e o valor sai dela (#126)', () => {
    const now = '2026-12-22T10:00:00';
    accountSpy.getAccounts.and.returnValue(of([
      { id: 3, userId: 1, name: 'Itaú', institution: null, type: 'CHECKING', active: true, createdAt: now, updatedAt: now, balance: 2000 },
      { id: 7, userId: 1, name: 'Roxinho', institution: null, type: 'CREDIT_CARD', active: true, createdAt: now, updatedAt: now, balance: null }
    ]));
    cardSpy.payInvoice.and.returnValue(of(detailOf(invoice({ paidAmount: 300, remainingAmount: 0 }))));
    component.startPayment();
    fixture.detectChanges();
    expect(component.payAccounts().map(a => a.name)).toEqual(['Itaú']);
    expect(component.sourceAccountId()).toBe(3);
    expect(text()).toContain('O valor sai do saldo da conta escolhida');
    component.pay();
    expect(cardSpy.payInvoice).toHaveBeenCalledWith(7, '2026-12', jasmine.objectContaining({ sourceAccountId: 3 }));
  });

  it('paga parte da fatura com o valor e a data escolhidos', () => {
    const paid = invoice({ paidAmount: 100, remainingAmount: 200 });
    cardSpy.payInvoice.and.returnValue(of(detailOf(paid)));
    component.startPayment();
    expect(component.amountText()).toBe('300,00');
    component.amountText.set('100,00');
    component.pay();

    expect(cardSpy.payInvoice).toHaveBeenCalledWith(7, '2026-12', { amount: 100, paymentDate: isoDate(0), sourceAccountId: null });
    expect(dueStoreSpy.refresh).toHaveBeenCalled();
    fixture.detectChanges();
    expect(text()).toContain('Pago R$ 100,00');
    expect(text()).toContain('Falta R$ 200,00');
    component.close();
    expect(dialogRef.close).toHaveBeenCalledWith(true);
  });

  it('não deixa pagar mais do que falta nem com data futura', () => {
    component.startPayment();
    component.amountText.set('400,00');
    component.payDate.set(isoDate(2));
    component.pay();
    fixture.detectChanges();
    expect(cardSpy.payInvoice).not.toHaveBeenCalled();
    expect(text()).toContain('passa do que falta pagar');
    expect(text()).toContain('não pode ser no futuro');
  });

  it('mostra o erro da API ao pagar', () => {
    cardSpy.payInvoice.and.returnValue(throwError(() => new HttpErrorResponse({ status: 400, error: { status: 400, message: 'Esta fatura não tem valor a pagar.' } })));
    component.startPayment();
    component.pay();
    fixture.detectChanges();
    expect(text()).toContain('Esta fatura não tem valor a pagar.');
  });

  it('desfaz um pagamento e recarrega a fatura', () => {
    cardSpy.deletePayment.and.returnValue(of(undefined));
    component.removePayment({ id: 5, amount: 100, paymentDate: '2026-12-01' });
    expect(cardSpy.deletePayment).toHaveBeenCalledWith(7, 5);
    expect(cardSpy.getInvoice).toHaveBeenCalledTimes(2);
  });

  it('mostra a fatura no formato do Início, com atalhos e últimos lançamentos', () => {
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('nexo-invoice-tile')).not.toBeNull();
    expect(text()).toContain('Melhor dia de compra');
    expect(text()).toContain('Últimos lançamentos');
    expect(text()).toContain('Roxinho 1234');
    expect(text()).toContain('2/nov');
    const shortcuts = Array.from(el.querySelectorAll('.shortcut-label')).map(b => b.textContent!.trim());
    expect(shortcuts).toEqual(['Pagar fatura', 'Fatura anterior', 'Próxima fatura', 'Novo lançamento']);
  });

  it('o olho esconde os valores', () => {
    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('[aria-label="Esconder valores"]')!.click();
    fixture.detectChanges();
    expect(text()).not.toContain('R$ 300,00');
    expect(text()).not.toContain('R$ 200,00');
  });

  it('fatura grande mostra os 5 últimos e abre a lista toda ali mesmo, sem sair', () => {
    const purchases = Array.from({ length: 7 }, (_, i) => ({
      id: 100 + i, description: `Compra ${i + 1}`, amount: 10, referenceDate: '2026-11-05', categoryName: 'Alimentação'
    }));
    component.detail.set({ invoice: closed, purchases, payments: [] });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelectorAll('[aria-labelledby="purchasesTitle"] .item').length).toBe(5);
    const link = el.querySelector<HTMLButtonElement>('.all-link')!;
    expect(link.textContent).toContain('Ver todos os 7 lançamentos da fatura');
    link.click();
    fixture.detectChanges();
    expect(el.querySelectorAll('[aria-labelledby="purchasesTitle"] .item').length).toBe(7);
    expect(dialogRef.close).not.toHaveBeenCalled();
    expect(el.querySelector('.all-link')!.textContent).toContain('Mostrar só os últimos');
  });

  it('fatura pequena não mostra o link', () => {
    expect((fixture.nativeElement as HTMLElement).querySelector('.all-link')).toBeNull();
  });

  it('mostra o estorno com + e o selo, e só oferece estornar o que ainda dá', () => {
    component.detail.set({
      invoice: closed,
      purchases: [
        { id: 9, description: 'Mercado', amount: 200, referenceDate: '2026-11-02', categoryName: 'Alimentação', refundedAmount: 50 },
        { id: 10, description: 'Estorno: Mercado', amount: 50, referenceDate: '2026-11-05', categoryName: 'Alimentação', refundOfId: 9 }
      ],
      payments: []
    });
    fixture.detectChanges();
    expect(text()).toContain('+ R$ 50,00');
    expect(text()).toContain('Estorno parcial');
    expect(text()).toContain('Estorno');
    const ids = component.detail()!.purchases.map(p => component.actionsFor(p).map(a => a.id));
    expect(ids).toEqual([['edit', 'refund'], ['delete-refund']]);
  });

  it('"Novo lançamento" abre o formulário já no cartão e recarrega a fatura ao salvar', () => {
    dialogSpy.open.and.returnValue({ beforeClosed: () => of(undefined), afterClosed: () => of({ id: 50, refund: true }) } as never);
    const calls = cardSpy.getInvoices.calls.count();
    component.openNewTransaction();
    const data = dialogSpy.open.calls.mostRecent().args[1]!.data as { cardAccountId: number };
    expect(data.cardAccountId).toBe(7);
    expect(cardSpy.getInvoices.calls.count()).toBe(calls + 1);
  });

  it('deslizar mostra Editar na compra e no estorno avulso, mas não no estorno de uma compra (#158)', () => {
    const purchase = { id: 9, description: 'Mercado', amount: 200, referenceDate: '2026-11-02', refundedAmount: 200 };
    const linked = { id: 10, description: 'Estorno: Mercado', amount: 200, referenceDate: '2026-11-05', refundOfId: 9 };
    const standalone = { id: 12, description: 'Devolução do fone', amount: 30, referenceDate: '2026-11-06', refund: true };
    expect(component.actionsFor(purchase).map(a => a.id)).toEqual(['edit']);
    expect(component.actionsFor(linked).map(a => a.id)).toEqual(['delete-refund']);
    expect(component.actionsFor(standalone).map(a => a.id)).toEqual(['edit', 'delete-refund']);
  });

  it('as compras da fatura usam o deslizar, com dica só na primeira (#158)', () => {
    component.detail.set({
      invoice: closed,
      purchases: [
        { id: 9, description: 'Mercado', amount: 200, referenceDate: '2026-11-02' },
        { id: 11, description: 'Farmácia', amount: 40, referenceDate: '2026-11-03' }
      ],
      payments: []
    });
    fixture.detectChanges();
    const rows = (fixture.nativeElement as HTMLElement).querySelectorAll('nexo-swipe-row');
    expect(rows.length).toBe(2);
    const swipeLabels = Array.from(rows[0].querySelectorAll('.swipe-action')).map(b => b.textContent!.trim());
    expect(swipeLabels).toEqual(['editEditar', 'undoEstornar']);
    // No computador, sem ícones por cima do valor: a setinha indica que a compra abre o detalhe.
    expect(rows[0].querySelector('.inline-actions')).toBeNull();
    expect(rows[0].querySelector('.item-chevron')).not.toBeNull();
  });

  it('editar pela fatura abre o formulário com a compra e recarrega a fatura ao salvar (#158)', () => {
    dialogSpy.open.and.returnValue({ beforeClosed: () => of(undefined), afterClosed: () => of({ id: 9 }) } as never);
    const calls = cardSpy.getInvoices.calls.count();
    const purchase = { id: 9, description: 'Mercado', amount: 200, referenceDate: '2026-11-02', categoryName: 'Alimentação' };
    component.openEdit(purchase);
    const data = dialogSpy.open.calls.mostRecent().args[1]!.data as { transaction: { id: number }; cardAccountId?: number };
    expect(data.transaction.id).toBe(9);
    expect(data.cardAccountId).toBeUndefined();
    expect(cardSpy.getInvoices.calls.count()).toBe(calls + 1);
  });

  it('tocar na compra mostra o detalhe na mesma janela; a seta volta para a fatura (#158)', () => {
    component.detail.set({
      invoice: closed,
      purchases: [{ id: 9, description: 'Mercado', amount: 200, referenceDate: '2026-11-02', categoryName: 'Alimentação' }],
      payments: []
    });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    el.querySelector<HTMLButtonElement>('[aria-label="Ver detalhes de Mercado"]')!.click();
    fixture.detectChanges();
    expect(dialogSpy.open).not.toHaveBeenCalled();
    expect(el.querySelector('nexo-purchase-detail')).not.toBeNull();
    expect(el.querySelector('#invoicesTitle')!.textContent).toContain('Detalhes da compra');
    expect(el.querySelector('nexo-invoice-tile')).toBeNull();

    el.querySelector<HTMLButtonElement>('[aria-label="Voltar para a fatura"]')!.click();
    fixture.detectChanges();
    expect(el.querySelector('nexo-purchase-detail')).toBeNull();
    expect(dialogRef.close).not.toHaveBeenCalled();
  });

  it('ação no detalhe abre o formulário por cima do detalhe e, ao fechar, volta para a fatura (#158)', () => {
    const purchase = { id: 9, description: 'Mercado', amount: 200, referenceDate: '2026-11-02' };
    const closing = new Subject<void>();
    dialogSpy.open.and.returnValue({ beforeClosed: () => closing, afterClosed: () => of(undefined) } as never);
    component.openDetail(purchase);
    component.chooseFromDetail(purchase, 'refund');
    expect(component.viewing()).toEqual(purchase);
    closing.next();
    expect(component.viewing()).toBeNull();
    expect(dialogRef.removePanelClass).toHaveBeenCalledWith('nexo-covered');
  });

  it('o formulário toma o lugar da fatura e ela volta quando ele fecha (#158)', () => {
    dialogSpy.open.and.returnValue({ beforeClosed: () => of(undefined), afterClosed: () => of(undefined) } as never);
    component.openEdit({ id: 9, description: 'Mercado', amount: 200, referenceDate: '2026-11-02' });
    expect(dialogRef.addPanelClass).toHaveBeenCalledWith('nexo-covered');
    expect(dialogSpy.open.calls.mostRecent().args[1]!.backdropClass).toBe('nexo-backdrop-clear');
    expect(dialogRef.removePanelClass).toHaveBeenCalledWith('nexo-covered');
  });

  it('exclui um estorno pela fatura', () => {
    txSpy.cancel.and.returnValue(of(undefined));
    component.detail.set({
      invoice: closed,
      purchases: [{ id: 12, description: 'Devolução do fone', amount: 50, referenceDate: '2026-11-05', categoryName: 'Alimentação', refund: true }],
      payments: []
    });
    fixture.detectChanges();
    component.onPurchaseAction(component.detail()!.purchases[0], 'delete-refund');
    expect(txSpy.cancel).toHaveBeenCalledWith(12);
  });
});
