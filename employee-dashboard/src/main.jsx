import React, { useCallback, useEffect, useRef, useState } from "react";
import { createRoot } from "react-dom/client";
import { createClient } from "@supabase/supabase-js";
import "./styles.css";

const endpoint = import.meta.env.VITE_SUPABASE_URL;
const publishableKey = import.meta.env.VITE_SUPABASE_PUBLISHABLE_KEY;
const client = endpoint?.startsWith("https://") && publishableKey?.startsWith("sb_publishable_")
  ? createClient(endpoint, publishableKey, { auth: { persistSession: false, detectSessionInUrl: false } })
  : null;

const statusLabels = {
  BOT_ACTIVE: "Draft", WAITING_FOR_AGENT: "Waiting", AGENT_ASSIGNED: "Assigned", ACTIVE: "Open",
  CLOSED: "Closed", PENDING: "Pending", UNDER_REVIEW: "Under review", CONFIRMED: "Confirmed",
  DECLINED: "Declined", CANCELLED: "Cancelled",
};
const appointmentTransitions = {
  PENDING: ["UNDER_REVIEW", "DECLINED", "CANCELLED"], UNDER_REVIEW: ["CONFIRMED", "DECLINED", "CANCELLED"],
  CONFIRMED: ["CANCELLED"],
};
const formatTime = (value) => value
  ? new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeStyle: "short", timeZone: "Europe/London" }).format(new Date(value))
  : "";
const formatDate = (value) => value?.split("-").reverse().join("/") ?? "";
const read = ({ data, error }) => { if (error) throw error; return data; };
const rpc = async (name, input) => read(await client.rpc(name, input));
const clean = (value) => String(value ?? "").trim();

function Brand() {
  return <img className="logo" src="/westminster-logo.png" alt="Westminster Chambers" />;
}

function ErrorMessage({ children }) {
  return children ? <p className="error" role="alert">{children}</p> : null;
}

function SignIn() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function submit(event) {
    event.preventDefault();
    if (!client || busy) return;
    const form = new FormData(event.currentTarget);
    setBusy(true);
    setError("");
    try {
      read(await client.auth.signInWithPassword({ email: clean(form.get("email")), password: form.get("password") }));
    } catch {
      setError("Sign-in failed. Check your email and password or contact your Chambers administrator.");
    } finally {
      setBusy(false);
    }
  }
  return <main className="welcome">
    <section className="welcome-brand">
      <Brand />
      <div>
        <span className="eyebrow">Westminster Chambers</span>
        <h1>Staff workspace</h1>
        <p>Manage client conversations and consultation requests.</p>
      </div>
    </section>
    <section className="sign-in" aria-labelledby="signin-heading">
      <h2 id="signin-heading">Sign in</h2>
      <p>Use your authorised Chambers account.</p>
      {!client && <ErrorMessage>Supabase project configuration is missing.</ErrorMessage>}
      <form onSubmit={submit}>
        <label>Work email<input name="email" type="email" autoComplete="username" required /></label>
        <label>Password<input name="password" type="password" autoComplete="current-password" required /></label>
        <ErrorMessage>{error}</ErrorMessage>
        <button className="primary" disabled={busy || !client}>{busy ? "Signing in…" : "Continue"}</button>
      </form>
    </section>
  </main>;
}

