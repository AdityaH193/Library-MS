/** "Good morning / afternoon / evening" by the viewer's local clock. */
export function greetingFor(date = new Date()) {
  const hour = date.getHours();
  if (hour < 12) return 'Good morning';
  if (hour < 18) return 'Good afternoon';
  return 'Good evening';
}

/** The editorial page opener shared by all three dashboards. */
export default function Greeting({ eyebrow, name, children }) {
  const today = new Date().toLocaleDateString(undefined, {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
  });

  /*
   * A charcoal band at the top of every dashboard. It is the page's hero, and
   * carrying it in the dark half of the palette is what stops the signed-in
   * product reading as one flat sheet of paper from navigation to footer.
   */
  return (
    <header className="on-dark mb-10 rounded-xl bg-ink-deep px-6 py-8 shadow-lift sm:px-9 sm:py-10">
      <p className="eyebrow mb-3">{eyebrow} · {today}</p>
      <h1 className="font-display text-[clamp(1.9rem,4.4vw,3rem)] font-normal leading-[1.08]
                     text-parchment">
        {greetingFor()}, {name || 'reader'}.
      </h1>
      {children && (
        <p className="mt-3 max-w-2xl font-sans text-sm leading-relaxed text-mist">{children}</p>
      )}
    </header>
  );
}
