export type Role = "USER" | "ADMIN";
export type Severity = "LOW" | "MEDIUM" | "HIGH" | "EXTREME";
export type LocationMode = "NONE" | "AREA" | "RADIUS";
export type ChannelType = "EMAIL" | "SLACK";
export type DeliveryStatus = "PENDING" | "SENT" | "FAILED";

export interface Account {
  id: number;
  email: string;
  role: Role;
}

export interface Capabilities {
  location: boolean;
  severity: boolean;
  keywords: boolean;
  userUrl: boolean;
}

export interface AlertType {
  key: string;
  displayName: string;
  capabilities: Capabilities;
}

export interface Channel {
  id: number;
  type: ChannelType;
  target: string;
  enabled: boolean;
}

export interface Subscription {
  id: number;
  name: string;
  alertType: string;
  feedUrl: string | null;
  keywords: string[];
  minSeverity: Severity | null;
  locationMode: LocationMode;
  countryCodes: string[];
  regionCodes: string[];
  latitude: number | null;
  longitude: number | null;
  radiusKm: number | null;
  enabled: boolean;
  createdAt: string;
  channelIds: number[];
}

export interface SubscriptionRequest {
  name: string;
  alertType: string;
  feedUrl?: string;
  keywords: string[];
  minSeverity?: Severity;
  locationMode?: LocationMode;
  countryCodes?: string[];
  regionCodes?: string[];
  latitude?: number;
  longitude?: number;
  radiusKm?: number;
  channelIds: number[];
}

export interface Summary {
  users: number;
  subscriptions: number;
  channels: number;
  sources: number;
  enabledSources: number;
  deliveries: Record<DeliveryStatus, number>;
}

export interface AdminUser {
  id: number;
  email: string;
  role: Role;
  authProvider: string;
  createdAt: string;
  subscriptions: number;
}

export interface AdminSource {
  id: number;
  alertType: string;
  kind: string;
  name: string | null;
  url: string | null;
  ownerId: number | null;
  enabled: boolean;
  pollIntervalSeconds: number;
  lastPolledAt: string | null;
  lastStatus: string | null;
}

export interface AdminDelivery {
  id: number;
  subscriptionId: number;
  alertId: number;
  channelId: number;
  status: DeliveryStatus;
  attempts: number;
  nextAttemptAt: string | null;
  lastError: string | null;
  sentAt: string | null;
}
