import { useCallback, useEffect, useRef, useState } from 'react';

export function pcmWav(chunks: Uint8Array[]): Blob {
  const size = chunks.reduce((total, part) => total + part.byteLength, 0);
  const buffer = new ArrayBuffer(44 + size), view = new DataView(buffer);
  const text = (offset: number, value: string) => { for (let i = 0; i < value.length; i++) view.setUint8(offset + i, value.charCodeAt(i)); };
  text(0, 'RIFF'); view.setUint32(4, 36 + size, true); text(8, 'WAVE'); text(12, 'fmt ');
  view.setUint32(16, 16, true); view.setUint16(20, 1, true); view.setUint16(22, 1, true);
  view.setUint32(24, 16000, true); view.setUint32(28, 32000, true); view.setUint16(32, 2, true); view.setUint16(34, 16, true);
  text(36, 'data'); view.setUint32(40, size, true);
  let offset = 44; for (const chunk of chunks) { new Uint8Array(buffer, offset, chunk.length).set(chunk); offset += chunk.length; }
  return new Blob([buffer], { type: 'audio/wav' });
}

export function usePracticeRecorder(draftId?: string, maxSeconds = 300) {
  const [recording, setRecording] = useState(false);
  const [blob, setBlob] = useState<Blob | null>(null);
  const [preview, setPreview] = useState('');
  const [seconds, setSeconds] = useState(0);
  const recordingRef = useRef(false);
  const chunks = useRef<Uint8Array[]>([]), bytes = useRef(0);
  useEffect(() => { chunks.current = []; bytes.current = 0; recordingRef.current = false; setRecording(false); setBlob(null); setSeconds(0); }, [draftId]);
  useEffect(() => {
    if (!blob) { setPreview(''); return; }
    const url = URL.createObjectURL(blob); setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [blob]);
  const onRecordingChange = useCallback((value: boolean) => {
    if (value) { chunks.current = []; bytes.current = 0; setBlob(null); setSeconds(0); }
    else if (recordingRef.current && bytes.current > 0) setBlob(pcmWav(chunks.current));
    recordingRef.current = value; setRecording(value);
  }, []);
  const onAudioData = useCallback((value: string) => {
    if (!recordingRef.current) return;
    const raw = atob(value), limit = maxSeconds * 32000;
    const count = Math.min(raw.length, limit - bytes.current);
    if (count > 0) { const part = new Uint8Array(count); for (let i = 0; i < count; i++) part[i] = raw.charCodeAt(i); chunks.current.push(part); bytes.current += count; }
    setSeconds(bytes.current / 32000);
    if (bytes.current >= limit) onRecordingChange(false);
  }, [maxSeconds, onRecordingChange]);
  return { recording, blob, preview, seconds, onRecordingChange, onAudioData };
}