function MfaGate({ factors }) {
  const [setup, setSetup] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const active = setup?.id ?? factors[0]?.id;
  async function enrol() {
    if (busy || active) return;
    setBusy(true);
    setError("");
    try {
      const factor = read(await client.auth.mfa.enroll({ factorType: "totp", issuer: "Westminster Chambers",
        friendlyName: `Chambers authenticator ${new Date().toISOString().slice(0, 16)}` }));
      setSetup(factor);
    } catch {
      setError("Authenticator setup is unavailable. Contact your Chambers administrator.");
    } finally { setBusy(false); }
  }
  async function verify(event) {
    event.preventDefault();
    if (!active || busy) return;
    setBusy(true);
    setError("");
    const code = clean(new FormData(event.currentTarget).get("code"));
    try {
      read(await client.auth.mfa.challengeAndVerify({ factorId: active, code }));
    } catch {
      setError("We couldn’t verify that code. Check the current code in your authenticator app.");
    } finally { setBusy(false); }
  }
  return <main className="gate">
    <Brand />
    <h1>Verify your staff account</h1>
    {setup && <div className="mfa">
      <p>Scan this QR code with your authenticator app.</p>
      <img src={setup.totp.qr_code} alt="Authenticator enrolment QR code" />
      <details><summary>Enter the setup key manually</summary><code>{setup.totp.secret}</code></details>
    </div>}
    {!active
      ? <button className="primary" onClick={enrol} disabled={busy}>Set up authenticator</button>
      : <form onSubmit={verify}>
        <label>Authenticator code<input name="code" inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{6}" required /></label>
        <button className="primary" disabled={busy}>{busy ? "Verifying…" : "Verify"}</button>
      </form>}
    <ErrorMessage>{error}</ErrorMessage>
    <button className="subtle" onClick={() => void client.auth.signOut({ scope: "local" })}>Sign out</button>
  </main>;
}

function useStaffAuth() {
  const [session, setSession] = useState(null);
  const [gate, setGate] = useState({ stage: "loading" });
  useEffect(() => {
    if (!client) { setGate({ stage: "signin" }); return; }
    const { data } = client.auth.onAuthStateChange((_event, next) => setSession(next));
    return () => data.subscription.unsubscribe();
  }, []);
  useEffect(() => {
    if (!session) { setGate({ stage: "signin" }); return; }
    let current = true;
    async function evaluate() {
      try {
        const [accounts, assurance] = await Promise.all([
          rpc("staff_account"), client.auth.mfa.getAuthenticatorAssuranceLevel().then(read),
        ]);
        if (!current) return;
        if (!accounts?.length) { setGate({ stage: "denied" }); return; }
        if (assurance.currentLevel !== "aal2") {
          const factors = read(await client.auth.mfa.listFactors()).totp;
          if (current) setGate({ stage: "mfa", factors });
          return;
        }
        if (current) setGate({ stage: "ready", account: accounts[0] });
      } catch {
        if (current) setGate({ stage: "error" });
      }
    }
    void evaluate();
    return () => { current = false; };
  }, [session]);
  return { session, gate };
}

