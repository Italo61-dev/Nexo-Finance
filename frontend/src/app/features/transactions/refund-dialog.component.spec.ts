import { TestBed, ComponentFixture } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { RefundDialogComponent } from './refund-dialog.component';
import { TransactionService } from '../../core/services/transaction.service';
import { Transaction } from '../../core/models/transaction.models';
import { isoDate } from '../../core/utils/date-format.util';

describe('RefundDialogComponent', () => {
  let fixture: ComponentFixture<RefundDialogComponent>;
  let component: RefundDialogComponent;
  let txSpy: jasmine.SpyObj<TransactionService>;
  let dialogRef: jasmine.SpyObj<MatDialogRef<RefundDialogComponent>>;
  const purchase = {
    id: 20, type: 'EXPENSE', description: 'Posto', amount: 10, refundedAmount: 3, referenceDate: '2026-06-10',
    planningMonth: '2026-06', categoryId: 1, financialAccountId: 9, status: 'PAID'
  } as Transaction;

  beforeEach(() => {
    txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['refund']);
    dialogRef = jasmine.createSpyObj('MatDialogRef', ['close']);
    TestBed.configureTestingModule({
      imports: [RefundDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MAT_DIALOG_DATA, useValue: { purchase } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: TransactionService, useValue: txSpy }
      ]
    });
    fixture = TestBed.createComponent(RefundDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  it('começa com o que ainda dá para estornar e a data de hoje', () => {
    expect(component.amountText()).toBe('7,00');
    expect(component.date()).toBe(isoDate(0));
    expect(text()).toContain('Tudo · R$ 7,00');
  });

  it('não deixa estornar mais que o disponível nem com data inválida', () => {
    component.amountText.set('8,00');
    component.date.set('2026-06-09');
    component.save();
    fixture.detectChanges();
    expect(txSpy.refund).not.toHaveBeenCalled();
    expect(text()).toContain('Ainda dá para estornar R$ 7,00');
    expect(text()).toContain('antes da data da compra');
  });

  it('salva e fecha com o estorno', () => {
    const saved = { ...purchase, id: 21, amount: 5, refundOfId: 20 } as Transaction;
    txSpy.refund.and.returnValue(of(saved));
    component.amountText.set('5,00');
    component.save();
    expect(txSpy.refund).toHaveBeenCalledWith(20, { amount: 5, refundDate: isoDate(0) });
    expect(dialogRef.close).toHaveBeenCalledWith(saved);
  });

  it('mostra o erro da API', () => {
    txSpy.refund.and.returnValue(throwError(() => new HttpErrorResponse({ status: 400, error: { status: 400, message: 'Esta compra já foi estornada por inteiro.' } })));
    component.save();
    fixture.detectChanges();
    expect(text()).toContain('Esta compra já foi estornada por inteiro.');
  });
});
