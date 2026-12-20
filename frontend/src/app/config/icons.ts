import type { Component } from "vue";
import {
  BellIcon as BellOutlineIcon,
  HomeIcon,
  TrashIcon,
} from "@heroicons/vue/24/outline";
import { BellIcon as BellSolidIcon, TrashIcon as TrashSolidIcon } from "@heroicons/vue/24/solid";

export const BellIcon: Component = BellOutlineIcon;
export const BellFilledIcon: Component = BellSolidIcon;
export const StudioTrashFilledIcon: Component = TrashSolidIcon;
export const StudioTrashIcon: Component = TrashIcon;
export const StudioNavFallbackIcon: Component = HomeIcon;
