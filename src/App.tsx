import { useEffect, useState } from 'react';
import { onAuthStateChanged, signInWithPopup, signOut as firebaseSignOut } from 'firebase/auth';
import type { User } from 'firebase/auth';
import { Globe, QrCode, Settings, Shield, X, Zap } from 'lucide-react';
import { auth, googleProvider, testFirestoreConnection } from './lib/firebase';
import { useVpnController } from './hooks/useVpnController';
import { DashboardView } from './components/DashboardView';
import { CountriesView } from './components/CountriesView';
import { QrScannerView } from './components/QrScannerView';
import { SettingsView } from './components/SettingsView';
import { QuickSetupModal } from './components/QuickSetupModal';

type AppTab = 'connect' | 'countries' | 'qr' | 'settings';

function UltraVpnShell(props: {
  isSignedIn: boolean;
  userId: string;
  displayName: string;
  email: string | null;
  isSigningIn: boolean;
  authErrorMessage: string | null;
  onSignInClick: () => void;
  onSignOutClick: () => void;
}) {
  const [currentTab, setCurrentTab] = useState<AppTab>('connect');

  const controller = useVpnController({
    isSignedIn: props.isSignedIn,
    userId: props.userId,
    displayName: props.displayName,
    email: props.email,
  });

  const { state, activeServer } = controller;
  const activeAlert = state.errorMessage || state.bannerMessage;
  const isErr = Boolean(state.errorMessage);

  return (
    <div className="min-h-screen bg-[#030806] text-[#E6FFF3] flex flex-col">
      {/* 3-Zone Top Bar */}
      <header className="sticky top-0 z-30 bg-[#030806]/90 backdrop-blur-md border-b border-[#1A4633]">
        <div className="max-w-6xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-8">
          <button
            type="button"
            onClick={() => setCurrentTab('connect')}
            className="text-lg font-bold tracking-tight text-[#E6FFF3] whitespace-nowrap shrink-0 hover:text-[#00FF88] transition-colors"
          >
            Ultra Multi VPN
          </button>

          <nav className="hidden md:flex items-center gap-6 text-sm font-medium">
            {(
              [
                ['connect', 'Tunnel'],
                ['countries', 'Nodes'],
                ['qr', 'Scan QR'],
                ['settings', 'Settings'],
              ] as const
            ).map(([id, label]) => (
              <button
                key={id}
                type="button"
                onClick={() => setCurrentTab(id)}
                className={`whitespace-nowrap shrink-0 pb-0.5 border-b-2 transition-colors ${
                  currentTab === id
                    ? 'border-[#00FF88] text-[#00FF88]'
                    : 'border-transparent text-[#83B89E] hover:text-[#E6FFF3]'
                }`}
              >
                {label}
              </button>
            ))}
          </nav>

          <button
            type="button"
            onClick={() => controller.setShowQuickSetupSheet(true)}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-[#00FF88] text-[#030806] text-xs font-semibold whitespace-nowrap shrink-0 hover:opacity-90 transition-opacity"
          >
            <Zap className="w-3.5 h-3.5" />
            <span>Quick Setup</span>
          </button>
        </div>
      </header>

      {/* Main Content */}
      <main className="flex-1 w-full max-w-6xl mx-auto px-4 sm:px-6 py-6 pb-24 md:pb-10 space-y-5">
        {activeAlert && (
          <div
            role="status"
            className={`flex items-center justify-between gap-3 px-4 py-3 rounded-xl border text-xs font-mono ${
              isErr
                ? 'bg-[#3E101C]/80 border-[#FF385C] text-[#FFB4C2]'
                : 'bg-[#073B22]/80 border-[#00FF88] text-[#E6FFF3]'
            }`}
          >
            <span className="break-words">{activeAlert}</span>
            <button
              type="button"
              onClick={controller.dismissMessages}
              aria-label="Dismiss message"
              className="p-1 rounded hover:bg-white/10 shrink-0"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        )}

        {currentTab === 'connect' && (
          <DashboardView
            tunnelStatus={state.tunnelStatus}
            activeServer={activeServer}
            servers={state.servers}
            autoSelectEnabled={state.preferences?.autoSelectEnabled ?? true}
            sessionSeconds={state.sessionSeconds}
            ipInfo={state.ipInfo}
            baselineIp={state.baselineIp}
            dnsStatus={state.dnsStatus}
            lastVerificationChecks={state.lastVerificationChecks}
            isVerifyingIp={state.isVerifyingIp}
            trafficStats={state.trafficStats}
            onConnectClick={() => void controller.connectWithAutoOrSelected()}
            onAutoConnectClick={() => void controller.autoSelectAndConnect()}
            onQuickCountryConnect={(code) => void controller.oneClickConnectCountry(code)}
            onRotateNodeClick={() => void controller.rotateToNextNode()}
            onDisconnectClick={() => void controller.disconnect()}
            onVerifyIpClick={() => void controller.verifyPublicIp()}
            onOpenCountries={() => setCurrentTab('countries')}
            onOpenQuickSetup={() => controller.setShowQuickSetupSheet(true)}
          />
        )}

        {currentTab === 'countries' && (
          <CountriesView
            servers={state.servers}
            serversLoading={state.serversLoading}
            serversError={state.serversError}
            selectedServerId={state.selectedServerId}
            selectedCountryFilter={state.selectedCountryFilter}
            tunnelStatus={state.tunnelStatus}
            isProbingLatencies={state.isProbingLatencies}
            probeHealthMap={state.probeHealthMap}
            failedNodeCooldown={state.failedNodeCooldown}
            onSelectCountryFilter={controller.setSelectedCountryFilter}
            onProbeLatencies={() => void controller.probeAllServerLatencies()}
            onAutoSelectConnect={() => {
              void controller.autoSelectAndConnect();
              setCurrentTab('connect');
            }}
            onConnectServer={(srv) => {
              void controller.connectSpecificServer(srv);
              setCurrentTab('connect');
            }}
            onToggleFavorite={(srv) => void controller.toggleFavorite(srv)}
            onRotateKey={(srv) => void controller.rotateServerClientKey(srv)}
            onDeleteServer={(srv) => void controller.deleteServer(srv)}
            onOpenQrScanner={() => setCurrentTab('qr')}
            onOpenWorkerSettings={() => setCurrentTab('settings')}
          />
        )}

        {currentTab === 'qr' && (
          <QrScannerView
            onImportConfig={async (p) => {
              const ok = await controller.importWireGuardConfig(p);
              if (ok) setCurrentTab('countries');
              return ok;
            }}
          />
        )}

        {currentTab === 'settings' && (
          <SettingsView
            isSignedIn={props.isSignedIn}
            isSigningIn={props.isSigningIn}
            authErrorMessage={props.authErrorMessage}
            userDisplayName={props.displayName}
            userEmail={props.email}
            preferences={state.preferences}
            logs={state.logs}
            logsLoading={state.logsLoading}
            logsError={state.logsError}
            workerBearerToken={state.workerBearerToken}
            isSyncingWorker={state.isSyncingWorker}
            onBearerTokenChange={controller.setWorkerBearerToken}
            onSavePreferences={(url, auto, country) =>
              void controller.saveWorkerSettings(url, auto, country)
            }
            onSyncWorker={(url, token) =>
              void controller.syncFromCloudflareWorker(url, token, false)
            }
            onSignInClick={props.onSignInClick}
            onSignOutClick={props.onSignOutClick}
          />
        )}
      </main>

      {/* Mobile Bottom Navigation */}
      <nav
        aria-label="Mobile navigation"
        className="md:hidden fixed bottom-0 inset-x-0 z-30 bg-[#07130E]/95 backdrop-blur-md border-t border-[#1A4633] grid grid-cols-4"
      >
        {(
          [
            ['connect', 'Tunnel', Shield],
            ['countries', 'Nodes', Globe],
            ['qr', 'Scan QR', QrCode],
            ['settings', 'Settings', Settings],
          ] as const
        ).map(([id, label, Icon]) => {
          const active = currentTab === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => setCurrentTab(id)}
              className={`py-2.5 flex flex-col items-center justify-center gap-1 text-[11px] font-mono ${
                active ? 'text-[#00FF88]' : 'text-[#83B89E]'
              }`}
            >
              <Icon className="w-4 h-4" />
              <span>{label}</span>
            </button>
          );
        })}
      </nav>

      <QuickSetupModal
        open={state.showQuickSetupSheet}
        initialWorkerUrl={state.preferences?.workerBaseUrl || ''}
        initialToken={state.workerBearerToken}
        isSyncing={state.isSyncingWorker}
        onClose={() => controller.setShowQuickSetupSheet(false)}
        onSyncAndAutoConnect={(url, token) => {
          void controller.syncFromCloudflareWorker(url, token, true);
          setCurrentTab('connect');
        }}
        onOpenQrOrConf={() => setCurrentTab('qr')}
      />
    </div>
  );
}

