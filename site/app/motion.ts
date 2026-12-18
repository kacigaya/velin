// A damped spring sampled into a CSS linear() curve, with its settle time in ms.
export function spring(damping: number, stiffness: number): [string, number] {
  const w = Math.sqrt(stiffness);
  const wd = w * Math.sqrt(Math.max(1e-6, 1 - damping * damping));
  const x = (t: number) =>
    damping < 1
      ? 1 - Math.exp(-damping * w * t) * (Math.cos(wd * t) + ((damping * w) / wd) * Math.sin(wd * t))
      : 1 - Math.exp(-w * t) * (1 + w * t);
  let end = 0.02;
  for (let t = 0; t < 3; t += 0.004) if (Math.abs(1 - x(t)) > 0.002) end = t + 0.004;
  const pts = Array.from({ length: 41 }, (_, i) => x((end * i) / 40).toFixed(4));
  pts[40] = "1";
  return [`linear(${pts.join(", ")})`, Math.round(end * 1000)];
}

// MotionScheme.expressive(): fast spatial, default spatial, default effects.
const SPRINGS: [string, number, number][] = [
  ["fs", 0.6, 800],
  ["ds", 0.8, 380],
  ["de", 1, 1600],
];

export function motionStyle(): string {
  const vars = SPRINGS.map(([k, d, s]) => {
    const [curve, ms] = spring(d, s);
    return `--${k}: ${curve}; --${k}-ms: ${ms}ms;`;
  });
  return `:root { ${vars.join(" ")} }`;
}
