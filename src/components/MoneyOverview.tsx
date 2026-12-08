import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowDownLeft, ArrowUpRight, Eye, EyeOff, Wallet, Target, Bell, Smartphone } from 'lucide-react';
import { dbHelpers } from '../lib/db';
import { bankLogo } from '../lib/banks';
import { formatETB, splitETB } from '../lib/money';
import BankCard, { type FinanceAccount } from './BankCard';

type Tx = { id: string; title: string; amount: number; type: string; category?: string; date: string; account?: string; source?: string; balanceAfter?: number | null; fee?: number };
const CHOICES = ['Today', 'This month', 'Last month', 'All time'] as const;
type Choice = typeof CHOICES[number];

function inChoice(iso: string, c: Choice): boolean {
  if (c === 'All time') return true;
  const d = new Date(iso), now = new Date();
  if (c === 'Today') return d.toDateString() === now.toDateString();
  const start = new Date(now.getFullYear(), now.getMonth() + (c === 'Last month' ? -1 : 0), 1);
  const end = new Date(start.getFullYear(), start.getMonth() + 1, 1);
  return d >= start && d < end;
}

/** Account balances: from financeAccounts (synced by the NEXA Android app), else the latest balance seen in phone transactions. */
function useAccounts(transactions: Tx[]): FinanceAccount[] {
  const [cloud, setCloud] = useState<FinanceAccount[]>([]);
  useEffect(() => { try { return dbHelpers.subscribeToFinanceAccounts(a => setCloud(a as FinanceAccount[])); } catch { return undefined; } }, []);
  return useMemo(() => {
    if (cloud.length) return [...cloud].sort((a, b) => b.balance - a.balance);
    const latest = new Map<string, Tx>();
    for (const t of transactions) {
      if (t.source !== 'phone' || !t.account || t.balanceAfter == null) continue;
      const cur = latest.get(t.account);
      if (!cur || t.date > cur.date) latest.set(t.account, t);
    }
    return [...latest.values()].map(t => ({ name: t.account!, balance: Number(t.balanceAfter), lastActivity: t.date })).sort((a, b) => b.balance - a.balance);
  }, [cloud, transactions]);
}

