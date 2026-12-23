import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CategoryBarsComponent } from './category-bars.component';
import { CategorySpend } from '../../../core/models/report.models';

describe('CategoryBarsComponent', () => {
  let fixture: ComponentFixture<CategoryBarsComponent>;

  function render(categories: CategorySpend[], limit = 5): CategoryBarsComponent {
    TestBed.configureTestingModule({ imports: [CategoryBarsComponent] });
    fixture = TestBed.createComponent(CategoryBarsComponent);
    fixture.componentRef.setInput('categories', categories);
    fixture.componentRef.setInput('limit', limit);
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  const cat = (categoryId: number, amount: number): CategorySpend => ({ categoryId, categoryName: `C${categoryId}`, amount });

  it('ordena do maior para o menor, com a maior barra cheia e a % de cada uma', () => {
    const component = render([cat(1, 100), cat(2, 300)]);
    expect(component.bars().map(b => b.name)).toEqual(['C2', 'C1']);
    expect(component.bars()[0].width).toBe(100);
    expect(component.bars()[1].width).toBeCloseTo(33.33, 2);
    const shares = Array.from(fixture.nativeElement.querySelectorAll('.bar-share')).map(el => (el as HTMLElement).textContent?.trim());
    expect(shares).toEqual(['75%', '25%']);
  });

  it('junta as menores em "Outras", que não abre filtro', () => {
    const component = render([cat(1, 50), cat(2, 40), cat(3, 30), cat(4, 5), cat(5, 4)], 2);
    expect(component.bars().map(b => b.name)).toEqual(['C1', 'C2', 'Outras (3)']);
    expect(component.bars()[2].amount).toBe(39);
    expect(component.bars()[2].categoryId).toBeNull();
    expect(fixture.nativeElement.querySelectorAll('button.bar-row').length).toBe(2);
  });

  it('não cria "Outras" para uma categoria só', () => {
    const component = render([cat(1, 50), cat(2, 40), cat(3, 30)], 2);
    expect(component.bars().map(b => b.name)).toEqual(['C1', 'C2', 'C3']);
  });

  it('avisa a categoria tocada', () => {
    const component = render([cat(9, 10)]);
    const picked: number[] = [];
    component.pick.subscribe(id => picked.push(id));
    (fixture.nativeElement.querySelector('button.bar-row') as HTMLButtonElement).click();
    expect(picked).toEqual([9]);
  });

  it('participação muito pequena aparece como <1%', () => {
    const component = render([cat(1, 999), cat(2, 1)]);
    expect(component.percent(component.bars()[1].share)).toBe('<1%');
  });
});
