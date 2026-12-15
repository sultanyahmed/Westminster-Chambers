// Node 22.18+ or Node 23 with --experimental-strip-types. All network calls are recorded stubs.
import assert from "node:assert/strict";

let handler;
let providerStatus = 200;
const calls = [];
const secrets = {
  SUPABASE_URL: "https://project.example.invalid",
  SUPABASE_SERVICE_ROLE_KEY: "synthetic-service-key",
  RESEND_API_KEY: "synthetic-mail-key",
  CONSULTATION_FROM_EMAIL: "sender@example.invalid",
};
globalThis.Deno = { env: { get: (key) => secrets[key] }, serve: (callback) => { handler = callback; } };
globalThis.fetch = async (url, init) => {
  calls.push({ url, init });
  if (url.endsWith("/auth/v1/user")) return Response.json({ id: "synthetic-verified-guest" });
  if (url.endsWith("/rest/v1/rpc/reserve_consultation_email")) return new Response(null, { status: 204 });
  if (url === "https://api.resend.com/emails") return new Response(null, { status: providerStatus });
  throw Error("Unexpected destination");
};

await import("../functions/submit-consultation/index.ts");
const input = {
  id: "10000000-0000-4000-8000-000000000001", name: "Synthetic Tester", phone: "020 7000 0000",
  email: "tester@example.invalid", practice: "family", message: "Synthetic test message.",
};
const request = (body, authenticated = true) => new Request("https://local.example.invalid", {
  method: "POST", headers: authenticated ? { apikey: "public", Authorization: "Bearer synthetic-token" } : {},
  body: JSON.stringify(body),
});

assert.equal((await handler(request(input, false))).status, 401);
for (const invalid of [{ name: " " }, { phone: "" }, { phone: "+()" }, { practice: "unknown" }]) {
  assert.equal((await handler(request({ ...input, ...invalid }))).status, 400);
}
assert.deepEqual(calls, []);
assert.equal((await handler(request(input))).status, 200);
assert.deepEqual(calls.map((call) => call.url), [
  "https://project.example.invalid/auth/v1/user",
  "https://project.example.invalid/rest/v1/rpc/reserve_consultation_email",
  "https://api.resend.com/emails",
]);
const mail = JSON.parse(calls[2].init.body);
assert.deepEqual(mail.to, ["info@westminsterchambers.co.uk"]);
assert.equal(mail.reply_to, input.email);
assert.equal(calls[2].init.headers["Idempotency-Key"], `wc-consultation/${input.id}`);
providerStatus = 503;
assert.equal((await handler(request(input))).status, 503);
console.log("Consultation validation, recipient, retry key and provider failure handling passed with stubbed transport.");