function Workspace({ account, userId }) {
  const elevated = account.roles.some((role) => ["SUPERVISOR", "ADMIN"].includes(role));
  const [view, setView] = useState("Queue");
  const [queue, setQueue] = useState([]);
  const [assigned, setAssigned] = useState([]);
  const [appointments, setAppointments] = useState([]);
  const [areas, setAreas] = useState({});
  const [staff, setStaff] = useState([]);
  const [available, setAvailable] = useState(false);
  const [selected, setSelected] = useState(null);
  const [showArchived, setShowArchived] = useState(false);
  const [loading, setLoading] = useState(true);
  const [action, setAction] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const revision = useRef(0);

  const refresh = useCallback(async () => {
    const ticket = ++revision.current;
    try {
      const ownAssignments = client.from("conversation_assignments")
        .select("conversation:conversations(id, subject, status, updated_at, representative, enquirer_name)")
        .eq("employee_id", account.id).is("unassigned_at", null);
      const filteredAssignments = showArchived
        ? ownAssignments.not("archived_at", "is", null)
        : ownAssignments.is("archived_at", null);
      const [waiting, own, practice, requests, directory, employee] = await Promise.all([
        rpc("waiting_queue"),
        filteredAssignments.order(showArchived ? "archived_at" : "assigned_at", { ascending: false }).limit(100).then(read),
        client.from("practice_areas").select("id,title").then(read),
        elevated ? client.from("appointment_requests").select("*").order("created_at", { ascending: false }).limit(100).then(read) : [],
        elevated ? rpc("staff_directory") : [],
        client.from("employees").select("available").eq("id", account.id).maybeSingle().then(read),
      ]);
      if (ticket !== revision.current) return;
      const threads = own.flatMap(({ conversation }) => conversation ? [conversation] : []);
      setQueue(waiting);
      setAssigned(threads);
      setAreas(Object.fromEntries(practice.map(({ id, title }) => [id, title])));
      setAppointments(requests);
      setStaff(directory);
      setAvailable(employee?.available ?? false);
      setSelected((id) => id && threads.some((thread) => thread.id === id) ? id : null);
    } catch {
      if (ticket === revision.current) {
        setQueue([]);
        setAssigned([]);
        setSelected(null);
        setAppointments([]);
        setError("Couldn’t refresh the workspace. Check access and try again.");
      }
    } finally {
      if (ticket === revision.current) setLoading(false);
    }
  }, [account.id, elevated, showArchived]);

  useEffect(() => {
    void refresh();
    const channel = client.channel("staff:changes", { config: { private: true } })
      .on("broadcast", { event: "changed" }, () => void refresh())
      .subscribe((state) => { if (state === "SUBSCRIBED") void refresh(); });
    const timer = setInterval(() => void refresh(), 15000);
    return () => { revision.current += 1; clearInterval(timer); void client.removeChannel(channel); };
  }, [refresh, userId]);

  async function mutate(task, after, errorMessage) {
    if (action) return;
    setAction(true);
    setError("");
    setNotice("");
    try {
      await task();
      await refresh();
      after?.();
    } catch (problem) {
      setError(errorMessage?.(problem) ?? "The change could not be completed. Refresh the workspace and try again.");
    } finally { setAction(false); }
  }

  function acceptEnquiry(id) {
    return mutate(async () => {
      try {
        await rpc("accept_conversation", { p_conversation: id });
      } catch (problem) {
        if (problem?.code !== "PT409") throw problem;
        const mine = read(await client.from("conversation_assignments")
          .select("conversation:conversations!inner(id)")
          .eq("employee_id", account.id).eq("conversation_id", id).is("unassigned_at", null)
          .in("conversation.status", ["AGENT_ASSIGNED", "ACTIVE"]).maybeSingle());
        if (!mine?.conversation) {
          await refresh();
          throw problem;
        }
      }
    }, () => {
      setView("Assigned to me");
      setShowArchived(false);
      setSelected(id);
    }, (problem) => problem?.code === "PT409"
      ? "This enquiry is no longer waiting. The queue has been refreshed."
      : "Couldn’t accept this enquiry. Check your connection and staff access, then try again.");
  }

  function archiveEnquiry(id) {
    const archive = !showArchived;
    return mutate(
      () => rpc("set_assigned_enquiry_archived", { p_conversation: id, p_archived: archive }),
      () => {
        setSelected(null);
        setNotice(archive ? "Closed enquiry moved to Archived." : "Closed enquiry restored to Assigned to me.");
      },
      () => "Couldn’t update the archive. Only closed enquiries assigned to you can be archived or restored.",
    );
  }

  function changeArchiveFilter(archived) {
    setSelected(null);
    setAssigned([]);
    setShowArchived(archived);
  }

  const thread = assigned.find((row) => row.id === selected);
  return <div className="workspace">
    <header className="app-header">
      <Brand />
      <div className="account"><strong>{account.display_name}</strong><button className="subtle" onClick={() => void client.auth.signOut({ scope: "local" })}>Sign out</button></div>
    </header>
    <main className="main">
      <div className="title-row">
        <div><span className="eyebrow">Staff workspace</span><h1>Client enquiries</h1></div>
        <button className="secondary" disabled={action} onClick={() => void mutate(() => rpc("set_employee_availability", { p_available: !available }))}>
          {available ? "Set unavailable" : "Set available"}
        </button>
      </div>
      <nav aria-label="Workspace sections" className="tabs">
        {["Queue", "Assigned to me", ...(elevated ? ["Consultations", "Deletion requests"] : [])].map((tab) =>
          <button key={tab} aria-current={tab === view ? "page" : undefined} onClick={() => {
            setView(tab);
            setSelected(null);
            setNotice("");
            if (tab !== "Assigned to me" && showArchived) changeArchiveFilter(false);
          }}>{tab}</button>
        )}
        <button className="refresh" onClick={() => { setError(""); void refresh(); }}>Refresh</button>
      </nav>
      <ErrorMessage>{error}</ErrorMessage>
      {notice && <p role="status">{notice}</p>}
      {loading ? <p role="status">Loading the workspace…</p> : null}
      {!loading && view === "Queue" &&
        <section className="panel" aria-label="Waiting enquiries">
          <h2>Waiting enquiries</h2>
          {queue.length === 0 ? <p>No enquiries are waiting.</p> : <ul className="rows">
            {queue.map((row) => <li key={row.id}>
              <div><strong>{row.subject}</strong><p>{areas[row.practice_area_id] ?? "General enquiry"} · {row.urgency ?? "Urgency not specified"}</p>
                <time dateTime={row.queued_at}>{formatTime(row.queued_at)}</time></div>
              <button className="primary" disabled={action} onClick={() => void acceptEnquiry(row.id)}>Accept enquiry</button>
            </li>)}
          </ul>}
        </section>
      }
      {!loading && view === "Assigned to me" && <div className="columns">
        <section className="panel" aria-label="Assigned conversations"><h2>Assigned to me</h2>
          <div className="tabs" role="group" aria-label="Assigned enquiry filter">
            <button aria-current={!showArchived ? "true" : undefined} disabled={action}
              onClick={() => showArchived && changeArchiveFilter(false)}>Current</button>
            <button aria-current={showArchived ? "true" : undefined} disabled={action}
              onClick={() => !showArchived && changeArchiveFilter(true)}>Archived</button>
          </div>
          {assigned.length === 0 ? <p>{showArchived ? "No closed enquiries have been archived." : "No conversations are assigned to you."}</p> : <ul className="rows">
            {assigned.map((row) => <li key={row.id}>
              <button className="thread-link" aria-current={selected === row.id ? "true" : undefined} onClick={() => setSelected(row.id)}>
                <strong>{row.subject}</strong><span>{statusLabels[row.status]} · {formatTime(row.updated_at)}</span>
              </button>
            </li>)}
          </ul>}
        </section>
        {thread ? <Conversation key={thread.id} thread={thread} elevated={elevated} staff={staff} ownId={account.id}
          onChange={refresh} archived={showArchived} archiving={action} onArchive={() => void archiveEnquiry(thread.id)} />
          : <section className="panel"><p>Select an enquiry to view it.</p></section>}
      </div>}
      {!loading && view === "Consultations" && <section className="panel">
        <h2>Consultation appointments</h2>
        <p>New requests from the mobile contact form arrive in the Chambers inbox.</p>
        {appointments.length === 0 ? <p>No appointment records to review.</p> : <ul className="rows">
          {appointments.map((item) => <li key={item.id}>
            <div><strong>{areas[item.practice_area_id] ?? "Consultation"}</strong>
              <p>{formatDate(item.preferred_date)} · {item.preferred_time_window.toLowerCase()} · {item.consultation_type.toLowerCase().replaceAll("_", " ")}</p>
              {item.notes && <p className="user-text">{item.notes}</p>}
              <span className="badge">{statusLabels[item.status]}</span>
            </div>
            {(appointmentTransitions[item.status] ?? []).length > 0 && <label>Change status
              <select disabled={action} value="" onChange={(event) => {
                const next = event.target.value;
                if (next) void mutate(() => rpc("update_appointment_status", { p_id: item.id, p_status: next }));
              }}><option value="">Choose status</option>
                {appointmentTransitions[item.status].map((status) => <option key={status} value={status}>{statusLabels[status]}</option>)}
              </select>
            </label>}
          </li>)}
        </ul>}
      </section>}
      {elevated && view === "Deletion requests" && <DeletionRequests />}
    </main>
  </div>;
}

