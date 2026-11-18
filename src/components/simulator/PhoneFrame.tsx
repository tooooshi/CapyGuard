import type React from 'react';
import { Battery, ShieldCheck, Wifi } from 'lucide-react';

export type SimulatedAppId = 'chrome' | 'social' | 'reddit' | 'capyguard' | 'settings';

interface PhoneFrameProps {
  activeApp: SimulatedAppId;
  isHomeShown: boolean;
  onNavigateBack: () => void;
  onNavigateHome: () => void;
  onCycleApps: () => void;
  children: React.ReactNode;
}

const APP_METADATA: Record<
  SimulatedAppId,
  { badge: string; badgeClass: string; title: string; packageName: string }
> = {
  chrome: {
    badge: 'C',
    badgeClass: 'bg-amber-600 text-stone-950',
    title: 'Chrome',
    packageName: 'com.android.chrome',
  },
  social: {
    badge: 'S',
    badgeClass: 'bg-pink-600 text-white',
    title: 'Social',
    packageName: 'com.instagram.android',
  },
  reddit: {
    badge: 'R',
    badgeClass: 'bg-orange-600 text-white',
    title: 'Reddit',
    packageName: 'com.reddit.frontpage',
  },
  capyguard: {
    badge: 'CG',
    badgeClass: 'bg-amber-500 text-stone-950',
    title: 'CapyGuard',
    packageName: 'com.sentinel.edge',
  },
  settings: {
    badge: '⚙',
    badgeClass: 'bg-stone-700 text-stone-100',
    title: 'Settings',
    packageName: 'com.android.settings',
  },
};

export const PhoneFrame: React.FC<PhoneFrameProps> = ({
  activeApp,
  isHomeShown,
  onNavigateBack,
  onNavigateHome,
  onCycleApps,
  children,
}) => {
  const meta = APP_METADATA[activeApp];

  return (
    <div className="relative w-[340px] sm:w-[360px] h-[720px] bg-[#0c0a09] rounded-[44px] p-3 shadow-2xl ring-1 ring-stone-800 shadow-black/80 border-4 border-stone-800 flex flex-col justify-between">
      {/* Dynamic Island / Earpiece speaker & punch-hole camera */}
      <div className="absolute top-4 left-1/2 -translate-x-1/2 w-28 h-4 bg-black rounded-full flex items-center justify-center gap-2 z-40">
        <div className="w-2.5 h-2.5 rounded-full bg-stone-900 ring-1 ring-stone-800" />
        <div className="w-1.5 h-1.5 rounded-full bg-stone-800" />
      </div>

      {/* Inner Screen Display */}
      <div className="relative w-full h-full bg-[#141210] rounded-[34px] overflow-hidden flex flex-col text-stone-100 select-none">
        {/* Android Status Bar */}
        <div className="h-7 px-5 pt-1.5 flex items-center justify-between text-[11px] font-mono text-stone-400 bg-[#0c0a09]/95 z-30 shrink-0">
          <span>12:45</span>
          <div className="flex items-center gap-1.5">
            <span className="flex items-center gap-1 text-[10px] text-emerald-400 font-sans">
              <ShieldCheck className="w-3 h-3 text-emerald-400" />
              <span>CapyGuard</span>
            </span>
            <Wifi className="w-3 h-3 text-stone-400" />
            <Battery className="w-3.5 h-3.5 text-stone-400" />
          </div>
        </div>

        {/* App Top Toolbar (when not home) */}
        {!isHomeShown && (
          <div className="h-11 bg-[#0c0a09]/90 border-b border-stone-800 px-3 flex items-center justify-between z-20 shrink-0">
            <div className="flex items-center gap-2 truncate">
              <div
                className={`w-5 h-5 rounded flex items-center justify-center text-[10px] font-bold ${meta.badgeClass}`}
              >
                {meta.badge}
              </div>
              <span className="text-xs font-semibold text-stone-200">{meta.title}</span>
            </div>
            <span className="text-[10px] font-mono text-stone-400">{meta.packageName}</span>
          </div>
        )}

        {/* Main Viewport Content */}
        <div className="relative flex-1 overflow-y-auto bg-[#141210] flex flex-col">
          {children}
        </div>

        {/* Android Navigation Bar (Back, Home, Recents) */}
        <div className="h-8 bg-[#0c0a09] px-8 flex items-center justify-around z-30 shrink-0 border-t border-stone-800/80">
          <button
            type="button"
            onClick={onNavigateBack}
            className="text-stone-400 hover:text-stone-200 text-xs px-3 py-1"
            title="Back"
            aria-label="Back"
          >
            ◀
          </button>
          <button
            type="button"
            onClick={onNavigateHome}
            className="text-stone-400 hover:text-stone-200 text-sm px-3 py-1"
            title="Home"
            aria-label="Home"
          >
            ●
          </button>
          <button
            type="button"
            onClick={onCycleApps}
            className="text-stone-400 hover:text-stone-200 text-xs px-3 py-1"
            title="Switch App"
            aria-label="Switch App"
          >
            ■
          </button>
        </div>
      </div>
    </div>
  );
};
