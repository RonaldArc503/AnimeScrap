export type Follow = { id: string; sources: string[]; baseline: number };
export type Release = { source: string; episode: number; url: string };
export type Event = { id: string; episode: number; url: string };

/** Only exact, known source paths are accepted. Never fetch a client-supplied host. */
export function sourceUrl(value: unknown): string | null {
  if (typeof value !== 'string' || value.length > 500) return null;
  try {
    const u = new URL(value);
    if (u.protocol !== 'https:' || u.username || u.password || u.port) return null;
    if (u.hostname === 'jkanime.net' && /^\/[a-z0-9][a-z0-9-]*\/?$/.test(u.pathname))
      return `https://jkanime.net/${u.pathname.split('/')[1]}/`;
    if (u.hostname === 'animeav1.com' && /^\/media\/[a-z0-9][a-z0-9-]*\/?$/.test(u.pathname))
      return `https://animeav1.com/media/${u.pathname.split('/')[2]}`;
  } catch { /* invalid URL */ }
  return null;
}

export function validateFollows(input: unknown): Follow[] {
  if (!Array.isArray(input) || input.length > 150) throw new Error('INVALID_FOLLOWS');
  const seen = new Set<string>();
  return input.map(v => {
    if (!v || typeof v.id !== 'string' || !/^[\w-]{1,180}$/.test(v.id) || seen.has(v.id)
      || !Number.isInteger(v.baseline) || v.baseline < 1 || v.baseline > 10000
      || !Array.isArray(v.sources) || v.sources.length > 4) throw new Error('INVALID_FOLLOW');
    seen.add(v.id);
    const sources = [...new Set(v.sources.map(sourceUrl).filter((s: string | null): s is string => s !== null))] as string[];
    return { id: v.id, sources, baseline: v.baseline };
  }).filter(v => v.sources.length > 0);
}

/** Only links to actual episode pages, never an announced season's total episode count. */
export function parseReleases(html: string, page: string): Release[] {
  const found = new Map<string, Release>();
  for (const match of html.matchAll(/<a\b[^>]*\bhref\s*=\s*["']([^"']+)["']/gi)) {
    try {
      const u = new URL(match[1].replaceAll('&amp;', '&'), page);
      if (u.origin !== new URL(page).origin) continue;
      const episode = u.pathname.match(/^(.*)\/(\d{1,12})\/?$/);
      if (!episode) continue;
      const source = sourceUrl(u.origin + episode[1]);
      const number = Number(episode[2]);
      if (source && number > 0 && number <= 10000) {
        found.set(`${source}#${number}`, { source, episode: number, url: u.origin + u.pathname });
      }
    } catch { /* malformed links are not evidence */ }
  }
  // AnimeAV1 embeds its published episode list in the Svelte page on some layouts.
  const source = sourceUrl(page);
  if (source?.startsWith('https://animeav1.com/media/')) {
    const episodes = html.match(/"?episodes"?\s*:\s*\[([^\]]{0,250000})\]/i);
    if (episodes) for (const match of episodes[1].matchAll(/"?number"?\s*:\s*(\d+)\b/g)) {
      const episode = Number(match[1]);
      const key = `${source}#${episode}`;
      if (episode > 0 && episode <= 10000 && !found.has(key)) {
        found.set(key, { source, episode, url: `${source}/${episode}` });
      }
    }
  }
  return [...found.values()];
}

export function newEvents(follows: Follow[], watermarks: Record<string, number>, releases: Release[]): Event[] {
  const bySource = new Map<string, Release[]>();
  for (const release of releases) {
    const matches = bySource.get(release.source);
    if (matches) matches.push(release);
    else bySource.set(release.source, [release]);
  }
  const events: Event[] = [];
  for (const f of follows) {
    const previous = Math.max(f.baseline, watermarks[f.id] || 0);
    const published = new Map<number, string>();
    for (const source of f.sources) {
      for (const release of bySource.get(source) || []) {
        if (release.episode > previous && !published.has(release.episode)) {
          published.set(release.episode, release.url);
        }
      }
    }
    for (const episode of [...published.keys()].sort((a, b) => a - b)) {
      events.push({ id: f.id, episode, url: published.get(episode)! });
    }
  }
  return events;
}

export function* eventBatches(uid: string, events: Event[]) {
  const encoder = new TextEncoder();
  let chunk: Event[] = [];
  const data = (batch: Event[]) => ({ type: 'new_episodes', uid, events: JSON.stringify(batch) });
  for (const event of events) {
    if (chunk.length > 0 &&
        (chunk.length === 10 || encoder.encode(JSON.stringify(data([...chunk, event]))).length > 4096)) {
      yield { chunk, data: data(chunk) };
      chunk = [];
    }
    chunk.push(event);
  }
  if (chunk.length > 0) yield { chunk, data: data(chunk) };
}
