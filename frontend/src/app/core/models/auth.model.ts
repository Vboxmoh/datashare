export interface RegisterRequest {
  email: string;
  password: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface LoginResponse {
  token: string;
  expiresIn: number;
}

export interface UserResponse {
  id: number;
  email: string;
  createdAt: string;
}

export interface ApiError {
  status: number;
  message: string;
}

export interface Session {
  token: string;
  email: string;
  expiresAt: number;
}