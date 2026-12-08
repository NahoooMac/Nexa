import { Nfc } from 'lucide-react';
import { bankColor, bankKey, bankLogo, cardTextColor, WALLETS } from '../lib/banks';
import { splitETB } from '../lib/money';

export type FinanceAccount = { name: string; balance: number; lastActivity?: string | null; countInTotal?: boolean };

const initials = (name: string) => name.split(/[\s(]+/).filter(w => /^[A-Za-z]/.test(w)).slice(0, 2).map(w => w[0].toUpperCase()).join('') || 'B';
const shade = (hex: string, amt: number) => {
  const n = parseInt(hex.slice(1), 16);
  const f = (c: number) => Math.round(amt >= 0 ? c + (255 - c) * amt : c * (1 + amt));
  return `rgb(${f((n >> 16) & 255)}, ${f((n >> 8) & 255)}, ${f(n & 255)})`;
};

/** A bank account as a payment card in the bank's colours with its logo (same design as the Android app). */
export default function BankCard({ account, hidden = false, className = '' }: { account: FinanceAccount; hidden?: boolean; className?: string }) {
  const color = bankColor(account.name);
  const text = cardTextColor(color);
  const logo = bankLogo(account.name);
  const key = bankKey(account.name);
  const digits = account.name.match(/\((\d{3,4})\)/)?.[1];
  const name = account.name.replace(/\s*\([^)]*\)\s*$/, '');
  const { whole, cents } = splitETB(account.balance);
  const updated = account.lastActivity ? new Date(account.lastActivity) : null;
  return (
    <div className={`relative shrink-0 w-[300px] h-[182px] rounded-[26px] overflow-hidden p-5 flex flex-col ${className}`}
      style={{ background: `linear-gradient(135deg, ${shade(color, 0.12)}, ${color} 50%, ${shade(color, -0.28)})`, color: text }}>
      <div className="absolute rounded-full" style={{ width: 330, height: 330, right: -150, bottom: -190, background: 'rgba(255,255,255,0.10)' }} />
      <div className="absolute rounded-full border-2" style={{ width: 230, height: 230, right: -110, bottom: -150, borderColor: 'rgba(255,255,255,0.08)' }} />
      <div className="relative flex items-center gap-2.5">
        <div className="w-[38px] h-[38px] rounded-[11px] bg-white flex items-center justify-center overflow-hidden">
          {logo ? <img src={logo} alt={name} className="w-full h-full object-contain p-1" /> : <span className="font-black text-sm" style={{ color }}>{initials(name)}</span>}
        </div>
        <span className="flex-1 font-semibold text-sm truncate">{name}</span>
        <Nfc size={20} style={{ opacity: 0.8 }} />
      </div>
      <div className="relative mt-auto flex items-center gap-3">
        <div className="w-[34px] h-[26px] rounded-[5px] relative" style={{ background: 'linear-gradient(135deg,#F3D27A,#C9A23F)' }}>
          <div className="absolute inset-x-0 top-1/3 h-px bg-black/40" /><div className="absolute inset-x-0 top-2/3 h-px bg-black/40" />
          <div className="absolute left-[32%] top-[20%] w-[36%] h-[60%] rounded-[3px] border border-black/40" />
        </div>
        <span className="font-semibold tracking-[0.12em] text-[15px]">{digits ? `****  ****  ****  ${digits}` : key && WALLETS.has(key) ? 'Mobile wallet' : 'Account'}</span>
      </div>
      <div className="relative mt-3 flex items-end">
        <div className="flex-1">
          <div className="text-[11px] opacity-75">Balance</div>
          {hidden ? <div className="text-[22px] font-bold">ETB ••••</div> : (
            <div className="text-[22px] font-bold leading-tight"><span className="text-xs opacity-75">ETB </span>{whole}<span className="text-sm opacity-50 font-medium">.{cents}</span></div>
          )}
        </div>
        <div className="text-right">
          <div className="text-[10px] font-bold tracking-[0.15em] opacity-75">{key && WALLETS.has(key) ? 'WALLET' : 'DEBIT'}</div>
          <div className="text-sm font-semibold">{updated ? `${String(updated.getMonth() + 1).padStart(2, '0')}/${String(updated.getFullYear()).slice(2)}` : '--/--'}</div>
        </div>
      </div>
    </div>
  );
}
