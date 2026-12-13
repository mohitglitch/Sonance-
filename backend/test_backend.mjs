import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import {
  createBackendServer,
  extractJsonFromModelText,
  extractSpotifyPlaylistId,
  resolveAiConfig,
  validateAndNormalizePlaylist
} from './server.mjs';

test('resolveAiConfig detects unconfigured vs gemini vs openai', () => {
  assert.equal(resolveAiConfig({}).configured, false);
  assert.equal(resolveAiConfig({}).provider, 'unconfigured');

  const gem = resolveAiConfig({ GEMINI_API_KEY: 'test-key' });
  assert.equal(gem.configured, true);
  assert.equal(gem.provider, 'gemini');

  const oai = resolveAiConfig({ OPENAI_API_KEY: 'sk-test', AI_MODEL: 'gpt-4o' });
  assert.equal(oai.configured, true);
  assert.equal(oai.provider, 'openai');
  assert.equal(oai.model, 'gpt-4o');
});

test('extractJsonFromModelText strips markdown fences and parses JSON', () => {
  const parsed = extractJsonFromModelText('```json\n{"playlistTitle":"Midnight","tracks":[{"title":"A","artist":"B"}]}\n```');
  assert.equal(parsed.playlistTitle, 'Midnight');
  assert.equal(parsed.tracks.length, 1);
});

test('validateAndNormalizePlaylist deduplicates and filters excluded tracks', () => {
  const excluded = new Set(['songa::artista']);
  const result = validateAndNormalizePlaylist(
    {
      playlistTitle: 'Focus Flow',
      description: 'Steady focus grooves',
      tracks: [
        { title: 'Song A', artist: 'Artist A', reason: 'Excluded' },
        { title: 'Song B', artist: 'Artist B', reason: 'Great focus beat', estimatedDurationSec: 200 },
        { title: 'Song B', artist: 'Artist B', reason: 'Duplicate' },
        { title: 'Song C', artist: 'Artist C', reason: 'Smooth outro' }
      ]
    },
    excluded,
    10
  );
  assert.equal(result.tracks.length, 2);
  assert.equal(result.tracks[0].title, 'Song B');
  assert.equal(result.tracks[1].title, 'Song C');
});

test('backend returns 503 when AI is unconfigured and never fakes playlists', async () => {
  const server = createBackendServer({ env: {} });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();

  try {
    const healthRes = await fetch(`http://127.0.0.1:${port}/api/health`);
    assert.equal(healthRes.status, 200);
    const health = await healthRes.json();
    assert.equal(health.aiConfigured, false);

    const genRes = await fetch(`http://127.0.0.1:${port}/api/playlists/generate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ moods: ['Focus'], targetDurationMinutes: 20 })
    });
    assert.equal(genRes.status, 503);
    const errBody = await genRes.json();
    assert.equal(errBody.error, 'AI_NOT_CONFIGURED');
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
});

test('backend calls upstream AI provider and handles generate + refine + regenerate-track', async () => {
  // Mock OpenAI-compatible upstream LLM endpoint
  const upstream = http.createServer(async (req, res) => {
    const chunks = [];
    for await (const c of req) chunks.push(c);
    const payload = JSON.parse(Buffer.concat(chunks).toString('utf8'));
    const userMsg = payload.messages[1].content;

    let content;
    if (userMsg.includes('Replacing track:')) {
      content = JSON.stringify({
        title: 'Nights',
        artist: 'Frank Ocean',
        reason: 'Matches late-night introspective energy.',
        genre: 'R&B',
        estimatedBpm: 90,
        estimatedDurationSec: 307
      });
    } else {
      content = JSON.stringify({
        playlistTitle: 'Neon Midnight Drive',
        description: 'Atmospheric synth and R&B for late driving.',
        vibeSummary: 'Atmospheric • Mid-tempo • Warm',
        tracks: [
          {
            title: 'Nightcall',
            artist: 'Kavinsky',
            reason: 'Iconic driving synthwave pulse.',
            genre: 'Synthwave',
            estimatedBpm: 91,
            estimatedDurationSec: 258
          },
          {
            title: 'Midnight City',
            artist: 'M83',
            reason: 'Elevates the drive with shimmering synth hooks.',
            genre: 'Synthpop',
            estimatedBpm: 105,
            estimatedDurationSec: 243
          }
        ]
      });
    }

    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ choices: [{ message: { content } }] }));
  });

  await new Promise((resolve) => upstream.listen(0, '127.0.0.1', resolve));
  const upstreamPort = upstream.address().port;

  const backend = createBackendServer({
    env: {
      AI_PROVIDER: 'openai',
      OPENAI_API_KEY: 'test-secret-key',
      AI_BASE_URL: `http://127.0.0.1:${upstreamPort}/v1`,
      AI_MODEL: 'gpt-4o-mini'
    }
  });
  await new Promise((resolve) => backend.listen(0, '127.0.0.1', resolve));
  const backendPort = backend.address().port;

  try {
    const genRes = await fetch(`http://127.0.0.1:${backendPort}/api/playlists/generate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        moods: ['Late Night'],
        activity: 'Driving',
        genres: ['Synthwave'],
        targetDurationMinutes: 30
      })
    });
    assert.equal(genRes.status, 200);
    const generated = await genRes.json();
    assert.equal(generated.playlistTitle, 'Neon Midnight Drive');
    assert.equal(generated.tracks.length, 2);

    const regenRes = await fetch(`http://127.0.0.1:${backendPort}/api/playlists/regenerate-track`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        replacingTrack: generated.tracks[0],
        existingTracks: generated.tracks,
        moods: ['Late Night']
      })
    });
    assert.equal(regenRes.status, 200);
    const regen = await regenRes.json();
    assert.equal(regen.track.title, 'Nights');
    assert.equal(regen.track.artist, 'Frank Ocean');
  } finally {
    await new Promise((resolve) => backend.close(resolve));
    await new Promise((resolve) => upstream.close(resolve));
  }
});

