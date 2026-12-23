import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of, throwError } from 'rxjs';
import {
  CategoryFormDialogComponent,
  CategoryFormDialogData,
  DIALOG_UNAUTHORIZED
} from './category-form-dialog.component';

describe('CategoryFormDialogComponent', () => {
  let fixture: ComponentFixture<CategoryFormDialogComponent>;
  let component: CategoryFormDialogComponent;
  let dialogRefSpy: jasmine.SpyObj<MatDialogRef<CategoryFormDialogComponent>>;
  let saveSpy: jasmine.Spy;

  function setup(data: Partial<CategoryFormDialogData> = {}): void {
    dialogRefSpy = jasmine.createSpyObj('MatDialogRef', ['close']);
    saveSpy = jasmine.createSpy('save').and.returnValue(of({ id: 1, name: 'Pets' }));

    TestBed.configureTestingModule({
      imports: [CategoryFormDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MAT_DIALOG_DATA, useValue: { kind: 'category', mode: 'create', save: saveSpy, ...data } }
      ]
    });
    fixture = TestBed.createComponent(CategoryFormDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  function errorText(): string {
    return (fixture.nativeElement.querySelector('.field-error') as HTMLElement).textContent?.trim() ?? '';
  }

  it('não envia nome vazio e mostra erro de obrigatório', () => {
    setup();
    component.form.controls.name.setValue('   ');
    component.onSubmit();
    fixture.detectChanges();

    expect(saveSpy).not.toHaveBeenCalled();
    expect(errorText()).toBe('O nome é obrigatório.');
  });

  it('envia nome sem espaços nas pontas e o tipo escolhido, e fecha com o resultado', () => {
    setup();
    component.form.setValue({ name: '  Freelance ', type: 'INCOME' });
    component.onSubmit();

    expect(saveSpy).toHaveBeenCalledWith({ name: 'Freelance', type: 'INCOME' });
    expect(dialogRefSpy.close).toHaveBeenCalledWith({ id: 1, name: 'Pets' });
  });

  it('limita o campo a 100 caracteres', () => {
    setup();
    const input = fixture.nativeElement.querySelector('#categoryNameInput') as HTMLInputElement;
    expect(input.getAttribute('maxlength')).toBe('100');
  });

  it('mantém o diálogo aberto e mostra a mensagem de conflito (409) no campo', () => {
    setup();
    saveSpy.and.returnValue(throwError(() => new HttpErrorResponse({
      status: 409,
      error: { status: 409, message: 'Já existe uma categoria de despesa chamada \'Pets\' (inclusive entre as arquivadas)' }
    })));
    component.form.controls.name.setValue('Pets');
    component.onSubmit();
    fixture.detectChanges();

    expect(dialogRefSpy.close).not.toHaveBeenCalled();
    expect(errorText()).toContain('Já existe uma categoria');
    expect(component.saving()).toBeFalse();
  });

  it('fecha sinalizando sessão expirada em 401', () => {
    setup();
    saveSpy.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    component.form.controls.name.setValue('Pets');
    component.onSubmit();

    expect(dialogRefSpy.close).toHaveBeenCalledWith(DIALOG_UNAUTHORIZED);
  });

  it('em edição de subcategoria mostra a categoria pai e não mostra o seletor de tipo', () => {
    setup({ kind: 'subcategory', mode: 'edit', initialName: 'Ração', parentName: 'Pets' });

    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('.dialog-title')?.textContent).toContain('Editar subcategoria');
    expect(element.querySelector('.parent-label')?.textContent).toContain('Pets');
    expect(element.querySelector('.type-selector')).toBeNull();
    expect(component.form.controls.name.value).toBe('Ração');
  });
});
