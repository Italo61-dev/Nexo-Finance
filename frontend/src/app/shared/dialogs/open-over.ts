import { ComponentType } from '@angular/cdk/portal';
import { MatDialog, MatDialogConfig, MatDialogRef } from '@angular/material/dialog';

/**
 * Uma janela por vez (#158, #163): o formulário aberto por uma janela toma o lugar dela em vez de
 * ficar empilhado. A janela de baixo some aos poucos enquanto o formulário está na tela e volta
 * quando ele começa a fechar (uma aparece e a outra some juntas, sem piscar).
 * `onReturn` roda logo antes de a janela de baixo voltar.
 */
export function openOver<T, R = unknown>(
  dialog: MatDialog,
  parent: MatDialogRef<unknown>,
  component: ComponentType<T>,
  config: MatDialogConfig,
  onReturn?: () => void
): MatDialogRef<T, R> {
  parent.addPanelClass('nexo-covered');
  const ref = dialog.open<T, unknown, R>(component, { ...config, backdropClass: 'nexo-backdrop-clear' });
  ref.beforeClosed().subscribe(() => {
    onReturn?.();
    parent.removePanelClass('nexo-covered');
  });
  return ref;
}
