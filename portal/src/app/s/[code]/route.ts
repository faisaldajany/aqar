/**
 * An ad's short link. The API counts the click and sends the visitor on. The browser is sent there, not this server: when
 * live, only the load balancer knows where the API is.
 */
export async function GET(_: Request, { params }: { params: Promise<{ code: string }> }) {
  const { code } = await params;
  const to = /^[a-z0-9]{6}$/.test(code) ? `/api/public/s/${code}` : "/";
  return new Response(null, { status: 302, headers: { Location: to, "Cache-Control": "no-store" } });
}
