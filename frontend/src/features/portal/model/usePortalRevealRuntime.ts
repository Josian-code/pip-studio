import { gsap } from "gsap";
import { ScrollTrigger } from "gsap/ScrollTrigger";

gsap.registerPlugin(ScrollTrigger);

export function mountPortalRevealRuntime(root: HTMLElement): () => void {
  const revealElements = Array.from(root.querySelectorAll<HTMLElement>(".reveal"));

  if (revealElements.length === 0) return () => {};

  ScrollTrigger.batch(revealElements, {
    start: "top 82%",
    once: true,
    onEnter: (elements) => {
      elements.forEach((element) => element.classList.add("is-visible"));
    },
  });

  return () => {
    ScrollTrigger.getAll().forEach((trigger) => {
      if (revealElements.some((element) => trigger.trigger === element)) trigger.kill();
    });
  };
}
