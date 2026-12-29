import { branchOf, categoryTree } from './category-tree';

describe('categoryTree', () => {
  const pipes = { name: 'Pipes', parent: 'Plumbing', products: 2 };
  const plumbing = { name: 'Plumbing', parent: null, products: 3 };
  const tools = { name: 'Tools', products: 1 };
  const tree = categoryTree([pipes, plumbing, tools]);

  it('puts subcategories under their category', () => {
    expect(tree).toEqual([
      { top: plumbing, below: [pipes] },
      { top: tools, below: [] },
    ]);
  });

  it('finds the branch of a category at any level and in any case', () => {
    expect(branchOf(tree, 'pipes')?.top).toBe(plumbing);
    expect(branchOf(tree, 'Plumbing')?.top).toBe(plumbing);
    expect(branchOf(tree, 'Paint')).toBeUndefined();
  });
});
