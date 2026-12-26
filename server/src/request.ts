import { SiteError } from "./site.ts";

export interface Answer {
  status: number;
  headers: Headers;
  body: Buffer;
}

/** Sends a request and reads the whole answer. A network failure becomes a problem to explain, about [what]. */
export async function request(what: string, address: URL | string, options: RequestInit = {}): Promise<Answer> {
  try {
    const response = await fetch(address, { cache: "no-store", signal: AbortSignal.timeout(60_000), ...options });
    return { status: response.status, headers: response.headers, body: Buffer.from(await response.arrayBuffer()) };
  } catch (error) {
    const cause = error instanceof Error && error.cause instanceof Error ? error.cause : error;
    throw new SiteError([`${what} can't be reached: ${cause instanceof Error ? cause.message : cause}`]);
  }
}
