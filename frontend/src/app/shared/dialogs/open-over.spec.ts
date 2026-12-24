import { Subject } from 'rxjs';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { openOver } from './open-over';

class DummyComponent {}

describe('openOver', () => {
  it('esconde a janela de baixo enquanto o formulário está aberto e a traz de volta ao fechar', () => {
    const beforeClosed = new Subject<void>();
    const child = jasmine.createSpyObj<MatDialogRef<DummyComponent>>('child', ['beforeClosed']);
    child.beforeClosed.and.returnValue(beforeClosed);
    const dialog = jasmine.createSpyObj<MatDialog>('MatDialog', ['open']);
    dialog.open.and.returnValue(child);
    const parent = jasmine.createSpyObj<MatDialogRef<unknown>>('parent', ['addPanelClass', 'removePanelClass']);
    const onReturn = jasmine.createSpy('onReturn');

    const ref = openOver(dialog, parent, DummyComponent, { panelClass: 'nexo-sheet' }, onReturn);

    expect(ref).toBe(child);
    expect(parent.addPanelClass).toHaveBeenCalledWith('nexo-covered');
    expect(dialog.open.calls.mostRecent().args[1]).toEqual({ panelClass: 'nexo-sheet', backdropClass: 'nexo-backdrop-clear' });
    expect(parent.removePanelClass).not.toHaveBeenCalled();

    beforeClosed.next();

    expect(onReturn).toHaveBeenCalled();
    expect(parent.removePanelClass).toHaveBeenCalledWith('nexo-covered');
  });
});
