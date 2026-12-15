"use client";

import { useEffect, useId, useRef, useState } from "react";

interface ShortenSuccessResponse {
  shortUrl: string;
}

interface BackendErrorResponse {
  status: number;
  message: string;
  timestamp: string;
}

type CopyState = "idle" | "copied" | "failed";

function normalizeAndValidateUrl(
  raw: string
): { ok: true; url: string } | { ok: false; error: string } {
  const trimmed = raw.trim();
  if (!trimmed) {
    return { ok: false, error: "enter a url to shorten" };
  }

  if (/\s/.test(trimmed)) {
    return { ok: false, error: "enter a valid http or https url" };
  }

  const hasHttpScheme = /^https?:\/\//i.test(trimmed);
  let candidate = trimmed;

  if (!hasHttpScheme) {
    // Reject explicit non-http(s) schemes like ftp://, javascript:, mailto:, data:
    // without misclassifying host:port (e.g. localhost:8080/path) as a scheme.
    const hasOtherScheme =
      /^[a-z][a-z\d+\-.]*:\/\//i.test(trimmed) ||
      /^[a-z][a-z\d+\-.]*:(?!\d+(?:\/|$))/i.test(trimmed);

    if (hasOtherScheme) {
      return { ok: false, error: "only http and https urls are supported" };
    }

    candidate = `https://${trimmed}`;
  }

  try {
    const parsed = new URL(candidate);
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
      return { ok: false, error: "only http and https urls are supported" };
    }
    if (
      !parsed.hostname ||
      (!parsed.hostname.includes(".") && parsed.hostname !== "localhost")
    ) {
      return { ok: false, error: "enter a valid http or https url" };
    }
    return { ok: true, url: candidate };
  } catch {
    return { ok: false, error: "enter a valid http or https url" };
  }
}

export function UrlShortener() {
  const inputId = useId();
  const errorId = useId();

  const [input, setInput] = useState("");
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [shortUrl, setShortUrl] = useState<string | null>(null);
  const [copyState, setCopyState] = useState<CopyState>("idle");
  const [copyAnnouncement, setCopyAnnouncement] = useState("");

  const inputRef = useRef<HTMLInputElement>(null);
  const copyTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const lastAnnouncementRef = useRef("");

  useEffect(() => {
    return () => {
      if (copyTimerRef.current) {
        clearTimeout(copyTimerRef.current);
      }
    };
  }, []);

  async function handleSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isLoading) return;

    const validation = normalizeAndValidateUrl(input);
    if (!validation.ok) {
      setError(validation.error);
      setShortUrl(null);
      setCopyState("idle");
      inputRef.current?.focus();
      return;
    }

    setIsLoading(true);
    setError(null);
    setShortUrl(null);
    setCopyState("idle");

    try {
      const response = await fetch("/api/urls", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ longUrl: validation.url }),
      });

      const contentType = response.headers.get("content-type") ?? "";
      const isJson = contentType.includes("application/json");

      if (response.ok) {
        if (!isJson) {
          setError("something went wrong");
          return;
        }
        const data = (await response.json()) as Partial<ShortenSuccessResponse>;
        if (typeof data.shortUrl === "string" && data.shortUrl.length > 0) {
          setShortUrl(data.shortUrl);
        } else {
          setError("something went wrong");
        }
        return;
      }

      if ((response.status === 400 || response.status === 503) && isJson) {
        const data = (await response.json()) as Partial<BackendErrorResponse>;
        if (typeof data.message === "string" && data.message.trim()) {
          setError(data.message);
          return;
        }
      }

      if (response.status === 503) {
        setError("no short keys available right now, try again later");
        return;
      }

      setError("something went wrong");
    } catch {
      setError("something went wrong");
    } finally {
      setIsLoading(false);
    }
  }

  async function handleCopy() {
    if (!shortUrl) return;

    if (copyTimerRef.current) {
      clearTimeout(copyTimerRef.current);
    }

    let ok = false;
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(shortUrl);
        ok = true;
      }
    } catch {
      ok = false;
    }

    setCopyState(ok ? "copied" : "failed");

    let message = ok ? "copied" : "copy failed";
    if (message === lastAnnouncementRef.current) {
      message += "\u00A0";
    }
    lastAnnouncementRef.current = message;
    setCopyAnnouncement(message);

    copyTimerRef.current = setTimeout(() => {
      setCopyState("idle");
      setCopyAnnouncement("");
    }, 2000);
  }

  return (
    <div className="w-full space-y-6">
      <form
        onSubmit={handleSubmit}
        noValidate
        aria-busy={isLoading}
        className="space-y-3"
      >
        <label
          htmlFor={inputId}
          className="block font-mono text-sm text-fg-muted"
        >
          <span aria-hidden="true">$ </span>
          shorten
          <span className="visually-hidden"> url</span>
        </label>

        <div className="flex flex-col gap-2.5 sm:flex-row sm:items-stretch">
          <div className="flex min-w-0 flex-1 items-center gap-2 border border-border-control bg-surface px-3 py-2.5 focus-within:border-fg has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-fg has-[:focus-visible]:outline-offset-2">
            <span
              aria-hidden="true"
              className="terminal-cursor terminal-cursor-blink shrink-0"
            />
            <input
              ref={inputRef}
              id={inputId}
              name="longUrl"
              type="text"
              inputMode="url"
              autoComplete="url"
              autoCorrect="off"
              autoCapitalize="none"
              spellCheck={false}
              enterKeyHint="go"
              value={input}
              onChange={(event) => setInput(event.target.value)}
              disabled={isLoading}
              aria-invalid={error ? "true" : "false"}
              aria-describedby={error ? errorId : undefined}
              placeholder="https://example.com/path"
              className="min-w-0 w-full bg-transparent font-mono text-base text-fg placeholder:text-fg-muted focus:outline-none disabled:opacity-60"
            />
          </div>

          <button
            type="submit"
            disabled={isLoading}
            className="min-h-11 shrink-0 cursor-pointer border border-border-control bg-surface px-5 py-2.5 font-mono text-sm text-fg transition-colors duration-150 hover:bg-surface-hover disabled:cursor-not-allowed disabled:opacity-60"
          >
            {isLoading ? "shortening..." : "shorten"}
          </button>
        </div>
      </form>

      <div aria-live="polite" aria-atomic="true" className="min-h-14 space-y-2">
        {error ? (
          <p
            id={errorId}
            className="fade-in font-mono text-sm text-fg break-words"
          >
            <span className="text-fg-muted">error: </span>
            {error}
          </p>
        ) : null}

        {shortUrl ? (
          <div className="fade-in flex flex-col gap-3 border-t border-border-subtle pt-4 sm:flex-row sm:items-center sm:justify-between">
            <p className="min-w-0 font-mono text-sm text-fg break-all">
              <span aria-hidden="true" className="text-fg-muted">
                {">"}{" "}
              </span>
              <a
                href={shortUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="underline decoration-border-control underline-offset-4 hover:decoration-fg"
              >
                {shortUrl}
              </a>
            </p>

            <div className="shrink-0">
              <button
                type="button"
                onClick={handleCopy}
                className="min-h-11 min-w-20 cursor-pointer border border-border-control bg-surface px-4 py-2 font-mono text-sm text-fg transition-colors duration-150 hover:bg-surface-hover"
              >
                {copyState === "copied"
                  ? "copied"
                  : copyState === "failed"
                    ? "copy failed"
                    : "copy"}
              </button>
              <span role="status" className="visually-hidden">
                {copyAnnouncement}
              </span>
            </div>
          </div>
        ) : null}
      </div>
    </div>
  );
}
