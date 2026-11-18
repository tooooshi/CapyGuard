import type React from 'react';
import { useState } from 'react';
import {
  Lock,
  Unlock,
  KeyRound,
  X,
  CheckCircle2,
  AlertTriangle,
  History,
  ShieldCheck
} from 'lucide-react';
import { useEscapeKey } from '../hooks/useEscapeKey';

interface AccountabilityLockoutModalProps {
  isOpen: boolean;
  onClose: () => void;
  isArmed: boolean;
  partnerName: string;
  onArmLockdown: (passcode: string, partnerName: string) => void;
  onDisarmLockdown: (passcode: string) => boolean;
  auditLogs: { timestamp: number; action: string; success: boolean; details: string }[];
}

export const AccountabilityLockoutModal: React.FC<AccountabilityLockoutModalProps> = ({
  isOpen,
  onClose,
  isArmed,
  partnerName,
  onArmLockdown,
  onDisarmLockdown,
  auditLogs
}) => {
  const [passcodeInput, setPasscodeInput] = useState('');
  const [partnerInput, setPartnerInput] = useState(partnerName || 'Trusted Partner');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [activeTab, setActiveTab] = useState<'action' | 'logs'>('action');

  useEscapeKey(isOpen, onClose);

  if (!isOpen) return null;

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);
    setSuccessMessage(null);

    if (passcodeInput.length < 4) {
      setErrorMessage('Passcode must be at least 4 digits.');
      return;
    }

    if (isArmed) {
      // Attempt disarm
      const verified = onDisarmLockdown(passcodeInput);
      if (verified) {
        setSuccessMessage('Partner passcode verified! Anti-tamper restrictions disarmed.');
        setPasscodeInput('');
        setTimeout(() => onClose(), 1500);
      } else {
        setErrorMessage('Incorrect partner passcode. Action logged to audit trail.');
      }
    } else {
      // Arm lockdown
      onArmLockdown(passcodeInput, partnerInput);
      setSuccessMessage(`Accountability Lockdown Armed by ${partnerInput}. System reset and uninstall are strictly locked.`);
      setPasscodeInput('');
      setTimeout(() => onClose(), 1500);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/80 backdrop-blur-sm animate-in fade-in duration-150">
      <div 
        data-testid="accountability-modal"
        className="w-full max-w-lg bg-[#1c1917] border border-amber-900/60 rounded-2xl shadow-2xl overflow-hidden flex flex-col text-stone-100"
        role="dialog"
        aria-modal="true"
      >
        {/* Header */}
        <div className="flex items-center justify-between px-5 py-4 border-b border-stone-800 bg-[#141210]">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-lg bg-amber-600/20 border border-amber-500/40 flex items-center justify-center text-amber-400">
              <KeyRound className="w-4 h-4" />
            </div>
            <div>
              <h3 className="text-sm font-semibold text-amber-100">
                {isArmed ? 'Partner Passcode Challenge' : 'Arm Accountability Partner Lock'}
              </h3>
              <p className="text-[11px] text-stone-400">
                {isArmed 
                  ? `Locked by ${partnerName} · Passcode required to modify or uninstall`
                  : 'Require a trusted friend or sponsor to set the unlock code'}
              </p>
            </div>
          </div>
          <button 
            type="button"
            data-testid="accountability-modal-close"
            aria-label="Close Accountability Modal"
            onClick={onClose}
            className="p-1 text-stone-400 hover:text-white rounded-lg hover:bg-stone-800 transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Tab switch */}
        <div className="flex border-b border-stone-800 bg-[#181513] px-5 text-xs font-medium">
          <button
            type="button"
            onClick={() => setActiveTab('action')}
            className={`py-2.5 px-3 border-b-2 transition-colors ${
              activeTab === 'action' ? 'border-amber-500 text-amber-300 font-semibold' : 'border-transparent text-stone-400 hover:text-stone-200'
            }`}
          >
            {isArmed ? 'Unlock with Passcode' : 'Configure Lockout'}
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('logs')}
            className={`py-2.5 px-3 border-b-2 transition-colors flex items-center gap-1.5 ${
              activeTab === 'logs' ? 'border-amber-500 text-amber-300 font-semibold' : 'border-transparent text-stone-400 hover:text-stone-200'
            }`}
          >
            <History className="w-3.5 h-3.5" />
            <span>Audit Trail ({auditLogs.length})</span>
          </button>
        </div>

        {/* Body */}
        <div className="p-5 space-y-4">
          {activeTab === 'action' ? (
            <form onSubmit={handleSubmit} className="space-y-4">
              {/* Context Banner */}
              <div className={`p-3 rounded-xl border text-xs leading-relaxed space-y-1 ${
                isArmed
                  ? 'bg-amber-950/30 border-amber-800/50 text-amber-200/90'
                  : 'bg-stone-900 border-stone-800 text-stone-300'
              }`}>
                <div className="flex items-center gap-1.5 font-semibold text-amber-300">
                  {isArmed ? <Lock className="w-4 h-4" /> : <ShieldCheck className="w-4 h-4 text-emerald-400" />}
                  <span>{isArmed ? 'Full Anti-Tamper Lockdown is ACTIVE' : 'Accountability Protection'}</span>
                </div>
                <p className="text-[11px] text-stone-400">
                  {isArmed 
                    ? `Hand the device to ${partnerName} to enter their secret passcode. Neither factory resets, safe boot, nor package uninstalls can proceed without it.`
                    : 'A trusted partner sets a 4–6 digit passcode. Once enabled, you cannot remove CapyGuard, bypass Safe Mode, or reset the device alone.'}
                </p>
              </div>

              {!isArmed && (
                <div>
                  <label htmlFor="partner-name-input" className="block text-[11px] font-medium text-stone-300 mb-1">
                    Partner Name / Relationship
                  </label>
                  <input
                    id="partner-name-input"
                    type="text"
                    value={partnerInput}
                    onChange={(e) => setPartnerInput(e.target.value)}
                    placeholder="e.g. Sarah (Spouse) or Dave (Mentor)"
                    className="w-full bg-[#141210] border border-stone-700 rounded-lg px-3 py-2 text-xs text-stone-100 focus:outline-none focus:border-amber-500"
                    required
                  />
                </div>
              )}

              <div>
                <label htmlFor="partner-passcode-input" className="block text-[11px] font-medium text-stone-300 mb-1">
                  {isArmed ? 'Enter Partner Passcode to Unlock' : 'Set Secret Partner Passcode'}
                </label>
                <input
                  id="partner-passcode-input"
                  type="password"
                  inputMode="numeric"
                  value={passcodeInput}
                  onChange={(e) => setPasscodeInput(e.target.value)}
                  placeholder="4–6 digit PIN (e.g. 2026)"
                  className="w-full bg-[#141210] border border-stone-700 rounded-lg px-3 py-2 text-xs font-mono tracking-widest text-stone-100 focus:outline-none focus:border-amber-500"
                  required
                />
                <span className="text-[10px] text-stone-400 mt-1 block">
                  {isArmed ? 'Default test PIN in simulator: 2026' : 'The person holding accountability must choose a PIN only they know.'}
                </span>
              </div>

              {errorMessage && (
                <div className="p-2.5 bg-red-950/40 border border-red-800/60 rounded-lg text-xs text-red-300 flex items-center gap-2">
                  <AlertTriangle className="w-4 h-4 shrink-0 text-red-400" />
                  <span>{errorMessage}</span>
                </div>
              )}

              {successMessage && (
                <div className="p-2.5 bg-emerald-950/40 border border-emerald-800/60 rounded-lg text-xs text-emerald-300 flex items-center gap-2">
                  <CheckCircle2 className="w-4 h-4 shrink-0 text-emerald-400" />
                  <span>{successMessage}</span>
                </div>
              )}

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={onClose}
                  className="px-3.5 py-2 text-xs text-stone-400 hover:text-stone-200"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 bg-amber-600 hover:bg-amber-500 active:bg-amber-700 text-white font-medium text-xs rounded-lg transition-colors flex items-center gap-1.5 shadow-md shadow-amber-950/40"
                >
                  {isArmed ? <Unlock className="w-3.5 h-3.5" /> : <Lock className="w-3.5 h-3.5" />}
                  <span>{isArmed ? 'Verify & Disarm' : 'Arm Accountability Lock'}</span>
                </button>
              </div>
            </form>
          ) : (
            /* Audit Log View */
            <div className="space-y-3">
              <div className="flex items-center justify-between text-xs text-stone-400">
                <span>Local Anti-Tamper &amp; Passcode Audit Trail</span>
                <span className="font-mono text-[10px] text-stone-400">Zero Cloud Egress</span>
              </div>

              <div className="max-h-56 overflow-y-auto space-y-2 pr-1 font-mono text-xs">
                {auditLogs.length === 0 ? (
                  <div className="p-4 text-center text-stone-400 text-xs">No tamper attempts recorded.</div>
                ) : (
                  auditLogs.map((log) => (
                    <div
                      key={`${log.timestamp}-${log.action}`}
                      className={`p-2.5 rounded-lg border text-[11px] space-y-1 ${
                        log.success
                          ? 'bg-emerald-950/20 border-emerald-800/40 text-emerald-300'
                          : 'bg-red-950/20 border-red-800/40 text-red-300'
                      }`}
                    >
                      <div className="flex justify-between items-center text-[10px] text-stone-400">
                        <span className="font-semibold text-stone-200">{log.action}</span>
                        <span>{new Date(log.timestamp).toLocaleTimeString()}</span>
                      </div>
                      <p className="text-stone-300">{log.details}</p>
                    </div>
                  ))
                )}
              </div>
            </div>
          )}
        </div>

        {/* Footer */}
        <div className="px-5 py-3 border-t border-stone-800 bg-[#141210] text-[11px] text-stone-400 flex items-center justify-between">
          <span>Module: :core-policy / AccountabilityPasscodeManager</span>
          <span className="font-mono">PBKDF2 SHA-256</span>
        </div>
      </div>
    </div>
  );
};
