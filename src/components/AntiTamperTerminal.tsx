import type React from 'react';
import { useState } from 'react';
import {
  Terminal,
  ShieldCheck,
  Copy,
  Check,
  Play,
  Lock,
  KeyRound,
} from 'lucide-react';
import type { PolicyState } from '../types/sentinel';

interface AntiTamperTerminalProps {
  policyState: PolicyState;
  onTogglePolicy: (key: keyof PolicyState) => void;
  onEnforceAll: () => void;
  onResetPolicies: () => void;
  onOpenAccountabilityModal?: () => void;
}

export const AntiTamperTerminal: React.FC<AntiTamperTerminalProps> = ({
  policyState,
  onTogglePolicy,
  onEnforceAll,
  onOpenAccountabilityModal
}) => {
  const [terminalHistory, setTerminalHistory] = useState<string[]>([
    '$ adb devices',
    'List of devices attached',
    'emulator-5554\tdevice [Google Pixel 8 Pro - Android 14 API 34]',
    '',
    '$ adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver',
    'Success: Device owner set to package ComponentInfo{com.sentinel.edge/com.sentinel.edge.policy.SentinelDeviceAdminReceiver}'
  ]);
  const [commandInput, setCommandInput] = useState('');
  const [copiedIndex, setCopiedIndex] = useState<number | null>(null);

  const adbQuickCommands = [
    {
      title: '1. Set Device Owner (ADB)',
      cmd: 'adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver'
    },
    {
      title: '2. Verify Active DPM Policies',
      cmd: 'adb shell dumpsys device_policy | grep "com.sentinel.edge"'
    },
    {
      title: '3. Verify User Restrictions',
      cmd: 'adb shell dumpsys user | grep -E "no_uninstall_apps|no_safe_boot|no_factory_reset"'
    },
    {
      title: '4. Test Uninstall Rejection',
      cmd: 'adb shell pm uninstall com.sentinel.edge'
    }
  ];

  const handleRunCommand = (cmdToRun: string) => {
    const cmd = cmdToRun.trim();
    if (!cmd) return;

    const newLogs: string[] = [`$ ${cmd}`];

    if (cmd.includes('set-device-owner')) {
      newLogs.push('Success: Device owner set to package ComponentInfo{com.sentinel.edge/...SentinelDeviceAdminReceiver}');
      onEnforceAll();
    } else if (cmd.includes('dumpsys device_policy')) {
      newLogs.push('Device Owner:');
      newLogs.push('  admin=ComponentInfo{com.sentinel.edge/com.sentinel.edge.policy.SentinelDeviceAdminReceiver}');
      newLogs.push('  name=SentinelEdge Device Policy Engine');
      newLogs.push('  package=com.sentinel.edge');
      newLogs.push('  User Restrictions: [no_uninstall_apps, no_factory_reset, no_safe_boot, no_add_user, no_config_vpn]');
      newLogs.push('  permittedAccessibilityServices=[com.sentinel.edge]');
    } else if (cmd.includes('pm uninstall')) {
      if (policyState.isUninstallBlocked) {
        newLogs.push('Failure [DELETE_FAILED_DEVICE_POLICY_MANAGER: Package com.sentinel.edge cannot be uninstalled because it is protected by Device Policy]');
      } else {
        newLogs.push('Success');
      }
    } else if (cmd === 'adb devices') {
      newLogs.push('List of devices attached');
      newLogs.push('emulator-5554\tdevice');
    } else {
      newLogs.push(`Execution completed: ${cmd}`);
    }

    setTerminalHistory(prev => [...prev, ...newLogs]);
    setCommandInput('');
  };

  const copyToClipboard = (text: string, index: number) => {
    navigator.clipboard.writeText(text);
    setCopiedIndex(index);
    setTimeout(() => setCopiedIndex(null), 2000);
  };

  return (
    <div className="space-y-4">
      {/* Policy State Toggles */}
      <div className="p-4 bg-[#1c1917]/90 border border-stone-800 rounded-xl space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-stone-800 pb-3">
          <div>
            <h3 className="text-sm font-semibold text-white flex items-center gap-2">
              <ShieldCheck className="w-5 h-5 text-amber-400" />
              <span>OS-Level Anti-Tamper &amp; Partner Lockout</span>
            </h3>
            <p className="text-xs text-stone-400">
              Enforced via <code className="text-stone-300 font-mono">DevicePolicyManager</code>, <code className="text-stone-300 font-mono">UserManager</code>, and Partner Passcode
            </p>
          </div>

          <div className="flex items-center gap-2">
            {policyState.isAccountabilityArmed ? (
              <button
                type="button"
                onClick={onOpenAccountabilityModal}
                className="px-3 py-1.5 text-xs font-medium text-amber-200 bg-amber-950/60 hover:bg-amber-900/60 border border-amber-700/60 rounded-lg flex items-center gap-1.5 transition-colors"
              >
                <Lock className="w-3.5 h-3.5 text-amber-400" />
                <span>Partner Lock: {policyState.partnerName}</span>
              </button>
            ) : (
              <button
                type="button"
                onClick={onOpenAccountabilityModal}
                className="px-3 py-1.5 text-xs font-medium text-white bg-amber-700 hover:bg-amber-600 rounded-lg flex items-center gap-1.5 transition-colors"
              >
                <KeyRound className="w-3.5 h-3.5" />
                <span>Arm Partner Lock</span>
              </button>
            )}

            <button
              type="button"
              onClick={onEnforceAll}
              className="px-3 py-1.5 text-xs font-medium text-white bg-stone-800 hover:bg-stone-700 rounded-lg flex items-center gap-1.5 transition-colors"
            >
              <Lock className="w-3.5 h-3.5" />
              <span>Lockdown All</span>
            </button>
          </div>
        </div>

        {/* Policy Grid */}
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
          {/* Item 1 */}
          <div className="p-3 bg-[#141210] border border-stone-800 rounded-lg flex items-center justify-between">
            <div>
              <div className="text-xs font-semibold text-stone-200">Device Owner App</div>
              <div className="text-[10px] text-stone-400 font-mono">dpm.isDeviceOwnerApp</div>
            </div>
            <button
              type="button"
              onClick={() => onTogglePolicy('isDeviceOwner')}
              className={`px-2 py-1 text-[11px] font-mono font-bold rounded ${
                policyState.isDeviceOwner ? 'bg-emerald-950 text-emerald-400 border border-emerald-800' : 'bg-stone-800 text-stone-400'
              }`}
            >
              {policyState.isDeviceOwner ? 'ACTIVE' : 'INACTIVE'}
            </button>
          </div>

          {/* Item 2 */}
          <div className="p-3 bg-[#141210] border border-stone-800 rounded-lg flex items-center justify-between">
            <div>
              <div className="text-xs font-semibold text-stone-200">DISALLOW_UNINSTALL</div>
              <div className="text-[10px] text-stone-400 font-mono">UserManager restriction</div>
            </div>
            <button
              type="button"
              onClick={() => onTogglePolicy('isUninstallBlocked')}
              className={`px-2 py-1 text-[11px] font-mono font-bold rounded ${
                policyState.isUninstallBlocked ? 'bg-emerald-950 text-emerald-400 border border-emerald-800' : 'bg-stone-800 text-stone-400'
              }`}
            >
              {policyState.isUninstallBlocked ? 'LOCKED' : 'OFF'}
            </button>
          </div>

          {/* Item 3 */}
          <div className="p-3 bg-[#141210] border border-stone-800 rounded-lg flex items-center justify-between">
            <div>
              <div className="text-xs font-semibold text-stone-200">DISALLOW_FACTORY_RESET</div>
              <div className="text-[10px] text-stone-400 font-mono">Hardware reset blocker</div>
            </div>
            <button
              type="button"
              onClick={() => onTogglePolicy('isFactoryResetBlocked')}
              className={`px-2 py-1 text-[11px] font-mono font-bold rounded ${
                policyState.isFactoryResetBlocked ? 'bg-emerald-950 text-emerald-400 border border-emerald-800' : 'bg-stone-800 text-stone-400'
              }`}
            >
              {policyState.isFactoryResetBlocked ? 'LOCKED' : 'OFF'}
            </button>
          </div>

          {/* Item 4 */}
          <div className="p-3 bg-[#141210] border border-stone-800 rounded-lg flex items-center justify-between">
            <div>
              <div className="text-xs font-semibold text-stone-200">DISALLOW_SAFE_BOOT</div>
              <div className="text-[10px] text-stone-400 font-mono">Safe mode bypass shield</div>
            </div>
            <button
              type="button"
              onClick={() => onTogglePolicy('isSafeBootBlocked')}
              className={`px-2 py-1 text-[11px] font-mono font-bold rounded ${
                policyState.isSafeBootBlocked ? 'bg-emerald-950 text-emerald-400 border border-emerald-800' : 'bg-stone-800 text-stone-400'
              }`}
            >
              {policyState.isSafeBootBlocked ? 'LOCKED' : 'OFF'}
            </button>
          </div>

          {/* Item 5 */}
          <div className="p-3 bg-[#141210] border border-stone-800 rounded-lg flex items-center justify-between">
            <div>
              <div className="text-xs font-semibold text-stone-200">Accessibility Lockdown</div>
              <div className="text-[10px] text-stone-400 font-mono">setPermittedAccessibility</div>
            </div>
            <button
              type="button"
              onClick={() => onTogglePolicy('isAccessibilityLocked')}
              className={`px-2 py-1 text-[11px] font-mono font-bold rounded ${
                policyState.isAccessibilityLocked ? 'bg-emerald-950 text-emerald-400 border border-emerald-800' : 'bg-stone-800 text-stone-400'
              }`}
            >
              {policyState.isAccessibilityLocked ? 'LOCKED' : 'OFF'}
            </button>
          </div>

          {/* Item 6 */}
          <div className="p-3 bg-[#141210] border border-stone-800 rounded-lg flex items-center justify-between">
            <div>
              <div className="text-xs font-semibold text-stone-200">Zero Network Egress</div>
              <div className="text-[10px] text-stone-400 font-mono">No INTERNET manifest perm</div>
            </div>
            <span className="px-2 py-1 text-[11px] font-mono font-bold rounded bg-emerald-950 text-emerald-400 border border-emerald-800">
              ENFORCED
            </span>
          </div>
        </div>
      </div>

      {/* Interactive ADB Terminal Console */}
      <div className="bg-[#0c0a09] border border-stone-800 rounded-xl overflow-hidden flex flex-col font-mono text-xs">
        <div className="px-4 py-2.5 bg-[#1c1917] border-b border-stone-800 flex items-center justify-between text-stone-400">
          <div className="flex items-center gap-2">
            <Terminal className="w-4 h-4 text-emerald-400" />
            <span className="text-stone-200 font-sans font-semibold">Interactive ADB Provisioning Shell</span>
          </div>
          <button
            type="button"
            onClick={() => setTerminalHistory([])}
            className="text-[11px] text-stone-400 hover:text-stone-200 font-sans"
          >
            Clear Log
          </button>
        </div>

        {/* Terminal Screen */}
        <div className="p-4 h-56 overflow-y-auto space-y-1 text-stone-300">
          {terminalHistory.map((line, idx) => (
            <div
              key={
                // biome-ignore lint/suspicious/noArrayIndexKey: append-only terminal log lines
                `${idx}-${line}`
              }
              className={
                line.startsWith('$')
                  ? 'text-amber-400 font-semibold pt-1'
                  : line.includes('Success')
                  ? 'text-emerald-400'
                  : line.includes('Failure') || line.includes('Error')
                  ? 'text-red-400'
                  : 'text-stone-400 text-[11px]'
              }
            >
              {line}
            </div>
          ))}
        </div>

        {/* Command Input Box */}
        <form
          onSubmit={(e) => {
            e.preventDefault();
            handleRunCommand(commandInput);
          }}
          className="p-2 bg-[#1c1917] border-t border-stone-800 flex items-center gap-2"
        >
          <span className="text-amber-400 pl-2">$</span>
          <input
            type="text"
            aria-label="ADB command input"
            value={commandInput}
            onChange={(e) => setCommandInput(e.target.value)}
            placeholder="Type ADB command (e.g. adb shell dumpsys device_policy)..."
            className="flex-1 bg-transparent border-0 text-stone-200 text-xs focus:outline-none placeholder:text-stone-500"
          />
          <button
            type="submit"
            className="px-3 py-1 bg-amber-600 hover:bg-amber-500 text-stone-950 rounded text-xs font-sans font-semibold"
          >
            Execute
          </button>
        </form>
      </div>

      {/* Copyable Quick ADB Commands Strip */}
      <div className="space-y-2">
        <div className="text-xs font-semibold text-stone-300">Quick ADB Setup Commands:</div>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-2">
          {adbQuickCommands.map((item, idx) => (
            <div
              key={item.title}
              className="p-3 bg-[#1c1917]/70 border border-stone-800 rounded-lg flex items-center justify-between gap-2"
            >
              <div className="min-w-0">
                <div className="text-[11px] font-medium text-stone-300">{item.title}</div>
                <div className="text-[10px] font-mono text-emerald-400 truncate mt-0.5">{item.cmd}</div>
              </div>
              <div className="flex items-center gap-1 shrink-0">
                <button
                  type="button"
                  onClick={() => handleRunCommand(item.cmd)}
                  className="p-1.5 text-stone-400 hover:text-amber-400 rounded hover:bg-stone-800"
                  title="Run in terminal"
                  aria-label={`Run ${item.title}`}
                >
                  <Play className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  onClick={() => copyToClipboard(item.cmd, idx)}
                  className="p-1.5 text-stone-400 hover:text-white rounded hover:bg-stone-800"
                  title="Copy command"
                  aria-label={`Copy ${item.title}`}
                >
                  {copiedIndex === idx ? (
                    <Check className="w-3.5 h-3.5 text-emerald-400" />
                  ) : (
                    <Copy className="w-3.5 h-3.5" />
                  )}
                </button>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
