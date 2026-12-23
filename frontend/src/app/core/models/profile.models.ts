/** Dados do próprio usuário (#136). */
export interface Profile {
  id: number;
  name: string;
  email: string;
  authProvider: 'LOCAL' | 'GOOGLE';
  /** Falso para quem só entrou com o Google: pode criar uma senha sem informar a atual. */
  hasPassword: boolean;
  createdAt: string;
}

/** As mesmas regras de senha do cadastro. */
export const PASSWORD_RULES: { label: string; test: (value: string) => boolean }[] = [
  { label: 'Pelo menos 8 caracteres', test: v => v.length >= 8 },
  { label: 'Uma letra maiúscula', test: v => /[A-Z]/.test(v) },
  { label: 'Uma letra minúscula', test: v => /[a-z]/.test(v) },
  { label: 'Um número', test: v => /\d/.test(v) },
  { label: 'Um símbolo (ex.: ! @ #)', test: v => /[^a-zA-Z0-9]/.test(v) }
];

export function isStrongPassword(value: string): boolean {
  return value.length <= 100 && PASSWORD_RULES.every(rule => rule.test(value));
}

/** "AL" para "Ana Lima". */
export function initials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (!parts.length) return '?';
  const first = parts[0][0];
  const last = parts.length > 1 ? parts[parts.length - 1][0] : '';
  return (first + last).toUpperCase();
}
