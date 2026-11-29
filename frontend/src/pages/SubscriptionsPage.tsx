import { FormEvent, useState } from "react";
import { api } from "../api";
import { useAction, useLoad } from "../hooks";
import { buildRequest, EMPTY_FORM, FormValues } from "../subscriptionForm";
import type { Severity, Subscription } from "../types";

const SEVERITIES: Severity[] = ["LOW", "MEDIUM", "HIGH", "EXTREME"];

export function describeFilters(s: Subscription): string {
  const parts: string[] = [];
  if (s.keywords.length) parts.push(`keywords: ${s.keywords.join(", ")}`);
  if (s.minSeverity) parts.push(`severity >= ${s.minSeverity}`);
  if (s.locationMode === "AREA") parts.push(`area: ${[...s.countryCodes, ...s.regionCodes].join(", ")}`);
  if (s.locationMode === "RADIUS") parts.push(`${s.radiusKm} km around ${s.latitude}, ${s.longitude}`);
  return parts.join("; ") || "no filter";
}

export function SubscriptionsPage() {
  const types = useLoad(api.alertTypes);
  const channels = useLoad(api.channels);
  const subs = useLoad(api.subscriptions);
  const action = useAction(subs.reload);
  const [form, setForm] = useState<FormValues>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | undefined>();

  const typeList = types.data ?? [];
  const selected = typeList.find((t) => t.key === form.alertType);
  const caps = selected?.capabilities;
  const set = <K extends keyof FormValues>(key: K, value: FormValues[K]) => setForm({ ...form, [key]: value });

  const toggleChannel = (id: number, on: boolean) =>
    set("channelIds", on ? [...form.channelIds, id] : form.channelIds.filter((c) => c !== id));

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!selected) { setFormError("Select an alert type."); return; }
    try {
      const request = buildRequest(form, selected);
      await api.addSubscription(request);
      setForm(EMPTY_FORM);
      setFormError(undefined);
      subs.reload();
    } catch (e) {
      setFormError((e as Error).message);
    }
  };

  const typeName = (key: string) => typeList.find((t) => t.key === key)?.displayName ?? key;
  const channelName = (id: number) => {
    const c = channels.data?.find((x) => x.id === id);
    return c ? `${c.type} ${c.target}` : `#${id}`;
  };

  return (
    <>
      <section>
        <h2>My subscriptions</h2>
        {subs.error && <p className="error">{subs.error}</p>}
        <table>
          <thead><tr><th>Name</th><th>Type</th><th>Filters</th><th>Channels</th><th>Enabled</th><th /></tr></thead>
          <tbody>
            {(subs.data ?? []).map((s) => (
              <tr key={s.id}>
                <td>{s.name}</td>
                <td>{typeName(s.alertType)}{s.feedUrl && <div className="hint">{s.feedUrl}</div>}</td>
                <td>{describeFilters(s)}</td>
                <td>{s.channelIds.map(channelName).join(", ")}</td>
                <td>
                  <input type="checkbox" checked={s.enabled} style={{ minWidth: 0 }}
                         onChange={(e) => action.run(() => api.setSubscriptionEnabled(s.id, e.target.checked))} />
                </td>
                <td><button onClick={() => action.run(() => api.deleteSubscription(s.id))}>Delete</button></td>
              </tr>
            ))}
            {subs.data && subs.data.length === 0 && <tr><td colSpan={6}>No subscription yet.</td></tr>}
          </tbody>
        </table>
        {action.error && <p className="error">{action.error}</p>}
      </section>

      <section>
        <h2>New subscription</h2>
        <form onSubmit={submit}>
          <label><span>Name</span>
            <input value={form.name} onChange={(e) => set("name", e.target.value)} />
          </label>
          <label><span>Alert type</span>
            <select value={form.alertType} onChange={(e) => set("alertType", e.target.value)}>
              <option value="">Select...</option>
              {typeList.map((t) => <option key={t.key} value={t.key}>{t.displayName}</option>)}
            </select>
          </label>
          {caps?.userUrl && (
            <label><span>Feed URL (RSS or Atom, http or https)</span>
              <input value={form.feedUrl} onChange={(e) => set("feedUrl", e.target.value)} />
            </label>
          )}
          {caps?.keywords && (
            <label><span>Keywords (comma separated, empty means all)</span>
              <input value={form.keywords} onChange={(e) => set("keywords", e.target.value)} />
            </label>
          )}
          {caps?.severity && (
            <label><span>Minimum severity</span>
              <select value={form.minSeverity} onChange={(e) => set("minSeverity", e.target.value as FormValues["minSeverity"])}>
                <option value="">Any</option>
                {SEVERITIES.map((s) => <option key={s} value={s}>{s}</option>)}
              </select>
            </label>
          )}
          {caps?.location && (
            <>
              <label><span>Location</span>
                <select value={form.locationMode} onChange={(e) => set("locationMode", e.target.value as FormValues["locationMode"])}>
                  <option value="NONE">Everywhere</option>
                  <option value="AREA">Country or region codes</option>
                  <option value="RADIUS">Radius around a point</option>
                </select>
              </label>
              {form.locationMode === "AREA" && (
                <>
                  <label><span>Country codes (for example HU, US)</span>
                    <input value={form.countryCodes} onChange={(e) => set("countryCodes", e.target.value)} />
                  </label>
                  <label><span>Region codes (for example US state or zone codes)</span>
                    <input value={form.regionCodes} onChange={(e) => set("regionCodes", e.target.value)} />
                  </label>
                </>
              )}
              {form.locationMode === "RADIUS" && (
                <>
                  <label><span>Latitude</span>
                    <input value={form.latitude} onChange={(e) => set("latitude", e.target.value)} />
                  </label>
                  <label><span>Longitude</span>
                    <input value={form.longitude} onChange={(e) => set("longitude", e.target.value)} />
                  </label>
                  <label><span>Radius (km)</span>
                    <input value={form.radiusKm} onChange={(e) => set("radiusKm", e.target.value)} />
                  </label>
                </>
              )}
            </>
          )}
          <fieldset>
            <legend>Channels</legend>
            {(channels.data ?? []).map((c) => (
              <label key={c.id}>
                <input type="checkbox" style={{ minWidth: 0 }} checked={form.channelIds.includes(c.id)}
                       onChange={(e) => toggleChannel(c.id, e.target.checked)} />
                {" "}{c.type} {c.target}
              </label>
            ))}
            {channels.data && channels.data.length === 0 && <p className="hint">Add a channel first (My channels).</p>}
          </fieldset>
          {formError && <p className="error">{formError}</p>}
          <button type="submit">Subscribe</button>
          <p className="hint">You get only the alerts that are published after you subscribe.</p>
        </form>
      </section>
    </>
  );
}
