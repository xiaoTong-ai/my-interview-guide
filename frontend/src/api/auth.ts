import request from './request';
import type { AuthSession, CredentialsRequest, UserProfile } from '../types/auth';

export const authApi = {
  register: (data: CredentialsRequest) => request.post<UserProfile>('/api/auth/register', data),
  login: (data: CredentialsRequest) => request.post<AuthSession>('/api/auth/login', data),
  me: () => request.get<AuthSession>('/api/auth/me'),
  logout: () => request.post<void>('/api/auth/logout'),
  updateProfile: (displayName: string) =>
    request.put<UserProfile>('/api/auth/profile', { displayName }),
  changePassword: (currentPassword: string, newPassword: string) =>
    request.put<void>('/api/auth/password', { currentPassword, newPassword }),
};

