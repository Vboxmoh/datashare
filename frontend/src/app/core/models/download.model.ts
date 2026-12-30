export interface DownloadInfo {
  originalName: string;
  mimeType: string | null;
  size: number;
  expiresAt: string;
  passwordProtected: boolean;
}