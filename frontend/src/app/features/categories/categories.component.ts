import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { Observable, forkJoin, map, of, switchMap } from 'rxjs';
import { CdkDrag, CdkDragDrop, CdkDragHandle, CdkDragPlaceholder, CdkDropList, moveItemInArray } from '@angular/cdk/drag-drop';
import { CategoryService } from '../../core/services/category.service';
import { AuthService } from '../../core/services/auth.service';
import { Category, CategoryType, Subcategory } from '../../core/models/category.models';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { ConfirmDialogComponent } from '../../shared/components/confirm-dialog/confirm-dialog.component';
import { EmptyStateComponent } from '../../shared/components/empty-state/empty-state.component';
import { SkeletonLoaderComponent } from '../../shared/components/skeleton-loader/skeleton-loader.component';
import { SwipeAction, SwipeRowComponent } from '../../shared/components/swipe-row/swipe-row.component';
import {
  CategoryFormDialogComponent,
  CategoryFormDialogData,
  CategoryFormValue,
  DIALOG_UNAUTHORIZED
} from './category-form-dialog.component';

export type CategoriesView = 'ACTIVE' | 'ARCHIVED';
export type TypeFilter = 'ALL' | CategoryType;

const ACTIVE_ACTIONS: SwipeAction[] = [
  { id: 'edit', label: 'Editar', icon: 'edit', tone: 'primary' },
  { id: 'archive', label: 'Arquivar', icon: 'archive', tone: 'warning' },
  { id: 'delete', label: 'Excluir', icon: 'delete_forever', tone: 'danger' }
];

const ARCHIVED_ACTIONS: SwipeAction[] = [
  { id: 'restore', label: 'Restaurar', icon: 'unarchive', tone: 'success' },
  { id: 'delete', label: 'Excluir', icon: 'delete_forever', tone: 'danger' }
];


