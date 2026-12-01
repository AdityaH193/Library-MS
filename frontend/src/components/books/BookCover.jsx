/**
 * A generated cloth-bound cover.
 *
 * The API has no cover image, so this draws one from data it DOES return: the
 * real title and author, set in the serif on a dark binding. Nothing is
 * invented - the binding shade is picked deterministically from the book id,
 * so a title keeps the same cover everywhere it appears.
 *
 * Pure CSS: no image requests, nothing to lazy-load.
 */
const BINDINGS = [
  'bg-cloth-espresso',
  'bg-cloth-walnut',
  'bg-cloth-mahogany',
  'bg-cloth-umber',
  'bg-cloth-oak',
];

const SIZES = {
  sm: { title: 'text-[0.72rem]', author: 'text-[0.5rem]' },
  md: { title: 'text-[0.95rem]', author: 'text-[0.58rem]' },
  lg: { title: 'text-[1.35rem]', author: 'text-[0.68rem]' },
};

export default function BookCover({ id, title, author, size = 'md', className = '' }) {
  const binding = BINDINGS[Math.abs(Number(id) || 0) % BINDINGS.length];
  const s = SIZES[size] ?? SIZES.md;

  return (
    <div
      role="img"
      aria-label={`Cover of ${title}${author ? ` by ${author}` : ''}`}
      className={`on-dark relative aspect-[2/3] w-full overflow-hidden rounded-[3px]
                  ${binding} shadow-[0_10px_26px_-12px_rgba(35,28,24,0.55)] ${className}`}
    >
      {/* Spine shadow and a hairline frame - the two details that make a flat
          rectangle read as a bound book. */}
      <span aria-hidden="true" className="absolute inset-y-0 left-0 w-[7%] bg-black/30" />
      <span aria-hidden="true"
            className="absolute inset-y-0 left-[7%] w-px bg-walnut-cream/10" />
      <span aria-hidden="true"
            className="absolute inset-[8%] left-[14%] border border-walnut-cream/15" />

      {/* Padding is a percentage of WIDTH, sized to sit just inside the frame
          (frame: 8% of height top/bottom = 12% of width, 14% left, 8% right). */}
      <div className="relative flex h-full flex-col justify-between pb-[17%] pl-[20%] pr-[13%] pt-[18%]">
        <p className={`line-clamp-5 font-display leading-snug text-parchment/90 ${s.title}`}>
          {title}
        </p>
        {author && (
          <p className={`line-clamp-2 font-sans uppercase tracking-[0.14em]
                         text-walnut-cream/70 ${s.author}`}>
            {author}
          </p>
        )}
      </div>
    </div>
  );
}
