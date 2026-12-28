export type FileStatus = 'ACTIVE' | 'EXPIRED';

export interface FileResponse {
  id: number;
  originalName: string;
  size: number;
  downloadUrl: string;
  passwordProtected: boolean;
  status: FileStatus;
  expiresAt: string;
  createdAt: string;
}