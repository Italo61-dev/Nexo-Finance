import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';
import { RecurringDialogComponent } from './recurring-dialog.component';
import { RecurringTransactionService } from '../../core/services/recurring-transaction.service';
import { RecurringTransaction } from '../../core/models/recurring-transaction.models';

describe('RecurringDialogComponent', () => {
  let fixture: ComponentFixture<RecurringDialogComponent>;
  let component: RecurringDialogComponent;
  let dialogRefSpy: jasmine.SpyObj<MatDialogRef<RecurringDialogComponent>>;
  let serviceSpy: jasmine.SpyObj<RecurringTransactionService>;
  let dialogSpy: jasmine.SpyObj<MatDialog>;

  const rent: RecurringTransaction = {
    id: 5, type: 'EXPENSE', description: 'Aluguel', amount: 1500, categoryId: 1, categoryName: 'Casa',
    subcategoryId: null, subcategoryName: null, financialAccountId: null, financialAccountName: null,
    paymentMethod: null, dayOfMonth: 5, startMonth: '2026-12', endMonth: '2027-03', nextDate: '2027-01-05'
  };

  function setup(items: RecurringTransaction[]): void {
    dialogRefSpy = jasmine.createSpyObj('MatDialogRef', ['close']);
    serviceSpy = jasmine.createSpyObj<RecurringTransactionService>('RecurringTransactionService', ['list', 'end']);
    serviceSpy.list.and.returnValue(of(items));
    serviceSpy.end.and.returnValue(of(void 0));
    dialogSpy = jasmine.createSpyObj<MatDialog>('MatDialog', ['open']);
    TestBed.configureTestingModule({
      imports: [RecurringDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MAT_DIALOG_DATA, useValue: { categories: [], accounts: [] } },
        { provide: RecurringTransactionService, useValue: serviceSpy },
        { provide: MatDialog, useValue: dialogSpy }
      ]
    });
    fixture = TestBed.createComponent(RecurringDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  it('sem repetições, explica como criar uma', () => {
    setup([]);
    expect(text()).toContain('Nenhuma repetição');
    expect(text()).toContain('Repetir todo mês');
  });

  it('mostra o dia, a próxima data e o fim', () => {
    setup([rent]);
    expect(text()).toContain('Aluguel');
    expect(component.schedule(rent)).toContain('Todo dia 5');
    expect(component.schedule(rent)).toContain('até março de 2027');
    expect(component.schedule({ ...rent, countsForPreviousMonth: true })).toContain('conta no teto do mês anterior');
  });

  it('encerrar pede confirmação, tira da lista e avisa a tela ao fechar', () => {
    setup([rent]);
    component.confirming.set(5);
    fixture.detectChanges();
    expect(text()).toContain('Os próximos lançamentos ainda a pagar serão excluídos');
    component.end(rent);
    fixture.detectChanges();
    expect(serviceSpy.end).toHaveBeenCalledWith(5);
    expect(component.items().length).toBe(0);
    component.close();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(true);
  });

  it('fecha sem mudanças com false', () => {
    setup([rent]);
    component.close();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(false);
  });
});
