export interface TokenClaims {
  roles?: string | string[];
  [claim: string]: unknown;
}

export interface AccessibleSpace {
  title: string;
  path: string;
  category: string;
  accent: "blue" | "slate";
}
