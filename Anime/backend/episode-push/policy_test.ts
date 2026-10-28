import { newEvents, parseReleases, sourceUrl, validateFollows } from './policy.ts';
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
  equal(releases, [{ source, episode: 3 }]);
  equal(newEvents([{ id: 'example', sources: [source], baseline: 3 }], {}, releases), []);
});
Deno.test('aliases produce one event and retries do not advance a failed delivery', () => {
  const sources = ['https://jkanime.net/example/', 'https://animeav1.com/media/example'];
  const follows = [{ id: 'example', sources, baseline: 3 }];
  const releases = sources.map(source => ({ source, episode: 4 }));
  equal(newEvents(follows, {}, releases), [{ id: 'example', episode: 4 }]);
  equal(newEvents(follows, {}, releases), [{ id: 'example', episode: 4 }]);
  equal(newEvents(follows, { example: 4 }, releases), []);
});
Deno.test('subscription baseline prevents old episodes being announced on registration', () => {
  const follows = validateFollows([{ id: 'example', sources: ['https://jkanime.net/example/'], baseline: 12 }]);
  equal(newEvents(follows, {}, [{ source: follows[0].sources[0], episode: 11 }]), []);
  equal(newEvents([], {}, [{ source: follows[0].sources[0], episode: 13 }]), []);
});
Deno.test('Svelte episode array counts published entries without using metadata totals', () => {
  equal(parseReleases('totalEpisodes:24,episodes:[{number:1},{number:2}]', 'https://animeav1.com/media/example'), [
    { source: 'https://animeav1.com/media/example', episode: 1 }, { source: 'https://animeav1.com/media/example', episode: 2 },
  ]);
});
