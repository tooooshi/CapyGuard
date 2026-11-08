import React, { useState, useMemo } from 'react';
import {
  Shield,
  Smartphone,
  Cpu,
  Database,
  Terminal,
  FileCode,
  Download,
  AlertCircle,
  CheckCircle2,
  Lock,
  Layers,
  ArrowRight,
  ExternalLink,
  Info
} from 'lucide-react';
import {
  EvaluationResult,
  LastBlockedContext,
  PolicyState,
  StoredEmbedding
} from './types/sentinel';
import {
  PRESET_SCENARIOS,
  TestScenario,
  evaluateSimulatorFrame
} from './services/simulatorEngine';
import {
  INITIAL_VECTOR_STORE,
  computeCosineSimilarity,
  generateSeededEmbedding
} from './services/vectorMath';
import { PhoneSimulator } from './components/PhoneSimulator';
import { PipelineInspector } from './components/PipelineInspector';
import { VectorMemoryBank } from './components/VectorMemoryBank';
import { AntiTamperTerminal } from './components/AntiTamperTerminal';
import { CodeExplorer } from './components/CodeExplorer';
import { PhoneTestingGuide } from './components/PhoneTestingGuide';
import { FeedbackModal } from './components/FeedbackModal';

export default function App() {
  // Navigation tabs
  const [activeView, setActiveView] = useState<'simulator' | 'phone_test' | 'memory' | 'terminal' | 'code'>('simulator');

  // Simulation scenario state
  const [currentScenario, setCurrentScenario] = useState<TestScenario>(PRESET_SCENARIOS[2]); // Ambiguous swimwear by default
  const [customUrl, setCustomUrl] = useState<string | null>(null);

  // Active on-device vector memory store (Module 4)
  const [vectorStore, setVectorStore] = useState<StoredEmbedding[]>(INITIAL_VECTOR_STORE);

  // OS Policy state (Module 1)
  const [policyState, setPolicyState] = useState<PolicyState>({
    isDeviceOwner: true,
    isAdminActive: true,
    isUninstallBlocked: true,
    isFactoryResetBlocked: true,
    isSafeBootBlocked: true,
    isAccessibilityLocked: true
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

  // Evaluate the current simulator frame against active vectors
  const evaluationResult: EvaluationResult = useMemo(() => {
    const textToCheck = customUrl !== null ? customUrl : currentScenario.visibleText;
    const res = evaluateSimulatorFrame(
      currentScenario,
      textToCheck,
      vectorStore
    );

    // If result blocks, record in lastBlocked context
    if (res.shouldBlock) {
      setTimeout(() => {
        setLastBlocked({
          id: 'block_' + Date.now(),
          timestamp: Date.now(),
          trigger: res.trigger,
          reason: res.reason,
          sourcePackage: res.sourcePackage,
          probabilities: res.probabilities,
          embedding: res.embedding,
          matchedVectorId: res.matchedVector?.id,
          similarityScore: res.similarityScore,
          screenContentSummary: currentScenario.visibleText
        });
      }, 0);
    }

    return res;
  }, [currentScenario, customUrl, vectorStore]);

  const showToast = (message: string) => {
    setSystemToast(message);
    setTimeout(() => setSystemToast(null), 4000);
  };

  // Feedback Action 1: Remove closest matching vector (False Positive)
  const handleFalsePositiveFeedback = (queryEmbedding: number[], sourcePackage: string) => {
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

  // Anti-Tamper Tamper Attempt Trigger from Simulator
  const handleAttemptTamper = (actionName: string) => {
    if (actionName === 'Uninstall') {
      if (policyState.isUninstallBlocked) {
        showToast('BLOCKED: DISALLOW_UNINSTALL_APPS prevents uninstalling SentinelEdge.');
      } else {
        showToast('App uninstalled (Protection was disabled).');
      }
    } else if (actionName === 'Force Stop') {
      showToast('BLOCKED: Device Owner policy prevents force-stopping active security components.');
    } else if (actionName === 'Disable Accessibility') {
      if (policyState.isAccessibilityLocked) {
        showToast('BLOCKED: setPermittedAccessibilityServices locks SentinelEdge as exclusive service.');
      } else {
        showToast('Accessibility service toggled off.');
      }
    }
  };

  return (
    <div className="min-h-screen bg-[#090d16] text-slate-100 flex flex-col font-sans">
      
      {/* Top Bar Contract: exactly 3 zones separated by gap-8 */}
      <header className="flex items-center justify-between gap-8 px-6 py-4 border-b border-slate-800 bg-[#090d16]/95 sticky top-0 z-40 backdrop-blur">
        {/* Zone 1: Single text element wordmark */}
        <div className="flex items-center gap-3 whitespace-nowrap shrink-0">
          <div className="w-8 h-8 rounded-lg bg-blue-600 flex items-center justify-center text-white font-bold shadow-md shadow-blue-900/40">
            <Shield className="w-5 h-5 text-white" />
          </div>
          <span className="text-lg font-bold tracking-tight text-white whitespace-nowrap">
            SentinelEdge
          </span>
        </div>

        {/* Zone 2: Clean single-line text navigation links */}
        <nav className="hidden md:flex items-center gap-6 text-sm font-medium text-slate-400">
          <button
            onClick={() => setActiveView('simulator')}
            className={`transition-colors whitespace-nowrap shrink-0 ${
              activeView === 'simulator' ? 'text-white font-semibold' : 'hover:text-slate-200'
            }`}
          >
            Live Simulator
          </button>
          <button
            onClick={() => setActiveView('phone_test')}
            className={`transition-colors whitespace-nowrap shrink-0 ${
              activeView === 'phone_test' ? 'text-white font-semibold' : 'hover:text-slate-200'
            }`}
          >
            Test on Physical Phone
          </button>
          <button
            onClick={() => setActiveView('memory')}
            className={`transition-colors whitespace-nowrap shrink-0 ${
              activeView === 'memory' ? 'text-white font-semibold' : 'hover:text-slate-200'
            }`}
          >
            Vector Memory Bank
          </button>
          <button
            onClick={() => setActiveView('terminal')}
            className={`transition-colors whitespace-nowrap shrink-0 ${
              activeView === 'terminal' ? 'text-white font-semibold' : 'hover:text-slate-200'
            }`}
          >
            Anti-Tamper &amp; ADB
          </button>
          <button
            onClick={() => setActiveView('code')}
            className={`transition-colors whitespace-nowrap shrink-0 ${
              activeView === 'code' ? 'text-white font-semibold' : 'hover:text-slate-200'
            }`}
          >
            Source Architecture
          </button>
        </nav>

        {/* Zone 3: 1 primary action */}
        <div className="flex items-center gap-3 shrink-0">
          <button
            type="button"
            onClick={() => setActiveView('phone_test')}
            className="px-4 py-2 text-xs font-medium text-white bg-blue-600 rounded-lg hover:bg-blue-500 transition-colors whitespace-nowrap shrink-0 shadow-md shadow-blue-950/40 flex items-center gap-1.5"
          >
            <Smartphone className="w-3.5 h-3.5" />
            <span>Install on My Phone</span>
          </button>
        </div>
      </header>

      {/* Hero / Context Sub-Header */}
      <div className="border-b border-slate-800/80 bg-slate-950/40 px-6 py-3.5">
        <div className="max-w-7xl mx-auto flex flex-col md:flex-row md:items-center justify-between gap-3 text-xs">
          <div className="flex items-center gap-2 text-slate-400">
            <span className="text-slate-200 font-semibold">Architecture:</span>
            <span>Device Owner (API 31+)</span>
            <span aria-hidden="true">·</span>
            <span>1.5 FPS Throttled Accessibility Interceptor</span>
            <span aria-hidden="true">·</span>
            <span>MobileNetV3 Dual-Tensor TFLite</span>
            <span aria-hidden="true">·</span>
            <span>Room k-NN Vector Learning</span>
          </div>

          <div className="flex items-center gap-3 font-mono text-[11px]">
            <span className="text-emerald-400 flex items-center gap-1">
              <span className="w-1.5 h-1.5 rounded-full bg-emerald-400"></span>
              <span>Zero Network Egress</span>
            </span>
            <span className="text-slate-500">·</span>
            <span className="text-sky-400">Memory Bank: {vectorStore.length} Vectors</span>
          </div>
        </div>
      </div>

      {/* System Toast Notification */}
      {systemToast && (
        <div className="fixed bottom-6 right-6 z-50 p-3.5 bg-slate-900 border border-slate-700 rounded-xl shadow-2xl flex items-center gap-2.5 text-xs text-slate-200 animate-in slide-in-from-bottom duration-200">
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
                <div className="w-full flex items-center justify-between mb-3 text-xs text-slate-400">
                  <span className="font-semibold text-slate-200">Simulated Android 14 System Shell</span>
                  <span className="font-mono text-[11px] text-slate-500">API 34 · HardwareBuffer</span>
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
                  onOpenFeedback={() => setIsFeedbackModalOpen(true)}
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
                <div className="flex items-center justify-between text-xs text-slate-400">
                  <span className="font-semibold text-slate-200">Edge Decision Engine Pipeline</span>
                  <span className="font-mono text-sky-400 text-[11px]">
                    Real-Time Dual Output Inspection
                  </span>
                </div>

                <PipelineInspector
                  result={evaluationResult}
                  vectorStore={vectorStore}
                />

                {/* Quick Feedback Card in Dashboard */}
                <div className="p-4 bg-slate-900/80 border border-slate-800 rounded-xl space-y-3">
                  <div className="flex items-center justify-between">
                    <h4 className="text-xs font-semibold text-white">Last Blocked Content Feedback Calibration</h4>
                    <span className="text-[10px] font-mono text-slate-400">Module: :core-learning</span>
                  </div>

                  {lastBlocked ? (
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-xs bg-slate-950/60 p-3 rounded-lg border border-slate-800/80">
                      <div className="space-y-0.5">
                        <div className="text-red-400 font-medium truncate max-w-sm">
                          {lastBlocked.reason}
                        </div>
                        <div className="text-[11px] text-slate-500 font-mono">
                          App: {lastBlocked.sourcePackage} · Time: {new Date(lastBlocked.timestamp).toLocaleTimeString()}
                        </div>
                      </div>

                      <button
                        type="button"
                        onClick={() => setIsFeedbackModalOpen(true)}
                        className="px-3 py-1.5 bg-blue-600 hover:bg-blue-500 text-white rounded text-xs font-medium whitespace-nowrap shrink-0 transition-colors"
                      >
                        Review Feedback
                      </button>
                    </div>
                  ) : (
                    <p className="text-xs text-slate-400">No content blocked yet during this session.</p>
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

        {/* VIEW 3: VECTOR MEMORY BANK */}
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
              setPolicyState(prev => ({
                ...prev,
                [key]: !prev[key]
              }));
              showToast(`Updated policy: ${key}`);
            }}
            onEnforceAll={() => {
              setPolicyState({
                isDeviceOwner: true,
                isAdminActive: true,
                isUninstallBlocked: true,
                isFactoryResetBlocked: true,
                isSafeBootBlocked: true,
                isAccessibilityLocked: true
              });
              showToast('Enforced full Device Owner lockdown.');
            }}
            onResetPolicies={() => {
              setPolicyState({
                isDeviceOwner: false,
                isAdminActive: false,
                isUninstallBlocked: false,
                isFactoryResetBlocked: false,
                isSafeBootBlocked: false,
                isAccessibilityLocked: false
              });
              showToast('Policies relaxed for testing.');
            }}
          />
        )}

        {/* VIEW 5: SOURCE ARCHITECTURE & CODE EXPLORER */}
        {activeView === 'code' && (
          <CodeExplorer />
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

      {/* Footer */}
      <footer className="border-t border-slate-800/80 bg-slate-950/60 py-4 px-6 text-xs text-slate-500">
        <div className="max-w-7xl mx-auto flex flex-col sm:flex-row items-center justify-between gap-2">
          <span>SentinelEdge Android Systems Architecture · Clean Architecture with MVVM</span>
          <span>Zero Network Egress · API Level 31+ (Android 12+)</span>
        </div>
      </footer>
    </div>
  );
}
