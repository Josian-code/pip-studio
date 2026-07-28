import { clsx, type ClassValue } from "clsx";
import { twMerge } from "tailwind-merge";

/**
 * 合并 Tailwind class，避免组件 variant 之间产生冲突样式。
 */
export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}
