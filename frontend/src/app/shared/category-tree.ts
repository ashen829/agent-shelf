interface Placed {
  name: string;
  parent?: string | null;
  products: number;
}

export interface Branch<T> {
  top: T;
  below: T[];
}

/** The categories that are under no other one, each with those under it. Keeps the order. */
export function categoryTree<T extends Placed>(categories: readonly T[]): Branch<T>[] {
  return categories
    .filter((c) => !c.parent)
    .map((top) => ({ top, below: categories.filter((c) => c.parent === top.name) }));
}

/** The branch a category is in, by its name in any case. */
export function branchOf<T extends Placed>(
  tree: readonly Branch<T>[],
  name: string,
): Branch<T> | undefined {
  const same = (c: T) => c.name.toLowerCase() === name.toLowerCase();
  return tree.find((b) => same(b.top) || b.below.some(same));
}
