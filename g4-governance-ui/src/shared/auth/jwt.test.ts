import { describe, expect, it } from 'vitest';
import { decodeJwtUser } from './jwt';

function fakeJwt(payload: Record<string, unknown>): string {
  const encode = (obj: Record<string, unknown>) =>
    btoa(JSON.stringify(obj)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  return `${encode({ alg: 'RS256' })}.${encode(payload)}.sig`;
}

describe('decodeJwtUser', () => {
  it('decodes uid and multi-valued roles', () => {
    const token = fakeJwt({
      uid: 'u-1042',
      roles: ['CHERCHEUR', 'AGENT_AGENCE'],
      exp: Math.floor(Date.now() / 1000) + 3600,
    });
    expect(decodeJwtUser(token)).toEqual({
      uid: 'u-1042',
      email: undefined,
      roles: ['CHERCHEUR', 'AGENT_AGENCE'],
      exp: expect.any(Number),
    });
  });

  it('rejects expired or malformed tokens', () => {
    const expired = fakeJwt({ uid: 'u-1', roles: ['CHERCHEUR'], exp: 1000 });
    expect(decodeJwtUser(expired)).toBeNull();
    expect(decodeJwtUser('not-a-jwt')).toBeNull();
  });
});
