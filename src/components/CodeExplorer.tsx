import React, { useState } from 'react';
import {
  FileCode,
  Copy,
  Check,
  Download,
  FolderArchive,
  CheckCircle2,
  ExternalLink
} from 'lucide-react';
import JSZip from 'jszip';
import { ANDROID_SOURCE_FILES, SourceFile } from '../data/sourceCodeFiles';

export const CodeExplorer: React.FC = () => {
  const [selectedFile, setSelectedFile] = useState<SourceFile>(ANDROID_SOURCE_FILES[0]);
  const [copied, setCopied] = useState(false);
  const [isZipping, setIsZipping] = useState(false);
  const [zipSuccess, setZipSuccess] = useState(false);

  const handleCopy = () => {
    navigator.clipboard.writeText(selectedFile.code);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  const handleDownloadSingle = () => {
    const blob = new Blob([selectedFile.code], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = selectedFile.filename;
    link.click();
    URL.revokeObjectURL(url);
  };

  const handleDownloadFullZip = async () => {
    setIsZipping(true);
    try {
      const zip = new JSZip();

      // Add all source code files into their relative folder structure
      for (const file of ANDROID_SOURCE_FILES) {
        zip.file(file.path, file.code);
      }

      // Add root gradle and project wrappers
      zip.file('android/README.md', `# SentinelEdge Android Project
Production-grade, anti-tamper on-device adult content blocker for Android 12+ (API 31+).

## Modules
- \`:app\`: Main activity, Jetpack Compose dashboard, feedback UI dialogs
- \`:core-policy\`: DeviceAdminReceiver & DevicePolicyManager lockdown
- \`:core-interceptor\`: Throttled AccessibilityService & screenshot capture
- \`:core-ml\`: MobileNetV3 dual-output TFLite backbone (logits + 512-dim embedding)
- \`:core-learning\`: Room SQLite VectorMemoryDatabase with k-NN Cosine Similarity
- \`:core-decision\`: Multi-tiered pipeline coordinator

## ADB Device Owner Provisioning
\`\`\`bash
adb install -r -g app-release.apk
adb shell dpm set-device-owner com.sentinel.edge/.policy.SentinelDeviceAdminReceiver
\`\`\`
`);

      const content = await zip.generateAsync({ type: 'blob' });
      const url = URL.createObjectURL(content);
      const link = document.createElement('a');
      link.href = url;
      link.download = 'SentinelEdge-Android-CleanArchitecture.zip';
      link.click();
      URL.revokeObjectURL(url);
      setZipSuccess(true);
      setTimeout(() => setZipSuccess(false), 4000);
    } catch (e) {
      console.error('Failed to create ZIP package', e);
    } finally {
      setIsZipping(false);
    }
  };

  return (
    <div className="space-y-4">
      {/* Top Banner & Exporter */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 bg-slate-900/80 border border-slate-800 rounded-xl">
        <div>
          <div className="flex items-center gap-2">
            <FileCode className="w-5 h-5 text-sky-400" />
            <h3 className="text-sm font-semibold text-white">Production Android Architecture &amp; Source Files</h3>
          </div>
          <p className="text-xs text-slate-400 mt-0.5">
            Complete, self-contained Kotlin and XML files for Android 12+ (API 31+) Clean Architecture.
          </p>
        </div>

        <button
          type="button"
          onClick={handleDownloadFullZip}
          disabled={isZipping}
          className="px-4 py-2 bg-emerald-600 hover:bg-emerald-500 active:bg-emerald-700 text-white rounded-lg text-xs font-semibold flex items-center gap-2 shadow-lg shadow-emerald-950/40 transition-colors disabled:opacity-50 shrink-0"
        >
          {zipSuccess ? (
            <>
              <CheckCircle2 className="w-4 h-4 text-white" />
              <span>Downloaded ZIP!</span>
            </>
          ) : (
            <>
              <FolderArchive className="w-4 h-4" />
              <span>{isZipping ? 'Packaging...' : 'Download Full Android Project (.zip)'}</span>
            </>
          )}
        </button>
      </div>

      {/* Main Workspace Layout */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        {/* File Navigator Sidebar */}
        <div className="lg:col-span-4 bg-slate-900/60 border border-slate-800 rounded-xl p-3 space-y-1.5 h-[560px] overflow-y-auto">
          <div className="text-[11px] font-mono text-slate-500 uppercase px-2 py-1">Required Deliverables</div>
          {ANDROID_SOURCE_FILES.map((file) => (
            <button
              key={file.id}
              type="button"
              onClick={() => setSelectedFile(file)}
              className={`w-full text-left p-2.5 rounded-lg text-xs transition-colors flex items-start gap-2.5 ${
                selectedFile.id === file.id
                  ? 'bg-sky-950 text-white border border-sky-800/80'
                  : 'text-slate-300 hover:bg-slate-800/60'
              }`}
            >
              <FileCode className={`w-4 h-4 shrink-0 mt-0.5 ${selectedFile.id === file.id ? 'text-sky-400' : 'text-slate-500'}`} />
              <div className="min-w-0 flex-1">
                <div className="font-medium truncate font-mono text-[12px]">{file.filename}</div>
                <div className="text-[10px] text-slate-400 truncate">{file.module}</div>
              </div>
            </button>
          ))}
        </div>

        {/* Code Viewport */}
        <div className="lg:col-span-8 bg-slate-950 border border-slate-800 rounded-xl overflow-hidden flex flex-col h-[560px]">
          {/* File Header Bar */}
          <div className="px-4 py-2.5 bg-slate-900/90 border-b border-slate-800 flex items-center justify-between text-xs text-slate-300">
            <div className="min-w-0 pr-2">
              <span className="font-mono text-white font-medium">{selectedFile.filename}</span>
              <span className="text-[10px] text-slate-500 block font-mono truncate">{selectedFile.path}</span>
            </div>

            <div className="flex items-center gap-1.5 shrink-0">
              <button
                type="button"
                onClick={handleCopy}
                className="px-2.5 py-1 text-[11px] font-medium bg-slate-800 hover:bg-slate-700 text-slate-200 rounded flex items-center gap-1 transition-colors"
                title="Copy code to clipboard"
              >
                {copied ? (
                  <>
                    <Check className="w-3.5 h-3.5 text-emerald-400" />
                    <span>Copied</span>
                  </>
                ) : (
                  <>
                    <Copy className="w-3.5 h-3.5" />
                    <span>Copy</span>
                  </>
                )}
              </button>
              <button
                type="button"
                onClick={handleDownloadSingle}
                className="px-2.5 py-1 text-[11px] font-medium bg-slate-800 hover:bg-slate-700 text-slate-200 rounded flex items-center gap-1 transition-colors"
                title="Download this file"
              >
                <Download className="w-3.5 h-3.5" />
                <span>Save</span>
              </button>
            </div>
          </div>

          {/* Description Lead */}
          <div className="px-4 py-1.5 bg-slate-900/40 border-b border-slate-800 text-[11px] text-slate-400">
            {selectedFile.description}
          </div>

          {/* Code Body */}
          <div className="flex-1 overflow-auto p-4 font-mono text-[11px] text-slate-300 leading-relaxed select-text bg-[#030712]">
            <pre className="overflow-x-auto whitespace-pre">
              {selectedFile.code}
            </pre>
          </div>
        </div>
      </div>
    </div>
  );
};
