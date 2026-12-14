export interface AvatarRendererInfo { enabled: boolean; model: string; message: string }
export interface AvatarRendererHandle {
  speak: (wav: string, turnId: number) => boolean;
  stop: () => void;
  unlock?: () => Promise<void>;
}
export type RemotePlayback = 'STARTED' | 'COMPLETED' | 'FAILED';
