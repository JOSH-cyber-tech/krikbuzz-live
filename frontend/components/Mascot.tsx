import manifest from "@/lib/mascot-manifest.json";

const art = manifest as Partial<Record<"batsman" | "bee", string>>;

/**
 * The real artwork from assets/mascot, shown unchanged. Until it exists, a plainly labelled placeholder:
 * no stand-in character is drawn.
 */
export function Mascot({ who, size = 48, className = "" }: { who: "batsman" | "bee"; size?: number; className?: string }) {
  const src = art[who];
  if (src) {
    return (
      // The art must appear exactly as supplied, so it is not run through an image optimiser.
      // eslint-disable-next-line @next/next/no-img-element
      <img src={src} alt="" width={size} height={size} className={`object-contain ${className}`} style={{ width: size, height: size }} />
    );
  }
  return (
    <span
      role="img"
      aria-label={`Placeholder for the ${who} artwork`}
      title={`Placeholder: ${who} artwork needed`}
      className={`inline-flex shrink-0 flex-col items-center justify-center border-2 border-dashed border-ink bg-white text-center font-mono text-[9px] leading-tight ${className}`}
      style={{ width: size, height: size }}
    >
      <span>ART?</span>
      <span>{who}</span>
    </span>
  );
}
