import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  limit,
  onSnapshot,
  orderBy,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
} from 'firebase/firestore';
import { auth, db } from '../lib/firebase';
import { handleFirestoreError, OperationType } from '../lib/firestoreErrors';
import type {
  AuditEventType,
  ConnectionAuditLog,
  ServerSource,
  UserPreferences,
  VpnServerProfile,
} from '../types/vpn';
import type { VpnDataSource } from './vpnDataSource';

function requireUid(expectedUid?: string): string {
  const uid = auth.currentUser?.uid;
  if (!uid) {
    throw new Error('User must be signed in with Google before accessing Firestore.');
  }
  if (expectedUid && uid !== expectedUid) {
    throw new Error('Signed-in user changed; refusing cross-user access.');
  }
  return uid;
}

function sanitizeDocId(rawId: string): string {
  const clean = rawId.replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 120);
  if (clean) return clean;
  return doc(collection(db, 'tmp')).id;
}

function timestampToMillis(val: unknown): number | null {
  if (val instanceof Timestamp) return val.toMillis();
  if (typeof val === 'number') return val;
  return null;
}

function sortServers(list: VpnServerProfile[]): VpnServerProfile[] {
  return [...list].sort((a, b) => {
    if (a.favorite !== b.favorite) return a.favorite ? -1 : 1;
    const aLat = a.latencyMs < 0 ? Number.MAX_SAFE_INTEGER : a.latencyMs;
    const bLat = b.latencyMs < 0 ? Number.MAX_SAFE_INTEGER : b.latencyMs;
    if (aLat !== bLat) return aLat - bLat;
    return a.countryName.localeCompare(b.countryName);
  });
}

export class FirestoreVpnRepository implements VpnDataSource {
  observeUserPreferences(
    userId: string,
    onData: (prefs: UserPreferences | null) => void,
    onError: (err: Error) => void
  ): () => void {
    const uid = requireUid(userId);
    const path = `users/${uid}`;
    const docRef = doc(db, 'users', uid);

    return onSnapshot(
      docRef,
      (snap) => {
        if (!snap.exists()) {
          onData(null);
          return;
        }
        const d = snap.data();
        onData({
          id: snap.id,
          userId: String(d.userId || uid),
          displayName: String(d.displayName || 'VPN Operator'),
          email: typeof d.email === 'string' ? d.email : null,
          workerBaseUrl: String(d.workerBaseUrl || ''),
          autoSelectEnabled: Boolean(d.autoSelectEnabled ?? true),
          preferredCountryCode: String(d.preferredCountryCode || 'AUTO'),
          createdAt: timestampToMillis(d.createdAt),
          updatedAt: timestampToMillis(d.updatedAt),
        });
      },
      (error) => {
        try {
          handleFirestoreError(error, OperationType.GET, path);
        } catch (wrapped) {
          onError(wrapped instanceof Error ? wrapped : new Error(String(wrapped)));
        }
      }
    );
  }

  async ensureUserPreferences(
    userId: string,
    displayName: string,
    email: string | null
  ): Promise<void> {
    const path = `users/${userId}`;
    try {
      const uid = requireUid(userId);
      const docRef = doc(db, 'users', uid);
      const existing = await getDoc(docRef);
      if (!existing.exists()) {
        const safeName = (displayName.trim() || 'VPN Operator').slice(0, 100);
        const payload: Record<string, unknown> = {
          userId: uid,
          displayName: safeName,
          workerBaseUrl: '',
          autoSelectEnabled: true,
          preferredCountryCode: 'AUTO',
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        };
        if (email && email.trim()) {
          payload.email = email.trim().slice(0, 200);
        }
        await setDoc(docRef, payload);
      }
    } catch (error) {
      handleFirestoreError(error, OperationType.WRITE, path);
    }
  }

  async updateWorkerSettings(
    userId: string,
    workerBaseUrl: string,
    autoSelectEnabled: boolean,
    preferredCountryCode: string
  ): Promise<void> {
    const path = `users/${userId}`;
    try {
      const uid = requireUid(userId);
      const docRef = doc(db, 'users', uid);
      await updateDoc(docRef, {
        workerBaseUrl: workerBaseUrl.trim().slice(0, 500),
        autoSelectEnabled: Boolean(autoSelectEnabled),
        preferredCountryCode: (preferredCountryCode.trim().toUpperCase() || 'AUTO').slice(0, 12),
        updatedAt: serverTimestamp(),
      });
    } catch (error) {
      handleFirestoreError(error, OperationType.UPDATE, path);
    }
  }

