import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Transaction } from '../../core/models/transaction.models';
import { CategoryFilter } from './category-filter';
import { CategoryFilterDropdownComponent, CategoryFilterDropdownData } from './category-filter-dropdown.component';

describe('CategoryFilterDropdownComponent (#167)', () => {
  let fixture: ComponentFixture<CategoryFilterDropdownComponent>;
  let emitted: CategoryFilter[][];
  let closed: number;
  const tx = (id: number, changes: Partial<Transaction>) => ({
    id, type: 'EXPENSE', amount: 10, categoryId: 1, categoryName: 'Alimentação', subcategoryId: null, subcategoryName: null, ...changes
  }) as Transaction;
  const list = [
    tx(1, { amount: 100, subcategoryId: 11, subcategoryName: 'Mercado' }),
    tx(2, { amount: 40, subcategoryId: 11, subcategoryName: 'Mercado', refund: true }),
    tx(3, { amount: 5, subcategoryId: 12, subcategoryName: 'Padaria' }),
    tx(4, { amount: 15 }),
    tx(5, { amount: 900, categoryId: 2, categoryName: 'Casa' }),
    tx(6, { amount: 5000, type: 'INCOME', categoryId: 3, categoryName: 'Salário' })
  ];

  function create(selected: CategoryFilter[] = []): CategoryFilterDropdownComponent {
    emitted = [];
    closed = 0;
    const data: CategoryFilterDropdownData = { caption: 'Dezembro de 2026', transactions: list, searched: list, selected };
    TestBed.configureTestingModule({
      imports: [CategoryFilterDropdownComponent]
    });
    fixture = TestBed.createComponent(CategoryFilterDropdownComponent);
    fixture.componentRef.setInput('data', data);
    fixture.componentInstance.selectedChange.subscribe(filters => emitted.push(filters));
    fixture.componentInstance.closed.subscribe(() => closed++);
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  const type = (text: string) => {
    fixture.componentInstance.search.set(text);
    fixture.detectChanges();
  };
  const names = () => [...fixture.nativeElement.querySelectorAll('.name')].map((e: Element) => e.textContent!.trim());
  const check = (name: string) => {
    const label = [...fixture.nativeElement.querySelectorAll('.check')].find((e: Element) => e.querySelector('.name')!.textContent!.trim() === name);
    (label.querySelector('input') as HTMLInputElement).click();
    fixture.detectChanges();
  };
  const applyText = () => fixture.nativeElement.querySelector('.apply-btn').textContent.replace(/\s+/g, ' ').trim();

  it('lista as categorias da maior para a menor, com estorno descontado', () => {
    const component = create();
    expect(names()).toEqual(['Casa', 'Alimentação', 'Salário']);
    const food = component.options().find(o => o.id === 1)!;
    expect(food.total).toBe(80);
    expect(food.subcategories.map(s => [s.name, s.total])).toEqual([['Mercado', 60], ['Sem subcategoria', 15], ['Padaria', 5]]);
    expect(component.options().find(o => o.id === 2)!.subcategories).toEqual([]);
  });

  it('marcar a categoria inclui todas as subcategorias; desmarcar uma deixa as outras', () => {
    const component = create();
    component.toggleOpen(component.options().find(o => o.id === 1)!);
    fixture.detectChanges();
    check('Alimentação');
    expect(applyText()).toBe('Ver 4 lançamentos');
    check('Padaria');
    expect(applyText()).toBe('Ver 3 lançamentos');
    expect(component.selected().map(f => f.subcategory)).toEqual([11, 'NONE']);
    const parent = fixture.nativeElement.querySelectorAll('.item')[1].querySelector('input') as HTMLInputElement;
    expect(parent.indeterminate).toBeTrue();
    check('Alimentação');
    expect(component.selected().map(f => f.subcategory)).toEqual(['ALL']);
    expect(parent.checked).toBeTrue();
    expect(parent.indeterminate).toBeFalse();
  });

  it('a busca, sem acento, acha a subcategoria e já abre a categoria', () => {
    create();
    type('padária');
    expect(names()).toEqual(['Alimentação', 'Padaria']);
    type('xyz');
    expect(fixture.nativeElement.textContent).toContain('Nenhuma categoria com esse nome.');
  });

  it('mostra o que já estava filtrado mesmo sem lançamentos, para poder desmarcar', () => {
    const component = create([
      { categoryId: 9, categoryName: 'Viagem', subcategory: 91, subcategoryName: 'Hotel' }
    ]);
    expect(fixture.nativeElement.textContent).toContain('Sem lançamentos nesta lista');
    expect(applyText()).toBe('Ver 0 lançamentos');
    check('Hotel');
    expect(component.selected()).toEqual([]);
    expect(applyText()).toBe('Ver 6 lançamentos');
  });

  it('cada escolha vale na hora; "Ver" só fecha e "Limpar" tira tudo', () => {
    create();
    check('Casa');
    expect(emitted).toEqual([[{ categoryId: 2, categoryName: 'Casa', subcategory: 'ALL', subcategoryName: null }]]);
    fixture.nativeElement.querySelector('.clear-btn').click();
    expect(emitted.at(-1)).toEqual([]);
    expect(closed).toBe(0);
    fixture.nativeElement.querySelector('.apply-btn').click();
    expect(closed).toBe(1);
    expect(emitted.length).toBe(2);
  });
});