export function App() {
  const [authReady, setAuthReady] = useState(false);
  const [user, setUser] = useState<User | null>(null);
  const [isSigningIn, setIsSigningIn] = useState(false);
  const [authErrorMessage, setAuthErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    void testFirestoreConnection();
    const unsub = onAuthStateChanged(auth, (firebaseUser) => {
      setUser(firebaseUser);
      setAuthReady(true);
    });
    return unsub;
  }, []);

  const handleSignIn = async () => {
    setAuthErrorMessage(null);
    setIsSigningIn(true);
    try {
      await signInWithPopup(auth, googleProvider);
    } catch (err) {
      setAuthErrorMessage(err instanceof Error ? err.message : 'Google Sign-In failed.');
    } finally {
      setIsSigningIn(false);
    }
  };

  const handleSignOut = async () => {
    try {
      await firebaseSignOut(auth);
    } catch (err) {
      setAuthErrorMessage(err instanceof Error ? err.message : 'Sign out failed.');
    }
  };

  if (!authReady) {
    return (
      <div className="min-h-screen bg-[#030806] text-[#83B89E] flex items-center justify-center font-mono text-sm">
        Initializing Ultra Multi VPN…
      </div>
    );
  }

  const isSignedIn = Boolean(user && user.uid);
  const sessionKey = user?.uid || 'local_device';

  return (
    <UltraVpnShell
      key={sessionKey}
      isSignedIn={isSignedIn}
      userId={sessionKey}
      displayName={user?.displayName || 'LOCAL OPERATOR'}
      email={user?.email ?? null}
      isSigningIn={isSigningIn}
      authErrorMessage={authErrorMessage}
      onSignInClick={() => void handleSignIn()}
      onSignOutClick={() => void handleSignOut()}
    />
  );
}

export default App;