  observeServers(
    userId: string,
    onData: (servers: VpnServerProfile[]) => void,
    onError: (err: Error) => void
  ): () => void {
    const uid = requireUid(userId);
    const path = `users/${uid}/vpn_servers`;
    const q = query(collection(db, 'users', uid, 'vpn_servers'), limit(100));

    return onSnapshot(
      q,
      (snapshot) => {
        const items: VpnServerProfile[] = snapshot.docs.map((d) => {
          const data = d.data();
          const rawSource = String(data.source || 'manual');
          const source: ServerSource =
            rawSource === 'worker' || rawSource === 'qr' || rawSource === 'manual'
              ? rawSource
              : 'manual';
          return {
            id: d.id,
            userId: String(data.userId || uid),
            name: String(data.name || ''),
            countryCode: String(data.countryCode || 'US'),
            countryName: String(data.countryName || 'United States'),
            city: String(data.city || ''),
            endpoint: String(data.endpoint || ''),
            serverPublicKey: String(data.serverPublicKey || ''),
            clientAddress: String(data.clientAddress || '10.0.0.2/32'),
            clientPrivateKey: String(data.clientPrivateKey || ''),
            presharedKey: typeof data.presharedKey === 'string' ? data.presharedKey : null,
            dns: String(data.dns || '1.1.1.1, 1.0.0.1'),
            allowedIps: String(data.allowedIps || '0.0.0.0/0, ::/0'),
            mtu: Number(data.mtu ?? 1280),
            persistentKeepalive: Number(data.persistentKeepalive ?? 25),
            latencyMs: Number(data.latencyMs ?? -1),
            loadPercent: Number(data.loadPercent ?? 0),
            source,
            favorite: Boolean(data.favorite),
            createdAt: timestampToMillis(data.createdAt),
            updatedAt: timestampToMillis(data.updatedAt),
          };
        });
        onData(sortServers(items));
      },
      (error) => {
        try {
          handleFirestoreError(error, OperationType.LIST, path);
        } catch (wrapped) {
          onError(wrapped instanceof Error ? wrapped : new Error(String(wrapped)));
        }
      }
    );
  }

  async upsertServer(userId: string, server: VpnServerProfile): Promise<string> {
    const colPath = `users/${userId}/vpn_servers`;
    try {
      const uid = requireUid(userId);
      if (!server.name.trim()) throw new Error('Server name is required.');
      if (server.endpoint.length < 3) throw new Error('Endpoint is invalid.');
      if (server.serverPublicKey.length < 40) throw new Error('Server public key is invalid.');
      if (server.clientPrivateKey.length < 40) throw new Error('Client private key is invalid.');

      const colRef = collection(db, 'users', uid, 'vpn_servers');
      const docRef = server.id.trim()
        ? doc(colRef, sanitizeDocId(server.id))
        : doc(colRef);

      const normalizedSource: ServerSource =
        server.source === 'worker' || server.source === 'qr' || server.source === 'manual'
          ? server.source
          : 'manual';

      const baseFields: Record<string, unknown> = {
        name: server.name.trim().slice(0, 100),
        countryCode: (server.countryCode.trim().toUpperCase() || 'US').slice(0, 8),
        countryName: (server.countryName.trim() || 'United States').slice(0, 80),
        city: server.city.trim().slice(0, 80),
        endpoint: server.endpoint.trim().slice(0, 200),
        serverPublicKey: server.serverPublicKey.trim().slice(0, 64),
        clientAddress: server.clientAddress.trim().slice(0, 120),
        clientPrivateKey: server.clientPrivateKey.trim().slice(0, 64),
        dns: server.dns.trim().slice(0, 120),
        allowedIps: server.allowedIps.trim().slice(0, 120),
        mtu: Math.round(Math.min(1500, Math.max(1200, server.mtu))),
        persistentKeepalive: Math.round(Math.min(120, Math.max(0, server.persistentKeepalive))),
        latencyMs: Math.round(Math.min(60000, Math.max(-1, server.latencyMs))),
        loadPercent: Math.round(Math.min(100, Math.max(0, server.loadPercent))),
        source: normalizedSource,
        favorite: Boolean(server.favorite),
        updatedAt: serverTimestamp(),
      };
      if (server.presharedKey && server.presharedKey.trim()) {
        baseFields.presharedKey = server.presharedKey.trim().slice(0, 64);
      }

      const existing = await getDoc(docRef);
      if (existing.exists()) {
        await updateDoc(docRef, baseFields);
      } else {
        await setDoc(docRef, {
          ...baseFields,
          userId: uid,
          createdAt: serverTimestamp(),
        });
      }
      return docRef.id;
    } catch (error) {
      handleFirestoreError(error, OperationType.WRITE, colPath);
    }
  }

