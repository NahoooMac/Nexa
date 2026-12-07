/** Ethiopian Birr formatting. */
const two = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
export function formatETB(value: number, opts: { decimals?: boolean; sign?: boolean } = {}): string {
  const n = Number.isFinite(value) ? value : 0;
  const s = two.format(Math.abs(n));
  const body = opts.decimals === false ? s.split('.')[0] : s;
  return `${n < 0 ? '−' : opts.sign && n > 0 ? '+' : ''}ETB ${body}`;
}
/** Whole part and decimals separately, for the big "ETB 367,289.00" style. */
export function splitETB(value: number): { whole: string; cents: string } {
  const [w, c] = two.format(Math.abs(value)).split('.');
  return { whole: `${value < 0 ? '−' : ''}${w}`, cents: c };
}
