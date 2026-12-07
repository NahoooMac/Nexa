import { ArrowUpRight, Lock, Wallet } from 'lucide-react';
import { FINANCE_INTENT } from '../lib/nativeFinance';

// A fixed, parameter-free deep link only opens the local Android finance screen.
// Never send a user ID, token, SMS, bank balance or transaction in this link.
const FINANCE_REPOSITORY = 'https://github.com/NahoooMac/Nexa';

export default function NativeFinanceCard() {
  const isAndroid = /Android/i.test(navigator.userAgent);

  return (
    <section className="rounded-3xl p-5 bg-gradient-to-br from-indigo-900/60 to-purple-900/60 border border-purple-500/25 shadow-lg">
      <div className="flex items-start gap-3">
        <div className="w-11 h-11 rounded-2xl bg-purple-500/20 flex items-center justify-center shrink-0">
          <Wallet size={22} className="text-purple-300" />
        </div>
        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-2 flex-wrap">
            <h2 className="text-lg font-black text-white">Budget · Private Finance</h2>
            <span className="text-[10px] uppercase tracking-wider font-bold text-emerald-300 flex items-center gap-1"><Lock size={11} /> Your account only</span>
          </div>
          <p className="text-sm text-slate-200/80 mt-1">Track Ethiopian bank SMS, ETB balances, fees, loans and transfers in the NEXA Android app.</p>
          <p className="text-xs text-slate-300/80 mt-2">When you sign in to the NEXA app and keep sync on, its bank transactions and balances appear here under your account. Goals, tasks and reminders sync both ways.</p>
        </div>
      </div>
      <div className="mt-4 flex flex-wrap items-center gap-3">
        {isAndroid && <a href={FINANCE_INTENT} className="inline-flex justify-center items-center gap-2 px-4 py-3 bg-gradient-to-r from-indigo-500 to-purple-600 rounded-2xl text-sm text-white font-bold">
          Open Budget <ArrowUpRight size={16} />
        </a>}
        <a href={FINANCE_REPOSITORY} target="_blank" rel="noopener noreferrer" className="text-xs font-semibold text-purple-200 underline underline-offset-4">
          Android app & installation
        </a>
      </div>
      <p className="mt-3 text-xs text-slate-300/80">{isAndroid ? 'If Budget does not open, install the Android version first.' : 'SMS tracking requires the native Android app; it is not available in a browser.'}</p>
    </section>
  );
}