  async toggleFavorite(userId: string, serverId: string, favorite: boolean): Promise<void> {
    const path = `users/${userId}/vpn_servers/${serverId}`;
    try {
      const uid = requireUid(userId);
      await updateDoc(doc(db, 'users', uid, 'vpn_servers', serverId), {
        favorite: Boolean(favorite),
        updatedAt: serverTimestamp(),
      });
    } catch (error) {
      handleFirestoreError(error, OperationType.UPDATE, path);
    }
  }

  async updateServerLatency(userId: string, serverId: string, latencyMs: number): Promise<void> {
    const path = `users/${userId}/vpn_servers/${serverId}`;
    try {
      const uid = requireUid(userId);
      await updateDoc(doc(db, 'users', uid, 'vpn_servers', serverId), {
        latencyMs: Math.round(Math.min(60000, Math.max(-1, latencyMs))),
        updatedAt: serverTimestamp(),
      });
    } catch (error) {
      handleFirestoreError(error, OperationType.UPDATE, path);
    }
  }

  async rotateClientKey(
    userId: string,
    serverId: string,
    newPrivateKey: string,
    newClientAddress?: string | null
  ): Promise<void> {
    const path = `users/${userId}/vpn_servers/${serverId}`;
    try {
      const uid = requireUid(userId);
      if (newPrivateKey.length < 40 || newPrivateKey.length > 64) {
        throw new Error('Invalid rotated private key.');
      }
      const updates: Record<string, unknown> = {
        clientPrivateKey: newPrivateKey,
        updatedAt: serverTimestamp(),
      };
      if (newClientAddress && newClientAddress.trim()) {
        updates.clientAddress = newClientAddress.trim().slice(0, 120);
      }
      await updateDoc(doc(db, 'users', uid, 'vpn_servers', serverId), updates);
    } catch (error) {
      handleFirestoreError(error, OperationType.UPDATE, path);
    }
  }

  async deleteServer(userId: string, serverId: string): Promise<void> {
    const path = `users/${userId}/vpn_servers/${serverId}`;
    try {
      const uid = requireUid(userId);
      await deleteDoc(doc(db, 'users', uid, 'vpn_servers', serverId));
    } catch (error) {
      handleFirestoreError(error, OperationType.DELETE, path);
    }
  }

  observeLogs(
    userId: string,
    onData: (logs: ConnectionAuditLog[]) => void,
    onError: (err: Error) => void
  ): () => void {
    const uid = requireUid(userId);
    const path = `users/${uid}/connection_logs`;
    const q = query(
      collection(db, 'users', uid, 'connection_logs'),
      orderBy('createdAt', 'desc'),
      limit(25)
    );

    return onSnapshot(
      q,
      (snapshot) => {
        const items: ConnectionAuditLog[] = snapshot.docs.map((d) => {
          const data = d.data();
          const rawEvent = String(data.eventType || 'connected');
          const eventType: AuditEventType =
            rawEvent === 'disconnected' ||
            rawEvent === 'ip_verified' ||
            rawEvent === 'key_rotated'
              ? rawEvent
              : 'connected';
          return {
            id: d.id,
            userId: String(data.userId || uid),
            serverName: String(data.serverName || ''),
            countryCode: String(data.countryCode || 'XX'),
            verifiedIp: String(data.verifiedIp || ''),
            verifiedCountry: String(data.verifiedCountry || ''),
            eventType,
            createdAt: timestampToMillis(data.createdAt),
          };
        });
        onData(items);
      },
      (error) => {
        try {
          handleFirestoreError(error, OperationType.LIST, path);
        } catch (wrapped) {
          onError(wrapped instanceof Error ? wrapped : new Error(String(wrapped)));
        }
      }
    );
  }

  async appendLog(params: {
    userId: string;
    serverName: string;
    countryCode: string;
    verifiedIp: string;
    verifiedCountry: string;
    eventType: AuditEventType;
  }): Promise<void> {
    const path = `users/${params.userId}/connection_logs`;
    try {
      const uid = requireUid(params.userId);
      const colRef = collection(db, 'users', uid, 'connection_logs');
      const docRef = doc(colRef);
      await setDoc(docRef, {
        userId: uid,
        serverName: (params.serverName.trim() || 'WireGuard Node').slice(0, 100),
        countryCode: (params.countryCode.trim().toUpperCase() || 'XX').slice(0, 8),
        verifiedIp: params.verifiedIp.trim().slice(0, 64),
        verifiedCountry: params.verifiedCountry.trim().slice(0, 80),
        eventType: params.eventType,
        createdAt: serverTimestamp(),
      });
    } catch (error) {
      handleFirestoreError(error, OperationType.CREATE, path);
    }
  }
}
