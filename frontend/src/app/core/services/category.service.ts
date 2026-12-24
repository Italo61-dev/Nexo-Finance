import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  Category,
  CategoryRequest,
  CategoryType,
  Subcategory,
  SubcategoryRequest
} from '../models/category.models';

@Injectable({
  providedIn: 'root'
})
export class CategoryService {
  private readonly http = inject(HttpClient);
  private readonly categoriesUrl = '/api/v1/categories';
  private readonly subcategoriesUrl = '/api/v1/subcategories';

  /**
   * Lista as categorias próprias ativas (as do sistema ficam em `getSuggestions`),
   * ou as arquivadas quando `archived` é verdadeiro.
   */
  getCategories(options: { type?: CategoryType; archived?: boolean } = {}): Observable<Category[]> {
    let params = new HttpParams();
    if (options.type) params = params.set('type', options.type);
    if (options.archived) params = params.set('archived', 'true');
    return this.http.get<Category[]>(this.categoriesUrl, { params });
  }

  /** Categorias do sistema que a pessoa ainda não usa. */
  getSuggestions(type?: CategoryType): Observable<Category[]> {
    let params = new HttpParams();
    if (type) params = params.set('type', type);
    return this.http.get<Category[]>(`${this.categoriesUrl}/suggestions`, { params });
  }

  /** Usa uma sugestão: cria (ou devolve, se já existe) a categoria própria com o mesmo nome. */
  useSuggestion(id: number): Observable<Category> {
    return this.http.post<Category>(`${this.categoriesUrl}/suggestions/${id}`, {});
  }

  getCategory(id: number): Observable<Category> {
    return this.http.get<Category>(`${this.categoriesUrl}/${id}`);
  }

  createCategory(request: CategoryRequest): Observable<Category> {
    return this.http.post<Category>(this.categoriesUrl, request);
  }

  updateCategory(id: number, request: CategoryRequest): Observable<Category> {
    return this.http.put<Category>(`${this.categoriesUrl}/${id}`, request);
  }

  /** Arquiva (desativação lógica): o histórico é preservado. */
  archiveCategory(id: number): Observable<void> {
    return this.http.delete<void>(`${this.categoriesUrl}/${id}`);
  }

  restoreCategory(id: number): Observable<Category> {
    return this.http.put<Category>(`${this.categoriesUrl}/${id}/restore`, {});
  }

  /** Exclui de vez; a API recusa (409) se a categoria já foi usada. */
  deleteCategoryPermanently(id: number): Observable<void> {
    return this.http.delete<void>(`${this.categoriesUrl}/${id}/permanent`);
  }

  /** Guarda a nova ordem das categorias (#160): o primeiro id fica em cima. */
  reorderCategories(ids: number[]): Observable<void> {
    return this.http.put<void>(`${this.categoriesUrl}/order`, { ids });
  }

  /** Guarda a nova ordem das subcategorias de uma categoria (#160). */
  reorderSubcategories(categoryId: number, ids: number[]): Observable<void> {
    return this.http.put<void>(`${this.categoriesUrl}/${categoryId}/subcategories/order`, { ids });
  }

  getSubcategories(categoryId: number): Observable<Subcategory[]> {
    return this.http.get<Subcategory[]>(`${this.categoriesUrl}/${categoryId}/subcategories`);
  }

  createSubcategory(categoryId: number, request: SubcategoryRequest): Observable<Subcategory> {
    return this.http.post<Subcategory>(`${this.categoriesUrl}/${categoryId}/subcategories`, request);
  }

  updateSubcategory(id: number, request: SubcategoryRequest): Observable<Subcategory> {
    return this.http.put<Subcategory>(`${this.subcategoriesUrl}/${id}`, request);
  }

  /** Arquiva (desativação lógica): o histórico é preservado. */
  archiveSubcategory(id: number): Observable<void> {
    return this.http.delete<void>(`${this.subcategoriesUrl}/${id}`);
  }

  /** Subcategorias arquivadas das categorias ativas do usuário. */
  getArchivedSubcategories(): Observable<Subcategory[]> {
    return this.http.get<Subcategory[]>(`${this.subcategoriesUrl}/archived`);
  }

  restoreSubcategory(id: number): Observable<Subcategory> {
    return this.http.put<Subcategory>(`${this.subcategoriesUrl}/${id}/restore`, {});
  }

  /** Exclui de vez; a API recusa (409) se a subcategoria já foi usada. */
  deleteSubcategoryPermanently(id: number): Observable<void> {
    return this.http.delete<void>(`${this.subcategoriesUrl}/${id}/permanent`);
  }
}
