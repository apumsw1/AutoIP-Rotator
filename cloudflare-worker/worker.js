/**
 * ULTRA VPN — Cloudflare Worker Management API
 *
 * Purpose: Manages WireGuard server catalog, health metadata, and peer
 * registration/rotation forwarding to a real WireGuard VPS node agent.
 * A Cloudflare Worker is NOT a VPN tunnel server; tunnel traffic flows
 * directly between the Android WireGuard engine and your VPS WireGuard nodes.
 *
 * Required Worker Secrets / Bindings (configure via `wrangler secret put`):
 * - API_AUTH_TOKEN: Bearer token for authenticating management requests
 * - NODE_AGENT_URL: HTTPS base URL of your WireGuard node provisioning agent
 * - NODE_AGENT_TOKEN: Bearer token for authenticating to your WireGuard node agent
 * - SERVERS_KV (optional KV namespace) or SERVERS_JSON for real server catalog entries
 */

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204 });
    }

    if (url.pathname === "/api/health" && request.method === "GET") {
      return json({
        ok: true,
        service: "ultra-vpn-management-api",
        tunnelCapable: false,
        nodeAgentConfigured: Boolean(env.NODE_AGENT_URL),
        timestamp: Date.now(),
      });
    }

    const isPublicMode = env.PUBLIC_CATALOG === "true";
    if (!isPublicMode) {
      const authHeader = request.headers.get("Authorization") || "";
      const token = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
      if (!env.API_AUTH_TOKEN || token !== env.API_AUTH_TOKEN) {
        return json({ error: "Unauthorized" }, 401);
      }
    }

    if (url.pathname === "/api/servers" && request.method === "GET") {
      const kvRaw = env.SERVERS_KV ? await env.SERVERS_KV.get("servers_catalog") : null;
      const raw = kvRaw || env.SERVERS_JSON || "[]";
      let servers = [];
      try {
        const parsed = JSON.parse(raw);
        if (Array.isArray(parsed)) {
          servers = parsed.filter((s) => s && typeof s.endpoint === "string" && s.endpoint.includes(":"));
        }
      } catch (_) {
        servers = [];
      }
      return json({ servers });
    }

    if (url.pathname === "/api/peers/register" && request.method === "POST") {
      const body = await request.json().catch(() => null);
      if (!body || !body.serverId || !body.clientPublicKey) {
        return json({ error: "serverId and clientPublicKey are required" }, 400);
      }
      if (!env.NODE_AGENT_URL) {
        return json(
          {
            error: "No WireGuard node agent configured (NODE_AGENT_URL missing). Provision a real WireGuard VPS peer agent.",
            provisioned: false,
          },
          503
        );
      }
      return forwardToNodeAgent(env, "/peers/register", {
        serverId: String(body.serverId),
        clientPublicKey: String(body.clientPublicKey),
      });
    }

    if (url.pathname === "/api/peers/rotate" && request.method === "POST") {
      const body = await request.json().catch(() => null);
      if (!body || !body.serverId || !body.newPublicKey) {
        return json({ error: "serverId and newPublicKey are required" }, 400);
      }
      if (!env.NODE_AGENT_URL) {
        return json(
          {
            error: "No WireGuard node agent configured (NODE_AGENT_URL missing). Provision a real WireGuard VPS peer agent.",
            provisioned: false,
          },
          503
        );
      }
      return forwardToNodeAgent(env, "/peers/rotate", {
        serverId: String(body.serverId),
        oldPublicKey: body.oldPublicKey ? String(body.oldPublicKey) : undefined,
        newPublicKey: String(body.newPublicKey),
      });
    }

    return json({ error: "Not found" }, 404);
  },
};

async function forwardToNodeAgent(env, path, payload) {
  const baseUrl = String(env.NODE_AGENT_URL).replace(/\/+$/, "");
  const headers = { "Content-Type": "application/json" };
  if (env.NODE_AGENT_TOKEN) {
    headers["Authorization"] = `Bearer ${env.NODE_AGENT_TOKEN}`;
  }
  try {
    const upstream = await fetch(`${baseUrl}${path}`, {
      method: "POST",
      headers,
      body: JSON.stringify(payload),
    });
    const text = await upstream.text();
    return new Response(text || "{}", {
      status: upstream.status,
      headers: { "Content-Type": "application/json" },
    });
  } catch (err) {
    return json(
      {
        error: `WireGuard node agent unreachable: ${err && err.message ? err.message : "network error"}`,
        provisioned: false,
      },
      502
    );
  }
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}
