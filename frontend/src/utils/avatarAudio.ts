export function wavBytes(base64: string): Uint8Array {
  const raw = atob(base64), result = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) result[i] = raw.charCodeAt(i);
  if (result.length <= 44) throw new Error('数字人音频为空');
  return result;
}
/** OpenTalking's direct-audio operation replaces the previous speech. Send a whole turn once. */
export function mergeAvatarAudio(chunks: string[]): string {
  const parts = chunks.map(wavBytes);
  const length = parts.reduce((sum, part) => sum + part.length - 44, 0);
  if (!parts.length || length > 8 * 1024 * 1024 - 44) throw new Error('数字人音频超过容量');
  const wave = new Uint8Array(length + 44); wave.set(parts[0].subarray(0, 44));
  const view = new DataView(wave.buffer); view.setUint32(4, length + 36, true); view.setUint32(40, length, true);
  let offset = 44;
  for (const part of parts) { wave.set(part.subarray(44), offset); offset += part.length - 44; }
  let binary = '';
  for (let i = 0; i < wave.length; i += 8192) binary += String.fromCharCode(...wave.subarray(i, i + 8192));
  return btoa(binary);
}
