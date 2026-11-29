import { buildInit, parseResponse } from "./http";
import type {
  Account, AdminDelivery, AdminSource, AdminUser, AlertType, Channel, ChannelType, DeliveryStatus,
  Subscription, SubscriptionRequest, Summary,
} from "./types";

function cookies(): string {
  return typeof document === "undefined" ? "" : document.cookie;
}

async function call<T>(method: string, path: string, body?: unknown, form?: Record<string, string>): Promise<T> {
  const response = await fetch(path, buildInit(method, cookies(), body, form));
  return parseResponse<T>(response);
}

export const api = {
  me: () => call<Account>("GET", "/api/me"),
  register: (email: string, password: string) => call<Account>("POST", "/api/register", { email, password }),
  login: (email: string, password: string) => call<void>("POST", "/api/login", undefined, { email, password }),
  logout: () => call<void>("POST", "/api/logout"),
  alertTypes: () => call<AlertType[]>("GET", "/api/alert-types"),
  channels: () => call<Channel[]>("GET", "/api/channels"),
  addChannel: (type: ChannelType, target: string) => call<Channel>("POST", "/api/channels", { type, target }),
  setChannelEnabled: (id: number, enabled: boolean) => call<Channel>("PATCH", `/api/channels/${id}`, { enabled }),
  deleteChannel: (id: number) => call<void>("DELETE", `/api/channels/${id}`),
  subscriptions: () => call<Subscription[]>("GET", "/api/subscriptions"),
  addSubscription: (request: SubscriptionRequest) => call<Subscription>("POST", "/api/subscriptions", request),
  setSubscriptionEnabled: (id: number, enabled: boolean) =>
    call<Subscription>("PATCH", `/api/subscriptions/${id}`, { enabled }),
  deleteSubscription: (id: number) => call<void>("DELETE", `/api/subscriptions/${id}`),
  adminSummary: () => call<Summary>("GET", "/api/admin/summary"),
  adminUsers: () => call<AdminUser[]>("GET", "/api/admin/users"),
  adminUserSubscriptions: (id: number) => call<Subscription[]>("GET", `/api/admin/users/${id}/subscriptions`),
  adminSources: () => call<AdminSource[]>("GET", "/api/admin/sources"),
  adminSetSourceEnabled: (id: number, enabled: boolean) =>
    call<AdminSource>("PATCH", `/api/admin/sources/${id}`, { enabled }),
  adminDeliveries: (status?: DeliveryStatus) =>
    call<AdminDelivery[]>("GET", `/api/admin/deliveries?limit=100${status ? `&status=${status}` : ""}`),
};
