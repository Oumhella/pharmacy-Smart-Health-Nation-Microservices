/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** Public URL of the platform (api-gateway). Default: same host as the page, port 8080. */
  readonly VITE_GATEWAY_URL?: string;
  /** OAuth2 client of the G1 frontends in ms-identite-ins. Default: g1-portal. */
  readonly VITE_OIDC_CLIENT_ID?: string;
  /** URL of g1-portal-ui (Inspecteur AMO space). */
  readonly VITE_G1_PORTAL_URL?: string;
  /** "true": use a fake token instead of logging in (dev server only, design work). */
  readonly VITE_USE_MOCK_TOKEN?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