export default function MoneyOverview({ transactions }: { transactions: Tx[] }) {
  const accounts = useAccounts(transactions);
  const [choice, setChoice] = useState<Choice>(() => (CHOICES as readonly string[]).includes(localStorage.getItem('nexa-period') || '') ? localStorage.getItem('nexa-period') as Choice : 'This month');
  const [hidden, setHidden] = useState(() => localStorage.getItem('nexa-hide') === '1');
  const scoped = transactions.filter(t => t.date && inChoice(t.date, choice));
  const moneyIn = scoped.filter(t => t.type === 'income').reduce((a, t) => a + (Number(t.amount) || 0), 0);
  const moneyOut = scoped.filter(t => t.type === 'expense').reduce((a, t) => a + (Number(t.amount) || 0), 0)
    + scoped.filter(t => t.type !== 'expense').reduce((a, t) => a + (Number(t.fee) || 0), 0);
  const net = transactions.reduce((a, t) => a + (t.type === 'income' ? t.amount : t.type === 'expense' ? -t.amount : 0), 0);
  // Accounts switched off on the phone ("Count in total") stay out, so a wallet isn't counted twice.
  const total = accounts.length ? accounts.filter(c => c.countInTotal !== false).reduce((a, c) => a + c.balance, 0) : net;
  const { whole, cents } = splitETB(total);
  const latest = [...transactions].sort((a, b) => (a.date < b.date ? 1 : -1)).slice(0, 5);
  const pick = (c: Choice) => { setChoice(c); localStorage.setItem('nexa-period', c); };
  const toggle = () => setHidden(h => { localStorage.setItem('nexa-hide', h ? '0' : '1'); return !h; });

  return (
    <section className="flex flex-col gap-5">
      <div>
        <div className="flex items-center gap-2 text-[var(--color-text-muted)] text-[15px]">
          Total balance
          <button onClick={toggle} aria-label={hidden ? 'Show amounts' : 'Hide amounts'}>{hidden ? <EyeOff size={16} /> : <Eye size={16} />}</button>
        </div>
        <div className="text-[40px] font-bold leading-tight mt-1">
          {hidden ? 'ETB ••••' : <><span className="text-xl text-white/75">ETB </span>{whole}<span className="text-2xl text-white/45 font-medium">.{cents}</span></>}
        </div>
        <div className="flex gap-2 overflow-x-auto scrollbar-hide mt-3">
          {CHOICES.map(c => (
            <button key={c} onClick={() => pick(c)} className={`px-3.5 py-1.5 rounded-full text-xs font-semibold whitespace-nowrap transition-colors ${c === choice ? 'bg-[var(--color-primary)] text-[#111111]' : 'bg-[var(--color-surface)] text-[var(--color-text-muted)]'}`}>{c}</button>
          ))}
        </div>
        <div className="flex gap-5 mt-3 text-[13px]">
          <span className="flex items-center gap-1 text-[var(--color-text-muted)]"><ArrowDownLeft size={14} className="text-[var(--color-primary)]" />In <b className="text-white font-semibold">{hidden ? '••••' : formatETB(moneyIn)}</b></span>
          <span className="flex items-center gap-1 text-[var(--color-text-muted)]"><ArrowUpRight size={14} className="text-[#B8B4FA]" />Out <b className="text-white font-semibold">{hidden ? '••••' : formatETB(moneyOut)}</b></span>
        </div>
      </div>

      <div className="flex gap-2.5 overflow-x-auto scrollbar-hide">
        {[{ to: '/budget', icon: Wallet, label: 'Budget' }, { to: '/goals', icon: Target, label: 'Goals' }, { to: '/reminders', icon: Bell, label: 'Reminders' }].map(p => (
          <Link key={p.to} to={p.to} className="flex items-center gap-2.5 pl-1.5 pr-4 py-1.5 rounded-full bg-[var(--color-surface)] border border-[var(--color-border)] whitespace-nowrap">
            <span className="w-8 h-8 rounded-full border-[1.5px] border-white/70 flex items-center justify-center"><p.icon size={15} /></span>
            <span className="text-sm font-semibold">{p.label}</span>
          </Link>
        ))}
      </div>

      <div>
        <div className="flex items-center justify-between mb-3">
          <h2 className="text-lg font-bold">My Cards</h2>
          <Link to="/budget" className="text-sm font-semibold text-[var(--color-primary)]">See all</Link>
        </div>
        <div className="flex gap-3 overflow-x-auto scrollbar-hide pb-1">
          {accounts.length ? accounts.map(a => <BankCard key={a.name} account={a} hidden={hidden} />) : (
            <div className="shrink-0 w-[300px] h-[182px] rounded-[26px] bg-[var(--color-surface-2)] flex flex-col items-center justify-center text-center px-6 gap-2">
              <span className="w-11 h-11 rounded-full bg-[var(--color-primary)] text-[#111111] flex items-center justify-center"><Smartphone size={20} /></span>
              <span className="font-semibold text-sm">Your bank cards appear here</span>
              <span className="text-xs text-[var(--color-text-muted)]">Sign in to the NEXA Android app with this account to sync your bank SMS.</span>
            </div>
          )}
        </div>
      </div>

      <div className="rounded-t-[28px] rounded-b-[22px] bg-white text-[#111111] px-5 pt-2.5 pb-3">
        <div className="mx-auto w-11 h-1 rounded-full bg-[#DADADA]" />
        <div className="flex items-center justify-between pt-3.5 pb-1.5">
          <h2 className="text-[17px] font-bold">Latest Transactions</h2>
          <Link to="/budget" className="text-[13px] text-[#6B6B6B]">See all</Link>
        </div>
        {latest.length === 0 && <p className="text-[13px] text-[#8A8A8A] py-3">No transactions yet.</p>}
        {latest.map(t => {
          const logo = bankLogo(t.account);
          const incoming = t.type === 'income';
          return (
            <div key={t.id} className="flex items-center gap-3 py-2.5">
              <div className="w-[46px] h-[46px] rounded-full bg-[#F2F2F2] flex items-center justify-center shrink-0 overflow-hidden">
                {logo ? <img src={logo} alt="" className="w-[30px] h-[30px] rounded-lg bg-white object-contain" /> : <span className="font-black text-sm text-[#555]">{(t.title || '?')[0].toUpperCase()}</span>}
              </div>
              <div className="flex-1 min-w-0">
                <div className="font-bold text-[15px] truncate">{t.title}</div>
                <div className="text-xs text-[#8A8A8A] truncate">{[t.account?.replace(/\s*\([^)]*\)\s*$/, '') || t.category, new Date(t.date).toLocaleDateString('en-US', { month: 'short', day: 'numeric' })].filter(Boolean).join(' • ')}</div>
              </div>
              <div className={`font-bold text-sm whitespace-nowrap ${incoming ? 'text-[#1E9E55]' : ''}`}>
                {hidden ? 'ETB ••••' : `${incoming ? '+ ' : t.type === 'expense' ? '− ' : ''}${formatETB(t.amount)}`}
              </div>
            </div>
          );
        })}
      </div>
    </section>
  );
}
