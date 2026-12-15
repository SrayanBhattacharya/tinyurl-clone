import { UrlShortener } from "@/components/url-shortener";

export default function Home() {
  return (
    <div className="flex min-h-dvh flex-col items-center justify-between px-4 py-10 sm:px-6">
      <div aria-hidden="true" className="hidden sm:block" />

      <main className="w-full max-w-lg space-y-8">
        <header className="space-y-2">
          <h1 className="font-mono text-2xl font-semibold tracking-tight text-fg sm:text-3xl">
            <span aria-hidden="true" className="text-fg-muted">
              ~/
            </span>
            tinyurl
          </h1>
          <p className="text-sm text-fg-muted">
            paste a long url, get a short one.
          </p>
        </header>

        <UrlShortener />
      </main>

      <footer className="w-full max-w-lg border-t border-border-subtle pt-4">
        <p className="font-mono text-sm text-fg-muted">
          http / https links only
        </p>
      </footer>
    </div>
  );
}
