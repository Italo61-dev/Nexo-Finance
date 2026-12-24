import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';
import { BalanceDialogComponent } from './balance-dialog.component';
import { AccountService } from '../../core/services/account.service';
import { FinancialAccount } from '../../core/models/account.models';

describe('BalanceDialogComponent', () => {
  let fixture: ComponentFixture<BalanceDialogComponent>;
  let component: BalanceDialogComponent;
  let dialogRefSpy: jasmine.SpyObj<MatDialogRef<BalanceDialogComponent>>;
  let serviceSpy: jasmine.SpyObj<AccountService>;
  const now = '2026-12-22T10:00:00';

  function setup(balance: number, pots: FinancialAccount['pots'] = []): void {
    const account: FinancialAccount = { id: 7, userId: 1, name: 'Itaú', institution: null, type: 'CHECKING', active: true, createdAt: now, updatedAt: now, balance, pots };
    dialogRefSpy = jasmine.createSpyObj('MatDialogRef', ['close']);
    serviceSpy = jasmine.createSpyObj<AccountService>('AccountService', ['adjustBalance']);
    serviceSpy.adjustBalance.and.returnValue(of({ ...account, balance: 900 }));
    TestBed.configureTestingModule({
      imports: [BalanceDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MAT_DIALOG_DATA, useValue: { account } },
        { provide: AccountService, useValue: serviceSpy }
      ]
    });
    fixture = TestBed.createComponent(BalanceDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  it('vem com o saldo atual e salva o valor digitado', () => {
    setup(1500);
    expect(component.amountText()).toBe('1.500,00');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('hoje no app');
    component.amountText.set('900,00');
    component.save();
    expect(serviceSpy.adjustBalance).toHaveBeenCalledWith(7, 900);
    expect(dialogRefSpy.close).toHaveBeenCalledWith(jasmine.objectContaining({ balance: 900 }));
  });

  it('saldo negativo: começa marcado e envia com sinal', () => {
    setup(-80);
    expect(component.negative()).toBeTrue();
    expect(component.amountText()).toBe('80,00');
    component.save();
    expect(serviceSpy.adjustBalance).toHaveBeenCalledWith(7, -80);
  });

  it('não salva sem valor', () => {
    setup(0);
    component.amountText.set('');
    component.save();
    expect(serviceSpy.adjustBalance).not.toHaveBeenCalled();
    expect(component.amountError()).toContain('Digite um valor');
  });

  it('com cofrinhos, pede só o disponível e envia o saldo inteiro (#177)', () => {
    setup(1000, [{ id: 1, name: 'Viagem', balance: 300 }]);
    expect(component.amountText()).toBe('700,00');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('fora os cofrinhos');
    component.amountText.set('650,00');
    component.save();
    expect(serviceSpy.adjustBalance).toHaveBeenCalledWith(7, 950);
  });
});
