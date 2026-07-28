import type { Component, VNodeChild } from "vue";
import { h } from "vue";

type StudioIconFactory = () => VNodeChild[];

const stroke = (color = "currentColor", width = "1.25") => ({
  stroke: color,
  "stroke-width": width,
  "stroke-linecap": "round",
  "stroke-linejoin": "round",
  "vector-effect": "non-scaling-stroke",
});

const createStudioIcon = (name: string, children: StudioIconFactory): Component => ({
  name,
  render() {
    return h(
      "svg",
      {
        viewBox: "0 0 24 24",
        fill: "none",
        "aria-hidden": "true",
        focusable: "false",
      },
      children()
    );
  },
});

export const SidebarExpandIcon: Component = createStudioIcon("SidebarExpandIcon", () => [
  h("path", { d: "M5.6 6.5h12.8M5.6 12h8.6M5.6 17.5h12.8", ...stroke("currentColor", "1.3") }),
  h("path", { d: "m16 9.4 2.6 2.6-2.6 2.6", ...stroke("currentColor", "1.25") }),
]);

export const BellIcon: Component = createStudioIcon("BellIcon", () => [
  h("path", {
    d: "M7 10.5c0-3 2.1-5.3 5-5.3s5 2.3 5 5.3v2.6c0 .7.2 1.3.7 1.8l.8.9c.5.6.1 1.5-.7 1.5H6.2c-.8 0-1.2-.9-.7-1.5l.8-.9c.5-.5.7-1.1.7-1.8v-2.6Z",
    ...stroke("currentColor", "1.25"),
  }),
  h("path", { d: "M10.1 19.2c.4.7 1.1 1.1 1.9 1.1s1.5-.4 1.9-1.1", ...stroke("currentColor", "1.15") }),
]);

export const BellFilledIcon: Component = createStudioIcon("BellFilledIcon", () => [
  h("path", {
    d: "M7 10.5c0-3 2.1-5.3 5-5.3s5 2.3 5 5.3v2.6c0 .7.2 1.3.7 1.8l.8.9c.5.6.1 1.5-.7 1.5H6.2c-.8 0-1.2-.9-.7-1.5l.8-.9c.5-.5.7-1.1.7-1.8v-2.6Z",
    fill: "currentColor",
    ...stroke("currentColor", "1.15"),
  }),
  h("path", { d: "M10.1 19.2c.4.7 1.1 1.1 1.9 1.1s1.5-.4 1.9-1.1", ...stroke("currentColor", "1.15") }),
  h("path", { d: "M9.2 10.3c0-1.8 1.1-3.1 2.8-3.1", ...stroke("#fff", "0.95") }),
]);

export const StudioTrashIcon: Component = createStudioIcon("StudioTrashIcon", () => [
  h("path", { d: "M5.4 7.7h13.2", ...stroke("currentColor", "1.2") }),
  h("path", { d: "M9.3 7.7V6.2c0-.6.5-1 1.1-1h3.2c.6 0 1.1.4 1.1 1v1.5", ...stroke("currentColor", "1.15") }),
  h("path", { d: "m7.5 9.5.6 8.6c.1.9.8 1.6 1.8 1.6h4.2c1 0 1.7-.7 1.8-1.6l.6-8.6", ...stroke("currentColor", "1.2") }),
  h("path", { d: "M10.5 11.7v4.9M13.5 11.7v4.9", ...stroke("currentColor", "1") }),
]);

export const SendFilledIcon: Component = {
  name: "SendFilledIcon",
  render() {
    return h(
      "svg",
      {
        viewBox: "64 64 896 896",
        fill: "currentColor",
        "aria-hidden": "true",
      },
      [
        h("path", {
          d: "M931.4 498.9L94.9 79.5C82 73 67.3 84.2 70.8 98.2l88.8 362.7c1.3 5.3 5.2 9.6 10.4 11.3L318 522.9 170 573.8c-5.2 1.8-9.1 6-10.4 11.3L70.8 947.8C67.3 961.8 82 973 94.9 966.5l836.5-417c20.6-10.3 20.6-40.3 0-50.6z",
        }),
      ]
    );
  },
};

export const StudioCreateIcon: Component = createStudioIcon("StudioCreateIcon", () => [
  h("circle", { cx: "12", cy: "12", r: "8.2", ...stroke("currentColor", "1.2") }),
  h("path", { d: "M12 6.9v10.2M6.9 12h10.2", ...stroke("currentColor", "1.45") }),
]);

