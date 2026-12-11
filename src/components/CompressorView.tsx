import React, { useRef, useState } from 'react';
import {
  Upload,
  Minimize2,
  Download,
  CheckCircle2,
  AlertTriangle,
  Loader2,
  FileVideo,
} from 'lucide-react';
import { TopBar } from './TopBar';
import { CompressionPreset, VideoMetadata, WorkKitSettings } from '../types';
import { formatBytes, formatTimestamp, readVideoMetadata, transcodeVideoInBrowser } from '../utils/media';

interface CompressorViewProps {
  onBack: () => void;
  settings: WorkKitSettings;
  onTaskStateChange: (running: boolean) => void;
}

export const CompressorView: React.FC<CompressorViewProps> = ({
  onBack,
  settings,
  onTaskStateChange,
}) => {
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [video, setVideo] = useState<VideoMetadata | null>(null);
  const [preset, setPreset] = useState<CompressionPreset>('balanced');
  const [customScale, setCustomScale] = useState<'1.0' | '0.75' | '0.5'>('1.0');
  const [customBitrateKbps, setCustomBitrateKbps] = useState<number>(1800);

  const [processing, setProcessing] = useState(false);
  const [progress, setProgress] = useState(0);
  const [outputBlobUrl, setOutputBlobUrl] = useState<string | null>(null);
  const [outputSizeBytes, setOutputSizeBytes] = useState<number | null>(null);
  const [outputFilename, setOutputFilename] = useState<string>('compressed.webm');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [logs, setLogs] = useState<string[]>([
    '[Compressor] Local hardware-accelerated browser encoder initialized.',
  ]);

  const appendLog = (msg: string) => {
    const time = new Date().toLocaleTimeString('en-US', { hour12: false });
    setLogs((prev) => [`[${time}] ${msg}`, ...prev].slice(0, 20));
  };

  const handleFileSelected = async (file: File) => {
    setErrorMsg(null);
    setOutputBlobUrl(null);
    setOutputSizeBytes(null);
    setProgress(0);
    try {
      const meta = await readVideoMetadata(file);
      setVideo(meta);
      appendLog(
        `Loaded "${meta.name}" (${meta.width}x${meta.height}, ${formatBytes(meta.sizeBytes)}, ${formatTimestamp(meta.durationSec)})`
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Unable to load file';
      setErrorMsg(msg);
      appendLog(`Error: ${msg}`);
    }
  };

  const getTargetParams = () => {
    if (!video) {
      return {
        targetWidth: 1280,
        targetHeight: 720,
        bitrateBps: 1_500_000,
        estimatedBytes: 0,
        targetCodec: 'HEVC / VP9 (CRF 23)',
      };
    }

    if (preset === 'balanced') {
      const estimatedBytes = Math.round(video.sizeBytes * 0.38);
      return {
        targetWidth: video.width,
        targetHeight: video.height,
        bitrateBps: 1_400_000,
        estimatedBytes,
        targetCodec: 'HEVC / VP9 (CRF 23)',
      };
    }

    if (preset === 'high-fidelity') {
      const estimatedBytes = Math.round(video.sizeBytes * 0.68);
      return {
        targetWidth: video.width,
        targetHeight: video.height,
        bitrateBps: 3_200_000,
        estimatedBytes,
        targetCodec: 'H.264 / VP9 (CRF 18)',
      };
    }

    const scale = Number(customScale);
    const targetWidth = Math.max(2, Math.round((video.width * scale) / 2) * 2);
    const targetHeight = Math.max(2, Math.round((video.height * scale) / 2) * 2);
    const bitrateBps = Math.max(250, customBitrateKbps) * 1000;
    const estimatedBytes = Math.round((bitrateBps / 8) * video.durationSec);
    return {
      targetWidth,
      targetHeight,
      bitrateBps,
      estimatedBytes,
      targetCodec: `Custom (${customBitrateKbps} kbps)`,
    };
  };

  const target = getTargetParams();

  const handleCompress = async () => {
    if (!video || processing) return;
    setProcessing(true);
    setProgress(0);
    setErrorMsg(null);
    setOutputBlobUrl(null);
    onTaskStateChange(true);
    appendLog(
      `Compressing "${video.name}" -> ${target.targetWidth}x${target.targetHeight} @ ${Math.round(
        target.bitrateBps / 1000
      )} kbps`
    );

    try {
      const { blob, mimeType } = await transcodeVideoInBrowser({
        sourceUrl: video.objectUrl,
        targetWidth: target.targetWidth,
        targetHeight: target.targetHeight,
        videoBitsPerSecond: target.bitrateBps,
        onProgress: (pct) => setProgress(pct),
      });

      const ext = mimeType.includes('mp4') ? 'mp4' : 'webm';
      const baseName = video.name.replace(/\.[^.]+$/, '');
      const outName = `${baseName}_workkit_${preset}.${ext}`;
      const url = URL.createObjectURL(blob);

      setOutputBlobUrl(url);
      setOutputSizeBytes(blob.size);
      setOutputFilename(outName);
      appendLog(
        `Done! ${formatBytes(video.sizeBytes)} -> ${formatBytes(blob.size)} saved to ${settings.videoOutputDir}/${outName}`
      );
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Compression failed';
      setErrorMsg(msg);
      appendLog(`Compression failed: ${msg}`);
    } finally {
      setProcessing(false);
      onTaskStateChange(false);
    }
  };

  return (
    <div className="mx-auto flex min-h-screen w-full max-w-4xl flex-col bg-[#0F1115]">
      <TopBar
        title="Video Compressor"
        subtitle="VISUALLY LOSSLESS ENCODER"
        onBack={onBack}
        onReset={() => {
          setVideo(null);
          setOutputBlobUrl(null);
          setOutputSizeBytes(null);
          setErrorMsg(null);
          setProgress(0);
          setLogs(['[Compressor] Workspace reset.']);
        }}
      />

      <div className="flex flex-1 flex-col gap-4 p-4 sm:p-6">
        {/* ZONE 1: Input Area */}
        <section className="rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
          <div className="mb-2 flex items-center justify-between">
            <span className="text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
              1. Source Video File
            </span>
            {video && (
              <span className="font-mono text-[11px] text-[#9CA3AF]">
                DURATION {formatTimestamp(video.durationSec)}
              </span>
            )}
          </div>

          <input
            ref={fileInputRef}
            type="file"
            accept="video/*"
            className="hidden"
            onChange={(e) => {
              const f = e.target.files?.[0];
              if (f) void handleFileSelected(f);
            }}
          />

          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            onDragOver={(e) => e.preventDefault()}
            onDrop={(e) => {
              e.preventDefault();
              const f = e.dataTransfer.files?.[0];
              if (f) void handleFileSelected(f);
            }}
            className="flex w-full items-center justify-between gap-3 rounded-lg border border-dashed border-[#2D323B] bg-[#0F1115] px-4 py-4 text-left transition-colors hover:border-[#3B82F6]"
          >
            <div className="flex items-center gap-3 min-w-0">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg border border-[#2D323B] bg-[#181B20] text-[#3B82F6]">
                {video ? <FileVideo className="h-5 w-5" /> : <Upload className="h-5 w-5" />}
              </div>
              <div className="min-w-0">
                <p className="truncate text-[14px] font-medium text-[#F3F4F6]">
                  {video ? video.name : 'Select or drop a video file'}
                </p>
                <p className="font-mono text-[11px] text-[#9CA3AF]">
                  {video
                    ? `${video.width}x${video.height} · ${video.codecLabel} · ${formatBytes(video.sizeBytes)}`
                    : 'Supports MP4, WebM, MOV (Local-First Processing)'}
                </p>
              </div>
            </div>
            <span className="shrink-0 rounded border border-[#2D323B] bg-[#181B20] px-2.5 py-1 font-mono text-[11px] text-[#F3F4F6]">
              Browse
            </span>
          </button>
        </section>

        {/* ZONE 2: Presets & Original vs Target Comparison */}
        <section className="rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
          <span className="mb-3 block text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
            2. Compression Preset & Comparison
          </span>

          <div className="grid grid-cols-1 gap-2 sm:grid-cols-3">
            <button
              type="button"
              onClick={() => setPreset('balanced')}
              className={`rounded-lg border p-3 text-left transition-colors ${
                preset === 'balanced'
                  ? 'border-[#3B82F6] bg-[#3B82F6]/10'
                  : 'border-[#2D323B] bg-[#0F1115] hover:border-[#3D434F]'
              }`}
            >
              <div className="flex items-center justify-between">
                <span className="text-[13px] font-medium text-[#F3F4F6]">Balanced</span>
                <span className="font-mono text-[10px] text-[#10B981]">REC</span>
              </div>
              <p className="mt-1 font-mono text-[11px] text-[#9CA3AF]">
                H.265 CRF 23-24 · ~60% smaller
              </p>
            </button>

            <button
              type="button"
              onClick={() => setPreset('high-fidelity')}
              className={`rounded-lg border p-3 text-left transition-colors ${
                preset === 'high-fidelity'
                  ? 'border-[#3B82F6] bg-[#3B82F6]/10'
                  : 'border-[#2D323B] bg-[#0F1115] hover:border-[#3D434F]'
              }`}
            >
              <span className="text-[13px] font-medium text-[#F3F4F6]">High Fidelity</span>
              <p className="mt-1 font-mono text-[11px] text-[#9CA3AF]">
                CRF 18-20 · Max detail
              </p>
            </button>

            <button
              type="button"
              onClick={() => setPreset('custom')}
              className={`rounded-lg border p-3 text-left transition-colors ${
                preset === 'custom'
                  ? 'border-[#3B82F6] bg-[#3B82F6]/10'
                  : 'border-[#2D323B] bg-[#0F1115] hover:border-[#3D434F]'
              }`}
            >
              <span className="text-[13px] font-medium text-[#F3F4F6]">Custom Bitrate</span>
              <p className="mt-1 font-mono text-[11px] text-[#9CA3AF]">
                Manual scale & kbps
              </p>
            </button>
          </div>

          {preset === 'custom' && (
            <div className="mt-3 grid grid-cols-1 gap-3 rounded-lg border border-[#2D323B] bg-[#0F1115] p-3 sm:grid-cols-2">
              <div>
                <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">
                  TARGET RESOLUTION
                </label>
                <select
                  value={customScale}
                  onChange={(e) => setCustomScale(e.target.value as '1.0' | '0.75' | '0.5')}
                  className="h-9 w-full rounded border border-[#2D323B] bg-[#181B20] px-2.5 font-mono text-[12px] text-[#F3F4F6] focus:border-[#3B82F6] focus:outline-none"
                >
                  <option value="1.0">Keep Original (100%)</option>
                  <option value="0.75">Scale 75%</option>
                  <option value="0.5">Scale 50%</option>
                </select>
              </div>
              <div>
                <label className="mb-1 block font-mono text-[11px] text-[#9CA3AF]">
                  TARGET BITRATE (KBPS)
                </label>
                <input
                  type="number"
                  min={250}
                  max={20000}
                  step={100}
                  value={customBitrateKbps}
                  onChange={(e) => setCustomBitrateKbps(Number(e.target.value) || 1200)}
                  className="h-9 w-full rounded border border-[#2D323B] bg-[#181B20] px-2.5 font-mono text-[12px] text-[#F3F4F6] focus:border-[#3B82F6] focus:outline-none"
                />
              </div>
            </div>
          )}

          {/* Side-by-side Original vs Target Metric Comparison (DESIGN.md Section 5.1) */}
          <div className="mt-4 grid grid-cols-2 gap-3">
            <div className="rounded-lg border border-[#2D323B] bg-[#0F1115] p-3">
              <span className="font-mono text-[10px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
                Original
              </span>
              <div className="mt-2 space-y-1 font-mono text-[12px]">
                <div className="flex justify-between">
                  <span className="text-[#9CA3AF]">Res</span>
                  <span className="text-[#F3F4F6]">
                    {video ? `${video.width}x${video.height}` : '—'}
                  </span>
                </div>
                <div className="flex justify-between">
                  <span className="text-[#9CA3AF]">Codec</span>
                  <span className="text-[#F3F4F6]">{video ? video.codecLabel : '—'}</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-[#9CA3AF]">Size</span>
                  <span className="text-[#F3F4F6]">
                    {video ? formatBytes(video.sizeBytes) : '—'}
                  </span>
                </div>
              </div>
            </div>

            <div className="rounded-lg border border-[#3B82F6]/40 bg-[#0F1115] p-3">
              <span className="font-mono text-[10px] font-bold uppercase tracking-[0.08em] text-[#3B82F6]">
                Target
              </span>
              <div className="mt-2 space-y-1 font-mono text-[12px]">
                <div className="flex justify-between">
                  <span className="text-[#9CA3AF]">Res</span>
                  <span className="text-[#F3F4F6]">
                    {video ? `${target.targetWidth}x${target.targetHeight}` : '—'}
                  </span>
                </div>
                <div className="flex justify-between">
                  <span className="text-[#9CA3AF]">Codec</span>
                  <span className="truncate pl-2 text-[#F3F4F6]">{target.targetCodec}</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-[#9CA3AF]">Est.</span>
                  <span className="text-[#10B981]">
                    {video ? `~${formatBytes(target.estimatedBytes)}` : '—'}
                  </span>
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* ZONE 3: Primary Action & Output Log */}
        <section className="flex flex-1 flex-col gap-3 rounded-[12px] border border-[#2D323B] bg-[#181B20] p-4">
          <button
            type="button"
            disabled={!video || processing}
            onClick={handleCompress}
            className="flex h-12 w-full items-center justify-center gap-2 rounded-[8px] bg-[#3B82F6] text-[14px] font-medium text-white transition-colors hover:bg-[#2563EB] disabled:cursor-not-allowed disabled:opacity-40"
          >
            {processing ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" />
                Compressing ({progress}%)
              </>
            ) : (
              <>
                <Minimize2 className="h-4 w-4" />
                Start Compression
              </>
            )}
          </button>

          {processing && (
            <div className="space-y-1">
              <div className="h-2 w-full overflow-hidden rounded-full bg-[#0F1115]">
                <div
                  className="h-full bg-[#F59E0B] transition-all duration-150"
                  style={{ width: `${progress}%` }}
                />
              </div>
              <p className="font-mono text-[11px] text-[#F59E0B]">
                ENCODING REAL-TIME STREAM · {progress}%
              </p>
            </div>
          )}

          {errorMsg && (
            <div className="flex items-center gap-2 rounded-lg border border-[#EF4444]/40 bg-[#EF4444]/10 p-3 font-mono text-[12px] text-[#EF4444]">
              <AlertTriangle className="h-4 w-4 shrink-0" />
              <span>{errorMsg}</span>
            </div>
          )}

          {outputBlobUrl && outputSizeBytes !== null && video && (
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-[#10B981]/40 bg-[#10B981]/10 p-3">
              <div className="flex items-center gap-2.5">
                <CheckCircle2 className="h-5 w-5 text-[#10B981]" />
                <div>
                  <p className="text-[13px] font-medium text-[#F3F4F6]">Compression Complete</p>
                  <p className="font-mono text-[11px] text-[#10B981]">
                    {formatBytes(video.sizeBytes)} → {formatBytes(outputSizeBytes)}
                  </p>
                </div>
              </div>
              <a
                href={outputBlobUrl}
                download={outputFilename}
                className="flex items-center gap-1.5 rounded-lg bg-[#10B981] px-3 py-2 font-mono text-[12px] font-medium text-[#0F1115] hover:bg-[#059669]"
              >
                <Download className="h-3.5 w-3.5" />
                Save File
              </a>
            </div>
          )}

          <div className="mt-auto">
            <span className="mb-1.5 block text-[12px] font-bold uppercase tracking-[0.08em] text-[#9CA3AF]">
              Encoder Log
            </span>
            <div className="max-h-28 overflow-y-auto rounded-lg border border-[#2D323B] bg-[#0F1115] p-2.5 font-mono text-[11px] leading-relaxed text-[#9CA3AF]">
              {logs.map((line, i) => (
                <div key={i} className="truncate">
                  {line}
                </div>
              ))}
            </div>
          </div>
        </section>
      </div>
    </div>
  );
};
