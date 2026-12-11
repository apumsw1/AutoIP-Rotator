import { useEffect, useRef, useState } from 'react';
import jsQR from 'jsqr';
import {
  AlertCircle,
  Camera,
  CheckCircle2,
  FileText,
  QrCode,
  Upload,
} from 'lucide-react';
import type { ServerSource } from '../types/vpn';
import { parseWireGuardConfig } from '../utils/wireguard';

interface QrScannerViewProps {
  onImportConfig: (params: {
    rawConf: string;
    customName: string;
    countryCode: string;
    city: string;
    source: ServerSource;
  }) => Promise<boolean>;
}

export function QrScannerView({ onImportConfig }: QrScannerViewProps) {
  const [mode, setMode] = useState<'qr' | 'paste'>('qr');
  const [cameraActive, setCameraActive] = useState(false);
  const [cameraError, setCameraError] = useState<string | null>(null);

  const [rawConfigText, setRawConfigText] = useState('');
  const [serverName, setServerName] = useState('');
  const [countryCode, setCountryCode] = useState('SG');
  const [cityName, setCityName] = useState('');
  const [detectedFromQr, setDetectedFromQr] = useState(false);
  const [scanError, setScanError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const videoRef = useRef<HTMLVideoElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);

  const stopCamera = () => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    setCameraActive(false);
  };

  useEffect(() => {
    return () => {
      stopCamera();
    };
  }, []);

  useEffect(() => {
    if (mode !== 'qr') {
      stopCamera();
    }
  }, [mode]);

  useEffect(() => {
    if (!cameraActive || mode !== 'qr') return;
    let cancelled = false;
    let timerId = 0;

    const scanFrame = () => {
      if (cancelled) return;
      const video = videoRef.current;
      const canvas = canvasRef.current;
      if (video && canvas && video.readyState >= HTMLMediaElement.HAVE_ENOUGH_DATA) {
        canvas.width = video.videoWidth || 640;
        canvas.height = video.videoHeight || 480;
        const ctx = canvas.getContext('2d', { willReadFrequently: true });
        if (ctx) {
          ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
          const imageData = ctx.getImageData(0, 0, canvas.width, canvas.height);
          const code = jsQR(imageData.data, imageData.width, imageData.height);
          if (code?.data) {
            const parsed = parseWireGuardConfig(code.data);
            if (parsed.ok) {
              setRawConfigText(code.data);
              setDetectedFromQr(true);
              setScanError(null);
              stopCamera();
              return;
            } else {
              setScanError('QR detected, but payload is not a valid WireGuard configuration.');
            }
          }
        }
      }
      timerId = window.setTimeout(scanFrame, 250);
    };

    timerId = window.setTimeout(scanFrame, 300);
    return () => {
      cancelled = true;
      window.clearTimeout(timerId);
    };
  }, [cameraActive, mode]);

  const startCamera = async () => {
    setCameraError(null);
    setScanError(null);
    if (!navigator.mediaDevices?.getUserMedia) {
      setCameraError('Browser camera API unavailable. Upload a QR image or paste .conf below.');
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: 'environment' },
      });
      streamRef.current = stream;
      setCameraActive(true);
      window.setTimeout(() => {
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          void videoRef.current.play();
        }
      }, 60);
    } catch (err) {
      setCameraError(
        err instanceof Error
          ? err.message
          : 'Camera access denied. Upload a QR image or switch to Paste .conf.'
      );
    }
  };

  const handleQrImageUpload = async (file: File | undefined) => {
    if (!file) return;
    setScanError(null);
    const img = new Image();
    const url = URL.createObjectURL(file);
    img.onload = () => {
      try {
        const canvas = document.createElement('canvas');
        canvas.width = img.width;
        canvas.height = img.height;
        const ctx = canvas.getContext('2d');
        if (!ctx) throw new Error('Canvas unavailable');
        ctx.drawImage(img, 0, 0);
        const imageData = ctx.getImageData(0, 0, canvas.width, canvas.height);
        const qr = jsQR(imageData.data, imageData.width, imageData.height);
        if (!qr?.data) {
          setScanError('No QR code found in the uploaded image.');
          return;
        }
        const parsed = parseWireGuardConfig(qr.data);
        if (parsed.ok) {
          setRawConfigText(qr.data);
          setDetectedFromQr(true);
          setScanError(null);
        } else {
          setScanError(`QR decoded, but invalid WireGuard config: ${parsed.error}`);
        }
      } catch {
        setScanError('Failed to decode QR image.');
      } finally {
        URL.revokeObjectURL(url);
      }
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      setScanError('Unable to read image file.');
    };
    img.src = url;
  };

  const handleConfFileUpload = async (file: File | undefined) => {
    if (!file) return;
    const text = await file.text();
    setRawConfigText(text);
    setDetectedFromQr(false);
    setScanError(null);
    if (!serverName) {
      setServerName(file.name.replace(/\.(conf|txt)$/i, ''));
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!rawConfigText.trim()) return;
    setSaving(true);
    try {
      await onImportConfig({
        rawConf: rawConfigText,
        customName: serverName,
        countryCode,
        city: cityName,
        source: detectedFromQr ? 'qr' : 'manual',
      });
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="max-w-3xl mx-auto space-y-5">
      {/* Mode Selector */}
      <div className="grid grid-cols-2 gap-2 p-1 rounded-xl bg-[#07130E] border border-[#1A4633]">
        <button
          type="button"
          onClick={() => setMode('qr')}
          className={`flex items-center justify-center gap-2 py-2.5 rounded-lg text-sm font-mono font-medium transition-colors ${
            mode === 'qr'
              ? 'bg-[#00FF88]/20 text-[#00FF88] border border-[#00FF88]/60'
              : 'text-[#83B89E] hover:text-[#E6FFF3]'
          }`}
        >
          <QrCode className="w-4 h-4" />
          <span>Scan QR</span>
        </button>
        <button
          type="button"
          onClick={() => setMode('paste')}
          className={`flex items-center justify-center gap-2 py-2.5 rounded-lg text-sm font-mono font-medium transition-colors ${
            mode === 'paste'
              ? 'bg-[#00FF88]/20 text-[#00FF88] border border-[#00FF88]/60'
              : 'text-[#83B89E] hover:text-[#E6FFF3]'
          }`}
        >
          <FileText className="w-4 h-4" />
          <span>Paste .conf</span>
        </button>
      </div>

      {/* Camera / Upload Box */}
      {mode === 'qr' && (
        <div className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-5 space-y-4">
          {!cameraActive ? (
            <div className="text-center space-y-3 py-4">
              <Camera className="w-10 h-10 text-[#00FF88] mx-auto" />
              <h2 className="text-base font-semibold text-[#E6FFF3]">
                WireGuard QR Optical Scanner
              </h2>
              <p className="text-sm text-[#83B89E] max-w-md mx-auto">
                Enable your camera to scan a WireGuard QR code live, or upload a QR screenshot.
              </p>
              {cameraError && (
                <div className="text-xs font-mono text-[#FFB800]">{cameraError}</div>
              )}
              <div className="flex flex-wrap items-center justify-center gap-3 pt-1">
                <button
                  type="button"
                  onClick={() => void startCamera()}
                  className="inline-flex items-center gap-2 px-4 py-2.5 rounded-lg bg-[#00FF88] text-[#030806] text-sm font-semibold"
                >
                  <Camera className="w-4 h-4" />
                  <span>Enable Camera Scanner</span>
                </button>
                <label className="inline-flex items-center gap-2 px-4 py-2.5 rounded-lg border border-[#00F0FF]/60 text-[#00F0FF] text-sm font-medium cursor-pointer hover:bg-[#00F0FF]/10 transition-colors">
                  <Upload className="w-4 h-4" />
                  <span>Upload QR Image</span>
                  <input
                    type="file"
                    accept="image/*"
                    className="hidden"
                    onChange={(e) => void handleQrImageUpload(e.target.files?.[0])}
                  />
                </label>
              </div>
            </div>
          ) : (
            <div className="space-y-3">
              <div className="relative rounded-lg overflow-hidden bg-black aspect-video border border-[#00FF88]/70">
                <video
                  ref={videoRef}
                  playsInline
                  muted
                  className="w-full h-full object-cover"
                />
                <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
                  <div className="w-52 h-52 border-2 border-[#00F0FF] rounded-lg shadow-[0_0_0_9999px_rgba(3,8,6,0.45)]" />
                </div>
                <canvas ref={canvasRef} className="hidden" />
              </div>
              <div className="flex items-center justify-between text-xs font-mono text-[#83B89E]">
                <span>Point camera at WireGuard QR code…</span>
                <button
                  type="button"
                  onClick={stopCamera}
                  className="px-3 py-1.5 rounded border border-[#FF385C]/60 text-[#FF385C]"
                >
                  Stop Camera
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {mode === 'paste' && (
        <div className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-4 flex flex-wrap items-center justify-between gap-3">
          <div className="text-sm text-[#83B89E]">
            Paste your <code className="text-[#E6FFF3]">wg0.conf</code> text below or load a{' '}
            <code className="text-[#E6FFF3]">.conf</code> file directly.
          </div>
          <label className="inline-flex items-center gap-2 px-3.5 py-2 rounded-lg border border-[#00F0FF]/60 text-[#00F0FF] text-xs font-mono cursor-pointer hover:bg-[#00F0FF]/10">
            <Upload className="w-3.5 h-3.5" />
            <span>Load .conf File</span>
            <input
              type="file"
              accept=".conf,.txt"
              className="hidden"
              onChange={(e) => void handleConfFileUpload(e.target.files?.[0])}
            />
          </label>
        </div>
      )}

      {detectedFromQr && (
        <div className="flex items-center gap-2 px-4 py-3 rounded-xl bg-[#073B22] border border-[#00FF88] text-sm font-mono text-[#00FF88]">
          <CheckCircle2 className="w-4 h-4 shrink-0" />
          <span>QR payload captured — review node details and save below.</span>
        </div>
      )}

      {scanError && (
        <div className="flex items-center gap-2 px-4 py-3 rounded-xl bg-[#3E101C] border border-[#FF385C] text-sm font-mono text-[#FFB4C2]">
          <AlertCircle className="w-4 h-4 shrink-0 text-[#FF385C]" />
          <span>{scanError}</span>
        </div>
      )}

      {/* WireGuard Config Form */}
      <form
        onSubmit={(e) => void handleSubmit(e)}
        className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-5 space-y-4"
      >
        <h2 className="text-base font-semibold text-[#00FF88]">WireGuard Node Configuration</h2>

        <div>
          <label htmlFor="qr-node-name" className="block text-xs font-mono text-[#83B89E] mb-1.5">
            Node Label (e.g. Singapore VPS 01)
          </label>
          <input
            id="qr-node-name"
            type="text"
            value={serverName}
            onChange={(e) => setServerName(e.target.value)}
            placeholder="Singapore VPS 01"
            className="w-full px-3.5 py-2.5 rounded-lg bg-[#07130E] border border-[#1A4633] text-sm text-[#E6FFF3] focus:outline-none focus:border-[#00FF88]"
          />
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div>
            <label
              htmlFor="qr-country-code"
              className="block text-xs font-mono text-[#83B89E] mb-1.5"
            >
              Country Code (US, SG, DE)
            </label>
            <input
              id="qr-country-code"
              type="text"
              maxLength={2}
              value={countryCode}
              onChange={(e) => setCountryCode(e.target.value.toUpperCase())}
              className="w-full px-3.5 py-2.5 rounded-lg bg-[#07130E] border border-[#1A4633] text-sm font-mono text-[#E6FFF3] focus:outline-none focus:border-[#00FF88]"
            />
          </div>

          <div>
            <label htmlFor="qr-city" className="block text-xs font-mono text-[#83B89E] mb-1.5">
              City (Optional)
            </label>
            <input
              id="qr-city"
              type="text"
              value={cityName}
              onChange={(e) => setCityName(e.target.value)}
              placeholder="Singapore"
              className="w-full px-3.5 py-2.5 rounded-lg bg-[#07130E] border border-[#1A4633] text-sm text-[#E6FFF3] focus:outline-none focus:border-[#00FF88]"
            />
          </div>
        </div>

        <div>
          <label htmlFor="qr-raw-conf" className="block text-xs font-mono text-[#83B89E] mb-1.5">
            WireGuard .conf ([Interface] & [Peer])
          </label>
          <textarea
            id="qr-raw-conf"
            rows={8}
            value={rawConfigText}
            onChange={(e) => {
              setRawConfigText(e.target.value);
              setDetectedFromQr(false);
            }}
            placeholder={`[Interface]\nPrivateKey = ...\nAddress = 10.8.0.2/32\nDNS = 1.1.1.1\n\n[Peer]\nPublicKey = ...\nEndpoint = 203.0.113.10:51820\nAllowedIPs = 0.0.0.0/0, ::/0`}
            className="w-full px-3.5 py-2.5 rounded-lg bg-[#07130E] border border-[#1A4633] text-xs font-mono text-[#E6FFF3] placeholder:text-[#83B89E]/45 focus:outline-none focus:border-[#00FF88]"
          />
        </div>

        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => {
              setRawConfigText('');
              setDetectedFromQr(false);
              setScanError(null);
            }}
            className="px-4 py-2.5 rounded-lg border border-[#1A4633] text-sm font-mono text-[#83B89E] hover:text-[#E6FFF3]"
          >
            Clear
          </button>
          <button
            type="submit"
            disabled={!rawConfigText.trim() || saving}
            className="flex-1 py-2.5 px-5 rounded-lg bg-[#00FF88] text-[#030806] text-sm font-semibold hover:opacity-90 disabled:opacity-45 transition-opacity"
          >
            {saving ? 'Validating…' : 'Validate & Save Node'}
          </button>
        </div>
      </form>
    </div>
  );
}
