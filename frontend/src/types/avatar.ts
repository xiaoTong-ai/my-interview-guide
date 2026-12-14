export interface AvatarSettings { enabled: boolean; character: string; voice: string }
export interface AvatarOption { id: string; label: string }
export interface AvatarCatalog { enabled: boolean; characters: (AvatarOption & { voice?: string; voiceLabel?: string })[]; voices: AvatarOption[] }
export type AvatarState = 'IDLE' | 'ASKING' | 'LISTENING' | 'THINKING' | 'PAUSED' | 'ENDED';
export type PlaybackStatus = 'STARTED' | 'COMPLETED' | 'INTERRUPTED' | 'FAILED';
export interface AvatarPlaybackRequest {
  id: string; attemptId: string; turnId: number; status: PlaybackStatus; fragmentIndex: number; playedMs: number;
}
export interface AvatarPlaybackEvent extends AvatarPlaybackRequest { text: string; receivedAt: string }
export const DEFAULT_AVATAR: AvatarSettings = { enabled: false, character: 'nova', voice: 'default' };
