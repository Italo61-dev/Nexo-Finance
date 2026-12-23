import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of, throwError } from 'rxjs';
import { AccountFormDialogComponent, AccountFormDialogData } from './account-form-dialog.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';

describe('AccountFormDialogComponent', () => {
  let fixture: ComponentFixture<AccountFormDialogComponent>;
  let component: AccountFormDialogComponent;
  let dialogRefSpy: jasmine.SpyObj<MatDialogRef<AccountFormDialogComponent>>;
  let saveSpy: jasmine.Spy;

  function setup(data: Partial<AccountFormDialogData> = {}): void {
    dialogRefSpy = jasmine.createSpyObj('MatDialogRef', ['close']);
    saveSpy = jasmine.createSpy('save').and.returnValue(of({ id: 1, name: 'Nubank' }));
    TestBed.configureTestingModule({
      imports: [AccountFormDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MAT_DIALOG_DATA, useValue: { mode: 'create', save: saveSpy, ...data } }
      ]
    });
    fixture = TestBed.createComponent(AccountFormDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  function el(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  function errorText(): string {
    return (el().querySelector('.field-error') as HTMLElement).textContent?.trim() ?? '';
  }

  function tapType(label: string): void {
    const row = [...el().querySelectorAll<HTMLButtonElement>('.type-row')].find(b => b.textContent?.includes(label));
    row!.click();
    fixture.detectChanges();
  }

  it('ao criar, começa pela escolha do tipo, sem campos de texto', () => {
    setup();
    expect(el().textContent).toContain('O que você quer adicionar?');
    expect(el().querySelectorAll('.type-row').length).toBe(6);
    expect(el().querySelector('#accountNameInput')).toBeNull();
    expect(el().textContent).toContain('Limite, fatura e datas de fechamento');
  });

  it('depois de escolher o tipo, mostra os dados com o tipo escolhido e permite trocar', () => {
    setup();
    tapType('Poupança');
    expect(el().querySelector('#accountNameInput')).not.toBeNull();
    expect(el().textContent).toContain('Adicionar poupança');
    expect(el().querySelector('.type-summary')?.textContent).toContain('Poupança');

    (el().querySelector('.type-summary') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el().textContent).toContain('O que você quer adicionar?');
  });

  it('não envia nome vazio', () => {
    setup();
    tapType('Conta corrente');
    component.form.controls.name.setValue('  ');
    component.onSubmit();
    fixture.detectChanges();
    expect(saveSpy).not.toHaveBeenCalled();
    expect(errorText()).toBe('O nome é obrigatório.');
  });

  it('envia sem espaços nas pontas, com o tipo escolhido e instituição vazia como null', () => {
    setup();
    tapType('Dinheiro em espécie');
    component.form.setValue({ name: ' Carteira ', institution: '   ', currentBalance: '' });
    component.onSubmit();
    expect(saveSpy).toHaveBeenCalledWith({ name: 'Carteira', institution: null, type: 'WALLET', currentBalance: null });
    expect(dialogRefSpy.close).toHaveBeenCalledWith({ id: 1, name: 'Nubank' });
  });

  it('ao criar, envia o saldo de hoje digitado, inclusive negativo (#126)', () => {
    setup();
    tapType('Conta corrente');
    component.form.setValue({ name: 'Itaú', institution: '', currentBalance: '-1.250,40' });
    component.onSubmit();
    expect(saveSpy).toHaveBeenCalledWith(jasmine.objectContaining({ type: 'CHECKING', currentBalance: -1250.4 }));
  });

  it('não envia saldo que não é número (#126)', () => {
    setup();
    tapType('Conta corrente');
    component.form.setValue({ name: 'Itaú', institution: '', currentBalance: 'abc' });
    component.onSubmit();
    expect(saveSpy).not.toHaveBeenCalled();
    expect(component.balanceError()).toContain('Digite um valor');
  });

  it('escolher "Cartão de crédito" segue direto para o cadastro do cartão', () => {
    setup();
    tapType('Cartão de crédito');
    expect(saveSpy).not.toHaveBeenCalled();
    expect(dialogRefSpy.close).toHaveBeenCalledWith({ openCardWizard: true, name: '' });
  });

  it('ao editar, abre direto nos dados; trocar o tipo não oferece cartão de crédito', () => {
    setup({ mode: 'edit', initial: { name: 'Reserva', institution: 'Nu', type: 'SAVINGS' } });
    expect(component.form.getRawValue()).toEqual({ name: 'Reserva', institution: 'Nu', currentBalance: '' });
    expect(el().textContent).toContain('Editar poupança');
    expect(el().querySelector('[aria-label="Voltar para a escolha do tipo"]')).toBeNull();

    (el().querySelector('.type-summary') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el().querySelectorAll('.type-row').length).toBe(5);
    expect(el().textContent).not.toContain('Cartão de crédito');
    tapType('Investimento');
    component.onSubmit();
    expect(saveSpy).toHaveBeenCalledWith({ name: 'Reserva', institution: 'Nu', type: 'INVESTMENT' });
  });

  it('mostra a mensagem da API quando o nome já existe e mantém o formulário aberto', () => {
    setup();
    tapType('Conta corrente');
    saveSpy.and.returnValue(throwError(() => new HttpErrorResponse({
      status: 409,
      error: { status: 409, message: "Já existe uma conta chamada 'Nubank' (inclusive entre as arquivadas)" }
    })));
    component.form.controls.name.setValue('Nubank');
    component.onSubmit();
    fixture.detectChanges();
    expect(errorText()).toContain('Já existe uma conta');
    expect(dialogRefSpy.close).not.toHaveBeenCalled();
  });

  it('fecha avisando sessão expirada', () => {
    setup();
    tapType('Conta corrente');
    saveSpy.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    component.form.controls.name.setValue('Nubank');
    component.onSubmit();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(DIALOG_UNAUTHORIZED);
  });
});
