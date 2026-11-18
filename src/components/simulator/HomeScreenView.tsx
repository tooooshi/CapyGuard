import type React from 'react';
import { Camera, Globe, Layers, Settings as SettingsIcon, Shield } from 'lucide-react';
import capybaraShieldEmblem from '../../assets/images/capybara_shield_emblem_1794195910414.jpg';
import type { SimulatedAppId } from './PhoneFrame';

interface HomeScreenViewProps {
  onLaunchApp: (appId: SimulatedAppId) => void;
}

export const HomeScreenView: React.FC<HomeScreenViewProps> = ({ onLaunchApp }) => {
  return (
    <div className="flex-1 flex flex-col items-center justify-between p-6 bg-gradient-to-b from-[#1c1917] via-[#141210] to-[#0c0a09]">
      <div className="text-center pt-6">
        <div className="text-4xl font-light text-stone-100 font-mono">12:45</div>
        <div className="text-xs text-stone-400 mt-1">Saturday, November 7</div>
        <div className="mt-4 px-3 py-1 bg-amber-950/60 border border-amber-700/60 rounded-full inline-flex items-center gap-1.5 text-xs text-amber-300">
          <span className="text-sm" aria-hidden="true">🍊</span>
          <span>CapyGuard Zen Shield Active</span>
        </div>
      </div>

      {/* App Grid */}
      <div className="w-full space-y-4">
        <div className="text-[11px] font-medium text-stone-400 text-center">
          Tap an app to open &amp; test:
        </div>
        <div className="grid grid-cols-4 gap-3 w-full px-1">
          <button
            type="button"
            onClick={() => onLaunchApp('chrome')}
            className="flex flex-col items-center gap-1.5 group"
          >
            <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-amber-600 to-amber-500 flex items-center justify-center text-stone-950 shadow-lg shadow-amber-950/40 group-hover:scale-105 transition-transform">
              <Globe className="w-6 h-6" />
            </div>
            <span className="text-[11px] text-stone-300">Chrome</span>
          </button>

          <button
            type="button"
            onClick={() => onLaunchApp('social')}
            className="flex flex-col items-center gap-1.5 group"
          >
            <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-pink-600 to-amber-500 flex items-center justify-center text-white shadow-lg shadow-pink-950/40 group-hover:scale-105 transition-transform">
              <Camera className="w-6 h-6" />
            </div>
            <span className="text-[11px] text-stone-300">Social</span>
          </button>

          <button
            type="button"
            onClick={() => onLaunchApp('reddit')}
            className="flex flex-col items-center gap-1.5 group"
          >
            <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-orange-600 to-amber-500 flex items-center justify-center text-white shadow-lg shadow-orange-950/40 group-hover:scale-105 transition-transform">
              <Layers className="w-6 h-6" />
            </div>
            <span className="text-[11px] text-stone-300">Reddit</span>
          </button>

          <button
            type="button"
            onClick={() => onLaunchApp('capyguard')}
            className="flex flex-col items-center gap-1.5 group"
          >
            <div className="w-12 h-12 rounded-2xl bg-[#1c1917] border border-amber-600/60 overflow-hidden shadow-lg shadow-amber-950/60 group-hover:scale-105 transition-transform flex items-center justify-center p-0.5">
              <img
                src={capybaraShieldEmblem}
                alt="CapyGuard"
                className="w-full h-full object-cover rounded-xl"
              />
            </div>
            <span className="text-[11px] text-amber-300 font-medium">CapyGuard</span>
          </button>
        </div>
      </div>

      {/* Bottom Dock */}
      <div className="p-3 bg-[#1c1917]/80 border border-stone-800 rounded-3xl w-full flex justify-around items-center">
        <button
          type="button"
          onClick={() => onLaunchApp('chrome')}
          className="p-1.5 text-amber-400 hover:text-amber-300"
          aria-label="Open Chrome"
          title="Open Chrome"
        >
          <Globe className="w-5 h-5" />
        </button>
        <button
          type="button"
          onClick={() => onLaunchApp('social')}
          className="p-1.5 text-pink-400 hover:text-pink-300"
          aria-label="Open Social"
          title="Open Social"
        >
          <Camera className="w-5 h-5" />
        </button>
        <button
          type="button"
          onClick={() => onLaunchApp('capyguard')}
          className="p-1.5 text-amber-300 hover:text-amber-200"
          aria-label="Open CapyGuard"
          title="Open CapyGuard"
        >
          <Shield className="w-5 h-5" />
        </button>
        <button
          type="button"
          onClick={() => onLaunchApp('settings')}
          className="p-1.5 text-stone-400 hover:text-stone-200"
          aria-label="Open Settings"
          title="Open Settings"
        >
          <SettingsIcon className="w-5 h-5" />
        </button>
      </div>
    </div>
  );
};
