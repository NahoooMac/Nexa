/**
 * Ethiopian banks and wallets: names, aliases, logos (public/banks/<key>.webp) and card colours.
 * Mirrors the Android app (BankDirectory.kt, BankLogo.kt, BankColors.kt) so account names like
 * "CBE (4321)" look the same on the web as on the phone.
 */
const normalize = (s: string) => s.trim().toLowerCase().replace(/[^a-z0-9+]/g, '');

const LIST: string[][] = [
  ['cbe', "CBE", "Commercial Bank of Ethiopia", "Commercial Bank Ethiopia", "ComBankEth"],
  ['development_bank', "Development Bank of Ethiopia", "DBE", "Development Bank"],
  ['awash', "Awash Bank", "Awash", "Awash International Bank"],
  ['dashen', "Dashen Bank", "Dashen"],
  ['wegagen', "Wegagen Bank", "Wegagen"],
  ['hibret', "Hibret Bank", "Hibret", "United Bank"],
  ['nib', "Nib International Bank", "Nib Bank", "NIB", "Nib Int Bank"],
  ['abyssinia', "Bank of Abyssinia", "Abyssinia Bank", "BOA", "Abyssinia"],
  ['zemen', "Zemen Bank", "Zemen"],
  ['anbesa', "Anbesa Bank", "Lion International Bank", "Lion Bank", "Anbesa"],
  ['cooperative', "Cooperative Bank of Oromia", "Coopbank", "Coop Bank", "CBO"],
  ['oromia', "Oromia Bank", "Oromia International Bank", "OIB"],
  ['bunna', "Bunna Bank", "Bunna"],
  ['berhan', "Berhan Bank", "Berhan"],
  ['abay', "Abay Bank", "Abay"],
  ['addis', "Addis Bank", "Addis International Bank", "AdIB"],
  ['enat', "Enat Bank", "Enat"],
  ['global', "Global Bank Ethiopia", "Global Bank", "Debub Global Bank"],
  ['zamzam', "ZamZam Bank", "ZamZam"],
  ['shabelle', "Shabelle Bank", "Shabelle"],
  ['goh', "Goh Betoch Bank", "Goh Betoch", "Goh Bank"],
  ['hijra', "Hijra Bank", "Hijra"],
  ['ahadu', "Ahadu Bank", "Ahadu"],
  ['siinqee', "Siinqee Bank", "Siinqee", "Sinqee Bank", "Sinqee"],
  ['tsedey', "Tsedey Bank", "Tsedey"],
  ['tsehay', "Tsehay Bank", "Tsehay"],
  ['amhara', "Amhara Bank", "Amhara"],
  ['gadaa', "Gadaa Bank", "Gadaa"],
  ['omo', "Omo Bank", "Omo"],
  ['sidama', "Sidama Bank", "Sidama"],
  ['rammis', "Rammis Bank", "Rammis"],
  ['siket', "Siket Bank", "Siket"],
  ['telebirr', "telebirr", "telebirr127", "127"],
  ['cbe_birr', "CBE Birr", "CBEBirr"],
  ['amole', "Amole", "Dashen Amole"],
  ['mpesa', "M-PESA", "MPESA", "M PESA"],
  ['hellocash', "HelloCash", "Hello Cash"],
  ['michu', "Michu", "Coop Michu"],
  ['ebirr', "E-Birr", "EBirr", "E Birr"],
];
const COLORS: Record<string, string> = {
   "abay": "#0C3C6C",
   "abyssinia": "#FCB40C",
   "addis": "#0C84E4",
   "ahadu": "#B40C3C",
   "amhara": "#0C549C",
   "amole": "#0C549C",
   "anbesa": "#2B2B2B",
   "awash": "#FC9C3C",
   "berhan": "#E4B40C",
   "bunna": "#540C24",
   "cbe": "#6B2C91",
   "cbe_birr": "#842484",
   "cooperative": "#0C9CE4",
   "dashen": "#243C6C",
   "development_bank": "#0C9C3C",
   "ebirr": "#249C54",
   "enat": "#C8102E",
   "gadaa": "#CC2424",
   "global": "#E4B424",
   "goh": "#3C3C9C",
   "hellocash": "#FC8424",
   "hibret": "#0CB4B4",
   "hijra": "#0C6CFC",
   "michu": "#0CB4FC",
   "mpesa": "#24B454",
   "nib": "#FCB40C",
   "omo": "#0CB4E4",
   "oromia": "#9CCC0C",
   "rammis": "#0C3C84",
   "shabelle": "#246C9C",
   "sidama": "#249C24",
   "siinqee": "#FC9C24",
   "siket": "#B4CC3C",
   "telebirr": "#0C6CB4",
   "tsedey": "#24B4B4",
   "tsehay": "#FCCC0C",
   "wegagen": "#FC6C24",
   "zamzam": "#0C8484",
   "zemen": "#FC0C0C"
  };
export const WALLETS = new Set(['telebirr', 'cbe_birr', 'amole', 'mpesa', 'hellocash', 'michu', 'ebirr']);

const byAlias = new Map<string, string>();
for (const [key, ...names] of LIST) for (const n of names) byAlias.set(normalize(n), key);

/** "CBE (4321)" → "cbe"; unknown institutions → null. */
export function bankKey(account?: string | null): string | null {
  if (!account) return null;
  const base = account.replace(/\s*\([^)]*\)\s*$/, '');
  return byAlias.get(normalize(base)) ?? null;
}
export const bankLogo = (account?: string | null) => { const k = bankKey(account); return k ? `/banks/${k}.webp` : null; };
const FALLBACK = ['#7C6CF2', '#2F9E8F', '#E07A3F', '#3D7BD9'];
export function bankColor(account: string): string {
  const k = bankKey(account);
  return (k && COLORS[k]) || FALLBACK[Math.abs([...account].reduce((a, c) => (a * 31 + c.charCodeAt(0)) | 0, 7)) % FALLBACK.length];
}
/** Dark text on bright cards (yellow, orange), white text on dark ones. */
export function cardTextColor(hex: string): string {
  const n = parseInt(hex.slice(1), 16), r = (n >> 16) & 255, g = (n >> 8) & 255, b = n & 255;
  const lin = (c: number) => { c /= 255; return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4; };
  return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b) > 0.38 ? '#111111' : '#FFFFFF';
}
