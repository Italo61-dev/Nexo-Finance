import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter, Router } from '@angular/router';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Subject, of, throwError } from 'rxjs';
import { CategoriesComponent } from './categories.component';
import { CdkDragDrop } from '@angular/cdk/drag-drop';
import { CategoryService } from '../../core/services/category.service';
import { AuthService } from '../../core/services/auth.service';
import { Category, Subcategory } from '../../core/models/category.models';
import { CategoryFormDialogData, DIALOG_UNAUTHORIZED } from './category-form-dialog.component';

describe('CategoriesComponent', () => {
  let fixture: ComponentFixture<CategoriesComponent>;
  let component: CategoriesComponent;
  let categoryServiceSpy: jasmine.SpyObj<CategoryService>;
  let authServiceSpy: jasmine.SpyObj<AuthService>;
  let dialogSpy: jasmine.SpyObj<MatDialog>;
  let snackBarSpy: jasmine.SpyObj<MatSnackBar>;
  let snackAction: Subject<void>;
  let router: Router;

  const now = '2026-12-01T10:00:00';
  const moradia: Category = { id: 1, userId: null, name: 'Moradia', type: 'EXPENSE', global: true, active: true, createdAt: now, updatedAt: now };
  const pets: Category = { id: 11, userId: 5, name: 'Pets', type: 'EXPENSE', global: false, active: true, createdAt: now, updatedAt: now };
  const freelance: Category = { id: 12, userId: 5, name: 'Freelance', type: 'INCOME', global: false, active: true, createdAt: now, updatedAt: now };
  const transporte: Category = { id: 2, userId: null, name: 'Transporte', type: 'EXPENSE', global: true, active: true, createdAt: now, updatedAt: now };
  const academia: Category = { id: 13, userId: 5, name: 'Academia', type: 'EXPENSE', global: false, active: false, createdAt: now, updatedAt: now };
  const racao: Subcategory = { id: 21, categoryId: 11, name: 'Ração', active: true, createdAt: now, updatedAt: now };
  const tosa: Subcategory = { id: 22, categoryId: 11, name: 'Banho e tosa', active: false, createdAt: now, updatedAt: now };

  function dialogReturning(result: unknown): void {
    dialogSpy.open.and.returnValue({ afterClosed: () => of(result) } as never);
  }

  beforeEach(async () => {
    categoryServiceSpy = jasmine.createSpyObj<CategoryService>('CategoryService', [
      'getCategories', 'getSubcategories', 'getArchivedSubcategories', 'getSuggestions', 'useSuggestion',
      'createCategory', 'updateCategory', 'archiveCategory', 'restoreCategory', 'deleteCategoryPermanently',
      'createSubcategory', 'updateSubcategory', 'archiveSubcategory', 'restoreSubcategory', 'deleteSubcategoryPermanently',
      'reorderCategories', 'reorderSubcategories'
    ]);
    authServiceSpy = jasmine.createSpyObj<AuthService>('AuthService', ['logout']);
    dialogSpy = jasmine.createSpyObj<MatDialog>('MatDialog', ['open']);
    snackBarSpy = jasmine.createSpyObj<MatSnackBar>('MatSnackBar', ['open']);
    snackAction = new Subject<void>();
    snackBarSpy.open.and.returnValue({ onAction: () => snackAction.asObservable() } as never);

    categoryServiceSpy.getCategories.and.callFake(options => of(options?.archived ? [academia] : [pets, freelance]));
    categoryServiceSpy.getSuggestions.and.returnValue(of([moradia, transporte]));
    categoryServiceSpy.getSubcategories.and.callFake((id: number) => of(id === 11 ? [racao] : []));
    categoryServiceSpy.getArchivedSubcategories.and.returnValue(of([tosa]));

    await TestBed.configureTestingModule({
      imports: [CategoriesComponent],
      providers: [
        provideRouter([]),
        provideNoopAnimations(),
        { provide: CategoryService, useValue: categoryServiceSpy },
        { provide: AuthService, useValue: authServiceSpy }
      ]
    })
      .overrideProvider(MatDialog, { useValue: dialogSpy })
      .overrideProvider(MatSnackBar, { useValue: snackBarSpy })
      .compileComponents();

    router = TestBed.inject(Router);
    spyOn(router, 'navigate').and.resolveTo(true);
    fixture = TestBed.createComponent(CategoriesComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  it('carrega ativas e arquivadas da API, buscando subcategorias só das categorias particulares', () => {
    expect(component.customList().map(c => c.name)).toEqual(['Freelance', 'Pets']);
    expect(component.suggestionList().map(c => c.name)).toEqual(['Moradia', 'Transporte']);
    expect(component.archivedCategories().map(c => c.name)).toEqual(['Academia']);
    expect(component.archivedSubcategories().map(s => s.name)).toEqual(['Banho e tosa']);
    expect(categoryServiceSpy.getSubcategories).not.toHaveBeenCalledWith(1);
    expect(component.archivedCount()).toBe(2);
  });

  describe('ordem arrastando (#160)', () => {
    const drop = (previousIndex: number, currentIndex: number) => ({ previousIndex, currentIndex }) as CdkDragDrop<unknown>;

    it('segue a ordem salva; as sem ordem vão para o fim, por nome', () => {
      component.categories.set([]);
      (component as unknown as { applyActive: (d: unknown) => void }).applyActive({
        categories: [{ ...freelance }, { ...pets, sortPosition: 0 }], subcategories: {}
      });
      expect(component.customList().map(c => c.name)).toEqual(['Pets', 'Freelance']);
    });

    it('soltar em outra posição mostra na hora e salva', () => {
      categoryServiceSpy.reorderCategories.and.returnValue(of(void 0));
      component.onCategoryDrop(drop(0, 1));
      expect(component.customList().map(c => c.name)).toEqual(['Pets', 'Freelance']);
      expect(categoryServiceSpy.reorderCategories).toHaveBeenCalledWith([11, 12]);
    });

    it('se o servidor recusar, volta para a ordem de antes e avisa', () => {
      categoryServiceSpy.reorderCategories.and.returnValue(throwError(() => new HttpErrorResponse({ status: 400 })));
      component.onCategoryDrop(drop(0, 1));
      expect(component.customList().map(c => c.name)).toEqual(['Freelance', 'Pets']);
      expect(snackBarSpy.open).toHaveBeenCalled();
    });

    it('subcategorias mudam de ordem dentro da categoria', () => {
      const extra: Subcategory = { ...racao, id: 23, name: 'Veterinário' };
      component.subcategories.set({ 11: [racao, extra] });
      categoryServiceSpy.reorderSubcategories.and.returnValue(of(void 0));
      component.onSubcategoryDrop(pets, drop(0, 1));
      expect(component.subcategoriesOf(pets).map(s => s.name)).toEqual(['Veterinário', 'Ração']);
      expect(categoryServiceSpy.reorderSubcategories).toHaveBeenCalledWith(11, [23, 21]);
    });

    it('com busca ou filtro não reordena', () => {
      expect(component.canReorder()).toBeTrue();
      component.typeFilter.set('INCOME');
      expect(component.canReorder()).toBeFalse();
    });
  });

  it('com categorias próprias, cada sugestão tem o botão Usar e vira categoria sua', () => {
    const ownMoradia: Category = { ...moradia, id: 40, userId: 5, global: false };
    categoryServiceSpy.useSuggestion.and.returnValue(of(ownMoradia));
    const el = fixture.nativeElement as HTMLElement;
    expect(component.isFirstUse()).toBeFalse();
    el.querySelector<HTMLButtonElement>('[aria-label="Usar a categoria Moradia"]')!.click();
    fixture.detectChanges();

    expect(categoryServiceSpy.useSuggestion).toHaveBeenCalledWith(1);
    expect(component.customList().map(c => c.name)).toEqual(['Freelance', 'Moradia', 'Pets']);
    expect(component.suggestionList().map(c => c.name)).toEqual(['Transporte']);
    expect(component.expandedId()).toBe(40);
    expect(text()).toContain('Adicionar subcategoria');
  });

  it('no primeiro acesso, as sugestões vêm marcadas e dá para desmarcar antes de usar', () => {
    categoryServiceSpy.getCategories.and.returnValue(of([]));
    categoryServiceSpy.useSuggestion.and.callFake(id => of({ ...(id === 1 ? moradia : transporte), id: id + 100, userId: 5, global: false }));
    component.loadAll();
    fixture.detectChanges();
    expect(component.isFirstUse()).toBeTrue();
    expect(text()).toContain('Escolha suas categorias');
    expect(component.selectedCount()).toBe(2);

    component.toggleSuggestion(transporte);
    fixture.detectChanges();
    expect(text()).toContain('Usar 1 categoria');
    component.useSelectedSuggestions();

    expect(categoryServiceSpy.useSuggestion).toHaveBeenCalledOnceWith(1);
    expect(component.customList().map(c => c.name)).toEqual(['Moradia']);
    expect(component.suggestionList().map(c => c.name)).toEqual(['Transporte']);
  });

  it('criar uma categoria recarrega as sugestões (a de mesmo nome some)', () => {
    const ownTransporte: Category = { ...transporte, id: 50, userId: 5, global: false };
    dialogReturning(ownTransporte);
    categoryServiceSpy.getSuggestions.and.returnValue(of([moradia]));
    component.openCreateCategory();
    expect(component.suggestionList().map(c => c.name)).toEqual(['Moradia']);
  });

  it('expande a categoria para mostrar as subcategorias e o botão de adicionar', () => {
    component.toggleExpanded(pets);
    fixture.detectChanges();
    expect(text()).toContain('Ração');
    expect(text()).toContain('Adicionar subcategoria');

    component.toggleExpanded(pets);
    fixture.detectChanges();
    expect(text()).not.toContain('Adicionar subcategoria');
  });

  it('busca sem diferenciar acentos, inclusive pelo nome da subcategoria, e filtra por tipo', () => {
    component.search.set('racao');
    expect(component.customList().map(c => c.name)).toEqual(['Pets']);

    component.search.set('');
    component.typeFilter.set('INCOME');
    expect(component.customList().map(c => c.name)).toEqual(['Freelance']);
    expect(component.suggestionList()).toEqual([]);
  });

  it('mostra a aba de arquivadas com categorias e subcategorias (com o nome da categoria pai)', () => {
    component.setView('ARCHIVED');
    fixture.detectChanges();

    expect(text()).toContain('Academia');
    expect(text()).toContain('Banho e tosa');
    expect(text()).toContain('em Pets');
  });

  it('mostra estado vazio quando não há nada arquivado', () => {
    component.archivedCategories.set([]);
    component.archivedSubcategories.set([]);
    component.setView('ARCHIVED');
    fixture.detectChanges();

    expect(text()).toContain('Nada arquivado');
  });

  it('mostra convite para criar a primeira categoria quando o usuário não tem nenhuma', () => {
    categoryServiceSpy.getCategories.and.callFake(() => of([]));
    categoryServiceSpy.getSuggestions.and.returnValue(of([]));
    component.loadAll();
    fixture.detectChanges();

    expect(text()).toContain('Crie sua primeira categoria');
  });

  it('mostra erro de carregamento com opção de tentar novamente', () => {
    categoryServiceSpy.getCategories.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    component.loadAll();
    fixture.detectChanges();

    expect(component.loadError()).toBe('Não foi possível carregar as categorias.');
    expect(text()).toContain('Tentar novamente');
  });

  it('redireciona para o login quando a sessão expira', () => {
    categoryServiceSpy.getCategories.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    component.loadAll();

    expect(authServiceSpy.logout).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
  });

  it('cria categoria pelo formulário e a deixa aberta na lista', () => {
    const created: Category = { ...pets, id: 14, name: 'Assinaturas' };
    dialogReturning(created);
    component.openCreateCategory();

    const data = dialogSpy.open.calls.mostRecent().args[1]!.data as CategoryFormDialogData;
    categoryServiceSpy.createCategory.and.returnValue(of(created));
    data.save({ name: 'Assinaturas', type: 'EXPENSE' }).subscribe();

    expect(categoryServiceSpy.createCategory).toHaveBeenCalledWith({ name: 'Assinaturas', type: 'EXPENSE' });
    expect(component.customList().some(c => c.id === 14)).toBeTrue();
    expect(component.expandedId()).toBe(14);
  });

  it('arquiva pelo deslizar, move para Arquivadas e permite desfazer', () => {
    categoryServiceSpy.archiveCategory.and.returnValue(of(void 0));
    categoryServiceSpy.restoreCategory.and.returnValue(of(freelance));

    component.onCategoryAction(freelance, 'archive');

    expect(categoryServiceSpy.archiveCategory).toHaveBeenCalledWith(12);
    expect(component.customList().some(c => c.id === 12)).toBeFalse();
    expect(component.archivedCategories().some(c => c.id === 12)).toBeTrue();
    expect(snackBarSpy.open.calls.mostRecent().args[1]).toBe('Desfazer');

    snackAction.next();
    expect(categoryServiceSpy.restoreCategory).toHaveBeenCalledWith(12);
    expect(component.customList().some(c => c.id === 12)).toBeTrue();
    expect(component.archivedCategories().some(c => c.id === 12)).toBeFalse();
  });

  it('restaura categoria arquivada trazendo as subcategorias dela de volta', () => {
    const restored = { ...academia, active: true };
    categoryServiceSpy.restoreCategory.and.returnValue(of(restored));
    categoryServiceSpy.getSubcategories.and.returnValue(of([{ ...racao, id: 30, categoryId: 13, name: 'Musculação' }]));

    component.onCategoryAction(academia, 'restore');

    expect(component.archivedCategories()).toEqual([]);
    expect(component.subcategoriesOf(restored).map(s => s.name)).toEqual(['Musculação']);
  });

  it('exclui de vez após confirmação', () => {
    dialogReturning(true);
    categoryServiceSpy.deleteCategoryPermanently.and.returnValue(of(void 0));

    component.onCategoryAction(pets, 'delete');

    const confirm = dialogSpy.open.calls.mostRecent().args[1]!.data as { message: string; confirmText: string };
    expect(confirm.confirmText).toBe('Excluir');
    expect(confirm.message).toContain('nunca foi usado');
    expect(categoryServiceSpy.deleteCategoryPermanently).toHaveBeenCalledWith(11);
    expect(component.customList().some(c => c.id === 11)).toBeFalse();
    expect(component.archivedSubcategories().some(s => s.categoryId === 11)).toBeFalse();
  });

  it('não exclui quando a confirmação é cancelada', () => {
    dialogReturning(false);
    component.onCategoryAction(pets, 'delete');
    expect(categoryServiceSpy.deleteCategoryPermanently).not.toHaveBeenCalled();
  });

  it('quando a categoria já foi usada (409), explica e oferece arquivar', () => {
    dialogReturning(true);
    categoryServiceSpy.deleteCategoryPermanently.and.returnValue(throwError(() => new HttpErrorResponse({
      status: 409,
      error: { status: 409, message: 'Esta categoria já foi usada em lançamentos ou tetos e não pode ser excluída. Arquive-a para preservar o histórico.' }
    })));
    categoryServiceSpy.archiveCategory.and.returnValue(of(void 0));

    component.onCategoryAction(pets, 'delete');

    const [message, action] = snackBarSpy.open.calls.mostRecent().args;
    expect(message).toContain('já foi usada');
    expect(action).toBe('Arquivar');
    expect(component.customList().some(c => c.id === 11)).toBeTrue();

    snackAction.next();
    expect(categoryServiceSpy.archiveCategory).toHaveBeenCalledWith(11);
  });

  it('arquiva, restaura e exclui subcategorias', () => {
    categoryServiceSpy.archiveSubcategory.and.returnValue(of(void 0));
    component.onSubcategoryAction(pets, racao, 'archive');
    expect(component.subcategoriesOf(pets)).toEqual([]);
    expect(component.archivedSubcategories().map(s => s.name)).toEqual(['Banho e tosa', 'Ração']);

    categoryServiceSpy.restoreSubcategory.and.returnValue(of({ ...tosa, active: true }));
    component.onSubcategoryAction(undefined, tosa, 'restore');
    expect(component.subcategoriesOf(pets).map(s => s.name)).toEqual(['Banho e tosa']);

    dialogReturning(true);
    categoryServiceSpy.deleteSubcategoryPermanently.and.returnValue(of(void 0));
    component.onSubcategoryAction(undefined, { ...racao, active: false }, 'delete');
    expect(categoryServiceSpy.deleteSubcategoryPermanently).toHaveBeenCalledWith(21);
    expect(component.archivedSubcategories()).toEqual([]);
  });

  it('cria e edita subcategoria pelo formulário', () => {
    const created: Subcategory = { ...racao, id: 23, name: 'Veterinário' };
    dialogReturning(created);
    component.openCreateSubcategory(pets);
    expect(component.subcategoriesOf(pets).map(s => s.name)).toEqual(['Ração', 'Veterinário']);

    dialogReturning({ ...racao, name: 'Ração e petiscos' });
    component.onSubcategoryAction(pets, racao, 'edit');
    expect(component.subcategoriesOf(pets).map(s => s.name)).toEqual(['Ração e petiscos', 'Veterinário']);
  });

  it('redireciona para o login quando o formulário informa sessão expirada', () => {
    dialogReturning(DIALOG_UNAUTHORIZED);
    component.openCreateCategory();

    expect(authServiceSpy.logout).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
  });

  it('sem categorias próprias, o botão de criar fica na caixa vazia e sai do topo', () => {
    component.categories.set([]);
    component.suggestions.set([]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(component.showsFirstCategoryInvite()).toBeTrue();
    expect(el.querySelector('.top .new-btn')).toBeNull();
    expect(el.querySelector('.empty-card .invite-btn')).not.toBeNull();
  });
});
