import http from 'k6/http';
import { check, sleep } from 'k6';

const API_URL = __ENV.API_URL || 'http://host.docker.internal:8080/api';
const FILE_SIZE = 1024 * 1024;

export const options = {
  stages: [
    { duration: '30s', target: 20 },
    { duration: '1m', target: 20 },
    { duration: '15s', target: 0 }
  ],
  thresholds: {
    http_req_duration: ['p(95)<500'],
    http_req_failed: ['rate<0.01'],
    checks: ['rate>0.99']
  }
};

export function setup() {
  const email = `k6-${Date.now()}@mail.com`;
  const credentials = JSON.stringify({ email, password: 'motdepasse123' });
  const jsonHeaders = { headers: { 'Content-Type': 'application/json' } };

  http.post(`${API_URL}/auth/register`, credentials, jsonHeaders);
  const login = http.post(`${API_URL}/auth/login`, credentials, jsonHeaders);
  const token = login.json('token');

  const upload = http.post(
    `${API_URL}/files`,
    {
      file: http.file('a'.repeat(FILE_SIZE), 'perf-1mo.txt', 'text/plain'),
      expirationDays: '1'
    },
    { headers: { Authorization: `Bearer ${token}` } }
  );
  const downloadUrl = upload.json('downloadUrl');

  return { linkToken: downloadUrl.substring(downloadUrl.lastIndexOf('/') + 1) };
}

export default function (data) {
  const response = http.post(`${API_URL}/download/${data.linkToken}`, null, {
    tags: { name: 'POST /api/download/{token}' }
  });

  check(response, {
    'statut 200': r => r.status === 200,
    'fichier complet (1 Mo)': r => r.headers['Content-Length'] === String(FILE_SIZE)
  });

  sleep(1);
}