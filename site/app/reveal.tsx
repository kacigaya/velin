"use client";

import { useEffect } from "react";

export function Reveal() {
  useEffect(() => {
    document.documentElement.classList.add("reveal");
    const els = Array.from(document.querySelectorAll<HTMLElement>(".rv"));
    // After 2.5 s the CSS fallback has shown everything; hiding it again would flash.
    const late = performance.now() > 2500;
    if (late || matchMedia("(prefers-reduced-motion: reduce)").matches || !("IntersectionObserver" in window)) {
      els.forEach((e) => e.classList.add("in"));
      return;
    }
    const io = new IntersectionObserver(
      (entries) => {
        for (const en of entries) {
          if (en.isIntersecting) {
            en.target.classList.add("in");
            io.unobserve(en.target);
          }
        }
      },
      { rootMargin: "0px 0px -8% 0px", threshold: 0.08 },
    );
    els.forEach((e) => io.observe(e));
    return () => io.disconnect();
  }, []);

  return null;
}
