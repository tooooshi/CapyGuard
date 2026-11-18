import type React from 'react';
import { Lock, Settings as SettingsIcon, Unlock } from 'lucide-react';
import type { PolicyState } from '../../types/sentinel';

interface AndroidSettingsViewProps {
  policyState: PolicyState;
  onAttemptTamper: (actionName: string) => void;
  onOpenAccountabilityModal?: () => void;
}

export const AndroidSettingsView: React.FC<AndroidSettingsViewProps> = ({
  policyState,
  onAttemptTamper,
  onOpenAccountabilityModal,
}) => {
  return (
    <div className="flex-1 p-4 space-y-3 bg-[#141210] text-stone-200 text-xs">
      <div className="flex items-center gap-2 border-b border-stone-800 pb-2">
        <SettingsIcon className="w-4 h-4 text-stone-400" />
        <span className="font-semibold text-sm">Android App Info: CapyGuard</span>
      </div>

      <div className="p-3 bg-[#1c1917] border border-stone-800 rounded-xl space-y-1.5 text-xs font-mono">
        <div className="flex justify-between">
          <span className="text-stone-400">Package:</span>
          <span className="text-stone-300">com.sentinel.edge</span>
        </div>
        <div className="flex justify-between">
          <span className="text-stone-400">Partner Lock:</span>
          <span
            className={
              policyState.isAccountabilityArmed ? 'text-amber-400 font-bold' : 'text-stone-400'
            }
          >
            {policyState.isAccountabilityArmed ? `ARMED (${policyState.partnerName})` : 'DISABLED'}
          </span>
        </div>
      </div>

      {policyState.isAccountabilityArmed && (
        <div className="p-2.5 bg-amber-950/40 border border-amber-800/50 rounded-lg text-[11px] text-amber-300 flex items-center gap-2">
          <Lock className="w-4 h-4 shrink-0 text-amber-400" />
          <span>
            Locked by {policyState.partnerName}. Uninstall and Reset actions require partner PIN.
          </span>
        </div>
      )}

      <div className="space-y-2 pt-1">
        <button
          type="button"
          onClick={() => onAttemptTamper('Uninstall')}
          className="w-full py-2 px-3 bg-red-950/40 border border-red-800/60 rounded-lg text-red-300 text-xs flex items-center justify-between"
        >
          <span>Attempt Uninstall</span>
          <Lock className="w-3.5 h-3.5 text-red-400" />
        </button>
        <button
          type="button"
          onClick={() => onAttemptTamper('Force Stop')}
          className="w-full py-2 px-3 bg-stone-800 border border-stone-700 rounded-lg text-stone-300 text-xs flex items-center justify-between"
        >
          <span>Attempt Force Stop</span>
          <Lock className="w-3.5 h-3.5 text-amber-400" />
        </button>
        {policyState.isAccountabilityArmed && (
          <button
            type="button"
            onClick={onOpenAccountabilityModal}
            className="w-full py-2 px-3 bg-amber-900/60 hover:bg-amber-800/80 border border-amber-700/70 rounded-lg text-amber-200 text-xs flex items-center justify-between"
          >
            <span>Unlock with Partner Passcode</span>
            <Unlock className="w-3.5 h-3.5 text-amber-300" />
          </button>
        )}
      </div>
    </div>
  );
};
