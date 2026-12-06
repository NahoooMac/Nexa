import { ArrowUpRight, Lock, Wallet } from 'lucide-react';

// A fixed, parameter-free deep link only opens the local Android finance screen.
// Never send a user ID, token, SMS, bank balance or transaction in this link.
const FINANCE_INTENT = 'intent://open#Intent;scheme=nexa-finance;package=com.nexa.finance;end';
const FINANCE_REPOSITORY = 'https://github.com/NahoooMac/Nexa';

export default function NativeFinanceCard() {
  const isAndroid = /Android/i.test(navigator.userAgent);

  return (
    <section className="rounded-3xl p-5 bg-gradient-to-br from-emerald-950/80 to-teal-950/50 border border-emerald-500/25 shadow-lg">
      <div className="flex items-start gap-3">
        <div className="w-11 h-11 rounded-2xl bg-emerald-500/20 flex items-center justify-center shrink-0">
          <Wallet size={22} className="text-emerald-300" />
        </div>
        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-2 flex-wrap">
            <h2 className="text-lg font-black text-white">Private Finance</h2>
            <span className="text-[10px] uppercase tracking-wider font-bold text-emerald-300 flex items-center gap-1"><Lock size={11} /> On device</span>
          </div>
          <p className="text-sm text-emerald-100/70 mt-1">Track Ethiopian bank SMS, ETB balances, fees, loans and transfers in the NEXA Android app.</p>
          <p className="text-xs text-emerald-100/60 mt-2">Bank records are stored only on your phone. They never sync to this web budget or AI insights.</p>
        </div>
      </div>
      <div className="mt-4 flex flex-wrap items-center gap-3">
        {isAndroid && <a href={FINANCE_INTENT} className="inline-flex justify-center items-center gap-2 px-4 py-3 bg-emerald-500 hover:bg-emerald-400 rounded-2xl text-sm text-slate-950 font-bold">
          Open Android finance <ArrowUpRight size={16} />
        </a>}
        <a href={FINANCE_REPOSITORY} target="_blank" rel="noopener noreferrer" className="text-xs font-semibold text-emerald-200 underline underline-offset-4">
          Android app & installation
        </a>
      </div>
      <p className="mt-3 text-xs text-emerald-100/60">{isAndroid ? 'If the app does not open, install the Android version first.' : 'SMS tracking requires the native Android app; it is not available in a browser.'}</p>
    </section>
  );
}
