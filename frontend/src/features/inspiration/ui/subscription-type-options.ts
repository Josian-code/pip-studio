import type { Component } from "vue";
import { BookOpenText, Image as ImageIcon, MessageCircle, Music2, Video } from "lucide-vue-next";

import type { InspirationContentType } from "../api";

export interface SubscriptionTypeOption {
  icon: Component;
  label: string;
  value: InspirationContentType;
}

export const SUBSCRIPTION_TYPE_OPTIONS: SubscriptionTypeOption[] = [
  { icon: BookOpenText, label: "文章", value: "article" },
  { icon: MessageCircle, label: "社交媒体", value: "social" },
  { icon: ImageIcon, label: "图片", value: "image" },
  { icon: Music2, label: "音乐", value: "audio" },
  { icon: Video, label: "视频", value: "video" },
];

export function normalizeSubscriptionType(value: unknown): InspirationContentType {
  const type = String(value || "");
  return SUBSCRIPTION_TYPE_OPTIONS.some((item) => item.value === type) ? (type as InspirationContentType) : "article";
}

export function subscriptionTypeLabel(value: InspirationContentType | undefined) {
  return SUBSCRIPTION_TYPE_OPTIONS.find((item) => item.value === value)?.label || "文章";
}
