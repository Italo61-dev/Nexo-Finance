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

  function errorText(): string {
    return (fixture.nativeElement.querySelector('.field-error') as HTMLElement).textContent?.trim() ?? '';
  }

  it('mostra os 6 tipos de conta, com conta corrente marcada por padrão', () => {
    setup();
    const options = fixture.nativeElement.querySelectorAll('.type-option') as NodeListOf<HTMLElement>;
    expect(options.length).toBe(6);
    expect(component.form.controls.type.value).toBe('CHECKING');
  });

  it('não envia nome vazio', () => {
    setup();
    component.form.controls.name.setValue('  ');
    component.onSubmit();
    fixture.detectChanges();
    expect(saveSpy).not.toHaveBeenCalled();
    expect(errorText()).toBe('O nome é obrigatório.');
  });

  it('envia sem espaços nas pontas e manda instituição vazia como null', () => {
    setup();
    component.form.setValue({ name: ' Carteira ', institution: '   ', type: 'WALLET' });
    component.onSubmit();
    expect(saveSpy).toHaveBeenCalledWith({ name: 'Carteira', institution: null, type: 'WALLET' });
    expect(dialogRefSpy.close).toHaveBeenCalledWith({ id: 1, name: 'Nubank' });
  });

  it('preenche os campos ao editar', () => {
    setup({ mode: 'edit', initial: { name: 'Nubank', institution: 'Nu', type: 'CREDIT_CARD' } });
    expect(component.form.getRawValue()).toEqual({ name: 'Nubank', institution: 'Nu', type: 'CREDIT_CARD' });
    expect(fixture.nativeElement.textContent).toContain('Editar conta');
  });

  it('mostra a mensagem da API quando o nome já existe e mantém o formulário aberto', () => {
    setup();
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
    saveSpy.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    component.form.controls.name.setValue('Nubank');
    component.onSubmit();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(DIALOG_UNAUTHORIZED);
  });
});
