interface PageLoadingSkeletonProps {
  label: string;
  cards?: number;
}

export function PageLoadingSkeleton({ label, cards = 3 }: PageLoadingSkeletonProps) {
  return (
    <div
      role="status"
      aria-live="polite"
      aria-label={label}
      className="space-y-4 rounded-xl border border-border p-6"
    >
      <p className="text-sm text-muted-foreground">{label}</p>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {Array.from({ length: cards }, (_, index) => (
          <div
            key={index}
            className="h-28 animate-pulse rounded-xl border border-border/60 bg-muted/70"
            aria-hidden="true"
          />
        ))}
      </div>
    </div>
  );
}