test('backend returns 503 for /api/import/spotify when Spotify credentials are unset and proxies paginated playlists when configured', async () => {
  const unconfigured = createBackendServer({ env: {} });
  await new Promise((resolve) => unconfigured.listen(0, '127.0.0.1', resolve));
  const uPort = unconfigured.address().port;
  try {
    const r = await fetch(`http://127.0.0.1:${uPort}/api/import/spotify?url=${encodeURIComponent('https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M')}`);
    assert.equal(r.status, 503);
    const body = await r.json();
    assert.equal(body.error, 'SPOTIFY_NOT_CONFIGURED');
  } finally {
    await new Promise((resolve) => unconfigured.close(resolve));
  }

  const fakeFetch = async (url) => {
    if (String(url).includes('accounts.spotify.com/api/token')) {
      return new Response(JSON.stringify({ access_token: 'tok-123', expires_in: 3600 }), { status: 200 });
    }
    if (String(url).includes('/v1/playlists/abc123?')) {
      return new Response(JSON.stringify({
        id: 'abc123',
        name: 'Late Night Indie',
        description: 'Dreamy test list',
        owner: { display_name: 'Tester' },
        images: [{ url: 'https://img.example/cover.jpg' }],
        tracks: {
          total: 2,
          items: [
            { track: { id: 't1', name: 'Let It Happen', duration_ms: 467000, explicit: false, album: { name: 'Currents', images: [] }, artists: [{ name: 'Tame Impala' }], external_ids: { isrc: 'AUUM71500297' } } }
          ],
          next: 'https://api.spotify.com/v1/playlists/abc123/tracks?offset=1'
        }
      }), { status: 200 });
    }
    if (String(url).includes('/tracks?offset=1')) {
      return new Response(JSON.stringify({
        items: [
          { track: { id: 't2', name: 'Kun Faya Kun', duration_ms: 471000, explicit: false, album: { name: 'Rockstar', images: [] }, artists: [{ name: 'A.R. Rahman' }], external_ids: {} } }
        ],
        next: null
      }), { status: 200 });
    }
    return new Response('{}', { status: 404 });
  };

  const configured = createBackendServer({
    env: { SPOTIFY_CLIENT_ID: 'cid', SPOTIFY_CLIENT_SECRET: 'csec' },
    fetchImpl: fakeFetch
  });
  await new Promise((resolve) => configured.listen(0, '127.0.0.1', resolve));
  const cPort = configured.address().port;
  try {
    const res = await fetch(`http://127.0.0.1:${cPort}/api/import/spotify?url=${encodeURIComponent('https://open.spotify.com/playlist/abc123')}`);
    assert.equal(res.status, 200);
    const pl = await res.json();
    assert.equal(pl.name, 'Late Night Indie');
    assert.equal(pl.tracks.length, 2);
    assert.equal(pl.tracks[0].title, 'Let It Happen');
    assert.equal(pl.tracks[1].artist, 'A.R. Rahman');
  } finally {
    await new Promise((resolve) => configured.close(resolve));
  }
});

test('extractSpotifyPlaylistId accepts URLs, URIs, and valid 22-char IDs while rejecting arbitrary text', () => {
  assert.equal(extractSpotifyPlaylistId('37i9dQZF1DXcBWIGoYBM5M'), '37i9dQZF1DXcBWIGoYBM5M');
  assert.equal(extractSpotifyPlaylistId('37i9dQZF1DXcBWIGoYBM5M?si=abcd'), '37i9dQZF1DXcBWIGoYBM5M');
  assert.equal(extractSpotifyPlaylistId('https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=123'), '37i9dQZF1DXcBWIGoYBM5M');
  assert.equal(extractSpotifyPlaylistId('spotify:playlist:37i9dQZF1DXcBWIGoYBM5M'), '37i9dQZF1DXcBWIGoYBM5M');
  assert.equal(extractSpotifyPlaylistId('chill beats playlist'), null);
  assert.equal(extractSpotifyPlaylistId('hello'), null);
  assert.equal(extractSpotifyPlaylistId('https://open.spotify.com/track/37i9dQZF1DXcBWIGoYBM5M'), null);
});
