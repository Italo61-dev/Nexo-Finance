import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { CategoryService } from './category.service';
import { Category, Subcategory } from '../models/category.models';

describe('CategoryService', () => {
  let service: CategoryService;
  let httpTesting: HttpTestingController;

  const category: Category = {
    id: 11, userId: 1, name: 'Pets', type: 'EXPENSE', global: false, active: true,
    createdAt: '2026-12-01T10:00:00', updatedAt: '2026-12-01T10:00:00'
  };
  const subcategory: Subcategory = {
    id: 21, categoryId: 11, name: 'Ração', active: true,
    createdAt: '2026-12-01T10:00:00', updatedAt: '2026-12-01T10:00:00'
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [CategoryService, provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(CategoryService);
    httpTesting = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpTesting.verify());

  it('deve listar categorias sem filtro de tipo', () => {
    service.getCategories().subscribe(result => expect(result).toEqual([category]));
    const request = httpTesting.expectOne('/api/v1/categories');
    expect(request.request.method).toBe('GET');
    expect(request.request.params.has('type')).toBeFalse();
    request.flush([category]);
  });

  it('deve listar categorias filtrando por tipo', () => {
    service.getCategories({ type: 'INCOME' }).subscribe();
    const request = httpTesting.expectOne(req => req.url === '/api/v1/categories');
    expect(request.request.params.get('type')).toBe('INCOME');
    expect(request.request.params.has('archived')).toBeFalse();
    request.flush([]);
  });

  it('deve listar apenas as categorias arquivadas', () => {
    service.getCategories({ archived: true }).subscribe();
    const request = httpTesting.expectOne(req => req.url === '/api/v1/categories');
    expect(request.request.params.get('archived')).toBe('true');
    request.flush([]);
  });

  it('deve restaurar e excluir de vez uma categoria', () => {
    service.restoreCategory(11).subscribe(result => expect(result).toEqual(category));
    const restore = httpTesting.expectOne('/api/v1/categories/11/restore');
    expect(restore.request.method).toBe('PUT');
    restore.flush(category);

    service.deleteCategoryPermanently(11).subscribe();
    const remove = httpTesting.expectOne('/api/v1/categories/11/permanent');
    expect(remove.request.method).toBe('DELETE');
    remove.flush(null, { status: 204, statusText: 'No Content' });
  });

  it('deve listar, restaurar e excluir de vez subcategorias arquivadas', () => {
    service.getArchivedSubcategories().subscribe(result => expect(result).toEqual([subcategory]));
    httpTesting.expectOne('/api/v1/subcategories/archived').flush([subcategory]);

    service.restoreSubcategory(21).subscribe();
    const restore = httpTesting.expectOne('/api/v1/subcategories/21/restore');
    expect(restore.request.method).toBe('PUT');
    restore.flush(subcategory);

    service.deleteSubcategoryPermanently(21).subscribe();
    const remove = httpTesting.expectOne('/api/v1/subcategories/21/permanent');
    expect(remove.request.method).toBe('DELETE');
    remove.flush(null, { status: 204, statusText: 'No Content' });
  });

  it('deve buscar categoria por id', () => {
    service.getCategory(11).subscribe(result => expect(result).toEqual(category));
    httpTesting.expectOne('/api/v1/categories/11').flush(category);
  });

  it('deve criar, editar e arquivar categoria', () => {
    service.createCategory({ name: 'Pets', type: 'EXPENSE' }).subscribe();
    const create = httpTesting.expectOne('/api/v1/categories');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual({ name: 'Pets', type: 'EXPENSE' });
    create.flush(category);

    service.updateCategory(11, { name: 'Animais', type: 'EXPENSE' }).subscribe();
    const update = httpTesting.expectOne('/api/v1/categories/11');
    expect(update.request.method).toBe('PUT');
    expect(update.request.body).toEqual({ name: 'Animais', type: 'EXPENSE' });
    update.flush(category);

    service.archiveCategory(11).subscribe();
    const remove = httpTesting.expectOne('/api/v1/categories/11');
    expect(remove.request.method).toBe('DELETE');
    remove.flush(null, { status: 204, statusText: 'No Content' });
  });

  it('deve listar e criar subcategorias dentro da categoria', () => {
    service.getSubcategories(11).subscribe(result => expect(result).toEqual([subcategory]));
    httpTesting.expectOne('/api/v1/categories/11/subcategories').flush([subcategory]);

    service.createSubcategory(11, { name: 'Ração' }).subscribe();
    const create = httpTesting.expectOne('/api/v1/categories/11/subcategories');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual({ name: 'Ração' });
    create.flush(subcategory);
  });

  it('deve editar e arquivar subcategoria', () => {
    service.updateSubcategory(21, { name: 'Petiscos' }).subscribe();
    const update = httpTesting.expectOne('/api/v1/subcategories/21');
    expect(update.request.method).toBe('PUT');
    update.flush(subcategory);

    service.archiveSubcategory(21).subscribe();
    const remove = httpTesting.expectOne('/api/v1/subcategories/21');
    expect(remove.request.method).toBe('DELETE');
    remove.flush(null, { status: 204, statusText: 'No Content' });
  });
});
