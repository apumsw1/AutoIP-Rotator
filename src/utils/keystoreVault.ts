import type { OpenVpnCredentialStatus } from '../types/vpn';

const VAULT_STORAGE_KEY = 'ultra_vpn_encrypted_vault_v1';
const DEVICE_KEY_STORAGE = 'ultra_vpn_vault_key_v1';

interface StoredVault {
  ovpnUserCipher?: string;
  ovpnUserIv?: string;
  ovpnPassCipher?: string;
  ovpnPassIv?: string;
  maskedUser?: string;
  workerTokenCipher?: string;
  workerTokenIv?: string;
}

function maskUsername(username: string): string {
  if (username.length <= 2) return '**';
  return username.slice(0, 2) + '*'.repeat(Math.min(6, username.length - 2));
}

function bytesToBase64(bytes: Uint8Array): string {
  let bin = '';
  for (let i = 0; i < bytes.length; i += 1) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin);
}

function base64ToBytes(b64: string): Uint8Array {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) {
    out[i] = bin.charCodeAt(i);
  }
  return out;
}

async function getOrCreateAesKey(): Promise<CryptoKey> {
  const subtle = window.crypto?.subtle;
  if (!subtle) {
    throw new Error('WebCrypto AES-GCM is unavailable in this browser.');
  }
  let rawKeyB64 = localStorage.getItem(DEVICE_KEY_STORAGE);
  if (!rawKeyB64) {
    const raw = window.crypto.getRandomValues(new Uint8Array(32));
    rawKeyB64 = bytesToBase64(raw);
    localStorage.setItem(DEVICE_KEY_STORAGE, rawKeyB64);
  }
  const keyBytes = base64ToBytes(rawKeyB64);
  const keyBuffer = keyBytes.buffer.slice(
    keyBytes.byteOffset,
    keyBytes.byteOffset + keyBytes.byteLength
  ) as ArrayBuffer;
  return subtle.importKey('raw', keyBuffer, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt']);
}

async function encryptValue(plain: string): Promise<{ cipher: string; iv: string }> {
  const key = await getOrCreateAesKey();
  const iv = window.crypto.getRandomValues(new Uint8Array(12));
  const encoded = new TextEncoder().encode(plain);
  const encrypted = await window.crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, encoded);
  return {
    cipher: bytesToBase64(new Uint8Array(encrypted)),
    iv: bytesToBase64(iv),
  };
}

async function decryptValue(cipherB64: string, ivB64: string): Promise<string> {
  const key = await getOrCreateAesKey();
  const iv = base64ToBytes(ivB64);
  const cipher = base64ToBytes(cipherB64);
  const ivBuf = iv.buffer.slice(iv.byteOffset, iv.byteOffset + iv.byteLength) as ArrayBuffer;
  const cipherBuf = cipher.buffer.slice(cipher.byteOffset, cipher.byteOffset + cipher.byteLength) as ArrayBuffer;
  const plain = await window.crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: new Uint8Array(ivBuf) },
    key,
    cipherBuf
  );
  return new TextDecoder().decode(plain);
}

function readVault(): StoredVault {
  try {
    const raw = localStorage.getItem(VAULT_STORAGE_KEY);
    return raw ? (JSON.parse(raw) as StoredVault) : {};
  } catch {
    return {};
  }
}

function writeVault(vault: StoredVault): void {
  localStorage.setItem(VAULT_STORAGE_KEY, JSON.stringify(vault));
}

export async function saveOpenVpnCredentials(
  username: string,
  password: string
): Promise<OpenVpnCredentialStatus> {
  const cleanUser = username.trim();
  const cleanPass = password.trim();
  if (!cleanUser || !cleanPass) {
    throw new Error('Both username and password are required.');
  }
  const encUser = await encryptValue(cleanUser);
  const encPass = await encryptValue(cleanPass);
  const vault = readVault();
  vault.ovpnUserCipher = encUser.cipher;
  vault.ovpnUserIv = encUser.iv;
  vault.ovpnPassCipher = encPass.cipher;
  vault.ovpnPassIv = encPass.iv;
  vault.maskedUser = maskUsername(cleanUser);
  writeVault(vault);
  return { hasCredentials: true, maskedUsername: vault.maskedUser };
}

export function getOpenVpnCredentialStatus(): OpenVpnCredentialStatus {
  const vault = readVault();
  if (vault.ovpnUserCipher && vault.ovpnPassCipher && vault.maskedUser) {
    return { hasCredentials: true, maskedUsername: vault.maskedUser };
  }
  return { hasCredentials: false, maskedUsername: '' };
}

export async function clearOpenVpnCredentials(): Promise<OpenVpnCredentialStatus> {
  const vault = readVault();
  delete vault.ovpnUserCipher;
  delete vault.ovpnUserIv;
  delete vault.ovpnPassCipher;
  delete vault.ovpnPassIv;
  delete vault.maskedUser;
  writeVault(vault);
  return { hasCredentials: false, maskedUsername: '' };
}

export async function saveWorkerBearerToken(token: string): Promise<void> {
  const clean = token.trim();
  const vault = readVault();
  if (!clean) {
    delete vault.workerTokenCipher;
    delete vault.workerTokenIv;
  } else {
    const enc = await encryptValue(clean);
    vault.workerTokenCipher = enc.cipher;
    vault.workerTokenIv = enc.iv;
  }
  writeVault(vault);
}

export async function getWorkerBearerToken(): Promise<string> {
  const vault = readVault();
  if (!vault.workerTokenCipher || !vault.workerTokenIv) return '';
  try {
    return await decryptValue(vault.workerTokenCipher, vault.workerTokenIv);
  } catch {
    return '';
  }
}
