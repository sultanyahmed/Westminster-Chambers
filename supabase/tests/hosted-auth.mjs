// Requires Node 22+, two approved test mailboxes and the project's public mobile key.
// Steps: provide "send" on argv and one JSON line {"email":"..."} on stdin for each mailbox.
// Then provide "verify" and {"emailA":"...","codeA":"...","emailB":"...","codeB":"..."} on stdin.
// The verified run creates one labelled synthetic draft in the first mailbox's account.
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";

const url = process.env.SUPABASE_URL;
const key = process.env.SUPABASE_PUBLISHABLE_KEY;
assert(url?.startsWith("https://") && key?.startsWith("sb_publishable_"), "Set the HTTPS URL and publishable key");
const input = JSON.parse(readFileSync(0, "utf8"));

async function call(path, { token, body } = {}) {
    const headers = { apikey: key };
    if (token) headers.Authorization = `Bearer ${token}`;
    if (body !== undefined) headers["Content-Type"] = "application/json";
    const response = await fetch(url + path, {
        headers, method: body === undefined ? "GET" : "POST",
        ...(body === undefined ? {} : { body: JSON.stringify(body) }),
        signal: AbortSignal.timeout(15000),
    });
    const raw = await response.text();
    return { status: response.status, data: raw ? JSON.parse(raw) : null };
}

function expectSuccess(response, context) {
    assert(response.status >= 200 && response.status < 300, `${context} returned HTTP ${response.status}`);
    return response.data;
}

function join(user, token) {
    return new Promise((resolve, reject) => {
        const address = url.replace(/^https:/, "wss:");
        const socket = new WebSocket(`${address}/realtime/v1/websocket?apikey=${key}&vsn=1.0.0`);
        const timer = setTimeout(() => { socket.close(); reject(Error("Realtime join timed out")); }, 12000);
        socket.addEventListener("open", () => socket.send(JSON.stringify({
            topic: `realtime:client:${user}`, event: "phx_join", ref: "1",
            payload: {
                access_token: token,
                config: { private: true, broadcast: { ack: false, self: false }, presence: { key: "" }, postgres_changes: [] },
            },
        })));
        socket.addEventListener("message", ({ data }) => {
            const reply = JSON.parse(data);
            if (reply.ref !== "1") return;
            clearTimeout(timer);
            socket.close();
            resolve(reply.payload?.status);
        });
        socket.addEventListener("error", () => { clearTimeout(timer); reject(Error("Realtime transport failed")); });
    });
}

if (process.argv[2] === "send") {
    assert(typeof input.email === "string" && input.email.includes("@"), "Provide an approved test email");
    expectSuccess(await call("/auth/v1/otp", { body: { email: input.email, create_user: true } }), "Send code");
    console.log("Supabase accepted the test code request.");
} else if (process.argv[2] === "verify") {
    assert(input.emailA && input.emailB && input.emailA !== input.emailB, "Use two separate test identities");
    const verify = async (email, code) => expectSuccess(await call("/auth/v1/verify", {
        body: { email, token: code, type: "email" },
    }), "Verify code");
    const sessions = [];
    try {
        let a = await verify(input.emailA, input.codeA);
        sessions.push(a);
        const b = await verify(input.emailB, input.codeB);
        sessions.push(b);
        const renewed = expectSuccess(await call("/auth/v1/token?grant_type=refresh_token", {
            body: { refresh_token: a.refresh_token },
        }), "Refresh session");
        sessions[0] = renewed;
        a = renewed;
        assert.notEqual(a.user.id, b.user.id);
        console.log("Two distinct email codes verified and one session renewed.");

        const newId = randomUUID();
        const draft = expectSuccess(await call("/rest/v1/rpc/create_conversation", {
            token: a.access_token, body: { p_id: newId },
        }), "Create draft");
        assert(draft.id === newId, "First mailbox must have no existing draft");
        const questions = expectSuccess(await call("/rest/v1/chatbot_questions?question_key=eq.description&select=id",
            { token: a.access_token }), "Read questions");
        assert(questions.length === 1);
        expectSuccess(await call("/rest/v1/rpc/submit_chatbot_answer", {
            token: a.access_token,
            body: { p_conversation: draft.id, p_question: questions[0].id, p_answer: "Synthetic Westminster hosted integration test." },
        }), "Save synthetic answer");
        const testPath = `/rest/v1/chatbot_answers?conversation_id=eq.${draft.id}&select=id`;
        assert.equal(expectSuccess(await call(testPath, { token: a.access_token }), "Read own answer").length, 1);
        assert.deepEqual(expectSuccess(await call(testPath, { token: b.access_token }), "Read other account answer"), []);
        assert.equal(await join(a.user.id, a.access_token), "ok");
        assert.equal(await join(a.user.id, b.access_token), "error");
        console.log("Hosted Data API and private Realtime isolate the two verified accounts.");
    } finally {
        for (const session of sessions) {
            const response = await call("/auth/v1/logout?scope=local", { token: session.access_token, body: {} });
            console.log(response.status === 204 ? "Test session revoked." : `Sign-out returned HTTP ${response.status}.`);
        }
    }
} else {
    throw Error("Expected send or verify");
}