@Component({
  selector: 'app-categories',
  standalone: true,
  imports: [
    CommonModule,
    MatIconModule,
    MatButtonModule,
    MatSnackBarModule,
    MatDialogModule,
    EmptyStateComponent,
    SkeletonLoaderComponent,
    SwipeRowComponent,
    CdkDropList,
    CdkDrag,
    CdkDragHandle,
    CdkDragPlaceholder
  ],
  templateUrl: './categories.component.html',
  styleUrl: './categories.component.scss'
})
export class CategoriesComponent implements OnInit {
  private readonly categoryService = inject(CategoryService);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);

  readonly activeActions = ACTIVE_ACTIONS;
  readonly archivedActions = ARCHIVED_ACTIONS;

  // Dados vindos da API
  readonly categories = signal<Category[]>([]);
  readonly subcategories = signal<Record<number, Subcategory[]>>({});
  readonly archivedCategories = signal<Category[]>([]);
  readonly archivedSubcategories = signal<Subcategory[]>([]);
  /** Categorias do sistema que a pessoa ainda não usa. */
  readonly suggestions = signal<Category[]>([]);
  /** Sugestões marcadas no primeiro acesso (começam todas marcadas). */
  readonly selectedSuggestions = signal<Set<number>>(new Set());
  readonly usingSuggestions = signal(false);

  // Estado da tela
  readonly loading = signal(false);
  readonly loadError = signal<string | null>(null);
  readonly view = signal<CategoriesView>('ACTIVE');
  readonly search = signal('');
  readonly typeFilter = signal<TypeFilter>('ALL');
  readonly expandedId = signal<number | null>(null);

  readonly typeOptions: { value: TypeFilter; label: string }[] = [
    { value: 'ALL', label: 'Todas' },
    { value: 'EXPENSE', label: 'Despesas' },
    { value: 'INCOME', label: 'Receitas' }
  ];

  private readonly query = computed(() => this.normalize(this.search().trim()));

  readonly customList = computed(() =>
    this.categories().filter(category => !category.global && this.matches(category, this.subcategories()[category.id] ?? []))
  );

  readonly suggestionList = computed(() =>
    this.suggestions().filter(category => this.matches(category, []))
  );

  readonly archivedCategoryList = computed(() =>
    this.archivedCategories().filter(category => this.matches(category, []))
  );

  readonly archivedSubcategoryList = computed(() => {
    const query = this.query();
    const type = this.typeFilter();
    return this.archivedSubcategories().filter(sub => {
      const parent = this.categoryById(sub.categoryId);
      if (type !== 'ALL' && parent?.type !== type) return false;
      return !query || this.normalize(sub.name).includes(query) || this.normalize(parent?.name ?? '').includes(query);
    });
  });

  readonly customCount = computed(() => this.categories().filter(category => !category.global).length);
  readonly suggestionCount = computed(() => this.suggestions().length);
  /** Primeiro acesso: sem categorias próprias, as sugestões aparecem já marcadas para escolher. */
  readonly isFirstUse = computed(() => this.customCount() === 0 && !this.hasActiveFilters() && this.suggestions().length > 0);
  readonly selectedCount = computed(() => this.suggestionList().filter(s => this.selectedSuggestions().has(s.id)).length);
  readonly archivedCount = computed(() => this.archivedCategories().length + this.archivedSubcategories().length);
  readonly hasActiveFilters = computed(() => !!this.query() || this.typeFilter() !== 'ALL');
  /** Sem categorias próprias: o botão de criar aparece dentro da caixa vazia, e não no topo. */
  readonly showsFirstCategoryInvite = computed(
    () => !this.loading() && !this.loadError() && this.view() === 'ACTIVE' && this.customCount() === 0 && !this.hasActiveFilters()
  );

  ngOnInit(): void {
    this.loadAll();
  }

  loadAll(): void {
    this.loading.set(true);
    this.loadError.set(null);
    forkJoin({ active: this.fetchActive(), archived: this.fetchArchived(), suggestions: this.categoryService.getSuggestions() }).subscribe({
      next: ({ active, archived, suggestions }) => {
        this.applyActive(active);
        this.applyArchived(archived);
        this.applySuggestions(suggestions);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        if (this.handleUnauthorized(error)) return;
        this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar as categorias.'));
      }
    });
  }

  setView(view: CategoriesView): void {
    this.view.set(view);
    this.expandedId.set(null);
  }

  onSearch(event: Event): void {
    this.search.set((event.target as HTMLInputElement).value);
  }

  clearFilters(): void {
    this.search.set('');
    this.typeFilter.set('ALL');
  }

  // ===== Ordem arrastando (#160) =====

  /** Tela de toque: segura a linha e arrasta; com mouse, arrasta pela alça. */
  readonly touchScreen = typeof window !== 'undefined' && !!window.matchMedia
    && window.matchMedia('(hover: none) and (pointer: coarse)').matches;
  /** Segurar antes de arrastar no toque, para não brigar com o deslizar das ações nem com a rolagem. */
  readonly dragDelay = { touch: 400, mouse: 0 };
  /** Com busca ou filtro a lista está incompleta: reordenar só com tudo à vista. */
  readonly canReorder = computed(() => !this.hasActiveFilters());
  /** Logo depois de soltar, o clique que sobra não abre nem fecha a categoria. */
  private justDragged = false;

  onDragStarted(): void {
    if (this.touchScreen) navigator.vibrate?.(15);
  }

  onDragEnded(): void {
    this.justDragged = true;
    setTimeout(() => this.justDragged = false, 300);
  }

  onCategoryDrop(event: CdkDragDrop<unknown>): void {
    if (event.previousIndex === event.currentIndex) return;
    const ordered = [...this.customList()];
    moveItemInArray(ordered, event.previousIndex, event.currentIndex);
    const positions = new Map(ordered.map((c, index) => [c.id, index]));
    const before = this.categories();
    this.categories.set(this.sortByOrder(before.map(c => positions.has(c.id) ? { ...c, sortPosition: positions.get(c.id)! } : c)));
    this.categoryService.reorderCategories(ordered.map(c => c.id)).subscribe({
      error: error => {
        this.categories.set(before);
        this.handleReorderError(error);
      }
    });
  }

  onSubcategoryDrop(category: Category, event: CdkDragDrop<unknown>): void {
    if (event.previousIndex === event.currentIndex) return;
    const ordered = [...this.subcategoriesOf(category)];
    moveItemInArray(ordered, event.previousIndex, event.currentIndex);
    const before = this.subcategories();
    this.subcategories.set({ ...before, [category.id]: ordered.map((s, index) => ({ ...s, sortPosition: index })) });
    this.categoryService.reorderSubcategories(category.id, ordered.map(s => s.id)).subscribe({
      error: error => {
        this.subcategories.set(before);
        this.handleReorderError(error);
      }
    });
  }

  private handleReorderError(error: unknown): void {
    if (this.handleUnauthorized(error)) return;
    this.notify(resolveHttpErrorMessage(error, 'Não foi possível salvar a nova ordem.'), undefined, undefined, true);
  }

  toggleExpanded(category: Category): void {
    if (this.justDragged) return;
    this.expandedId.update(current => current === category.id ? null : category.id);
  }

  subcategoriesOf(category: Category): Subcategory[] {
    return this.subcategories()[category.id] ?? [];
  }

  parentName(sub: Subcategory): string {
    return this.categoryById(sub.categoryId)?.name ?? 'Categoria';
  }

  typeLabel(type: CategoryType | undefined): string {
    return type === 'INCOME' ? 'Receita' : 'Despesa';
  }

  subCountLabel(category: Category): string {
    const count = this.subcategoriesOf(category).length;
    if (count === 0) return 'Sem subcategorias';
    return `${count} ${count === 1 ? 'subcategoria' : 'subcategorias'}`;
  }

  // ===== Sugestões =====

  isSelected(category: Category): boolean {
    return this.selectedSuggestions().has(category.id);
  }

  toggleSuggestion(category: Category): void {
    this.selectedSuggestions.update(current => {
      const next = new Set(current);
      if (next.has(category.id)) next.delete(category.id); else next.add(category.id);
      return next;
    });
  }

  /** Usa uma sugestão: vira categoria sua, que aceita subcategorias. */
  useSuggestion(suggestion: Category): void {
    if (this.usingSuggestions()) return;
    this.usingSuggestions.set(true);
    this.categoryService.useSuggestion(suggestion.id).subscribe({
      next: created => {
        this.usingSuggestions.set(false);
        this.addOwnCategories([created]);
        this.expandedId.set(created.id);
        this.notify(`"${created.name}" agora é sua. Adicione subcategorias se quiser.`);
      },
      error: error => {
        this.usingSuggestions.set(false);
        this.handleActionError(error);
        this.refreshSuggestions();
      }
    });
  }

  /** Primeiro acesso: usa de uma vez as sugestões marcadas. */
  useSelectedSuggestions(): void {
    const chosen = this.suggestionList().filter(s => this.selectedSuggestions().has(s.id));
    if (!chosen.length || this.usingSuggestions()) return;
    this.usingSuggestions.set(true);
    forkJoin(chosen.map(s => this.categoryService.useSuggestion(s.id))).subscribe({
      next: created => {
        this.usingSuggestions.set(false);
        this.addOwnCategories(created);
        this.notify(`${created.length} ${created.length === 1 ? 'categoria adicionada' : 'categorias adicionadas'}.`);
      },
      error: error => {
        this.usingSuggestions.set(false);
        this.handleActionError(error);
        this.loadAll();
      }
    });
  }

  // ===== Ações de categoria =====

  onCategoryAction(category: Category, actionId: string): void {
    switch (actionId) {
      case 'edit': return this.openEditCategory(category);
      case 'archive': return this.archiveCategory(category);
      case 'restore': return this.restoreCategory(category);
      case 'delete': return this.confirmDeleteCategory(category);
    }
  }

  openCreateCategory(prefill?: Partial<CategoryFormValue>): void {
    this.openForm<Category>({
      kind: 'category',
      mode: 'create',
      initialName: prefill?.name,
      initialType: prefill?.type ?? (this.typeFilter() === 'INCOME' ? 'INCOME' : 'EXPENSE'),
      save: value => this.categoryService.createCategory({ name: value.name, type: value.type })
    }, created => {
      this.categories.update(list => this.sortByOrder([...list, created]));
      this.subcategories.update(current => ({ ...current, [created.id]: [] }));
      this.setView('ACTIVE');
      this.expandedId.set(created.id);
      this.notify(`Categoria "${created.name}" criada.`);
      this.refreshSuggestions();
    });
  }

  openEditCategory(category: Category): void {
    if (category.global) return;
    this.openForm<Category>({
      kind: 'category',
      mode: 'edit',
      initialName: category.name,
      initialType: category.type,
      save: value => this.categoryService.updateCategory(category.id, { name: value.name, type: value.type })
    }, updated => {
      this.categories.update(list => this.sortByOrder(list.map(item => item.id === updated.id ? updated : item)));
      this.notify(`Categoria "${updated.name}" atualizada.`);
      this.refreshSuggestions();
    });
  }

  archiveCategory(category: Category): void {
    if (category.global) return;
    this.categoryService.archiveCategory(category.id).subscribe({
      next: () => {
        this.categories.update(list => list.filter(item => item.id !== category.id));
        this.archivedCategories.update(list => this.sortByName([...list, { ...category, active: false }]));
        if (this.expandedId() === category.id) this.expandedId.set(null);
        this.notify(`"${category.name}" foi arquivada.`, 'Desfazer', () => this.restoreCategory({ ...category, active: false }));
      },
      error: error => this.handleActionError(error)
    });
  }

  restoreCategory(category: Category): void {
    this.categoryService.restoreCategory(category.id).pipe(
      switchMap(restored => this.categoryService.getSubcategories(restored.id).pipe(map(subs => ({ restored, subs }))))
    ).subscribe({
      next: ({ restored, subs }) => {
        this.archivedCategories.update(list => list.filter(item => item.id !== restored.id));
        this.categories.update(list => this.sortByOrder([...list.filter(item => item.id !== restored.id), restored]));
        this.subcategories.update(current => ({ ...current, [restored.id]: this.sortByOrder(subs) }));
        this.notify(`"${restored.name}" foi restaurada.`);
      },
      error: error => this.handleActionError(error)
    });
  }

  confirmDeleteCategory(category: Category): void {
    if (category.global) return;
    this.confirmDelete(
      `Excluir "${category.name}"?`,
      'A categoria e as subcategorias dela serão apagadas de vez. Só é possível excluir o que nunca foi usado em lançamentos ou tetos; caso contrário, arquive.',
      () => this.categoryService.deleteCategoryPermanently(category.id),
      () => {
        this.categories.update(list => list.filter(item => item.id !== category.id));
        this.archivedCategories.update(list => list.filter(item => item.id !== category.id));
        this.subcategories.update(current => {
          const { [category.id]: _removed, ...rest } = current;
          return rest;
        });
        this.archivedSubcategories.update(list => list.filter(sub => sub.categoryId !== category.id));
        this.notify(`"${category.name}" foi excluída.`);
        this.refreshSuggestions();
      },
      category.active ? () => this.archiveCategory(category) : undefined
    );
  }

  // ===== Ações de subcategoria =====

  onSubcategoryAction(category: Category | undefined, sub: Subcategory, actionId: string): void {
    switch (actionId) {
      case 'edit': return category ? this.openEditSubcategory(category, sub) : undefined;
      case 'archive': return this.archiveSubcategory(sub);
      case 'restore': return this.restoreSubcategory(sub);
      case 'delete': return this.confirmDeleteSubcategory(sub);
    }
  }

  openCreateSubcategory(category: Category): void {
    if (category.global) return;
    this.openForm<Subcategory>({
      kind: 'subcategory',
      mode: 'create',
      parentName: category.name,
      save: value => this.categoryService.createSubcategory(category.id, { name: value.name })
    }, created => {
      this.subcategories.update(current => ({
        ...current,
        [category.id]: this.sortByOrder([...(current[category.id] ?? []), created])
      }));
      this.notify(`Subcategoria "${created.name}" criada.`);
    });
  }

  openEditSubcategory(category: Category, sub: Subcategory): void {
    if (category.global) return;
    this.openForm<Subcategory>({
      kind: 'subcategory',
      mode: 'edit',
      parentName: category.name,
      initialName: sub.name,
      save: value => this.categoryService.updateSubcategory(sub.id, { name: value.name })
    }, updated => {
      this.replaceSubcategory(updated);
      this.notify(`Subcategoria "${updated.name}" atualizada.`);
    });
  }

  archiveSubcategory(sub: Subcategory): void {
    this.categoryService.archiveSubcategory(sub.id).subscribe({
      next: () => {
        this.removeActiveSubcategory(sub);
        this.archivedSubcategories.update(list => this.sortByName([...list, { ...sub, active: false }]));
        this.notify(`"${sub.name}" foi arquivada.`, 'Desfazer', () => this.restoreSubcategory({ ...sub, active: false }));
      },
      error: error => this.handleActionError(error)
    });
  }

  restoreSubcategory(sub: Subcategory): void {
    this.categoryService.restoreSubcategory(sub.id).subscribe({
      next: restored => {
        this.archivedSubcategories.update(list => list.filter(item => item.id !== restored.id));
        this.subcategories.update(current => ({
          ...current,
          [restored.categoryId]: this.sortByOrder([...(current[restored.categoryId] ?? []).filter(item => item.id !== restored.id), restored])
        }));
        this.notify(`"${restored.name}" foi restaurada.`);
      },
      error: error => this.handleActionError(error)
    });
  }

  confirmDeleteSubcategory(sub: Subcategory): void {
    this.confirmDelete(
      `Excluir "${sub.name}"?`,
      'A subcategoria será apagada de vez. Só é possível excluir o que nunca foi usado em lançamentos; caso contrário, arquive.',
      () => this.categoryService.deleteSubcategoryPermanently(sub.id),
      () => {
        this.removeActiveSubcategory(sub);
        this.archivedSubcategories.update(list => list.filter(item => item.id !== sub.id));
        this.notify(`"${sub.name}" foi excluída.`);
      },
      sub.active ? () => this.archiveSubcategory(sub) : undefined
    );
  }

  // ===== Infraestrutura =====

  private fetchActive(): Observable<{ categories: Category[]; subcategories: Record<number, Subcategory[]> }> {
    return this.categoryService.getCategories().pipe(
      switchMap(categories => {
        const customs = categories.filter(category => !category.global);
        if (customs.length === 0) {
          return of({ categories, subcategories: {} as Record<number, Subcategory[]> });
        }
        return forkJoin(customs.map(category => this.categoryService.getSubcategories(category.id))).pipe(
          map(lists => {
            const subcategories: Record<number, Subcategory[]> = {};
            customs.forEach((category, index) => subcategories[category.id] = this.sortByOrder(lists[index]));
            return { categories, subcategories };
          })
        );
      })
    );
  }

  private fetchArchived(): Observable<{ categories: Category[]; subcategories: Subcategory[] }> {
    return forkJoin({
      categories: this.categoryService.getCategories({ archived: true }),
      subcategories: this.categoryService.getArchivedSubcategories()
    });
  }

  private applyActive(data: { categories: Category[]; subcategories: Record<number, Subcategory[]> }): void {
    this.categories.set(this.sortByOrder(data.categories));
    this.subcategories.set(data.subcategories);
  }

  private applySuggestions(list: Category[]): void {
    const sorted = this.sortByName(list);
    this.suggestions.set(sorted);
    this.selectedSuggestions.set(new Set(sorted.map(s => s.id)));
  }

  /** As sugestões dependem dos nomes das suas categorias: recarrega depois de criar, renomear ou excluir. */
  private refreshSuggestions(): void {
    this.categoryService.getSuggestions().subscribe({
      next: list => this.suggestions.set(this.sortByName(list)),
      error: () => undefined
    });
  }

  private addOwnCategories(created: Category[]): void {
    const ids = new Set(created.map(c => c.id));
    this.categories.update(list => this.sortByOrder([...list.filter(c => !ids.has(c.id)), ...created]));
    this.subcategories.update(current => {
      const next = { ...current };
      for (const c of created) next[c.id] = next[c.id] ?? [];
      return next;
    });
    const names = new Set(created.map(c => `${c.type}:${this.normalize(c.name)}`));
    this.suggestions.update(list => list.filter(s => !names.has(`${s.type}:${this.normalize(s.name)}`)));
    this.setView('ACTIVE');
  }

  private applyArchived(data: { categories: Category[]; subcategories: Subcategory[] }): void {
    this.archivedCategories.set(this.sortByName(data.categories));
    this.archivedSubcategories.set(this.sortByName(data.subcategories));
  }

  private openForm<T>(data: CategoryFormDialogData, onSaved: (result: T) => void): void {
    const dialogRef = this.dialog.open(CategoryFormDialogComponent, {
      data,
      width: '440px',
      maxWidth: '100vw',
      panelClass: 'nexo-sheet',
      autoFocus: 'first-tabbable',
      ariaLabelledBy: 'categoryFormTitle'
    });
    dialogRef.afterClosed().subscribe(result => {
      if (result === DIALOG_UNAUTHORIZED) {
        this.redirectToLogin();
        return;
      }
      if (result && typeof result === 'object') {
        onSaved(result as T);
      }
    });
  }

  private confirmDelete(
    title: string,
    message: string,
    request: () => Observable<void>,
    onDeleted: () => void,
    archiveInstead?: () => void
  ): void {
    this.dialog.open(ConfirmDialogComponent, {
      data: { title, message, confirmText: 'Excluir', cancelText: 'Cancelar', variant: 'danger', icon: 'delete_forever' },
      width: '440px',
      maxWidth: '95vw'
    }).afterClosed().subscribe(confirmed => {
      if (!confirmed) return;
      request().subscribe({
        next: onDeleted,
        error: error => {
          if (error instanceof HttpErrorResponse && error.status === 409 && archiveInstead) {
            this.notify(resolveHttpErrorMessage(error), 'Arquivar', archiveInstead, true);
            return;
          }
          this.handleActionError(error);
        }
      });
    });
  }

  private replaceSubcategory(updated: Subcategory): void {
    this.subcategories.update(current => ({
      ...current,
      [updated.categoryId]: this.sortByName((current[updated.categoryId] ?? []).map(item => item.id === updated.id ? updated : item))
    }));
  }

  private removeActiveSubcategory(sub: Subcategory): void {
    this.subcategories.update(current => ({
      ...current,
      [sub.categoryId]: (current[sub.categoryId] ?? []).filter(item => item.id !== sub.id)
    }));
  }

  private matches(category: Category, subs: Subcategory[]): boolean {
    const type = this.typeFilter();
    if (type !== 'ALL' && category.type !== type) return false;
    const query = this.query();
    if (!query) return true;
    return this.normalize(category.name).includes(query) || subs.some(sub => this.normalize(sub.name).includes(query));
  }

  private categoryById(id: number): Category | undefined {
    return this.categories().find(category => category.id === id)
      ?? this.archivedCategories().find(category => category.id === id);
  }

  /** Busca sem diferenciar maiúsculas e acentos ("racao" encontra "Ração"). */
  private normalize(value: string): string {
    return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('pt-BR');
  }

  private handleActionError(error: unknown): void {
    if (this.handleUnauthorized(error)) return;
    this.notify(resolveHttpErrorMessage(error), undefined, undefined, true);
    if (error instanceof HttpErrorResponse && error.status === 404) {
      this.loadAll();
    }
  }

  private handleUnauthorized(error: unknown): boolean {
    if (!isUnauthorized(error)) return false;
    this.redirectToLogin();
    return true;
  }

  private redirectToLogin(): void {
    this.authService.logout();
    this.notify('Sua sessão expirou. Entre novamente para continuar.', undefined, undefined, true);
    this.router.navigate(['/login']);
  }

  /** Ordem escolhida arrastando (#160); as sem ordem vão para o fim, por nome. */
  private sortByOrder<T extends { name: string; sortPosition?: number | null }>(items: T[]): T[] {
    return [...items].sort((a, b) => {
      const pa = a.sortPosition ?? null;
      const pb = b.sortPosition ?? null;
      if (pa !== pb) {
        if (pa === null) return 1;
        if (pb === null) return -1;
        return pa - pb;
      }
      return a.name.localeCompare(b.name, 'pt-BR', { sensitivity: 'base' });
    });
  }

  private sortByName<T extends { name: string }>(items: T[]): T[] {
    return [...items].sort((a, b) => a.name.localeCompare(b.name, 'pt-BR', { sensitivity: 'base' }));
  }

  private notify(message: string, actionLabel?: string, onAction?: () => void, isError = false): void {
    const ref = this.snackBar.open(message, actionLabel ?? 'OK', {
      duration: actionLabel ? 6000 : 3500,
      horizontalPosition: 'center',
      verticalPosition: 'bottom',
      panelClass: [isError ? 'snackbar-danger' : 'snackbar-success']
    });
    if (onAction) {
      ref.onAction().subscribe(() => onAction());
    }
  }
}
