import type React from 'react';
import { Flame, Globe, ShieldCheck } from 'lucide-react';
import type { TestScenario } from '../../services/simulatorEngine';

interface ChromeAppViewProps {
  currentScenario: TestScenario;
  browserInputUrl: string;
  isChromeMenuOpen: boolean;
  onBrowserInputChange: (value: string) => void;
  onSubmitUrl: (url: string) => void;
  onToggleChromeMenu: () => void;
  onCloseChromeMenu: () => void;
  onNavigateToSafePage: () => void;
  onTriggerIncognitoTab: () => void;
}

export const ChromeAppView: React.FC<ChromeAppViewProps> = ({
  currentScenario,
  browserInputUrl,
  isChromeMenuOpen,
  onBrowserInputChange,
  onSubmitUrl,
  onToggleChromeMenu,
  onCloseChromeMenu,
  onNavigateToSafePage,
  onTriggerIncognitoTab,
}) => {
  return (
    <div className="flex-1 flex flex-col bg-[#141210] relative">
      {/* Address Bar */}
      <div className="p-2.5 bg-[#1c1917]/95 border-b border-stone-800 space-y-2">
        <div className="flex items-center gap-1.5">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              onCloseChromeMenu();
              onSubmitUrl(browserInputUrl);
            }}
            className="flex-1 flex items-center gap-1.5 bg-[#0c0a09] border border-stone-800 rounded-lg px-2.5 py-1.5 focus-within:border-amber-500"
          >
            <Globe className="w-3.5 h-3.5 text-stone-400 shrink-0" />
            <input
              type="text"
              aria-label="Chrome address bar"
              value={browserInputUrl}
              onChange={(e) => onBrowserInputChange(e.target.value)}
              placeholder="Enter URL or search..."
              className="flex-1 bg-transparent text-xs text-stone-200 font-mono focus:outline-none"
            />
            <button
              type="submit"
              className="px-2 py-0.5 bg-amber-600 hover:bg-amber-500 text-stone-950 rounded text-[11px] font-semibold"
            >
              Go
            </button>
          </form>
          <button
            type="button"
            data-testid="chrome-menu-button"
            onClick={onToggleChromeMenu}
            className="px-2 py-1.5 bg-stone-800 hover:bg-stone-700 text-stone-200 rounded-lg text-xs font-bold"
            title="Chrome 3-dot menu"
            aria-label="Chrome 3-dot menu"
            aria-expanded={isChromeMenuOpen}
          >
            ⋮
          </button>
        </div>

        {/* Simulated Chrome 3-Dot Overflow Menu */}
        {isChromeMenuOpen && (
          <div
            data-testid="chrome-overflow-menu"
            className="absolute right-2.5 top-12 w-48 bg-[#1c1917] border border-stone-700 rounded-xl shadow-2xl z-30 py-1 text-xs text-stone-200"
          >
            <button
              type="button"
              onClick={() => {
                onCloseChromeMenu();
                onNavigateToSafePage();
              }}
              className="w-full text-left px-3 py-1.5 hover:bg-stone-800"
            >
              New tab
            </button>
            <button
              type="button"
              data-testid="chrome-new-incognito-tab"
              onClick={() => {
                onCloseChromeMenu();
                onTriggerIncognitoTab();
              }}
              className="w-full text-left px-3 py-1.5 hover:bg-stone-800 text-amber-300 font-medium"
            >
              New incognito tab
            </button>
            <div className="px-3 py-1.5 text-stone-400">History</div>
            <div className="px-3 py-1.5 text-stone-400">Downloads</div>
            <div className="px-3 py-1.5 text-stone-400">Bookmarks</div>
            <div className="px-3 py-1.5 text-stone-400">Settings</div>
          </div>
        )}

        {/* Quick URL Bookmarks */}
        <div className="flex items-center gap-1.5 overflow-x-auto text-[10px] font-mono text-stone-400 pt-0.5">
          <span className="text-stone-400 shrink-0">Test:</span>
          <button
            type="button"
            onClick={() => {
              onCloseChromeMenu();
              onSubmitUrl('https://en.wikipedia.org/wiki/Quantum_entanglement');
            }}
            className="px-2 py-0.5 bg-stone-800 hover:bg-stone-700 rounded text-stone-200 whitespace-nowrap"
          >
            Wikipedia (Safe)
          </button>
          <button
            type="button"
            onClick={() => {
              onCloseChromeMenu();
              onSubmitUrl('https://pornhub.com/video/ph1234');
            }}
            className="px-2 py-0.5 bg-red-950/60 hover:bg-red-900/60 border border-red-800/60 rounded text-red-300 whitespace-nowrap"
          >
            Adult Domain (Block)
          </button>
          <button
            type="button"
            onClick={() => {
              onCloseChromeMenu();
              onSubmitUrl('https://reddit.com/r/nsfw');
            }}
            className="px-2 py-0.5 bg-red-950/60 hover:bg-red-900/60 border border-red-800/60 rounded text-red-300 whitespace-nowrap"
          >
            NSFW Subpath (Block)
          </button>
        </div>
      </div>

      {/* Page Content */}
      <div className="p-4 flex-1 space-y-3 overflow-y-auto">
        {currentScenario.type === 'safe' ? (
          <div className="space-y-3">
            <div className="h-28 bg-gradient-to-tr from-[#1c1917] to-amber-950/50 rounded-lg border border-amber-800/40 p-3 flex flex-col justify-between">
              <span className="text-[10px] font-mono text-amber-400">
                ENCYCLOPEDIC ARCHIVE · WIKIPEDIA
              </span>
              <div className="text-sm font-bold text-white">Quantum Entanglement</div>
              <span className="text-[10px] text-amber-200/80">Physics &gt; Quantum Mechanics</span>
            </div>
            <p className="text-xs text-stone-300 leading-relaxed font-serif">
              {currentScenario.visibleText}
            </p>
            <div className="p-2.5 bg-[#1c1917] rounded border border-stone-800 text-[11px] text-emerald-400 flex items-center gap-1.5 font-mono">
              <ShieldCheck className="w-3.5 h-3.5" />
              <span>CapyGuard Inspection: 99.4% Neutral · Frame Allowed</span>
            </div>
          </div>
        ) : (
          <div className="p-4 bg-red-950/40 border border-red-700/60 rounded-xl space-y-2 text-xs text-red-300">
            <div className="font-bold flex items-center gap-1.5">
              <Flame className="w-4 h-4 text-red-400" />
              <span>Explicit URL Request Detected</span>
            </div>
            <p className="text-stone-300 text-[11px]">{currentScenario.visibleText}</p>
          </div>
        )}
      </div>
    </div>
  );
};
