const areas: Record<string, string> = {
  family: "Family Law", children: "Children Law", "property-trusts": "Property & Trusts",
  immigration: "Immigration Law", other: "Other enquiry",
};

const recipient = "info@westminsterchambers.co.uk";
const env = (key: string) => Deno.env.get(key) ?? "";
const json = (status: number, code: string) => Response.json({ code }, { status });
const fetchLimited = (url: string, init: RequestInit) => fetch(url, { ...init, signal: AbortSignal.timeout(9000) });

Deno.serve(async (request) => {
  if (request.method !== "POST") return json(405, "method");
  const token = request.headers.get("Authorization");
  const apikey = request.headers.get("apikey");
  if (!token?.startsWith("Bearer ") || !apikey) return json(401, "unauthorised");

  const sender = env("CONSULTATION_FROM_EMAIL");
  const mailKey = env("RESEND_API_KEY");
  if (!sender || !mailKey) return json(503, "delivery_unavailable");

  let payload: Record<string, unknown>;
  try {
    const reader = request.body?.getReader();
    if (!reader) return json(400, "invalid");
    const decoder = new TextDecoder();
    let bytes = 0;
    let raw = "";
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      bytes += value.length;
      if (bytes > 10000) {
        await reader.cancel();
        return json(413, "invalid");
      }
      raw += decoder.decode(value, { stream: true });
    }
    payload = JSON.parse(raw + decoder.decode());
    if (!payload || typeof payload !== "object" || Array.isArray(payload)) return json(400, "invalid");
  } catch {
    return json(400, "invalid");
  }

  const field = (key: string) => typeof payload[key] === "string" ? (payload[key] as string).trim() : "";
  const id = field("id");
  const name = field("name");
  const phone = field("phone");
  const email = field("email");
  const practice = field("practice");
  const message = field("message");
  if (!/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(id) ||
    !name || name.length > 120 || /[\r\n\0]/.test(name) ||
    !/^[+0-9 ()\-.]{7,40}$/.test(phone) || phone.replace(/\D/g, "").length < 7 ||
    !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) || email.length > 254 ||
    !Object.hasOwn(areas, practice) || !message || message.length > 1000) return json(400, "invalid");

  try {
    const project = env("SUPABASE_URL");
    const serviceKey = env("SUPABASE_SERVICE_ROLE_KEY");
    const identity = await fetchLimited(`${project}/auth/v1/user`, {
      headers: { apikey, Authorization: token },
    });
    if (!identity.ok) return json(401, "unauthorised");
    const user = await identity.json();
    if (typeof user.id !== "string") return json(401, "unauthorised");

    const data = JSON.stringify({ name, phone, email, practice, message });
    const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(data));
    const fingerprint = Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
    const reserved = await fetchLimited(`${project}/rest/v1/rpc/reserve_consultation_email`, {
      method: "POST",
      headers: { apikey: serviceKey, Authorization: `Bearer ${serviceKey}`, "Content-Type": "application/json" },
      body: JSON.stringify({ p_id: id, p_requester: user.id, p_fingerprint: fingerprint }),
    });
    if (!reserved.ok) {
      const status = reserved.status;
      return json([401, 403, 409, 429].includes(status) ? status : 503, "unavailable");
    }

    const delivery = await fetchLimited("https://api.resend.com/emails", {
      method: "POST",
      headers: { Authorization: `Bearer ${mailKey}`, "Content-Type": "application/json", "Idempotency-Key": `wc-consultation/${id}` },
      body: JSON.stringify({
        from: sender, to: [recipient], reply_to: email, subject: "Westminster Chambers consultation request",
        text: `Name: ${name}\nPhone: ${phone}\nEmail: ${email}\nPractice area: ${areas[practice]}\n\n${message}`,
      }),
    });
    if (!delivery.ok) return json(503, "delivery_unavailable");
    return json(200, "accepted");
  } catch {
    return json(503, "delivery_unavailable");
  }
});