export const StudioCreateFilledIcon: Component = createStudioIcon("StudioCreateFilledIcon", () => [
  h("circle", { cx: "12", cy: "12", r: "8.2", fill: "currentColor", ...stroke("currentColor", "1.1") }),
  h("path", { d: "M12 6.9v10.2M6.9 12h10.2", ...stroke("#fff", "1.45") }),
]);

export const StudioHomeIcon: Component = createStudioIcon("StudioHomeIcon", () => [
  h("path", { d: "M4.8 11.4 12 5.4l7.2 6v7.1c0 .6-.4 1-1 1h-4v-5.2H9.8v5.2h-4c-.6 0-1-.4-1-1v-7.1Z", ...stroke() }),
]);

export const StudioHomeFilledIcon: Component = createStudioIcon("StudioHomeFilledIcon", () => [
  h("path", {
    d: "M4.8 11.4 12 5.4l7.2 6v7.1c0 .6-.4 1-1 1h-4v-5.2H9.8v5.2h-4c-.6 0-1-.4-1-1v-7.1Z",
    fill: "currentColor",
    ...stroke("currentColor", "1.15"),
  }),
  h("path", { d: "M10.1 19.5v-4.9h3.8v4.9", fill: "#fff", opacity: "0.92" }),
]);

export const StudioIdeaIcon: Component = createStudioIcon("StudioIdeaIcon", () => [
  h("path", {
    d: "M12 4.8a4.6 4.6 0 0 0-2.5 8.5c.6.4.9.9.9 1.6v.5h3.2v-.5c0-.7.3-1.2.9-1.6A4.6 4.6 0 0 0 12 4.8Z",
    ...stroke(),
  }),
  h("path", { d: "M10.3 17.4h3.4M10.9 19.3h2.2", ...stroke("currentColor", "1.15") }),
]);

export const StudioIdeaFilledIcon: Component = createStudioIcon("StudioIdeaFilledIcon", () => [
  h("path", {
    d: "M12 4.8a4.6 4.6 0 0 0-2.5 8.5c.6.4.9.9.9 1.6v.5h3.2v-.5c0-.7.3-1.2.9-1.6A4.6 4.6 0 0 0 12 4.8Z",
    fill: "currentColor",
    ...stroke("currentColor", "1.1"),
  }),
  h("path", { d: "M10.3 17.4h3.4M10.9 19.3h2.2", ...stroke("currentColor", "1.15") }),
  h("path", { d: "M11.1 7.2a2.3 2.3 0 0 1 2.2 1.9", ...stroke("#fff", "0.95") }),
]);

export const StudioWorkIcon: Component = createStudioIcon("StudioWorkIcon", () => [
  h("path", { d: "M7.2 4.8h6.3l3.3 3.3v10.5c0 .6-.4 1-1 1H7.2c-.6 0-1-.4-1-1V5.8c0-.6.4-1 1-1Z", ...stroke() }),
  h("path", { d: "M13.6 5.1v3.2h3M9 12.3h6M9 15.5h4.4", ...stroke("currentColor", "1.15") }),
]);

export const StudioWorkFilledIcon: Component = createStudioIcon("StudioWorkFilledIcon", () => [
  h("path", {
    d: "M7.2 4.8h6.3l3.3 3.3v10.5c0 .6-.4 1-1 1H7.2c-.6 0-1-.4-1-1V5.8c0-.6.4-1 1-1Z",
    fill: "currentColor",
    ...stroke("currentColor", "1.1"),
  }),
  h("path", { d: "M13.6 5.1v3.2h3M9 12.3h5.7M9 15.5h4.2", ...stroke("#fff", "1.1") }),
]);

export const StudioAccountIcon: Component = createStudioIcon("StudioAccountIcon", () => [
  h("circle", { cx: "10", cy: "9", r: "2.8", ...stroke() }),
  h("path", { d: "M4.8 18.7c.5-3.1 2.5-4.8 5.2-4.8s4.7 1.7 5.2 4.8", ...stroke() }),
  h("path", { d: "M16.3 11.5a2.4 2.4 0 0 0 0-4.7M16.8 14.1c1.7.7 2.8 2.2 3.1 4.6", ...stroke("currentColor", "1.1") }),
]);

