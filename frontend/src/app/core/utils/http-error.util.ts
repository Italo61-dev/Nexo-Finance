import { HttpErrorResponse } from '@angular/common/http';
import { ApiErrorResponse } from '../models/category.models';

const DEFAULT_MESSAGES: Record<number, string> = {
  0: 'Não foi possível conectar ao servidor. Verifique sua conexão e tente novamente.',
  400: 'Os dados informados são inválidos. Revise e tente novamente.',
  401: 'Sua sessão expirou. Entre novamente para continuar.',
  403: 'Categorias do sistema são somente leitura e não podem ser alteradas.',
  404: 'O item não foi encontrado. Ele pode ter sido removido.',
  409: 'Já existe um item com esse nome.'
};

const GENERIC_MESSAGE = 'Ocorreu um erro inesperado. Tente novamente em instantes.';

/**
 * Traduz um erro HTTP em mensagem amigável.
 * Usa a mensagem de negócio da API para 400, 403, 404 e 409 (já escritas em português
 * e sem detalhes internos); para 401, 5xx e falhas de rede usa textos padronizados.
 */
export function resolveHttpErrorMessage(error: unknown, fallback = GENERIC_MESSAGE): string {
  if (!(error instanceof HttpErrorResponse)) {
    return fallback;
  }

  // Só confia no corpo quando ele tem o formato de erro da API (ErrorResponseDTO);
  // erros de parse, proxy ou rede nunca têm a mensagem exibida.
  const body = isApiErrorBody(error.error) ? error.error : null;
  const firstValidation = body?.validationErrors?.[0]?.message;
  const apiMessage = typeof body?.message === 'string' ? body.message.trim() : '';
  const exposesBusinessMessage = [400, 403, 404, 409].includes(error.status);

  if (error.status === 400 && firstValidation) {
    return firstValidation;
  }
  if (exposesBusinessMessage && apiMessage) {
    return apiMessage;
  }
  return DEFAULT_MESSAGES[error.status] ?? fallback;
}

function isApiErrorBody(value: unknown): value is Partial<ApiErrorResponse> {
  return typeof value === 'object'
    && value !== null
    && !(value instanceof Error)
    && typeof (value as { status?: unknown }).status === 'number'
    && typeof (value as { message?: unknown }).message === 'string';
}

export function isUnauthorized(error: unknown): boolean {
  return error instanceof HttpErrorResponse && error.status === 401;
}
