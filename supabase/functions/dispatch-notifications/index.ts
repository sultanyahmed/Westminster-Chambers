type Device = { id: string; platform: "ANDROID" | "IOS"; token: string; updated_at: string };
type Job = {
  id: string;
  lease: string;
  kind: "ASSIGNED" | "MESSAGE" | "APPOINTMENT";
  conversation_id: string | null;
  attempts: number;
  devices: Device[];
};
type FcmAccount = { client_email: string; private_key: string; project_id: string };
type Provider = (device: Device, job: Job) => Promise<"sent" | "invalid" | "retry">;

const env = (name: string) => Deno.env.get(name) ?? "";
const encoder = new TextEncoder();

function b64url(data: Uint8Array): string {
  return btoa(String.fromCharCode(...data)).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
}

function pkcs8(pem: string): ArrayBuffer {
  const encoded = pem.replace(/-----[^-]+-----|\s/g, "");
  return Uint8Array.from(atob(encoded), (char) => char.charCodeAt(0)).buffer;
}

async function jwt(
  header: Record<string, string>,
  claims: Record<string, string | number>,
  pem: string,
  algorithm: "RS256" | "ES256",
) {
  const input = [header, claims].map((value) => b64url(encoder.encode(JSON.stringify(value)))).join(".");
  const options = algorithm === "RS256"
    ? { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }
    : { name: "ECDSA", namedCurve: "P-256" };
  const key = await crypto.subtle.importKey("pkcs8", pkcs8(pem), options, false, ["sign"]);
  const signature = await crypto.subtle.sign({ name: options.name, hash: "SHA-256" }, key, encoder.encode(input));
  return input + "." + b64url(new Uint8Array(signature));
}

async function request(url: string, init: RequestInit): Promise<Response> {
  return await fetch(url, { ...init, signal: AbortSignal.timeout(8000) });
}

async function rpc<T>(name: string, body: Record<string, unknown>): Promise<T> {
  const serviceKey = env("SUPABASE_SERVICE_ROLE_KEY");
  const response = await request(`${env("SUPABASE_URL")}/rest/v1/rpc/${name}`, {
    method: "POST",
    headers: { apikey: serviceKey, Authorization: `Bearer ${serviceKey}`, "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!response.ok) throw new Error("Notification database request failed");
  const text = await response.text();
  return (text ? JSON.parse(text) : null) as T;
}

async function scheduleKeyMatches(input: string, expected: string): Promise<boolean> {
  if (expected.length < 32 || !input || input.length > 512) return false;
  const a = new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(input)));
  const b = new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(expected)));
  return a.reduce((difference, byte, index) => difference | (byte ^ b[index]), 0) === 0;
}

function metadata(job: Job): Record<string, string> {
  return job.conversation_id ? { kind: job.kind, conversation_id: job.conversation_id } : { kind: job.kind };
}

async function fcmProvider(): Promise<Provider | null> {
  const raw = env("FCM_SERVICE_ACCOUNT_JSON");
  if (!raw) return null;
  const account: FcmAccount = JSON.parse(raw);
  if (!/^[a-z][a-z0-9-]+$/.test(account.project_id)) throw new Error("Invalid Firebase project");
  const now = Math.floor(Date.now() / 1000);
  const endpoint = "https://oauth2.googleapis.com/token";
  const assertion = await jwt({ alg: "RS256", typ: "JWT" }, {
    iss: account.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: endpoint, iat: now, exp: now + 1800,
  }, account.private_key, "RS256");
  const response = await request(endpoint, {
    method: "POST", body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion,
    }),
  });
  if (!response.ok) throw new Error("Firebase token exchange failed");
  const { access_token: accessToken } = await response.json();
  return async (device, job) => {
    const send = await request(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({ message: {
        token: device.token, data: metadata(job), android: { ttl: "900s", collapse_key: job.kind },
      } }),
    });
    if (send.ok) return "sent";
    const details = (await send.json().catch(() => null))?.error?.details ?? [];
    return details.some((detail: { errorCode?: string }) => detail.errorCode === "UNREGISTERED") ? "invalid" : "retry";
  };
}

async function apnsProvider(): Promise<Provider | null> {
  const key = env("APNS_PRIVATE_KEY");
  const team = env("APNS_TEAM_ID");
  const keyId = env("APNS_KEY_ID");
  const bundle = env("APNS_BUNDLE_ID");
  if (!key || !team || !keyId || !bundle) return null;
  const bearer = await jwt({ alg: "ES256", kid: keyId }, { iss: team, iat: Math.floor(Date.now() / 1000) }, key, "ES256");
  const host = env("APNS_ENVIRONMENT") === "production" ? "api.push.apple.com" : "api.sandbox.push.apple.com";
  return async (device, job) => {
    if (!/^[a-f0-9]{32,512}$/i.test(device.token)) return "invalid";
    const send = await request(`https://${host}/3/device/${device.token}`, {
      method: "POST",
      headers: {
        authorization: `bearer ${bearer}`, "apns-topic": bundle, "apns-push-type": "alert",
        "apns-collapse-id": job.id, "apns-expiration": String(Math.floor(Date.now() / 1000) + 900),
        "content-type": "application/json",
      },
      body: JSON.stringify({
        aps: { alert: { title: "Westminster Chambers", body: "You have a new update." }, sound: "default" },
        ...metadata(job),
      }),
    });
    if (send.ok) return "sent";
    return send.status === 410 ? "invalid" : "retry";
  };
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return new Response(null, { status: 405 });
  if (!await scheduleKeyMatches(req.headers.get("X-Westminster-Dispatch") ?? "", env("WC_DISPATCH_SECRET"))) {
    return new Response(null, { status: 401 });
  }
  try {
    const [fcm, apns] = await Promise.allSettled([fcmProvider(), apnsProvider()]);
    const providers = {
      ANDROID: fcm.status === "fulfilled" ? fcm.value : null,
      IOS: apns.status === "fulfilled" ? apns.value : null,
    };
    if (!providers.ANDROID && !providers.IOS) return new Response(null, { status: 503 });
    const jobs = await rpc<Job[]>("claim_chambers_push", {});
    for (const job of jobs) {
      // A job is best effort. If one device requires retry, successful devices may get the same generic alert.
      let retry = false;
      for (const device of job.devices) {
        try {
          const provider = providers[device.platform];
          const outcome = provider ? await provider(device, job) : "retry";
          if (outcome === "invalid") {
            await rpc("expire_chambers_device", { p_id: device.id, p_version: device.updated_at });
          } else if (outcome === "retry") retry = true;
        } catch {
          retry = true;
        }
      }
      await rpc("finish_chambers_push", { p_id: job.id, p_lease: job.lease, p_retry: retry });
    }
    return Response.json({ processed: jobs.length });
  } catch {
    return new Response(null, { status: 503 });
  }
});
