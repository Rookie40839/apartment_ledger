export interface CspOptions {
  firebaseAuthDomain?: string;
  forMeta?: boolean;
}
export function cspDirectives(opts?: CspOptions): Record<string, string[]>;
export function buildCsp(opts?: CspOptions): string;
export function caddySnippet(): string;
