# Mascot artwork needed

No artwork has been supplied. Until it is, the app shows its ball icon in the batsman's place and leaves the
bee out. Add these two files here:

| File | What | Suggested format |
|---|---|---|
| `batsman.png` (or `.svg`, `.webp`) | The batsman mascot, hand-drawn retro cartoon, full figure | Transparent background, square, at least 256 x 256 |
| `bee.png` (or `.svg`, `.webp`) | The bee mascot in the same style | Transparent background, square, at least 256 x 256 |

They are copied unchanged into the app at build time (`npm run dev` or `npm run build`) and used on every
screen and in the opening sequence. Rebuild the frontend after adding them.
