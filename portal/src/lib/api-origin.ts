/**
 * Where the server reaches the API while it renders a page. API_ORIGIN is read when the server runs: on Cloud Run the API
 * is behind the load balancer (https://app.hidaaco.com), which the image does not know when it is built. BACKEND_URL is the
 * build's own, for Docker Compose and local runs.
 */
export const apiOrigin = (): string => process.env.API_ORIGIN || (process.env.BACKEND_URL ?? "");
