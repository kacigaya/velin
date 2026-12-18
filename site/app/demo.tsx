"use client";

import { useEffect, useRef } from "react";

type Props = { src: string; poster: string; width: number; height: number; label: string };

// The video loads nothing until it scrolls into view, then plays once on its own; after that, Pause sticks.
export function Demo({ src, poster, width, height, label }: Props) {
  const video = useRef<HTMLVideoElement>(null);

  useEffect(() => {
    const v = video.current;
    if (!v || matchMedia("(prefers-reduced-motion: reduce)").matches || !("IntersectionObserver" in window)) return;
    const io = new IntersectionObserver(
      ([e]) => {
        if (!e.isIntersecting) return;
        v.play().catch(() => {});
        io.disconnect();
      },
      { threshold: 0.4 },
    );
    io.observe(v);
    return () => io.disconnect();
  }, []);

  return (
    <video
      ref={video}
      className="demo-video"
      src={src}
      poster={poster}
      width={width}
      height={height}
      aria-label={label}
      controls
      muted
      loop
      playsInline
      preload="none"
    />
  );
}
