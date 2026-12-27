import manifest from "@/lib/mascot-manifest.json";

const art = manifest as Partial<Record<"batsman" | "bee", string>>;

/**
 * The real artwork from assets/mascot, shown unchanged. Until it exists no character is invented: the app's own
 * ball icon stands where the batsman goes, and the bee is left out.
 */
export function Mascot({ who, size = 48, className = "" }: { who: "batsman" | "bee"; size?: number; className?: string }) {
  const src = art[who] ?? (who === "batsman" ? "/icon.svg" : null);
  if (!src) return null;
  return (
    // The art must appear exactly as supplied, so it is not run through an image optimiser.
    // eslint-disable-next-line @next/next/no-img-element
    <img src={src} alt="" width={size} height={size} className={`shrink-0 object-contain ${className}`} style={{ width: size, height: size }} />
  );
}
