import { eventBatches, newEvents, parseReleases, sourceUrl, validateFollows } from './policy.ts';
const release = (source: string, episode: number) => ({
  source, episode, url: `${source.replace(/\/$/, '')}/${episode}`,
});
function equal(actual: unknown, expected: unknown) {
  if (JSON.stringify(actual) !== JSON.stringify(expected)) throw new Error(`${JSON.stringify(actual)} != ${JSON.stringify(expected)}`);
}
Deno.test('reject SSRF, credentials, ports, lookalike domains and arbitrary paths', () => {
  for (const url of ['http://jkanime.net/naruto/', 'https://jkanime.net.evil.test/naruto/', 'https://user@jkanime.net/naruto/',
    'https://jkanime.net:444/naruto/', 'https://127.0.0.1/naruto/', 'https://animeav1.com/admin']) equal(sourceUrl(url), null);
  equal(sourceUrl('https://jkanime.net/naruto/?foo=1'), 'https://jkanime.net/naruto/');
});
Deno.test('only actual episode links count; announced totals, unrelated titles and external links do not', () => {
  const source = 'https://jkanime.net/example/';
  const releases = parseReleases('<li>Episodios: 24</li><a href="/example/3/">3</a><a href="/example/3/">3</a><a href="https://evil.test/example/99/">99</a>', source);
  equal(releases, [{ source, episode: 3, url: `${source}3/` }]);
  equal(newEvents([{ id: 'example', sources: [source], baseline: 3 }], {}, releases), []);
});
Deno.test('aliases produce one event and retries do not advance a failed delivery', () => {
  const sources = ['https://jkanime.net/example/', 'https://animeav1.com/media/example'];
  const follows = [{ id: 'example', sources, baseline: 3 }];
  const releases = sources.map(source => release(source, 4));
  const expected = [{ id: 'example', episode: 4, url: releases[0].url }];
  equal(newEvents(follows, {}, releases), expected);
  equal(newEvents(follows, {}, [...releases].reverse()), expected);
  equal(newEvents(follows, { example: 4 }, releases), []);
});
Deno.test('subscription baseline prevents old episodes being announced on registration', () => {
  const follows = validateFollows([{ id: 'example', sources: ['https://jkanime.net/example/'], baseline: 12 }]);
  equal(newEvents(follows, {}, [release(follows[0].sources[0], 11)]), []);
  equal(newEvents([], {}, [release(follows[0].sources[0], 13)]), []);
});
Deno.test('Svelte episode array counts published entries without using metadata totals', () => {
  equal(parseReleases('totalEpisodes:24,episodes:[{number:1},{number:2}]', 'https://animeav1.com/media/example'), [
    release('https://animeav1.com/media/example', 1), release('https://animeav1.com/media/example', 2),
  ]);
});

Deno.test('a multi-episode premiere keeps ascending order and the source that published each episode', () => {
  const sources = ['https://jkanime.net/example/', 'https://animeav1.com/media/example'];
  const events = newEvents([{ id: 'example', sources, baseline: 5 }], {}, [
    release(sources[1], 7), release(sources[0], 6), release(sources[1], 6),
  ]);
  equal(events, [
    { id: 'example', episode: 6, url: release(sources[0], 6).url },
    { id: 'example', episode: 7, url: release(sources[1], 7).url },
  ]);
});

Deno.test('FCM batching preserves every event and respects the byte and client limits', () => {
  const events = Array.from({ length: 21 }, (_, i) => ({
    id: 'a'.repeat(180), episode: i + 1, url: `https://animeav1.com/media/${'b'.repeat(450)}/${i + 1}`,
  }));
  const batches = [...eventBatches('test-user', events)];
  equal(batches.flatMap(batch => JSON.parse(batch.data.events)), events);
  equal(batches.every(batch => batch.chunk.length <= 10 &&
    new TextEncoder().encode(JSON.stringify(batch.data)).length <= 4096), true);
});
