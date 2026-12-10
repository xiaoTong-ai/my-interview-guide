import type { PendingVideo } from '../types/video';

async function database(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open('interview-video', 1);
    request.onupgradeneeded = () => request.result.createObjectStore('segments', { keyPath: 'id' });
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(new Error('本地视频存储不可用，请检查浏览器存储权限'));
  });
}
async function transaction<T>(mode: IDBTransactionMode, action: (store: IDBObjectStore) => IDBRequest<T>): Promise<T> {
  const db = await database();
  return new Promise((resolve, reject) => {
    const tx = db.transaction('segments', mode), req = action(tx.objectStore('segments'));
    tx.oncomplete = () => { db.close(); resolve(req.result); };
    tx.onabort = tx.onerror = () => { db.close(); reject(new Error('本地视频保存失败，请检查剩余空间')); };
  });
}
export const videoQueue = {
  put: (value: PendingVideo) => transaction('readwrite', store => store.put(value)),
  remove: (id: string) => transaction('readwrite', store => store.delete(id)),
  list: async (session: number) => (await transaction<PendingVideo[]>('readonly', store => store.getAll()))
    .filter(row => row.sessionId === session).sort((a, b) => (a.queuedAt ?? 0) - (b.queuedAt ?? 0) || a.metadata.segmentIndex - b.metadata.segmentIndex),
};
