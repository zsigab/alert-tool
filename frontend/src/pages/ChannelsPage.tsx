import { FormEvent, useState } from "react";
import { api } from "../api";
import { useAction, useLoad } from "../hooks";
import type { ChannelType } from "../types";

export function ChannelsPage() {
  const { data, error, reload } = useLoad(api.channels);
  const action = useAction(reload);
  const [type, setType] = useState<ChannelType>("EMAIL");
  const [target, setTarget] = useState("");

  const add = (event: FormEvent) => {
    event.preventDefault();
    action.run(async () => {
      await api.addChannel(type, target.trim());
      setTarget("");
    });
  };

  return (
    <section>
      <h2>My channels</h2>
      {error && <p className="error">{error}</p>}
      <table>
        <thead><tr><th>Type</th><th>Target</th><th>Enabled</th><th /></tr></thead>
        <tbody>
          {(data ?? []).map((c) => (
            <tr key={c.id}>
              <td>{c.type}</td>
              <td>{c.target}</td>
              <td>
                <input type="checkbox" checked={c.enabled} style={{ minWidth: 0 }}
                       onChange={(e) => action.run(() => api.setChannelEnabled(c.id, e.target.checked))} />
              </td>
              <td><button onClick={() => action.run(() => api.deleteChannel(c.id))}>Delete</button></td>
            </tr>
          ))}
          {data && data.length === 0 && <tr><td colSpan={4}>No channel yet.</td></tr>}
        </tbody>
      </table>
      <h3>Add a channel</h3>
      <form onSubmit={add}>
        <label><span>Type</span>
          <select value={type} onChange={(e) => setType(e.target.value as ChannelType)}>
            <option value="EMAIL">Email</option>
            <option value="SLACK">Slack (incoming webhook)</option>
          </select>
        </label>
        <label><span>{type === "EMAIL" ? "Email address" : "Slack webhook URL"}</span>
          <input value={target} required onChange={(e) => setTarget(e.target.value)} />
        </label>
        {type === "SLACK" && <p className="hint">The webhook URL is a secret. The server saves it encrypted and shows only the host.</p>}
        {action.error && <p className="error">{action.error}</p>}
        <button type="submit">Add</button>
      </form>
    </section>
  );
}
