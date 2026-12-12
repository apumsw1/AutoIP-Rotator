import React from 'react';
import { Shield } from 'lucide-react';
import type { TrafficMetrics, TunnelStatus } from '../types/vpn';
import { formatBytesPerSec, formatTotalUsage } from '../utils/vpnParsers';

interface CentralShieldProps {
  status: TunnelStatus;
  connectedTheme: boolean;
  animationsEnabled: boolean;
  waveSeq: number;
  waveTargetGreen: boolean;
  onClick: () => void;
}

export const CentralShieldConnectButton: React.FC<CentralShieldProps> = ({
  status,
  connectedTheme,
  animationsEnabled,
  waveSeq,
  waveTargetGreen,
  onClick,
}) => {
  const isBusy =
    status === 'CONNECTING' || status === 'AUTO_SELECTING' || status === 'DISCONNECTING';
  const isWarning = status === 'CONNECTED_NO_INTERNET';
  const isError = status === 'ERROR';

  const labelText =
    status === 'DISCONNECTED'
      ? 'CONNECT'
      : status === 'AUTO_SELECTING' || status === 'CONNECTING'
      ? 'CONNECTING'
      : status === 'CONNECTED' || status === 'CONNECTED_NO_INTERNET'
      ? 'DISCONNECT'
      : status === 'DISCONNECTING'
      ? 'DISCONNECTING'
      : 'CONNECTION FAILED';

  const subLabel =
    status === 'CONNECTED_NO_INTERNET'
      ? 'NO INTERNET'
      : status === 'CONNECTED'
      ? 'SECURED'
      : status === 'ERROR'
      ? 'TAP TO RETRY'
      : status === 'DISCONNECTED'
      ? 'TAP SHIELD'
      : 'PLEASE WAIT';

  const ringStroke = isWarning
    ? '#FFB800'
    : isError
    ? '#FF5C77'
    : connectedTheme
    ? '#00FF88'
    : '#FF2E4D';

  const highlightStroke = connectedTheme ? '#69FFB8' : '#FF6B81';

  return (
    <div className="relative flex items-center justify-center py-2">
      {/* Radial energy wave originating strictly from the central 3D shield */}
      {waveSeq > 0 && animationsEnabled && (
        <div
          key={waveSeq}
          aria-hidden="true"
          className="pointer-events-none fixed left-1/2 top-1/3 z-10 h-72 w-72 rounded-full animate-radial-wave"
          style={{
            background: waveTargetGreen
              ? 'radial-gradient(circle, rgba(0,255,136,0.38) 0%, rgba(8,50,29,0.18) 55%, transparent 72%)'
              : 'radial-gradient(circle, rgba(255,46,77,0.38) 0%, rgba(49,9,16,0.18) 55%, transparent 72%)',
            border: `2px solid ${waveTargetGreen ? 'rgba(0,255,136,0.75)' : 'rgba(255,46,77,0.75)'}`,
          }}
        />
      )}

      <button
        type="button"
        disabled={isBusy}
        onClick={onClick}
        aria-label={labelText}
        className="group relative flex h-52 w-52 items-center justify-center rounded-full focus:outline-none focus-visible:ring-2 focus-visible:ring-white/80 disabled:cursor-wait"
      >
        {/* Ambient Volumetric Halo */}
        <div
          aria-hidden="true"
          className="absolute inset-0 rounded-full transition-all duration-700"
          style={{
            background: `radial-gradient(circle, ${ringStroke}40 0%, ${ringStroke}14 54%, transparent 74%)`,
            transform: connectedTheme ? 'scale(1.12)' : 'scale(1.02)',
          }}
        />

        {/* Outer Rotating Orbital Neon Arcs */}
        <svg
          viewBox="0 0 220 220"
          aria-hidden="true"
          className={`absolute inset-0 h-full w-full ${
            animationsEnabled
              ? isBusy
                ? 'animate-ring-cw-fast'
                : 'animate-ring-cw'
              : ''
          }`}
        >
          {[0, 90, 180, 270].map((deg) => (
            <circle
              key={deg}
              cx="110"
              cy="110"
              r="98"
              fill="none"
              stroke={ringStroke}
              strokeWidth="4.5"
              strokeLinecap="round"
              strokeDasharray="96 520"
              transform={`rotate(${deg + 10} 110 110)`}
              opacity="0.92"
            />
          ))}
        </svg>

        {/* Counter-Rotating Inner Ring */}
        <svg
          viewBox="0 0 220 220"
          aria-hidden="true"
          className={`absolute inset-0 h-full w-full ${
            animationsEnabled
              ? isBusy
                ? 'animate-ring-ccw-fast'
                : 'animate-ring-ccw'
              : ''
          }`}
        >
          {[0, 60, 120, 180, 240, 300].map((deg) => (
            <circle
              key={deg}
              cx="110"
              cy="110"
              r="84"
              fill="none"
              stroke={highlightStroke}
              strokeWidth="2.4"
              strokeLinecap="round"
              strokeDasharray="45 485"
              transform={`rotate(${deg + 8} 110 110)`}
              opacity="0.72"
            />
          ))}
        </svg>

        {/* 3D Metallic Circular Shield Core */}
        <div
          className="relative z-10 flex h-36 w-36 flex-col items-center justify-center rounded-full transition-transform duration-200 group-hover:scale-[1.03] group-active:scale-[0.97]"
          style={{
            background: connectedTheme
              ? 'linear-gradient(180deg, #0E3D25 0%, #0B5030 55%, #010A05 100%)'
              : 'linear-gradient(180deg, #3E0E17 0%, #5A111D 55%, #0A0103 100%)',
            border: `2.5px solid ${ringStroke}`,
            boxShadow: `inset 0 2px 4px ${highlightStroke}80, 0 18px 40px rgba(0,0,0,0.75), 0 0 32px ${ringStroke}55`,
          }}
        >
          <Shield
            className="mb-1 h-7 w-7 transition-colors duration-500"
            style={{ color: ringStroke }}
          />
          <span className="font-display px-2 text-center text-sm font-bold tracking-wider text-white">
            {labelText}
          </span>
          <span
            className="font-mono-tabular mt-0.5 text-[10px] font-medium tracking-widest"
            style={{ color: ringStroke }}
          >
            {subLabel}
          </span>
        </div>
      </button>
    </div>
  );
};