export const StudioAccountFilledIcon: Component = createStudioIcon("StudioAccountFilledIcon", () => [
  h("circle", { cx: "10", cy: "9", r: "2.8", fill: "currentColor", ...stroke("currentColor", "1.05") }),
  h("path", {
    d: "M4.8 18.7c.5-3.1 2.5-4.8 5.2-4.8s4.7 1.7 5.2 4.8",
    fill: "currentColor",
    ...stroke("currentColor", "1.1"),
  }),
  h("path", { d: "M16.4 11.5a2.4 2.4 0 0 0 0-4.7M16.8 14.1c1.8.8 2.8 2.3 3.1 4.6", ...stroke("currentColor", "1.1") }),
]);

export const StudioSocialIcon: Component = createStudioIcon("StudioSocialIcon", () => [
  h("path", {
    d: "M5.4 7.4c0-1.1.8-1.9 1.9-1.9h7.1c1.1 0 1.9.8 1.9 1.9v4.4c0 1.1-.8 1.9-1.9 1.9H9.2l-3.8 3v-9.3Z",
    ...stroke("currentColor", "1.15"),
  }),
  h("path", { d: "M11.2 16.2h3.7l3.7 2.3v-8.2", ...stroke("currentColor", "1.05") }),
  h("path", { d: "M8.6 9.2h4.6M8.6 11.2h3.2", ...stroke("currentColor", "1") }),
]);

export const StudioSocialFilledIcon: Component = createStudioIcon("StudioSocialFilledIcon", () => [
  h("path", {
    d: "M5.4 7.4c0-1.1.8-1.9 1.9-1.9h7.1c1.1 0 1.9.8 1.9 1.9v4.4c0 1.1-.8 1.9-1.9 1.9H9.2l-3.8 3v-9.3Z",
    fill: "currentColor",
    ...stroke("currentColor", "1.1"),
  }),
  h("path", { d: "M11.2 16.2h3.7l3.7 2.3v-8.2", ...stroke("currentColor", "1.1") }),
  h("path", { d: "M8.6 9.2h4.6M8.6 11.2h3.2", ...stroke("#fff", "1") }),
]);

export const StudioAssetIcon: Component = createStudioIcon("StudioAssetIcon", () => [
  h("path", {
    d: "M4.8 8.2c0-.7.5-1.2 1.2-1.2h4.3l1.7 1.8h6c.7 0 1.2.5 1.2 1.2v7.2c0 .7-.5 1.2-1.2 1.2H6c-.7 0-1.2-.5-1.2-1.2v-9Z",
    ...stroke(),
  }),
  h("path", { d: "M5.3 10.5h13.4", ...stroke("currentColor", "1.1") }),
]);

export const StudioAssetFilledIcon: Component = createStudioIcon("StudioAssetFilledIcon", () => [
  h("path", {
    d: "M4.8 8.2c0-.7.5-1.2 1.2-1.2h4.3l1.7 1.8h6c.7 0 1.2.5 1.2 1.2v7.2c0 .7-.5 1.2-1.2 1.2H6c-.7 0-1.2-.5-1.2-1.2v-9Z",
    fill: "currentColor",
    ...stroke("currentColor", "1.1"),
  }),
  h("path", { d: "M5.4 10.7h13.2", ...stroke("#fff", "1") }),
]);

export const StudioOperationIcon: Component = createStudioIcon("StudioOperationIcon", () => [
  h("path", { d: "M5 18.5h14", ...stroke() }),
  h("path", { d: "M7.2 15.3v-3.3M12 15.3V8.5M16.8 15.3v-5.2", ...stroke("currentColor", "1.25") }),
]);

export const StudioOperationFilledIcon: Component = createStudioIcon("StudioOperationFilledIcon", () => [
  h("rect", { x: "6", y: "11.7", width: "2.8", height: "5.8", rx: "1.2", fill: "currentColor" }),
  h("rect", { x: "10.6", y: "8.1", width: "2.8", height: "9.4", rx: "1.2", fill: "currentColor" }),
  h("rect", { x: "15.2", y: "9.8", width: "2.8", height: "7.7", rx: "1.2", fill: "currentColor" }),
  h("path", { d: "M5 19h14", ...stroke("currentColor", "1.2") }),
]);

