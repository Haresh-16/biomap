// Build-time configuration (Vite env vars). See .env.example.
const env = import.meta.env;

export const config = {
  // Empty = same origin (production: CloudFront routes /api/* to the API).
  apiUrl: (env.VITE_API_URL || '').replace(/\/$/, ''),
  authMode: env.VITE_AUTH_MODE || 'cognito', // 'cognito' | 'dev'
  cognitoDomain: (env.VITE_COGNITO_DOMAIN || '').replace(/\/$/, ''), // https://<prefix>.auth.<region>.amazoncognito.com
  cognitoClientId: env.VITE_COGNITO_CLIENT_ID || '',
  redirectUri: env.VITE_REDIRECT_URI || `${window.location.origin}/`,
};
