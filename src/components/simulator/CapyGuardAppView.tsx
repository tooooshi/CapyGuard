import type React from 'react';
import { Flame, Lock } from 'lucide-react';
import capybaraShieldEmblem from '../../assets/images/capybara_shield_emblem_1794195910414.jpg';
import type { PolicyState, StoredEmbedding } from '../../types/sentinel';

export interface ZenGuardToggles {
  incognitoGuard: boolean;
  nightOwlMode: boolean;
  socialFeedShield: boolean;
  targetedElementCover: boolean;
  settingsSelfDefense: boolean;
  dnsSinkhole: boolean;
}

interface CapyGuardAppViewProps {
  policyState: PolicyState;
  vectorStore: StoredEmbedding[];
  zenStreakDays: number;
  zenGuards: ZenGuardToggles;
  onToggleGuard: (key: keyof ZenGuardToggles) => void;
  onOpenAccountabilityModal?: () => void;
  onOpenFeedback: () => void;
}

const GUARD_ITEMS: { key: keyof ZenGuardToggles; label: string; detail: string }[] = [
  { key: 'incognitoGuard', label: 'Incognito Guard', detail: 'Block private tabs' },
  { key: 'nightOwlMode', label: 'Night Owl', detail: 'Stricter 23:00–06:00' },
  { key: 'socialFeedShield', label: 'Social Feed Shield', detail: 'Alt-text & visual scan' },
  { key: 'targetedElementCover', label: 'Targeted Element Cover', detail: 'Cover flagged media, keep scrolling' },
  { key: 'settingsSelfDefense', label: 'Settings Self-Defense', detail: 'Guard app info' },
  { key: 'dnsSinkhole', label: 'DNS Sinkhole 1.1.1.3', detail: 'Local family VPN' },
];

export const CapyGuardAppView: React.FC<CapyGuardAppViewProps> = ({
  policyState,
  vectorStore,
  zenStreakDays,
  zenGuards,
  onToggleGuard,
  onOpenAccountabilityModal,
  onOpenFeedback,
}) => {
  return (
    <div className="flex-1 flex flex-col p-4 space-y-3 bg-[#141210] text-xs text-stone-200 overflow-y-auto">
      <div className="flex items-center justify-between border-b border-stone-800 pb-2.5">
        <div className="flex items-center gap-2">
          <div className="w-6 h-6 rounded-lg overflow-hidden border border-amber-600/60">
            <img
              src={capybaraShieldEmblem}
              alt="CapyGuard"
              className="w-full h-full object-cover"
            />
          </div>
          <span className="font-bold text-amber-100 text-sm">CapyGuard Zen Shield</span>
        </div>
        <span className="px-2 py-0.5 rounded text-[10px] font-mono bg-emerald-950 text-emerald-400 border border-emerald-800">
          PROTECTED
        </span>
      </div>

      {/* Zen Streak Counter */}
      <div className="p-3 bg-gradient-to-r from-amber-950/50 to-[#1c1917] border border-amber-700/50 rounded-xl flex items-center justify-between">
        <div className="flex items-center gap-2.5">
          <div className="w-8 h-8 rounded-lg bg-amber-600/20 border border-amber-500/40 flex items-center justify-center text-amber-400">
            <Flame className="w-4 h-4" />
          </div>
          <div>
            <div className="text-[11px] text-amber-200 font-semibold">Zen Focus Streak</div>
            <div className="text-[10px] text-stone-400">Unbroken on-device protection</div>
          </div>
        </div>
        <span className="text-base font-mono font-bold text-amber-300">{zenStreakDays}d</span>
      </div>

      {/* Status Box */}
      <div className="p-3 bg-[#1c1917] border border-amber-900/40 rounded-xl space-y-1.5 font-mono">
        <div className="flex justify-between">
          <span className="text-stone-400 font-sans">Device Owner:</span>
          <span className="text-emerald-400 font-bold">ACTIVE (dpm)</span>
        </div>
        <div className="flex justify-between">
          <span className="text-stone-400 font-sans">Accountability Partner:</span>
          <span
            className={
              policyState.isAccountabilityArmed ? 'text-amber-400 font-bold' : 'text-stone-400'
            }
          >
            {policyState.isAccountabilityArmed ? `ARMED (${policyState.partnerName})` : 'UNARMED'}
          </span>
        </div>
        <div className="flex justify-between">
          <span className="text-stone-400 font-sans">Vector Memories:</span>
          <span className="text-amber-300 font-bold">{vectorStore.length} records</span>
        </div>
      </div>

      {/* Smart Zen Guard Toggles */}
      <div className="p-3 bg-[#1c1917] border border-stone-800 rounded-xl space-y-2">
        <div className="flex items-center justify-between">
          <span className="font-semibold text-amber-200 text-xs">Smart Zen Guards</span>
          <span className="text-[10px] font-mono text-stone-400">{GUARD_ITEMS.length} Layers</span>
        </div>
        <div className="space-y-1.5">
          {GUARD_ITEMS.map((item) => {
            const enabled = zenGuards[item.key];
            return (
              <div
                key={item.key}
                className="flex items-center justify-between py-1 border-b border-stone-800/60 last:border-b-0"
              >
                <div>
                  <div className="text-[11px] font-medium text-stone-200">{item.label}</div>
                  <div className="text-[10px] text-stone-400">{item.detail}</div>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={enabled}
                  aria-label={`Toggle ${item.label}`}
                  onClick={() => onToggleGuard(item.key)}
                  className={`px-2 py-0.5 rounded text-[10px] font-mono font-bold transition-colors ${
                    enabled
                      ? 'bg-emerald-950 text-emerald-300 border border-emerald-700/60'
                      : 'bg-stone-800 text-stone-400 border border-stone-700'
                  }`}
                >
                  {enabled ? 'ON' : 'OFF'}
                </button>
              </div>
            );
          })}
        </div>
      </div>

      {/* Accountability Partner Card */}
      <div className="p-3 bg-[#1c1917] border border-amber-800/40 rounded-xl space-y-2">
        <div className="flex items-center justify-between">
          <span className="font-semibold text-amber-200 block text-xs">Accountability Lockout</span>
          <Lock className="w-3.5 h-3.5 text-amber-400" />
        </div>
        <p className="text-stone-400 text-[11px] leading-relaxed">
          {policyState.isAccountabilityArmed
            ? `Locked by ${policyState.partnerName}. Uninstall and system resets are permanently locked without partner PIN.`
            : 'Lock anti-tamper controls so only a trusted partner with their secret passcode can unlock or reset the app.'}
        </p>
        <button
          type="button"
          onClick={onOpenAccountabilityModal}
          className="w-full py-1.5 bg-amber-600 hover:bg-amber-500 text-stone-950 rounded font-semibold text-xs transition-colors flex items-center justify-center gap-1.5"
        >
          <Lock className="w-3.5 h-3.5" />
          <span>
            {policyState.isAccountabilityArmed ? 'Enter Partner Passcode' : 'Configure Partner Lock'}
          </span>
        </button>
      </div>

      {/* Feedback Review Card */}
      <div className="p-3 bg-[#1c1917] border border-stone-800 rounded-xl space-y-2">
        <span className="font-semibold text-stone-200 block">Feedback Calibration</span>
        <button
          type="button"
          onClick={onOpenFeedback}
          className="w-full py-2 bg-stone-800 hover:bg-stone-700 text-stone-200 rounded font-medium text-xs transition-colors"
        >
          Open Feedback Dialog
        </button>
      </div>
    </div>
  );
};