export const StudioGeoIcon: Component = createStudioIcon("StudioGeoIcon", () => [
  h("circle", { cx: "12", cy: "12", r: "7.1", ...stroke("currentColor", "1.2") }),
  h("circle", { cx: "12", cy: "12", r: "2.35", ...stroke("currentColor", "1.2") }),
  h("path", { d: "M12 4.7v2.2M12 17.1v2.2M4.7 12h2.2M17.1 12h2.2", ...stroke("currentColor", "1.15") }),
]);

export const StudioGeoFilledIcon: Component = createStudioIcon("StudioGeoFilledIcon", () => [
  h("circle", { cx: "12", cy: "12", r: "7.1", fill: "currentColor", ...stroke("currentColor", "1.1") }),
  h("circle", { cx: "12", cy: "12", r: "3", fill: "#fff", opacity: "0.94" }),
  h("circle", { cx: "12", cy: "12", r: "1.25", fill: "currentColor" }),
  h("path", { d: "M12 5v2M12 17v2M5 12h2M17 12h2", ...stroke("#fff", "1.05") }),
]);

export const StudioAiToolsIcon: Component = createStudioIcon("StudioAiToolsIcon", () => [
  h("path", { d: "M7.2 17.1 16.8 7.5M15.1 5.8l3.4 3.4", ...stroke() }),
  h("path", { d: "M7.5 6.2v2.2M6.4 7.3h2.2M17 15.7v2.2M15.9 16.8h2.2", ...stroke("currentColor", "1.05") }),
]);

export const StudioAiToolsFilledIcon: Component = createStudioIcon("StudioAiToolsFilledIcon", () => [
  h("path", { d: "M7.2 17.1 16.8 7.5M15.1 5.8l3.4 3.4", ...stroke("currentColor", "1.3") }),
  h("path", {
    d: "m7.5 5.6.5 1.2 1.2.5-1.2.5-.5 1.2L7 7.8l-1.2-.5L7 6.8l.5-1.2ZM17 15.1l.5 1.2 1.2.5-1.2.5-.5 1.2-.5-1.2-1.2-.5 1.2-.5.5-1.2Z",
    fill: "currentColor",
  }),
]);

export const StudioSkillIcon: Component = createStudioIcon("StudioSkillIcon", () => [
  h("path", { d: "M8.2 9V7.8c0-.8.6-1.4 1.4-1.4h4.8c.8 0 1.4.6 1.4 1.4V9", ...stroke("currentColor", "1.15") }),
  h("rect", { x: "4.8", y: "8.8", width: "14.4", height: "10.2", rx: "2.3", ...stroke("currentColor", "1.25") }),
  h("path", { d: "M5.1 12.8h13.8", ...stroke("currentColor", "1.05") }),
  h("path", { d: "M10.7 12.8v1.1c0 .5.4.9.9.9h.8c.5 0 .9-.4.9-.9v-1.1", ...stroke("currentColor", "1.05") }),
]);

export const StudioSkillFilledIcon: Component = createStudioIcon("StudioSkillFilledIcon", () => [
  h("path", { d: "M8.2 9V7.8c0-.8.6-1.4 1.4-1.4h4.8c.8 0 1.4.6 1.4 1.4V9", ...stroke("currentColor", "1.15") }),
  h("rect", { x: "4.8", y: "8.8", width: "14.4", height: "10.2", rx: "2.3", fill: "currentColor" }),
  h("path", { d: "M5.2 12.8h13.6", ...stroke("#fff", "1.1") }),
  h("path", { d: "M10.7 12.8v1.1c0 .5.4.9.9.9h.8c.5 0 .9-.4.9-.9v-1.1", ...stroke("#fff", "1.1") }),
]);

export const StudioMoreIcon: Component = createStudioIcon("StudioMoreIcon", () => [
  h("circle", { cx: "7.2", cy: "12", r: "2.05", fill: "currentColor" }),
  h("circle", { cx: "12", cy: "12", r: "2.05", fill: "currentColor" }),
  h("circle", { cx: "16.8", cy: "12", r: "2.05", fill: "currentColor" }),
]);

export const StudioMoreFilledIcon: Component = createStudioIcon("StudioMoreFilledIcon", () => [
  h("circle", { cx: "7.2", cy: "12", r: "2.05", fill: "currentColor" }),
  h("circle", { cx: "12", cy: "12", r: "2.05", fill: "currentColor" }),
  h("circle", { cx: "16.8", cy: "12", r: "2.05", fill: "currentColor" }),
]);

export const StudioNavFallbackIcon: Component = StudioHomeIcon;
