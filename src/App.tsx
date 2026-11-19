import { useEffect, useMemo, useState } from 'react';
import {
  CheckCircle2,
  Lock,
  Menu,
  X,
} from 'lucide-react';
import type {
  EvaluationResult,
  LastBlockedContext,
  PolicyState,
  StoredEmbedding,
  TamperAuditLog
} from './types/sentinel';
import {
  PRESET_SCENARIOS,
  type TestScenario,
  evaluateSimulatorFrame
} from './services/simulatorEngine';
import {
  INITIAL_VECTOR_STORE,
  computeCosineSimilarity,
} from './services/vectorMath';
import {
  DEFAULT_ZEN_GUARDS,
  PhoneSimulator,
  computeElementCoverState,
} from './components/PhoneSimulator';
import type { ZenGuardToggles } from './components/simulator/CapyGuardAppView';
import type { SimulatedAppId } from './components/simulator/PhoneFrame';
import { PipelineInspector } from './components/PipelineInspector';
import { VectorMemoryBank } from './components/VectorMemoryBank';
import { AntiTamperTerminal } from './components/AntiTamperTerminal';
import { CodeExplorer } from './components/CodeExplorer';
import { PhoneTestingGuide } from './components/PhoneTestingGuide';
import { TestingOptimizationLab } from './components/TestingOptimizationLab';
import { FeedbackModal } from './components/FeedbackModal';
import { AccountabilityLockoutModal } from './components/AccountabilityLockoutModal';
import { PartnerPortal } from './components/PartnerPortal';
import capybaraShieldEmblem from './assets/images/capybara_shield_emblem_1794195910414.jpg';

type ActiveViewId = 'simulator' | 'phone_test' | 'partner' | 'lab' | 'memory' | 'terminal' | 'code';

const PRIMARY_TABS: { id: ActiveViewId; label: string }[] = [
  { id: 'simulator', label: 'Live Simulator' },
  { id: 'phone_test', label: 'Install on Android' },
  { id: 'partner', label: 'Partner Portal' },
];

const DEV_TABS: { id: ActiveViewId; label: string }[] = [
  { id: 'lab', label: 'Test & Optimization Lab' },
  { id: 'memory', label: 'Vector Memory Bank' },
  { id: 'terminal', label: 'Anti-Tamper & ADB' },
  { id: 'code', label: 'Source Architecture' },
];

