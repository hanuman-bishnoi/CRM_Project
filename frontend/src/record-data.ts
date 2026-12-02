export type Row = Record<string, unknown>;
export type Collection = Row[] | { content?: Row[]; totalElements?: number };
export const rowsFrom = (value?: Collection) => Array.isArray(value) ? value : value?.content ?? [];
export const titleCase = (text: string) => text.replaceAll('_', ' ').toLowerCase().replace(/\b\w/g, (letter) => letter.toUpperCase());

export function display(value: unknown, key = '') {
  if (value == null || value === '') return '—';
  if (typeof value === 'boolean') return value ? 'Yes' : 'No';
  if (typeof value === 'number' && /^(total|grandTotal|stockValue|mrp|targetValue|achievedValue|value|budget)$/.test(key))
    return new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' }).format(value);
  if (typeof value !== 'string') return typeof value === 'number' ? value : '—';
  if (/^\d{4}-\d\d-\d\d$/.test(value)) return value.split('-').reverse().join('/');
  if (/^\d{4}-\d\d-\d\dT/.test(value)) {
    const date = new Date(value);
    if (!Number.isNaN(date.getTime())) return new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium', timeStyle: 'short' }).format(date);
  }
  return value;
}
