export interface UserProfile {
  id: string;
  username: string;
  displayName: string;
  role: 'USER' | 'ADMIN';
}

export interface AuthSession {
  user: UserProfile;
  csrfToken: string;
}

export interface CredentialsRequest {
  username: string;
  password: string;
}