function DeletionRequests() {
  const [requests, setRequests] = useState(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const revision = useRef(0);

  const refresh = useCallback(async () => {
    const ticket = ++revision.current;
    try {
      const rows = await rpc("staff_guest_deletion_queue");
      if (ticket === revision.current) {
        setRequests(rows);
        setError("");
      }
    } catch {
      if (ticket === revision.current) {
        setRequests(null);
        setError("Couldn’t load deletion requests. Check your access and try again.");
      }
    }
  }, []);

  useEffect(() => {
    void refresh();
    return () => { revision.current += 1; };
  }, [refresh]);

  async function complete(event, receipt) {
    event.preventDefault();
    if (busy) return;
    const data = new FormData(event.currentTarget);
    if (data.get("verified") !== "on" || !data.get("outcome")) return;
    setBusy(true);
    setError("");
    try {
      await rpc("complete_guest_deletion", { p_receipt: receipt, p_outcome: data.get("outcome") });
      await refresh();
    } catch {
      setError("Couldn’t record completion. Refresh and check that the guest account has been removed.");
    } finally { setBusy(false); }
  }

  return <section className="panel" aria-labelledby="deletion-heading">
    <h2 id="deletion-heading">Guest account deletion requests</h2>
    <p>Follow the Chambers retention process before confirming an outcome. Review requests in date order.</p>
    <button className="secondary" disabled={busy} onClick={() => void refresh()}>Refresh requests</button>
    <ErrorMessage>{error}</ErrorMessage>
    {requests === null && !error && <p role="status">Loading deletion requests…</p>}
    {requests?.length === 0 && <p>No deletion requests to review.</p>}
    {requests?.length > 0 && <ul className="rows">
      {requests.map((row) => <li key={row.receipt}>
        <div>
          <strong>{row.requester ? "Awaiting deletion" : "Guest account removed"}</strong>
          <p><time dateTime={row.created_at}>{formatTime(row.created_at)}</time></p>
          <p>Receipt <code>{row.receipt}</code></p>
          {row.requester && <p>Guest ID <code>{row.requester}</code></p>}
        </div>
        {row.requester === null && <form onSubmit={(event) => void complete(event, row.receipt)}>
          <label>Outcome<select name="outcome" defaultValue="" required disabled={busy}>
            <option value="" disabled>Choose outcome</option>
            <option value="DELETED">Account and associated data deleted</option>
            <option value="LEGAL_RECORDS_RETAINED">Account deleted, some records retained for legal reasons</option>
          </select></label>
          <label className="checkbox-label"><input name="verified" type="checkbox" required disabled={busy} />
            I have verified the outcome under Chambers’ retention process.
          </label>
          <button className="primary" disabled={busy}>Confirm outcome to guest</button>
        </form>}
      </li>)}
    </ul>}
  </section>;
}

function Conversation({ thread, elevated, staff, ownId, onChange, archived, archiving, onArchive }) {
  const [messages, setMessages] = useState([]);
  const [answers, setAnswers] = useState([]);
  const [history, setHistory] = useState(false);
  const [reply, setReply] = useState("");
  const [pending, setPending] = useState(null);
  const [destination, setDestination] = useState("");
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");
  const revision = useRef(0);
  const writable = ["AGENT_ASSIGNED", "ACTIVE"].includes(thread.status);
  const merge = (old, incoming) => [...new Map([...old, ...incoming].map((message) => [message.id, message])).values()]
    .sort((a, b) => a.created_at.localeCompare(b.created_at) || a.id.localeCompare(b.id));

  useEffect(() => {
    const ticket = ++revision.current;
    async function load() {
      try {
        const [latest, summary] = await Promise.all([
          rpc("message_page", { p_conversation: thread.id }),
          client.from("chatbot_answers").select("id,answer,question:chatbot_questions(question_text)")
            .eq("conversation_id", thread.id).then(read),
        ]);
        if (ticket !== revision.current) return;
        setMessages((old) => merge(old, latest));
        setHistory((current) => current || latest.length === 40);
        setAnswers(summary);
      } catch {
        if (ticket !== revision.current) return;
        setMessages([]);
        setAnswers([]);
        setError("This conversation could not be loaded. It may have been reassigned.");
      }
    }
    void load();
    return () => { revision.current += 1; };
  }, [thread.id, thread.updated_at]);

  async function send(event) {
    event.preventDefault();
    if (sending || !writable || !(pending || clean(reply))) return;
    const draft = pending ?? { id: crypto.randomUUID(), body: clean(reply) };
    setPending(draft);
    setSending(true);
    setError("");
    try {
      const stored = await rpc("send_employee_message", { p_conversation: thread.id, p_message: draft.id, p_body: draft.body });
      setMessages((old) => merge(old, [stored]));
      setReply("");
      setPending(null);
      await onChange();
    } catch {
      setError("No delivery acknowledgement. Retry to submit the same message without making a duplicate.");
    } finally { setSending(false); }
  }

  async function earlier() {
    const oldest = messages[0];
    if (!oldest || sending) return;
    setSending(true);
    try {
      const result = await rpc("message_page", { p_conversation: thread.id, p_before_time: oldest.created_at, p_before_id: oldest.id });
      setMessages((old) => merge(old, result));
      setHistory(result.length === 40);
    } catch { setError("Couldn’t load earlier messages."); }
    finally { setSending(false); }
  }

  async function operation(name, extra = {}) {
    if (sending) return;
    setSending(true);
    setError("");
    try {
      await rpc(name, { p_conversation: thread.id, ...extra });
      await onChange();
    } catch { setError("The conversation could not be updated."); }
    finally { setSending(false); }
  }

  return <section className="panel" aria-label="Conversation">
    <div className="conversation-title"><h2>{thread.subject}</h2><span className="badge">{statusLabels[thread.status]}</span></div>
    {thread.enquirer_name && <p className="user-text">Client name · {thread.enquirer_name}</p>}
    {answers.length > 0 && <details><summary>Enquiry answers</summary><dl>
      {answers.map((item) => <React.Fragment key={item.id}><dt>{item.question?.question_text}</dt><dd className="user-text">{String(item.answer ?? "")}</dd></React.Fragment>)}
    </dl></details>}
    {history && <button className="subtle" disabled={sending} onClick={() => void earlier()}>Load earlier messages</button>}
    <ol className="messages" aria-label="Message history">
      {messages.map((message) => <li key={message.id} className={message.sender_type === "EMPLOYEE" ? "outgoing" : ""}>
        <div><strong>{message.sender_type === "CLIENT" ? "Client" : message.sender_type === "EMPLOYEE" ? "Chambers" : "System"}</strong>
          <time dateTime={message.created_at}>{formatTime(message.created_at)}</time></div>
        <p className="user-text">{message.body}</p>
      </li>)}
    </ol>
    {messages.length === 0 && <p>No messages yet.</p>}
    <ErrorMessage>{error}</ErrorMessage>
    {writable && <form onSubmit={send}>
      <label>Reply<textarea value={reply} maxLength={4000} onChange={(event) => setReply(event.target.value)} disabled={sending || Boolean(pending)} rows="3" required /></label>
      <button className="primary" disabled={sending || !(pending || clean(reply))}>{pending && !sending ? "Retry reply" : "Send reply"}</button>
    </form>}
    {thread.status !== "CLOSED" && <div className="thread-actions">
      <button className="secondary" disabled={sending} onClick={() => void operation("close_conversation")}>Close conversation</button>
      {elevated && staff.some((person) => person.id !== ownId) && <>
        <label>Transfer to<select value={destination} onChange={(event) => setDestination(event.target.value)}>
          <option value="">Choose colleague</option>
          {staff.filter((person) => person.id !== ownId).map((person) => <option key={person.id} value={person.id}>{person.display_name}</option>)}
        </select></label>
        <button className="secondary" disabled={!destination || sending}
          onClick={() => void operation("transfer_conversation", { p_employee: destination })}>Transfer</button>
      </>}
    </div>}
    {thread.status === "CLOSED" && <div className="thread-actions">
      <button className="secondary" disabled={sending || archiving} onClick={onArchive}>
        {archived ? "Restore to current enquiries" : "Archive closed enquiry"}
      </button>
    </div>}
  </section>;
}

function App() {
  const { session, gate } = useStaffAuth();
  if (gate.stage === "signin") return <SignIn />;
  if (gate.stage === "mfa") return <MfaGate factors={gate.factors} />;
  if (gate.stage === "ready" && session) return <Workspace key={session.user.id} userId={session.user.id} account={gate.account} />;
  return <main className="gate"><Brand />
    <h1>Staff workspace</h1>
    <p role="status">{gate.stage === "loading" ? "Checking your session…" :
      gate.stage === "denied" ? "This account is not authorised for staff access." : "Couldn’t verify your staff access."}</p>
    {session && <button className="subtle" onClick={() => void client.auth.signOut({ scope: "local" })}>Sign out</button>}
  </main>;
}

createRoot(document.getElementById("root")).render(<App />);
