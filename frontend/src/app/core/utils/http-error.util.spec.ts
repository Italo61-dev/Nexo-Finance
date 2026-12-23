import { HttpErrorResponse } from '@angular/common/http';
import { isUnauthorized, resolveHttpErrorMessage } from './http-error.util';

/** Simula a resposta da API: corpos de ErrorResponseDTO sempre trazem o status. */
function httpError(status: number, body: unknown = null): HttpErrorResponse {
  const isPlainObject = typeof body === 'object' && body !== null && !(body instanceof Error)
    && Object.getPrototypeOf(body) === Object.prototype && !('text' in body);
  return new HttpErrorResponse({ status, error: isPlainObject ? { status, ...(body as object) } : body });
}

describe('resolveHttpErrorMessage', () => {
  it('usa a mensagem de negócio da API para 409', () => {
    expect(resolveHttpErrorMessage(httpError(409, { message: 'Já existe uma categoria com o nome Pets' })))
      .toBe('Já existe uma categoria com o nome Pets');
  });

  it('prioriza o primeiro erro de validação em 400', () => {
    const body = { message: 'Erro de validação', validationErrors: [{ field: 'name', message: 'O nome é obrigatório' }] };
    expect(resolveHttpErrorMessage(httpError(400, body))).toBe('O nome é obrigatório');
  });

  it('usa a mensagem da API para 400, 403 e 404', () => {
    expect(resolveHttpErrorMessage(httpError(400, { message: 'Categoria desativada' }))).toBe('Categoria desativada');
    expect(resolveHttpErrorMessage(httpError(403, { message: 'Somente leitura' }))).toBe('Somente leitura');
    expect(resolveHttpErrorMessage(httpError(404, { message: 'Não encontrada' }))).toBe('Não encontrada');
  });

  it('usa textos padronizados quando a API não envia mensagem', () => {
    expect(resolveHttpErrorMessage(httpError(403))).toContain('somente leitura');
    expect(resolveHttpErrorMessage(httpError(404))).toContain('não foi encontrado');
    expect(resolveHttpErrorMessage(httpError(409))).toContain('Já existe');
  });

  it('nunca expõe detalhes internos de 401, 5xx e falha de rede', () => {
    expect(resolveHttpErrorMessage(httpError(401, { message: 'JWT expired at ...' }))).toContain('sessão expirou');
    expect(resolveHttpErrorMessage(httpError(500, { message: 'NullPointerException at ...' }))).toContain('erro inesperado');
    expect(resolveHttpErrorMessage(httpError(0))).toContain('conectar ao servidor');
  });

  it('ignora corpos que não estão no formato de erro da API (parse, proxy, CORS)', () => {
    const parseFailure = { error: new SyntaxError('Unexpected token'), text: 'Invalid CORS request', message: 'Unexpected token' };
    expect(resolveHttpErrorMessage(httpError(403, parseFailure))).toContain('somente leitura');
    expect(resolveHttpErrorMessage(httpError(409, 'Invalid CORS request'))).toContain('Já existe');
    expect(resolveHttpErrorMessage(httpError(400, new Error('detalhe interno')))).toContain('inválidos');
  });

  it('usa o fallback para erros que não são HTTP', () => {
    expect(resolveHttpErrorMessage(new Error('x'), 'Falhou')).toBe('Falhou');
  });

  it('identifica 401', () => {
    expect(isUnauthorized(httpError(401))).toBeTrue();
    expect(isUnauthorized(httpError(403))).toBeFalse();
    expect(isUnauthorized({ status: 401 })).toBeFalse();
  });
});
