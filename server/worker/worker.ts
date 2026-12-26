/** Cloudflare serves the site's files itself. Only requests that match no file come here. */
export default {
  fetch(request: Request): Response {
    if (request.method !== "GET" && request.method !== "HEAD") {
      return refuse(405, "Method not allowed", { Allow: "GET, HEAD" });
    }
    return refuse(404, "Not found");
  },
};

function refuse(status: number, error: string, headers: Record<string, string> = {}): Response {
  return Response.json({ error }, { status, headers: { "Cache-Control": "no-store", ...headers } });
}
