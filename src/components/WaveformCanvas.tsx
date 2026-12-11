import { useEffect, useRef } from 'react';
import { Loader2, Power, Zap } from 'lucide-react';
import type { TunnelStatus } from '../types/vpn';

interface WaveformCanvasProps {
  isActive: boolean;
  accentColor: string;
  secondaryColor: string;
}

export function WaveformCanvas({ isActive, accentColor, secondaryColor }: WaveformCanvasProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const prefersReduced =
      typeof window !== 'undefined' &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    let animId = 0;
    let phase = 0;

    const draw = () => {
      const width = canvas.width;
      const height = canvas.height;
      ctx.clearRect(0, 0, width, height);

      const midY = height / 2;
      const amp = isActive ? height * 0.34 : height * 0.1;

      ctx.strokeStyle = `${accentColor}33`;
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(0, midY);
      ctx.lineTo(width, midY);
      ctx.stroke();

      const samples = 64;
      ctx.strokeStyle = `${secondaryColor}77`;
      ctx.lineWidth = 1.8;
      ctx.beginPath();
      for (let i = 0; i <= samples; i++) {
        const p = i / samples;
        const x = p * width;
        const env = Math.sin(p * Math.PI);
        const y = midY + Math.sin(p * 7 - phase * 1.2) * (amp * 0.65) * env;
        if (i === 0) ctx.moveTo(x, y);
        else ctx.lineTo(x, y);
      }
      ctx.stroke();

      ctx.strokeStyle = accentColor;
      ctx.lineWidth = 2.4;
      ctx.beginPath();
      for (let i = 0; i <= samples; i++) {
        const p = i / samples;
        const x = p * width;
        const env = Math.sin(p * Math.PI);
        const y =
          midY +
          Math.sin(p * 10 + phase) * amp * env * (0.75 + 0.25 * Math.sin(p * 23 - phase * 1.6));
        if (i === 0) ctx.moveTo(x, y);
        else ctx.lineTo(x, y);
      }
      ctx.stroke();

      if (!prefersReduced) {
        phase += isActive ? 0.08 : 0.025;
        animId = window.requestAnimationFrame(draw);
      }
    };

    draw();
    return () => {
      if (animId) window.cancelAnimationFrame(animId);
    };
  }, [isActive, accentColor, secondaryColor]);

  return (
    <canvas
      ref={canvasRef}
      width={560}
      height={48}
      className="w-full h-11 rounded bg-[#030806]/60 border border-[#1A4633]/60"
      aria-hidden="true"
    />
  );
}

interface PowerCoreOrbProps {
  status: TunnelStatus;
  onClick: () => void;
}

export function PowerCoreOrb({ status, onClick }: PowerCoreOrbProps) {
  const isConnected = status === 'CONNECTED';
  const isBusy =
    status === 'CONNECTING' || status === 'AUTO_SELECTING' || status === 'DISCONNECTING';
  const isError = status === 'ERROR';

  const ringColor = isError
    ? '#FF385C'
    : isBusy
      ? '#FFB800'
      : isConnected
        ? '#00FF88'
        : '#00F0FF';

  return (
    <button
      type="button"
      onClick={onClick}
      disabled={isBusy}
      aria-label={isConnected ? 'Disconnect VPN' : 'One-Tap Connect VPN'}
      className="relative w-40 h-40 rounded-full flex items-center justify-center group focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#00FF88] disabled:cursor-wait transition-transform duration-200 hover:scale-[1.03] active:scale-[0.98]"
    >
      <svg
        viewBox="0 0 160 160"
        className="absolute inset-0 w-full h-full"
        aria-hidden="true"
      >
        <circle
          cx="80"
          cy="80"
          r="72"
          fill="none"
          stroke={ringColor}
          strokeOpacity="0.35"
          strokeWidth="2"
          strokeDasharray="14 10"
          className={isBusy ? 'origin-center animate-spin' : ''}
        />
        <circle
          cx="80"
          cy="80"
          r="62"
          fill="none"
          stroke={isConnected ? '#00FF88' : '#00F0FF'}
          strokeOpacity="0.65"
          strokeWidth="3"
          strokeDasharray="64 46"
        />
      </svg>

      <div
        className="relative w-24 h-24 rounded-full bg-[#07130E] border-2 flex items-center justify-center shadow-lg transition-colors duration-200"
        style={{ borderColor: ringColor }}
      >
        {isBusy ? (
          <Loader2 className="w-10 h-10 animate-spin" style={{ color: ringColor }} />
        ) : isConnected ? (
          <Power className="w-11 h-11" style={{ color: ringColor }} />
        ) : (
          <Zap className="w-11 h-11" style={{ color: ringColor }} />
        )}
      </div>
    </button>
  );
}