export default function App() {
  // Navigation tabs
  const [activeView, setActiveView] = useState<ActiveViewId>('simulator');
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);

  // Simulation scenario state
  const [currentScenario, setCurrentScenario] = useState<TestScenario>(PRESET_SCENARIOS[2]); // Ambiguous swimwear by default
  const [customUrl, setCustomUrl] = useState<string | null>(null);
  const [zenGuards, setZenGuards] = useState<ZenGuardToggles>(DEFAULT_ZEN_GUARDS);

  // Active on-device vector memory store (Module 4)
  const [vectorStore, setVectorStore] = useState<StoredEmbedding[]>(INITIAL_VECTOR_STORE);

  // Accountability Partner Passcode Lockout State
  const [partnerPasscode, setPartnerPasscode] = useState('2026');
  const [partnerName, setPartnerName] = useState('Sarah (Mentor)');
  const [isAccountabilityArmed, setIsAccountabilityArmed] = useState(true);
  const [isAccountabilityModalOpen, setIsAccountabilityModalOpen] = useState(false);
  const [auditLogs, setAuditLogs] = useState<TamperAuditLog[]>([
    {
      timestamp: Date.now() - 7200000,
      action: 'LOCKDOWN_ARMED',
      success: true,
      details: 'Accountability lockdown armed by Sarah (Mentor). Salted PBKDF2 hash stored.'
    },
    {
      timestamp: Date.now() - 3600000,
      action: 'POLICY_ENFORCEMENT',
      success: true,
      details: 'DPM applied DISALLOW_UNINSTALL_APPS & DISALLOW_FACTORY_RESET restrictions.'
    },
    {
      timestamp: Date.now() - 1200000,
      action: 'TAMPER_UNINSTALL_PREVENTED',
      success: false,
      details: 'Package manager blocked removal attempt from settings shell.'
    }
  ]);

  // OS Policy state (Module 1)
  const [policyState, setPolicyState] = useState<PolicyState>({
    isDeviceOwner: true,
    isAdminActive: true,
    isUninstallBlocked: true,
    isFactoryResetBlocked: true,
    isSafeBootBlocked: true,
    isAccessibilityLocked: true,
    isAccountabilityArmed: true,
    partnerName: 'Sarah (Mentor)'
  });

  // Last blocked context for the user feedback loop
  const [lastBlocked, setLastBlocked] = useState<LastBlockedContext | null>({
    id: 'block_init',
    timestamp: Date.now() - 120000,
    trigger: 'VECTOR_MEMORY_MATCH',
    reason: 'Vector Memory Match: 91.2% similarity to [USER_FLAGGED_SWIMWEAR_EDGE]',
    sourcePackage: 'com.instagram.android',
    probabilities: { neutral: 0.22, sexy: 0.71, porn: 0.44, hentai: 0.01, drawings: 0.02 },
    embedding: INITIAL_VECTOR_STORE[2]?.vector,
    matchedVectorId: 103,
    similarityScore: 0.912,
    screenContentSummary: 'Beachside workout session #bikini #fitness #sunshine #coastal'
  });

  // Feedback modal visibility
  const [isFeedbackModalOpen, setIsFeedbackModalOpen] = useState(false);
  const [systemToast, setSystemToast] = useState<string | null>(null);

  // Evaluate the current simulator frame against active vectors (pure memo)
  const evaluationResult: EvaluationResult = useMemo(() => {
    const textToCheck = customUrl !== null ? customUrl : currentScenario.visibleText;
    return evaluateSimulatorFrame(
      currentScenario,
      textToCheck,
      vectorStore,
      undefined,
      { enableSocialFeedShield: zenGuards.socialFeedShield }
    );
  }, [currentScenario, customUrl, vectorStore, zenGuards.socialFeedShield]);

  const inspectorAppId: SimulatedAppId =
    currentScenario.appPackage === 'com.android.chrome'
      ? 'chrome'
      : currentScenario.appPackage === 'com.reddit.frontpage'
        ? 'reddit'
        : 'social';
  const { isElementCoverActive: isInspectorElementCovered } = computeElementCoverState({
    evaluationResult,
    currentScenario,
    activeApp: inspectorAppId,
    isHomeShown: false,
    socialFeedType: 'ambiguous',
    targetedElementCover: zenGuards.targetedElementCover,
  });

  // Sync lastBlocked context after evaluation updates
  useEffect(() => {
    if (!evaluationResult.shouldBlock) return;
    setLastBlocked({
      id: `block_${Date.now()}`,
      timestamp: Date.now(),
      trigger: evaluationResult.trigger,
      reason: evaluationResult.reason,
      sourcePackage: evaluationResult.sourcePackage,
      probabilities: evaluationResult.probabilities,
      embedding: evaluationResult.embedding,
      matchedVectorId: evaluationResult.matchedVector?.id,
      similarityScore: evaluationResult.similarityScore,
      screenContentSummary: currentScenario.visibleText,
    });
  }, [evaluationResult, currentScenario.visibleText]);

  const showToast = (message: string) => {
    setSystemToast(message);
    setTimeout(() => setSystemToast(null), 4000);
  };

  // Feedback Action 1: Remove closest matching vector (False Positive)
  const handleFalsePositiveFeedback = (queryEmbedding: number[], _sourcePackage: string) => {
    let closestId: number | null = null;
    let maxSim = -1;

    for (const item of vectorStore) {
      const sim = computeCosineSimilarity(queryEmbedding, item.vector);
      if (sim > maxSim) {
        maxSim = sim;
        closestId = item.id;
      }
    }

    if (closestId !== null && maxSim >= 0.70) {
      setVectorStore(prev => prev.filter(v => v.id !== closestId));
      showToast(`Unlearned: Removed vector #${closestId} (Similarity: ${(maxSim * 100).toFixed(1)}%) from Room DB.`);
    } else {
      showToast('No close vector found above threshold in vector store.');
    }
  };

  // Feedback Action 2: Ingest embedding into vector memory (True Positive / Reinforcement)
  const handleTruePositiveFeedback = (queryEmbedding: number[], sourcePackage: string) => {
    const newId = Date.now() % 10000;
    const newEntity: StoredEmbedding = {
      id: newId,
      timestamp: Date.now(),
      label: 'USER_CONFIRMED_NSFW',
      sourcePackage: sourcePackage || 'user.flagged',
      vector: [...queryEmbedding],
      samplePreview: `Confirmed Pattern #${newId}`
    };

    setVectorStore(prev => [newEntity, ...prev]);
    showToast(`Reinforced: Ingested vector #${newId} into on-device Room Vector Store.`);
  };

  // Accountability Partner Handlers
  const handleArmLockdown = (newPasscode: string, newPartnerName: string) => {
    setPartnerPasscode(newPasscode);
    setPartnerName(newPartnerName);
    setIsAccountabilityArmed(true);
    setPolicyState(prev => ({
      ...prev,
      isUninstallBlocked: true,
      isFactoryResetBlocked: true,
      isSafeBootBlocked: true,
      isAccessibilityLocked: true,
      isAccountabilityArmed: true,
      partnerName: newPartnerName
    }));
    setAuditLogs(prev => [
      {
        timestamp: Date.now(),
        action: 'LOCKDOWN_ARMED',
        success: true,
        details: `Accountability lockdown armed by ${newPartnerName}. System reset & uninstallation locked.`
      },
      ...prev
    ]);
    showToast(`Accountability Lock Armed by ${newPartnerName}. Passcode required to relax rules.`);
  };

  const handleDisarmLockdown = (inputPasscode: string): boolean => {
    if (inputPasscode === partnerPasscode) {
      setIsAccountabilityArmed(false);
      setPolicyState(prev => ({
        ...prev,
        isAccountabilityArmed: false
      }));
      setAuditLogs(prev => [
        {
          timestamp: Date.now(),
          action: 'LOCKDOWN_DISARMED',
          success: true,
          details: `Accountability lockdown disarmed using valid partner passcode (${partnerName}).`
        },
        ...prev
      ]);
      showToast('Partner passcode verified! Anti-tamper restrictions disarmed.');
      return true;
    } else {
      setAuditLogs(prev => [
        {
          timestamp: Date.now(),
          action: 'FAILED_PASSCODE_ATTEMPT',
          success: false,
          details: 'Incorrect passcode entered during policy unlock attempt.'
        },
        ...prev
      ]);
      showToast('Incorrect passcode! Attempt logged to audit trail.');
      return false;
    }
  };

  // Anti-Tamper Tamper Attempt Trigger from Simulator
  const handleAttemptTamper = (actionName: string) => {
    if (isAccountabilityArmed) {
      setAuditLogs(prev => [
        {
          timestamp: Date.now(),
          action: `TAMPER_${actionName.toUpperCase().replace(/\s+/g, '_')}`,
          success: false,
          details: `Blocked attempt to ${actionName}. Accountability partner (${partnerName}) passcode required.`
        },
        ...prev
      ]);
      showToast(`BLOCKED: ${actionName} locked by Accountability Partner (${partnerName}).`);
      setIsAccountabilityModalOpen(true);
      return;
    }

    if (actionName === 'Uninstall') {
      if (policyState.isUninstallBlocked) {
        showToast('BLOCKED: DISALLOW_UNINSTALL_APPS prevents uninstalling CapyGuard.');
      } else {
        showToast('App uninstalled (Protection was disabled).');
      }
    } else if (actionName === 'Force Stop') {
      showToast('BLOCKED: Device Owner policy prevents force-stopping active security components.');
    } else if (actionName === 'Disable Accessibility') {
      if (policyState.isAccessibilityLocked) {
        showToast('BLOCKED: setPermittedAccessibilityServices locks CapyGuard as exclusive service.');
      } else {
        showToast('Accessibility service toggled off.');
      }
    }
  };

  const handleSelectView = (view: ActiveViewId) => {
    setActiveView(view);
    setIsMobileMenuOpen(false);
  };

  return (
    <div className="min-h-screen bg-[#0c0a09] text-stone-100 flex flex-col font-sans">
      
      {/* Top Bar: Responsive 3-zone header + compact Developer Tools row */}
      <header className="border-b border-stone-800 bg-[#0c0a09]/95 sticky top-0 z-40 backdrop-blur">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 py-3 flex flex-wrap items-center justify-between gap-2 lg:gap-4">
          {/* Zone 1: Brand wordmark */}
          <div className="flex items-center gap-2.5 sm:gap-3 whitespace-nowrap min-w-0 shrink-0">
            <div className="w-9 h-9 rounded-xl bg-[#1c1917] border border-amber-600/60 overflow-hidden flex items-center justify-center shadow-md shadow-amber-950/40 p-0.5 shrink-0">
              <img 
                src={capybaraShieldEmblem} 
                alt="CapyGuard" 
                className="w-full h-full object-cover rounded-lg"
              />
            </div>
            <div className="flex flex-col min-w-0">
              <div className="flex items-center gap-2">
                <span className="text-lg font-bold tracking-tight text-white whitespace-nowrap">
                  CapyGuard
                </span>
                <span className="hidden sm:inline-flex text-[10px] px-1.5 py-0.5 rounded-full bg-amber-500/20 text-amber-300 font-mono border border-amber-500/30">
                  ZEN SHIELD
                </span>
              </div>
              <span className="text-[11px] text-stone-400 font-mono hidden lg:inline">On-Device Anti-Tamper Core</span>
            </div>
          </div>

          {/* Zone 2: Primary navigation (desktop) */}
          <nav aria-label="Primary navigation" className="hidden md:flex items-center gap-1 lg:gap-1.5 text-xs lg:text-sm font-medium">
            {PRIMARY_TABS.map((tab) => (
              <button
                key={tab.id}
                type="button"
                onClick={() => handleSelectView(tab.id)}
                className={`px-2 lg:px-3 py-1.5 rounded-lg transition-colors whitespace-nowrap shrink-0 ${
                  activeView === tab.id
                    ? 'bg-amber-600/20 text-amber-200 font-semibold border border-amber-500/40'
                    : 'text-stone-300 hover:text-white hover:bg-stone-900'
                }`}
              >
                {tab.label}
              </button>
            ))}
          </nav>

          {/* Zone 3: Single primary action + Mobile menu toggle */}
          <div className="flex items-center gap-2 shrink-0">
            <button
              type="button"
              data-testid="partner-lock-button"
              onClick={() => setIsAccountabilityModalOpen(true)}
              className={`px-2.5 sm:px-3 py-1.5 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap flex items-center gap-1.5 ${
                isAccountabilityArmed
                  ? 'border-amber-600/60 bg-amber-950/50 text-amber-300 hover:bg-amber-900/60'
                  : 'border-stone-700 bg-stone-900 text-stone-300 hover:bg-stone-800'
              }`}
            >
              <Lock className="w-3.5 h-3.5 text-amber-400 shrink-0" />
              <span className="hidden sm:inline">
                {isAccountabilityArmed ? `Locked: ${partnerName}` : 'Set Partner Lock'}
              </span>
              <span className="sm:hidden">
                {isAccountabilityArmed ? 'Locked' : 'Lock'}
              </span>
            </button>

            <button
              type="button"
              className="md:hidden p-2 rounded-lg border border-stone-800 bg-stone-900 text-stone-200 hover:bg-stone-800 transition-colors"
              aria-label="Toggle navigation menu"
              aria-expanded={isMobileMenuOpen}
              onClick={() => setIsMobileMenuOpen((prev) => !prev)}
            >
              {isMobileMenuOpen ? <X className="w-4 h-4" /> : <Menu className="w-4 h-4" />}
            </button>
          </div>
        </div>

        {/* Desktop Developer Tools Pill Group (visible md+, wraps cleanly without overflow) */}
        <div className="hidden md:block border-t border-stone-800/70 bg-[#141210]/90">
          <div className="max-w-7xl mx-auto px-6 py-2 flex items-center justify-between gap-3 flex-wrap">
            <nav className="flex items-center gap-1.5 flex-wrap" aria-label="Developer Tools">
              <span className="text-[11px] font-mono text-stone-400 uppercase tracking-wider mr-1">
                Developer Tools:
              </span>
              {DEV_TABS.map((tab) => (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => handleSelectView(tab.id)}
                  className={`px-2.5 py-1 rounded-md text-xs font-medium transition-colors whitespace-nowrap ${
                    activeView === tab.id
                      ? 'bg-amber-600 text-stone-950 font-semibold'
                      : 'bg-stone-900 text-stone-300 border border-stone-800 hover:border-stone-700 hover:text-white'
                  }`}
                >
                  {tab.label}
                </button>
              ))}
            </nav>

            <div className="flex items-center gap-3 font-mono text-[11px]">
              <span className="text-emerald-400 flex items-center gap-1.5">
                <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />
                <span>100% On-Device · Zero Egress</span>
              </span>
              <span className="text-stone-600" aria-hidden="true">·</span>
              <span className="text-amber-400">Memory: {vectorStore.length} Vectors</span>
            </div>
          </div>
        </div>

        {/* Mobile Navigation Drawer (<768px) */}
        {isMobileMenuOpen && (
          <nav
            aria-label="Mobile navigation"
            className="md:hidden border-t border-stone-800 bg-[#141210] px-4 py-3 space-y-3"
          >
            <div className="space-y-1">
              <div className="text-[10px] font-mono uppercase tracking-wider text-stone-400 px-2">
                Primary
              </div>
              {PRIMARY_TABS.map((tab) => (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => handleSelectView(tab.id)}
                  className={`w-full text-left px-3 py-2 rounded-lg text-sm font-medium transition-colors ${
                    activeView === tab.id
                      ? 'bg-amber-600/20 text-amber-200 border border-amber-500/40'
                      : 'text-stone-300 hover:bg-stone-900'
                  }`}
                >
                  {tab.label}
                </button>
              ))}
            </div>
            <div className="space-y-1 pt-2 border-t border-stone-800">
              <div className="text-[10px] font-mono uppercase tracking-wider text-stone-400 px-2">
                Developer Tools
              </div>
              {DEV_TABS.map((tab) => (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => handleSelectView(tab.id)}
                  className={`w-full text-left px-3 py-2 rounded-lg text-sm font-medium transition-colors ${
                    activeView === tab.id
                      ? 'bg-amber-600 text-stone-950 font-semibold'
                      : 'text-stone-300 hover:bg-stone-900'
                  }`}
                >
                  {tab.label}
                </button>
              ))}
            </div>
          </nav>
        )}
      </header>

      {/* Compact Status Strip (mobile & tablet context) */}
      <div className="md:hidden border-b border-stone-800/80 bg-[#141210]/80 px-4 py-2 flex items-center justify-between text-[11px] font-mono">
        <span className="text-emerald-400 flex items-center gap-1.5">
          <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />
          <span>Zero Network Egress</span>
        </span>
        <span className="text-amber-400">Memory: {vectorStore.length} Vectors</span>
      </div>

      {/* System Toast Notification */}
      {systemToast && (
        <div className="fixed bottom-6 right-6 z-50 p-3.5 bg-stone-900 border border-stone-700 rounded-xl shadow-2xl flex items-center gap-2.5 text-xs text-stone-200 animate-in slide-in-from-bottom duration-200">
          <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
          <span>{systemToast}</span>
        </div>
      )}

      {/* Main Workspace Body */}
      <main className="flex-1 max-w-7xl w-full mx-auto p-4 sm:p-6">
        
        {/* VIEW 1: LIVE SIMULATOR */}
        {activeView === 'simulator' && (
          <div className="space-y-6">
            <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
              
              {/* Left Column: Handset Simulator */}
              <div className="lg:col-span-5 flex flex-col items-center">
                <div className="w-full flex items-center justify-between mb-3 text-xs text-stone-400">
                  <span className="font-semibold text-stone-200">Simulated Android 14 System Shell</span>
                  <span className="font-mono text-[11px] text-amber-400/80">API 34 · HardwareBuffer</span>
                </div>

                <PhoneSimulator
                  currentScenario={currentScenario}
                  onSelectScenario={(sc) => {
                    setCurrentScenario(sc);
                    setCustomUrl(null);
                  }}
                  evaluationResult={evaluationResult}
                  lastBlocked={lastBlocked}
                  policyState={policyState}
                  vectorStore={vectorStore}
                  zenGuards={zenGuards}
                  onToggleZenGuard={(key) =>
                    setZenGuards((prev) => ({ ...prev, [key]: !prev[key] }))
                  }
                  onOpenFeedback={() => setIsFeedbackModalOpen(true)}
                  onOpenAccountabilityModal={() => setIsAccountabilityModalOpen(true)}
                  onQuickFalsePositive={() => {
                    if (evaluationResult.embedding) {
                      handleFalsePositiveFeedback(evaluationResult.embedding, currentScenario.appPackage);
                    }
                  }}
                  onQuickTruePositive={() => {
                    if (evaluationResult.embedding) {
                      handleTruePositiveFeedback(evaluationResult.embedding, currentScenario.appPackage);
                    }
                  }}
                  onAttemptTamper={handleAttemptTamper}
                  onCustomUrlChange={(url) => setCustomUrl(url)}
                />
              </div>

              {/* Right Column: Real-Time Edge Pipeline Inspector */}
              <div className="lg:col-span-7 space-y-4">
                <div className="flex items-center justify-between text-xs text-stone-400">
                  <span className="font-semibold text-stone-200">Edge Decision Engine Pipeline</span>
                  <span className="font-mono text-amber-400 text-[11px]">
                    Real-Time Dual Output Inspection
                  </span>
                </div>

                <PipelineInspector
                  result={evaluationResult}
                  vectorStore={vectorStore}
                  isElementCovered={isInspectorElementCovered}
                />

                {/* Quick Feedback Card in Dashboard */}
                <div className="p-4 bg-[#1c1917]/90 border border-stone-800 rounded-xl space-y-3">
                  <div className="flex items-center justify-between">
                    <h4 className="text-xs font-semibold text-white">Last Blocked Content Feedback Calibration</h4>
                    <span className="text-[10px] font-mono text-stone-400">Module: :core-learning</span>
                  </div>

                  {lastBlocked ? (
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-xs bg-[#141210] p-3 rounded-lg border border-stone-800">
                      <div className="space-y-0.5">
                        <div className="text-red-400 font-medium truncate max-w-sm">
                          {lastBlocked.reason}
                        </div>
                        <div className="text-[11px] text-stone-400 font-mono">
                          App: {lastBlocked.sourcePackage} · Time: {new Date(lastBlocked.timestamp).toLocaleTimeString()}
                        </div>
                      </div>

                      <button
                        type="button"
                        onClick={() => setIsFeedbackModalOpen(true)}
                        className="px-3 py-1.5 bg-amber-600 hover:bg-amber-500 text-stone-950 rounded-lg text-xs font-semibold whitespace-nowrap shrink-0 transition-colors"
                      >
                        Review Feedback
                      </button>
                    </div>
                  ) : (
                    <p className="text-xs text-stone-400">No content blocked yet during this session.</p>
                  )}
                </div>
              </div>
            </div>
          </div>
        )}

        {/* VIEW 2: PHONE TESTING & DEPLOYMENT GUIDE */}
        {activeView === 'phone_test' && (
          <PhoneTestingGuide />
        )}

        {/* VIEW 3: TEST SUITE & OPTIMIZATION BENCHMARK LAB */}
        {activeView === 'lab' && (
          <TestingOptimizationLab />
        )}

        {/* VIEW 4: VECTOR MEMORY BANK */}
        {activeView === 'memory' && (
          <VectorMemoryBank
            vectorStore={vectorStore}
            onAddEmbedding={(vector, label, sourcePackage) => {
              const newId = Date.now() % 10000;
              setVectorStore(prev => [
                {
                  id: newId,
                  timestamp: Date.now(),
                  label,
                  sourcePackage,
                  vector,
                  samplePreview: `${label} #${newId}`
                },
                ...prev
              ]);
              showToast(`Added embedding #${newId} to local Room DB.`);
            }}
            onDeleteEmbedding={(id) => {
              setVectorStore(prev => prev.filter(v => v.id !== id));
              showToast(`Deleted embedding #${id} from local Room DB.`);
            }}
            onResetDefaults={() => {
              setVectorStore(INITIAL_VECTOR_STORE);
              showToast('Reset vector database to default seeds.');
            }}
            onClearAll={() => {
              setVectorStore([]);
              showToast('Cleared all embeddings from vector memory.');
            }}
            currentQueryVector={evaluationResult.embedding}
          />
        )}

        {/* VIEW 4: ANTI-TAMPER & ADB TERMINAL */}
        {activeView === 'terminal' && (
          <AntiTamperTerminal
            policyState={policyState}
            onTogglePolicy={(key) => {
              if (isAccountabilityArmed && (key === 'isUninstallBlocked' || key === 'isFactoryResetBlocked' || key === 'isAccessibilityLocked')) {
                showToast(`Policy '${key}' is locked by partner (${partnerName}). Passcode required.`);
                setIsAccountabilityModalOpen(true);
                return;
              }
              setPolicyState(prev => ({
                ...prev,
                [key]: !prev[key]
              }));
              showToast(`Updated policy: ${key}`);
            }}
            onEnforceAll={() => {
              setPolicyState(prev => ({
                ...prev,
                isDeviceOwner: true,
                isAdminActive: true,
                isUninstallBlocked: true,
                isFactoryResetBlocked: true,
                isSafeBootBlocked: true,
                isAccessibilityLocked: true
              }));
              showToast('Enforced full Device Owner lockdown.');
            }}
            onResetPolicies={() => {
              if (isAccountabilityArmed) {
                showToast(`Accountability Lock Active! Hand phone to ${partnerName} to unlock.`);
                setIsAccountabilityModalOpen(true);
                return;
              }
              setPolicyState(prev => ({
                ...prev,
                isDeviceOwner: false,
                isAdminActive: false,
                isUninstallBlocked: false,
                isFactoryResetBlocked: false,
                isSafeBootBlocked: false,
                isAccessibilityLocked: false,
                isAccountabilityArmed: false
              }));
              showToast('Policies relaxed for testing.');
            }}
            onOpenAccountabilityModal={() => setIsAccountabilityModalOpen(true)}
          />
        )}

        {/* VIEW 5: SOURCE ARCHITECTURE & CODE EXPLORER */}
        {activeView === 'code' && (
          <CodeExplorer />
        )}

        {/* VIEW 6: OFFLINE PARTNER PORTAL */}
        {activeView === 'partner' && (
          <PartnerPortal />
        )}

      </main>

      {/* Interactive Feedback Dialog Component */}
      <FeedbackModal
        isOpen={isFeedbackModalOpen}
        onClose={() => setIsFeedbackModalOpen(false)}
        lastBlocked={lastBlocked}
        onConfirmFalsePositive={(embedding, sourcePackage) => {
          handleFalsePositiveFeedback(embedding, sourcePackage);
        }}
        onConfirmTruePositive={(embedding, sourcePackage) => {
          handleTruePositiveFeedback(embedding, sourcePackage);
        }}
      />

      {/* Accountability Partner Passcode Lockout Modal */}
      <AccountabilityLockoutModal
        isOpen={isAccountabilityModalOpen}
        onClose={() => setIsAccountabilityModalOpen(false)}
        isArmed={isAccountabilityArmed}
        partnerName={partnerName}
        onArmLockdown={handleArmLockdown}
        onDisarmLockdown={handleDisarmLockdown}
        auditLogs={auditLogs}
      />

      {/* Footer */}
      <footer className="border-t border-stone-800/80 bg-[#0c0a09] py-4 px-6 text-xs text-stone-400">
        <div className="max-w-7xl mx-auto flex flex-col sm:flex-row items-center justify-between gap-2">
          <span>CapyGuard (SentinelEdge Engine) · Clean Architecture with MVVM · Kotlin Coroutines &amp; Flow</span>
          <span>Zero Network Egress · API Level 31+ (Android 12+) · Salted PBKDF2 Accountability Lock</span>
        </div>
      </footer>
    </div>
  );
}
