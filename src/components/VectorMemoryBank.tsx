import React, { useState } from 'react';
import {
  Database,
  Trash2,
  Plus,
  RefreshCw,
  Search,
  CheckCircle2,
  AlertCircle,
  Binary,
  Layers,
  ArrowRight
} from 'lucide-react';
import { StoredEmbedding } from '../types/sentinel';
import { computeCosineSimilarity, generateSeededEmbedding, INITIAL_VECTOR_STORE } from '../services/vectorMath';

interface VectorMemoryBankProps {
  vectorStore: StoredEmbedding[];
  onAddEmbedding: (vector: number[], label: string, sourcePackage: string) => void;
  onDeleteEmbedding: (id: number) => void;
  onResetDefaults: () => void;
  onClearAll: () => void;
  currentQueryVector?: number[];
}

export const VectorMemoryBank: React.FC<VectorMemoryBankProps> = ({
  vectorStore,
  onAddEmbedding,
  onDeleteEmbedding,
  onResetDefaults,
  onClearAll,
  currentQueryVector
}) => {
  const [newLabel, setNewLabel] = useState('');
  const [newPackage, setNewPackage] = useState('com.example.app');
  const [showAddForm, setShowAddForm] = useState(false);
  const [selectedVector, setSelectedVector] = useState<StoredEmbedding | null>(null);

  // Compute similarities against currentQueryVector if available
  const rankedVectors = React.useMemo(() => {
    if (!currentQueryVector) {
      return vectorStore.map(v => ({ ...v, similarity: 0 }));
    }
    return vectorStore.map(v => ({
      ...v,
      similarity: computeCosineSimilarity(currentQueryVector, v.vector)
    })).sort((a, b) => b.similarity - a.similarity);
  }, [vectorStore, currentQueryVector]);

  const handleManualAdd = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newLabel.trim()) return;
    const syntheticVec = generateSeededEmbedding(newLabel);
    onAddEmbedding(syntheticVec, newLabel.trim().toUpperCase(), newPackage.trim());
    setNewLabel('');
    setShowAddForm(false);
  };

  return (
    <div className="space-y-4">
      {/* Overview & Action Strip */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 bg-slate-900/80 border border-slate-800 rounded-xl">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <Database className="w-5 h-5 text-sky-400" />
            <h3 className="text-sm font-semibold text-white">On-Device Room Vector Memory Database</h3>
            <span className="px-2 py-0.5 text-[11px] font-mono bg-sky-950 text-sky-300 border border-sky-800/60 rounded">
              {vectorStore.length} Vector Records
            </span>
          </div>
          <p className="text-xs text-slate-400">
            Stores 512-dim float embeddings (<code className="text-slate-300 font-mono">BLOB</code> in SQLite). Zero cloud backpropagation.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setShowAddForm(!showAddForm)}
            className="px-3 py-1.5 text-xs font-medium text-white bg-blue-600 hover:bg-blue-500 rounded-lg flex items-center gap-1.5 transition-colors"
          >
            <Plus className="w-3.5 h-3.5" />
            <span>Add Embedding</span>
          </button>
          <button
            type="button"
            onClick={onResetDefaults}
            className="px-3 py-1.5 text-xs font-medium text-slate-300 bg-slate-800 hover:bg-slate-700 rounded-lg flex items-center gap-1.5 transition-colors"
            title="Reset to default seed memory bank"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            <span>Reset Seeds</span>
          </button>
          <button
            type="button"
            onClick={onClearAll}
            className="px-3 py-1.5 text-xs font-medium text-red-400 bg-red-950/40 hover:bg-red-900/40 border border-red-800/60 rounded-lg flex items-center gap-1.5 transition-colors"
            title="Clear all stored vectors"
          >
            <Trash2 className="w-3.5 h-3.5" />
            <span>Clear All</span>
          </button>
        </div>
      </div>

      {/* Manual Add Form */}
      {showAddForm && (
        <form onSubmit={handleManualAdd} className="p-4 bg-slate-900/90 border border-slate-700 rounded-xl space-y-3">
          <h4 className="text-xs font-semibold text-slate-200">Ingest Confirmed Visual Embedding Pattern</h4>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">Pattern Label</label>
              <input
                type="text"
                value={newLabel}
                onChange={(e) => setNewLabel(e.target.value)}
                placeholder="e.g. USER_FLAGGED_SWIMWEAR"
                className="w-full bg-slate-950 border border-slate-700 rounded px-3 py-1.5 text-xs text-slate-200 focus:outline-none focus:border-sky-500"
                required
              />
            </div>
            <div>
              <label className="block text-[11px] text-slate-400 mb-1">Source Package</label>
              <input
                type="text"
                value={newPackage}
                onChange={(e) => setNewPackage(e.target.value)}
                placeholder="e.g. com.instagram.android"
                className="w-full bg-slate-950 border border-slate-700 rounded px-3 py-1.5 text-xs text-slate-200 focus:outline-none focus:border-sky-500"
                required
              />
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-1">
            <button
              type="button"
              onClick={() => setShowAddForm(false)}
              className="px-3 py-1.5 text-xs text-slate-400 hover:text-slate-200"
            >
              Cancel
            </button>
            <button
              type="submit"
              className="px-4 py-1.5 bg-blue-600 hover:bg-blue-500 text-xs font-medium text-white rounded"
            >
              Ingest into Room DB
            </button>
          </div>
        </form>
      )}

      {/* Vector Store Table */}
      <div className="bg-slate-900/60 border border-slate-800 rounded-xl overflow-hidden">
        <div className="px-4 py-3 border-b border-slate-800 flex items-center justify-between text-xs text-slate-300">
          <span className="font-semibold">Local Vector Memory Table (<code className="text-slate-400 font-mono">blocked_embeddings</code>)</span>
          <span className="text-[11px] text-slate-500 font-mono">Cosine Match Threshold: ≥ 0.880</span>
        </div>

        {rankedVectors.length === 0 ? (
          <div className="p-8 text-center text-xs text-slate-500 space-y-2">
            <Database className="w-8 h-8 mx-auto text-slate-600" />
            <p>Vector database is currently empty.</p>
            <button
              type="button"
              onClick={onResetDefaults}
              className="text-sky-400 hover:underline"
            >
              Load seed vectors
            </button>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-slate-950/80 text-[11px] font-mono text-slate-400 border-b border-slate-800">
                <tr>
                  <th className="py-2.5 px-4 font-normal">ID</th>
                  <th className="py-2.5 px-4 font-normal">Pattern Label</th>
                  <th className="py-2.5 px-4 font-normal">Source Package</th>
                  <th className="py-2.5 px-4 font-normal">Vector Preview</th>
                  <th className="py-2.5 px-4 font-normal text-right">Similarity vs Current</th>
                  <th className="py-2.5 px-4 font-normal text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/60 font-mono text-slate-300">
                {rankedVectors.map((item) => (
                  <tr key={item.id} className="hover:bg-slate-800/40 transition-colors">
                    <td className="py-2.5 px-4 text-slate-400">#{item.id}</td>
                    <td className="py-2.5 px-4 font-medium text-slate-200">
                      {item.label}
                    </td>
                    <td className="py-2.5 px-4 text-slate-400 text-[11px]">
                      {item.sourcePackage}
                    </td>
                    <td className="py-2.5 px-4 text-slate-500 text-[10px]">
                      512f · [{item.vector.slice(0, 3).map(v => v.toFixed(3)).join(', ')}, ...]
                    </td>
                    <td className="py-2.5 px-4 text-right tabular-nums">
                      {currentQueryVector ? (
                        <span className={`px-2 py-0.5 rounded text-[11px] font-bold ${
                          item.similarity >= 0.88
                            ? 'bg-red-950 text-red-400 border border-red-800/60'
                            : item.similarity >= 0.70
                            ? 'bg-amber-950 text-amber-400'
                            : 'text-slate-400'
                        }`}>
                          {(item.similarity * 100).toFixed(1)}%
                        </span>
                      ) : (
                        <span className="text-slate-600">—</span>
                      )}
                    </td>
                    <td className="py-2.5 px-4 text-right">
                      <button
                        type="button"
                        onClick={() => onDeleteEmbedding(item.id)}
                        className="p-1 text-slate-500 hover:text-red-400 transition-colors"
                        title="Delete from Room DB"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Vector Math Explanation Card */}
      <div className="p-4 bg-slate-900/40 border border-slate-800/80 rounded-xl space-y-2 text-xs text-slate-400">
        <h4 className="text-xs font-semibold text-slate-200 flex items-center gap-1.5">
          <Binary className="w-4 h-4 text-sky-400" />
          <span>Vectorized Cosine Similarity &amp; Fast Dot Product</span>
        </h4>
        <p className="leading-relaxed">
          Because SentinelEdge normalizes feature vectors upon extraction (<code className="text-slate-300 font-mono">||A|| = ||B|| = 1.0</code>), the cosine formula simplifies strictly to the inner dot product:
        </p>
        <div className="p-2.5 bg-slate-950 rounded font-mono text-[11px] text-sky-300 text-center">
          Cosine Similarity(A, B) = ∑ (A[i] × B[i])
        </div>
        <p className="leading-relaxed text-[11px]">
          Searching across thousands of 512-dimension vector records executes on-device in under <strong>2 milliseconds</strong> using vectorized CPU SIMD instructions without triggering GC pauses or battery drain.
        </p>
      </div>
    </div>
  );
};
