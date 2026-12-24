export type CategoryType = 'EXPENSE' | 'INCOME';

/** Espelha CategoryResponseDTO da API (#77). */
export interface Category {
  id: number;
  userId: number | null;
  name: string;
  type: CategoryType;
  global: boolean;
  active: boolean;
  createdAt: string;
  updatedAt: string;
  /** Posição escolhida na lista (#160); nulo vai para o fim, por nome. */
  sortPosition?: number | null;
}

/** Espelha CategoryRequestDTO da API. */
export interface CategoryRequest {
  name: string;
  type: CategoryType;
}

/** Espelha SubcategoryResponseDTO da API. */
export interface Subcategory {
  id: number;
  categoryId: number;
  name: string;
  active: boolean;
  createdAt: string;
  updatedAt: string;
  /** Posição escolhida dentro da categoria (#160); nulo vai para o fim, por nome. */
  sortPosition?: number | null;
}

/** Espelha SubcategoryRequestDTO da API. */
export interface SubcategoryRequest {
  name: string;
}

/** Espelha ErrorResponseDTO da API. */
export interface ApiErrorResponse {
  status: number;
  error: string;
  message: string;
  path: string;
  timestamp: string;
  validationErrors?: { field: string; message: string }[] | null;
}