interface ThreeColumnDataPanelProps {
  metrics: TrafficMetrics;
  connectedTheme: boolean;
}

export const ThreeColumnDataPanel: React.FC<ThreeColumnDataPanelProps> = ({
  metrics,
  connectedTheme,
}) => {
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const labelColor = connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]';
  const dividerColor = connectedTheme ? 'bg-[#33FF9E]/30' : 'bg-[#FF4D6A]/30';

  return (
    <div className={`${panelClass} rounded-2xl px-4 py-3.5 transition-all duration-700`}>
      <div className="grid grid-cols-3 items-center text-center">
        <div className="px-2">
          <div className="font-mono-tabular text-sm font-semibold text-white sm:text-base">
            {formatBytesPerSec(metrics.uploadBytesPerSec)}
          </div>
          <div className={`font-mono-tabular mt-0.5 text-[10px] tracking-widest ${labelColor}`}>
            UPLOAD
          </div>
        </div>
        <div className="relative px-2">
          <div className={`absolute left-0 top-1/2 h-8 w-px -translate-y-1/2 ${dividerColor}`} />
          <div className="font-mono-tabular text-sm font-semibold text-white sm:text-base">
            {formatBytesPerSec(metrics.downloadBytesPerSec)}
          </div>
          <div className={`font-mono-tabular mt-0.5 text-[10px] tracking-widest ${labelColor}`}>
            DOWNLOAD
          </div>
          <div className={`absolute right-0 top-1/2 h-8 w-px -translate-y-1/2 ${dividerColor}`} />
        </div>
        <div className="px-2">
          <div className="font-mono-tabular text-sm font-semibold text-white sm:text-base">
            {formatTotalUsage(metrics.totalUsedBytes)}
          </div>
          <div className={`font-mono-tabular mt-0.5 text-[10px] tracking-widest ${labelColor}`}>
            USED
          </div>
        </div>
      </div>
    </div>
  );
};
