import type { Component } from "vue";
import {
  BellIcon as BellOutlineIcon,
  ChevronDoubleLeftIcon,
  ChevronDoubleRightIcon,
  HomeIcon,
  TrashIcon,
} from "@heroicons/vue/24/outline";
import { BellIcon as BellSolidIcon } from "@heroicons/vue/24/solid";

export const SidebarCollapseIcon: Component = ChevronDoubleLeftIcon;
export const SidebarExpandIcon: Component = ChevronDoubleRightIcon;
export const BellIcon: Component = BellOutlineIcon;
export const BellFilledIcon: Component = BellSolidIcon;
export const StudioTrashIcon: Component = TrashIcon;
export const StudioNavFallbackIcon: Component = HomeIcon;
