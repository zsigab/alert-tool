import { useState } from "react";
import { api } from "../api";
import { useAction, useLoad } from "../hooks";
import type { DeliveryStatus } from "../types";
import { describeFilters } from "./SubscriptionsPage";

function time(value: string | null): string {
  return value ? new Date(value).toLocaleString() : "-";
}

export function AdminPage() {
  const summary = useLoad(api.adminSummary);
  const users = useLoad(api.adminUsers);
  const sources = useLoad(api.adminSources);
  const [status, setStatus] = useState<DeliveryStatus | "">("");
  const deliveries = useLoad(() => api.adminDeliveries(status || undefined), [status]);
  const [userId, setUserId] = useState<number | null>(null);
  const userSubs = useLoad(
    () => (userId === null ? Promise.resolve([]) : api.adminUserSubscriptions(userId)), [userId]);
  const action = useAction(() => { sources.reload(); summary.reload(); });

  const s = summary.data;
  return (
    <>
      <section>
        <h2>Dashboard</h2>
        {summary.error && <p className="error">{summary.error}</p>}
        {s && (
          <div className="cards">
            <div className="card"><strong>{s.users}</strong>users</div>
            <div className="card"><strong>{s.subscriptions}</strong>subscriptions</div>
            <div className="card"><strong>{s.channels}</strong>channels</div>
            <div className="card"><strong>{s.enabledSources} / {s.sources}</strong>sources enabled</div>
            <div className="card"><strong>{s.deliveries.PENDING ?? 0}</strong>pending</div>
            <div className="card"><strong>{s.deliveries.SENT ?? 0}</strong>sent</div>
            <div className="card"><strong className={(s.deliveries.FAILED ?? 0) > 0 ? "failed" : ""}>
              {s.deliveries.FAILED ?? 0}</strong>failed</div>
          </div>
        )}
        <p><button onClick={() => { summary.reload(); users.reload(); sources.reload(); deliveries.reload(); }}>Refresh</button></p>
      </section>

      <section>
        <h2>Users</h2>
        {users.error && <p className="error">{users.error}</p>}
        <table>
          <thead><tr><th>Email</th><th>Role</th><th>Login</th><th>Created</th><th>Subscriptions</th></tr></thead>
          <tbody>
            {(users.data ?? []).map((u) => (
              <tr key={u.id}>
                <td>{u.email}</td><td>{u.role}</td><td>{u.authProvider}</td><td>{time(u.createdAt)}</td>
                <td>{u.subscriptions}{" "}
                  <button onClick={() => setUserId(userId === u.id ? null : u.id)}>
                    {userId === u.id ? "Hide" : "Show"}
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {userId !== null && (
          <>
            <h3>Subscriptions of user {users.data?.find((u) => u.id === userId)?.email}</h3>
            {userSubs.error && <p className="error">{userSubs.error}</p>}
            <table>
              <thead><tr><th>Name</th><th>Type</th><th>Filters</th><th>Enabled</th></tr></thead>
              <tbody>
                {(userSubs.data ?? []).map((sub) => (
                  <tr key={sub.id}>
                    <td>{sub.name}</td><td>{sub.alertType}</td><td>{describeFilters(sub)}</td>
                    <td>{sub.enabled ? "yes" : "no"}</td>
                  </tr>
                ))}
                {userSubs.data && userSubs.data.length === 0 && <tr><td colSpan={4}>No subscription.</td></tr>}
              </tbody>
            </table>
          </>
        )}
      </section>

      <section>
        <h2>Sources</h2>
        {sources.error && <p className="error">{sources.error}</p>}
        {action.error && <p className="error">{action.error}</p>}
        <div className="table-scroll">
        <table>
          <thead>
            <tr><th>Type</th><th>Name / URL</th><th>Owner</th><th>Interval</th><th>Last poll</th><th>Status</th><th>Enabled</th></tr>
          </thead>
          <tbody>
            {(sources.data ?? []).map((src) => (
              <tr key={src.id}>
                <td>{src.alertType}</td>
                <td>{src.name ?? ""}<div className="hint">{src.url}</div></td>
                <td>{src.ownerId ?? "shipped"}</td>
                <td>{src.pollIntervalSeconds} s</td>
                <td>{time(src.lastPolledAt)}</td>
                <td>{src.lastStatus ?? "-"}</td>
                <td>
                  <input type="checkbox" checked={src.enabled} style={{ minWidth: 0 }}
                         onChange={(e) => action.run(() => api.adminSetSourceEnabled(src.id, e.target.checked))} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        </div>
      </section>

      <section>
        <h2>Delivery log</h2>
        <label><span>Status</span>
          <select value={status} onChange={(e) => setStatus(e.target.value as DeliveryStatus | "")}>
            <option value="">All</option>
            <option value="FAILED">FAILED</option>
            <option value="PENDING">PENDING</option>
            <option value="SENT">SENT</option>
          </select>
        </label>
        {deliveries.error && <p className="error">{deliveries.error}</p>}
        <table>
          <thead>
            <tr><th>ID</th><th>Status</th><th>Subscription</th><th>Alert</th><th>Channel</th><th>Tries</th><th>Sent</th><th>Error</th></tr>
          </thead>
          <tbody>
            {(deliveries.data ?? []).map((d) => (
              <tr key={d.id}>
                <td>{d.id}</td>
                <td className={d.status === "FAILED" ? "failed" : ""}>{d.status}</td>
                <td>{d.subscriptionId}</td><td>{d.alertId}</td><td>{d.channelId}</td>
                <td>{d.attempts}</td><td>{time(d.sentAt)}</td><td>{d.lastError ?? ""}</td>
              </tr>
            ))}
            {deliveries.data && deliveries.data.length === 0 && <tr><td colSpan={8}>No delivery.</td></tr>}
          </tbody>
        </table>
      </section>
    </>
  );
}
