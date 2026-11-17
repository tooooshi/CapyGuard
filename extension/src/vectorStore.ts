import { computeCosineSimilarity, INITIAL_VECTOR_STORE } from '../../src/services/vectorMath.ts';
import type { StoredEmbedding } from '../../src/types/sentinel.ts';

const DB_NAME = 'capyguard_vector_db';
const DB_VERSION = 1;
const STORE_NAME = 'embeddings';
const STORAGE_FALLBACK_KEY = 'capyguard_vector_store_v1';

let memoryFallbackStore: StoredEmbedding[] | null = null;

function hasIndexedDb(): boolean {
  return typeof indexedDB !== 'undefined';
}

function hasChromeStorage(): boolean {
  return typeof chrome !== 'undefined' && typeof chrome.storage?.local !== 'undefined';
}

function openVectorDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME, { keyPath: 'id' });
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error('Failed to open IndexedDB'));
  });
}

async function readAllFromIdb(db: IDBDatabase): Promise<StoredEmbedding[]> {
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readonly');
    const store = tx.objectStore(STORE_NAME);
    const req = store.getAll();
    req.onsuccess = () => resolve((req.result as StoredEmbedding[]) ?? []);
    req.onerror = () => reject(req.error ?? new Error('Failed to read embeddings from IndexedDB'));
  });
}

async function writeAllToIdb(db: IDBDatabase, items: StoredEmbedding[]): Promise<void> {
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite');
    const store = tx.objectStore(STORE_NAME);
    store.clear();
    for (const item of items) {
      store.put(item);
    }
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error ?? new Error('Failed to write embeddings to IndexedDB'));
  });
}

async function saveStore(items: StoredEmbedding[]): Promise<void> {
  if (hasIndexedDb()) {
    try {
      const db = await openVectorDb();
      try {
        await writeAllToIdb(db, items);
        return;
      } finally {
        db.close();
      }
    } catch {
      // Fall through to chrome.storage.local
    }
  }

  if (hasChromeStorage()) {
    await chrome.storage.local.set({ [STORAGE_FALLBACK_KEY]: items });
    return;
  }

  memoryFallbackStore = items.map((item) => ({ ...item, vector: [...item.vector] }));
}

export async function getEmbeddings(): Promise<StoredEmbedding[]> {
  if (hasIndexedDb()) {
    try {
      const db = await openVectorDb();
      try {
        const existing = await readAllFromIdb(db);
        if (existing.length > 0) {
          return existing;
        }
        const seeded = INITIAL_VECTOR_STORE.map((item) => ({
          ...item,
          vector: [...item.vector],
        }));
        await writeAllToIdb(db, seeded);
        return seeded;
      } finally {
        db.close();
      }
    } catch {
      // Fall through to chrome.storage.local
    }
  }

  if (hasChromeStorage()) {
    const data = await chrome.storage.local.get<{ [STORAGE_FALLBACK_KEY]?: StoredEmbedding[] }>(
      STORAGE_FALLBACK_KEY,
    );
    const stored = data[STORAGE_FALLBACK_KEY];
    if (Array.isArray(stored) && stored.length > 0) {
      return stored;
    }
    const seeded = INITIAL_VECTOR_STORE.map((item) => ({
      ...item,
      vector: [...item.vector],
    }));
    await chrome.storage.local.set({ [STORAGE_FALLBACK_KEY]: seeded });
    return seeded;
  }

  if (!memoryFallbackStore) {
    memoryFallbackStore = INITIAL_VECTOR_STORE.map((item) => ({
      ...item,
      vector: [...item.vector],
    }));
  }
  return memoryFallbackStore.map((item) => ({ ...item, vector: [...item.vector] }));
}

export async function ingestConfirmedNsfw(
  embedding: number[],
  label: string,
  sourcePackage: string,
  samplePreview: string,
): Promise<StoredEmbedding> {
  const current = await getEmbeddings();
  const maxId = current.reduce((max, item) => Math.max(max, item.id), 100);
  const next: StoredEmbedding = {
    id: maxId + 1,
    timestamp: Date.now(),
    label,
    sourcePackage,
    vector: [...embedding],
    samplePreview,
  };
  await saveStore([...current, next]);
  return next;
}

export async function removeClosestMatchingEmbedding(
  queryEmbedding: number[],
  minSimilarity = 0.75,
): Promise<{ removed: StoredEmbedding | null; similarity: number; remaining: StoredEmbedding[] }> {
  const current = await getEmbeddings();
  if (current.length === 0 || queryEmbedding.length === 0) {
    return { removed: null, similarity: 0, remaining: current };
  }

  let bestIdx = -1;
  let bestSim = -1;
  for (let i = 0; i < current.length; i++) {
    const sim = computeCosineSimilarity(queryEmbedding, current[i].vector);
    if (sim > bestSim) {
      bestSim = sim;
      bestIdx = i;
    }
  }

  if (bestIdx < 0 || bestSim < minSimilarity) {
    return { removed: null, similarity: Math.max(0, bestSim), remaining: current };
  }

  const removed = current[bestIdx];
  const remaining = current.filter((_, idx) => idx !== bestIdx);
  await saveStore(remaining);
  return { removed, similarity: bestSim, remaining };
}

export async function resetVectorStore(): Promise<StoredEmbedding[]> {
  const seeded = INITIAL_VECTOR_STORE.map((item) => ({
    ...item,
    vector: [...item.vector],
  }));
  await saveStore(seeded);
  return seeded;
}
