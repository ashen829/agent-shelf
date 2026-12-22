import {
  CategorySummaryPage,
  ImportErrorPage,
  ImportPreviewResponse,
  ImportResponse,
} from '../../../api/generated/models';

export const JOB: ImportResponse = {
  id: '0193a0b4-0000-7000-8000-0000000000c3',
  fileName: 'prices.csv',
  status: 'UPLOADED',
  rowsTotal: 3,
  rowsProcessed: 0,
  rowsCreated: 0,
  rowsUpdated: 0,
  rowsUnchanged: 0,
  rowsFailed: 0,
  productsArchived: 0,
  valuesSkipped: 0,
  completeCatalog: false,
  createdAt: '2026-11-09T10:00:00Z',
};

export const PREVIEW: ImportPreviewResponse = {
  headers: ['Item code', 'Product name', 'Rate', 'Qty'],
  rows: [
    { rowNumber: 2, values: ['PVC-20', 'PVC pipe 20 mm', '185.50', '420'] },
    { rowNumber: 3, values: ['PVC-25', 'PVC pipe 25 mm', '240', '310'] },
  ],
  rowCount: 3,
  suggestedMapping: { sku: 0, name: 1, price: 2, stockQty: 3 },
  columns: [
    { index: 0, header: 'Item code', suggestedType: 'TEXT', choices: [], filled: 3 },
    { index: 1, header: 'Product name', suggestedType: 'TEXT', choices: [], filled: 3 },
    { index: 2, header: 'Rate', suggestedType: 'NUMBER', choices: [], filled: 3 },
    { index: 3, header: 'Qty', suggestedType: 'NUMBER', choices: [], filled: 3 },
  ],
};

/** No categories yet: what the category fields section loads first. */
export const NO_CATEGORIES: CategorySummaryPage = {
  items: [],
  page: 0,
  size: 100,
  totalItems: 0,
  totalPages: 0,
};

export const ERRORS: ImportErrorPage = {
  items: [{ rowNumber: 4, field: 'price', message: 'Price "12.5O" is not a number like 12.50.' }],
  page: 0,
  size: 50,
  totalItems: 1,
  totalPages: 1,
};
