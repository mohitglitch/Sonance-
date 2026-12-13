import http from 'node:http';
import fs from 'node:fs';
import { pathToFileURL } from 'node:url';

const DEFAULT_PORT = Number(process.env.PORT || 8787);
const MAX_BODY_BYTES = 1024 * 1024; // 1 MB

let cachedSpotifyToken = null;
let cachedSpotifyTokenExpiresAt = 0;

export function resolveAiConfig(env = process.env) {
  const explicitProvider = (env.AI_PROVIDER || '').trim().toLowerCase();
  const geminiKey = (env.GEMINI_API_KEY || '').trim();
  const openaiKey = (env.OPENAI_API_KEY || env.AI_API_KEY || '').trim();
  const ollamaUrl = (env.OLLAMA_BASE_URL || '').trim();

  let provider = explicitProvider;
  if (!provider) {
    if (geminiKey) provider = 'gemini';
    else if (openaiKey) provider = 'openai';
    else if (ollamaUrl) provider = 'ollama';
    else provider = 'unconfigured';
  }

  const apiKey =
    provider === 'gemini'
      ? (geminiKey || (env.AI_API_KEY || '').trim())
      : (openaiKey || geminiKey);

  const defaultModel =
    provider === 'gemini'
      ? 'gemini-2.5-flash'
      : provider === 'ollama'
        ? 'llama3.1'
        : 'gpt-4o-mini';

  const defaultBaseUrl =
    provider === 'gemini'
      ? 'https://generativelanguage.googleapis.com/v1beta'
      : provider === 'ollama'
        ? (ollamaUrl || 'http://127.0.0.1:11434/v1')
        : 'https://api.openai.com/v1';

  const baseUrl = (env.AI_BASE_URL || defaultBaseUrl).replace(/\/+$/, '');
  const model = (env.AI_MODEL || defaultModel).trim();
  const configured =
    provider === 'ollama' ? Boolean(baseUrl) : (provider !== 'unconfigured' && Boolean(apiKey));

  const spotifyClientId = (env.SPOTIFY_CLIENT_ID || '').trim();
  const spotifyClientSecret = (env.SPOTIFY_CLIENT_SECRET || '').trim();

  return {
    provider,
    apiKey,
    baseUrl,
    model,
    configured,
    backendToken: (env.SONANCE_BACKEND_TOKEN || '').trim(),
    spotifyConfigured: Boolean(spotifyClientId && spotifyClientSecret),
    spotifyClientId,
    spotifyClientSecret
  };
}

function sendJson(res, statusCode, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS'
  });
  res.end(body);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let total = 0;
    const chunks = [];
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(Object.assign(new Error('Request body too large'), { statusCode: 413 }));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      const raw = Buffer.concat(chunks).toString('utf8').trim();
      if (!raw) {
        resolve({});
        return;
      }
      try {
        resolve(JSON.parse(raw));
      } catch {
        reject(Object.assign(new Error('Invalid JSON payload'), { statusCode: 400 }));
      }
    });
    req.on('error', (err) => reject(err));
  });
}

function normalizeKey(title, artist) {
  return `${String(title || '').toLowerCase().replace(/[^a-z0-9]/g, '')}::${String(artist || '')
    .toLowerCase()
    .replace(/[^a-z0-9]/g, '')}`;
}

export function extractJsonFromModelText(rawText) {
  if (!rawText || typeof rawText !== 'string') {
    throw new Error('AI returned an empty response');
  }
  const trimmed = rawText.trim();
  const fenceMatch = trimmed.match(/```(?:json)?\s*([\s\S]*?)\s*```/i);
  const candidate = fenceMatch ? fenceMatch[1].trim() : trimmed;

  try {
    return JSON.parse(candidate);
  } catch {
    const start = candidate.indexOf('{');
    const end = candidate.lastIndexOf('}');
    if (start >= 0 && end > start) {
      return JSON.parse(candidate.slice(start, end + 1));
    }
    throw new Error('AI response did not contain valid JSON');
  }
}

export function validateAndNormalizePlaylist(parsed, excludedSet, targetCount) {
  if (!parsed || typeof parsed !== 'object') {
    throw new Error('Malformed playlist object from AI');
  }
  const rawTracks = Array.isArray(parsed.tracks) ? parsed.tracks : [];
  if (rawTracks.length === 0) {
    throw new Error('AI returned zero tracks');
  }

  const seen = new Set(excludedSet);
  const cleanTracks = [];

  for (const item of rawTracks) {
    if (!item || typeof item !== 'object') continue;
    const title = String(item.title || '').trim();
    const artist = String(item.artist || '').trim();
    if (!title || !artist) continue;

    const key = normalizeKey(title, artist);
    if (seen.has(key)) continue;
    seen.add(key);

    cleanTracks.push({
      title,
      artist,
      reason: String(item.reason || 'Matches your requested mood and sonic profile.').trim(),
      genre: String(item.genre || '').trim(),
      estimatedBpm: Number.isFinite(Number(item.estimatedBpm)) ? Number(item.estimatedBpm) : null,
      estimatedDurationSec: Number.isFinite(Number(item.estimatedDurationSec))
        ? Math.max(60, Math.min(900, Number(item.estimatedDurationSec)))
        : 210
    });

    if (cleanTracks.length >= targetCount + 5) break;
  }

  if (cleanTracks.length === 0) {
    throw new Error('All AI track suggestions were invalid or duplicates');
  }

  const rawPlan = parsed.curationPlan && typeof parsed.curationPlan === 'object' ? parsed.curationPlan : null;
  const curationPlan = rawPlan
    ? {
        interpretedMoods: Array.isArray(rawPlan.interpretedMoods) ? rawPlan.interpretedMoods.map(String) : [],
        interpretedGenres: Array.isArray(rawPlan.interpretedGenres) ? rawPlan.interpretedGenres.map(String) : [],
        languages: Array.isArray(rawPlan.languages) ? rawPlan.languages.map(String) : [],
        tempoRange: String(rawPlan.tempoRange || '').trim(),
        sonicCharacter: String(rawPlan.sonicCharacter || '').trim()
      }
    : null;

  return {
    playlistTitle: String(parsed.playlistTitle || 'Sonance AI Mix').trim().slice(0, 80),
    description: String(parsed.description || 'Curated for your mood, activity, and taste.').trim(),
    vibeSummary: String(parsed.vibeSummary || '').trim(),
    curationPlan,
    tracks: cleanTracks
  };
}

function buildGeneratePrompt(input) {
  const durationMin = Math.max(10, Math.min(180, Number(input.targetDurationMinutes || 30)));
  const targetCount = Math.max(5, Math.min(30, Math.round(durationMin / 3.5)));
  const requestCount = Math.min(34, targetCount + 4);

  const moods = Array.isArray(input.moods) ? input.moods.filter(Boolean) : [];
  const genres = Array.isArray(input.genres) ? input.genres.filter(Boolean) : [];
  const artists = Array.isArray(input.favoriteArtists) ? input.favoriteArtists.filter(Boolean) : [];
  const excluded = Array.isArray(input.excludeTracks) ? input.excludeTracks.slice(0, 40) : [];

  const systemPrompt = [
    'You are an expert music curator, musicologist, and DJ.',
    'First interpret the user\'s natural-language request into a structured musical curation plan (moods, genres, languages, tempo/energy, sonic textures, and cultural/regional blends if requested).',
    'Then recommend ONLY real, officially released, verifiable songs with accurate official song titles and primary artist names.',
    'NEVER invent fictional songs, mashups, or placeholder artists.',
    'If the user asks for a blend of languages (e.g., English and Hindi) or specific album/artist sonic references (e.g., Tame Impala\'s Currents), honor that balance carefully.',
    'Respond strictly with valid JSON matching this schema:',
    '{',
    '  "playlistTitle": "string (short evocative title)",',
    '  "description": "string (1-2 sentences describing the musical arc)",',
    '  "vibeSummary": "string (concise sonic tags)",',
    '  "curationPlan": {',
    '    "interpretedMoods": ["string"],',
    '    "interpretedGenres": ["string"],',
    '    "languages": ["string"],',
    '    "tempoRange": "string (e.g. 75-95 BPM)",',
    '    "sonicCharacter": "string (e.g. Dreamy analog synths, nostalgic reverb guitars)"',
    '  },',
    '  "tracks": [',
    '    {',
    '      "title": "Exact official song title",',
    '      "artist": "Primary artist name",',
    '      "reason": "1 concise sentence explaining why this specific track fits the prompt",',
    '      "genre": "Primary genre",',
    '      "estimatedBpm": 110,',
    '      "estimatedDurationSec": 215',
    '    }',
    '  ]',
    '}'
  ].join('\n');

  const lines = [
    input.naturalPrompt
      ? `PRIMARY USER REQUEST (Natural Language): "${input.naturalPrompt}"`
      : null,
    `Target ${requestCount} real songs (~${durationMin} minutes total unless the user prompt explicitly specifies another duration).`,
    moods.length ? `Additional mood tags: ${moods.join(', ')}` : null,
    input.customMood ? `Mood nuance: ${input.customMood}` : null,
    input.activity ? `Activity context: ${input.activity}` : null,
    genres.length ? `Genre hints: ${genres.join(', ')}` : null,
    artists.length ? `Reference artists: ${artists.join(', ')}` : null,
    input.language && input.language !== 'Any' ? `Language preference: ${input.language}` : null,
    input.decade && input.decade !== 'Any' ? `Era / decade preference: ${input.decade}` : null,
    input.energyLevel != null ? `Energy target (0-100): ${Math.round(Number(input.energyLevel) * 100)}/100` : null,
    input.bpmRange && input.bpmRange !== 'Any' ? `Tempo/BPM preference: ${input.bpmRange}` : null,
    input.explicitAllowed === false ? 'IMPORTANT: Clean / non-explicit tracks ONLY.' : 'Explicit tracks allowed when fitting.',
    excluded.length
      ? `Exclude these already-played/existing tracks: ${excluded.map((t) => `${t.title} - ${t.artist}`).join('; ')}`
      : null
  ].filter(Boolean);

  return { systemPrompt, userPrompt: lines.join('\n'), targetCount };
}

function buildSingleTrackPrompt(input) {
  const existing = Array.isArray(input.existingTracks) ? input.existingTracks : [];
  const excluded = Array.isArray(input.excludeTracks) ? input.excludeTracks : [];
  const avoidList = [...existing, ...excluded]
    .slice(0, 50)
    .map((t) => `${t.title} - ${t.artist}`);

  const systemPrompt = [
    'You are an expert music curator.',
    'Suggest exactly 1 real, verifiable replacement song that fits the playlist context better and is NOT in the avoid list.',
    'Respond strictly with valid JSON:',
    '{ "title": "Song Title", "artist": "Artist Name", "reason": "Why it fits", "genre": "Genre", "estimatedBpm": 110, "estimatedDurationSec": 210 }'
  ].join('\n');

  const userPrompt = [
    `Replacing track: "${input.replacingTrack?.title || ''}" by "${input.replacingTrack?.artist || ''}".`,
    input.naturalPrompt ? `Playlist prompt: ${input.naturalPrompt}` : null,
    Array.isArray(input.moods) && input.moods.length ? `Moods: ${input.moods.join(', ')}` : null,
    input.activity ? `Activity: ${input.activity}` : null,
    Array.isArray(input.genres) && input.genres.length ? `Genres: ${input.genres.join(', ')}` : null,
    input.explicitAllowed === false ? 'Clean / non-explicit ONLY.' : null,
    avoidList.length ? `Avoid these tracks: ${avoidList.join('; ')}` : null
  ]
    .filter(Boolean)
    .join('\n');

  return { systemPrompt, userPrompt };
}

function buildRefinePrompt(input) {
  const currentTracks = Array.isArray(input.currentTracks) ? input.currentTracks : [];
  const base = buildGeneratePrompt(input);
  const refineUserPrompt = [
    base.userPrompt,
    '',
    'CURRENT PLAYLIST TO REFINE:',
    currentTracks.map((t, i) => `${i + 1}. ${t.title} - ${t.artist}`).join('\n'),
    '',
    `USER REFINEMENT INSTRUCTION: "${input.refinementPrompt || 'Refresh the track selection while keeping the core vibe'}"`,
    'Preserve tracks that already fit the updated direction well, and replace/add/reorder tracks selectively to satisfy the refinement instruction without starting unnecessarily from zero.'
  ].join('\n');

  return { systemPrompt: base.systemPrompt, userPrompt: refineUserPrompt, targetCount: base.targetCount };
}

async function callAiProvider(config, systemPrompt, userPrompt, fetchImpl = fetch) {
  if (!config.configured) {
    throw Object.assign(
      new Error(
        'AI model credentials are not configured on the backend. Set GEMINI_API_KEY, OPENAI_API_KEY, or OLLAMA_BASE_URL on the server.'
      ),
      { statusCode: 503, code: 'AI_NOT_CONFIGURED' }
    );
  }

  if (config.provider === 'gemini') {
    const endpoint = `${config.baseUrl}/models/${encodeURIComponent(config.model)}:generateContent?key=${encodeURIComponent(
      config.apiKey
    )}`;
    const response = await fetchImpl(endpoint, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: systemPrompt }] },
        contents: [{ role: 'user', parts: [{ text: userPrompt }] }],
        generationConfig: {
          temperature: 0.7,
          responseMimeType: 'application/json'
        }
      })
    });

    if (!response.ok) {
      const errText = await response.text().catch(() => '');
      throw Object.assign(
        new Error(`Gemini API error (${response.status}): ${errText.slice(0, 240)}`),
        { statusCode: 502, code: 'AI_UPSTREAM_ERROR' }
      );
    }

    const data = await response.json();
    const text = data?.candidates?.[0]?.content?.parts?.map((p) => p.text || '').join('\n') || '';
    return extractJsonFromModelText(text);
  }

  const headers = { 'Content-Type': 'application/json' };
  if (config.apiKey) {
    headers.Authorization = `Bearer ${config.apiKey}`;
  }

  const payload = {
    model: config.model,
    temperature: 0.7,
    messages: [
      { role: 'system', content: systemPrompt },
      { role: 'user', content: userPrompt }
    ]
  };
  if (config.provider !== 'ollama') {
    payload.response_format = { type: 'json_object' };
  }

  const response = await fetchImpl(`${config.baseUrl}/chat/completions`, {
    method: 'POST',
    headers,
    body: JSON.stringify(payload)
  });

  if (!response.ok) {
    const errText = await response.text().catch(() => '');
    throw Object.assign(
      new Error(`AI API error (${response.status}): ${errText.slice(0, 240)}`),
      { statusCode: 502, code: 'AI_UPSTREAM_ERROR' }
    );
  }

  const data = await response.json();
  const text = data?.choices?.[0]?.message?.content || '';
  return extractJsonFromModelText(text);
}

export function extractSpotifyPlaylistId(input) {
  const str = String(input || '').trim();
  const bareCandidate = str.split('?')[0].trim();
  if (/^[a-zA-Z0-9]{22}$/.test(bareCandidate)) return bareCandidate;
  const uriMatch = str.match(/^spotify:playlist:([a-zA-Z0-9]+)$/i);
  if (uriMatch) return uriMatch[1];
  const urlMatch = str.match(/open\.spotify\.com\/(?:intl-[a-z-]+\/)?playlist\/([a-zA-Z0-9]+)/i);
  if (urlMatch) return urlMatch[1];
  return null;
}

async function getSpotifyClientToken(config, fetchImpl = fetch) {
  if (!config.spotifyConfigured) {
    throw Object.assign(
      new Error('Spotify API credentials are not set on the backend. Connect your Spotify account in the app or set SPOTIFY_CLIENT_ID and SPOTIFY_CLIENT_SECRET on the server.'),
      { statusCode: 503, code: 'SPOTIFY_NOT_CONFIGURED' }
    );
  }
  if (cachedSpotifyToken && Date.now() < cachedSpotifyTokenExpiresAt - 30_000) {
    return cachedSpotifyToken;
  }
  const basic = Buffer.from(`${config.spotifyClientId}:${config.spotifyClientSecret}`).toString('base64');
  const resp = await fetchImpl('https://accounts.spotify.com/api/token', {
    method: 'POST',
    headers: {
      Authorization: `Basic ${basic}`,
      'Content-Type': 'application/x-www-form-urlencoded'
    },
    body: 'grant_type=client_credentials'
  });
  if (!resp.ok) {
    const text = await resp.text().catch(() => '');
    throw Object.assign(
      new Error(`Spotify token request failed (${resp.status}): ${text.slice(0, 160)}`),
      { statusCode: 502, code: 'SPOTIFY_AUTH_FAILED' }
    );
  }
  const data = await resp.json();
  cachedSpotifyToken = data.access_token;
  cachedSpotifyTokenExpiresAt = Date.now() + Number(data.expires_in || 3600) * 1000;
  return cachedSpotifyToken;
}

async function fetchSpotifyPlaylist(playlistId, config, fetchImpl = fetch) {
  const token = await getSpotifyClientToken(config, fetchImpl);
  const metaResp = await fetchImpl(`https://api.spotify.com/v1/playlists/${playlistId}?fields=id,name,description,owner(display_name),images,tracks(total,items(track(id,name,duration_ms,explicit,is_local,album(name,images),artists(name),external_ids(isrc))),next)`, {
    headers: { Authorization: `Bearer ${token}` }
  });
  if (!metaResp.ok) {
    const status = metaResp.status === 404 ? 404 : metaResp.status === 401 || metaResp.status === 403 ? 403 : 502;
    throw Object.assign(
      new Error(
        status === 404
          ? 'Spotify playlist was not found or is private.'
          : status === 403
            ? 'Spotify playlist is private or inaccessible without user authorization.'
            : `Spotify API error (${metaResp.status})`
      ),
      { statusCode: status, code: 'SPOTIFY_PLAYLIST_ERROR' }
    );
  }

  const meta = await metaResp.json();
  const collected = [];
  let page = meta.tracks;
  while (page) {
    const items = Array.isArray(page.items) ? page.items : [];
    for (const entry of items) {
      const t = entry?.track;
      if (!t || !t.name) continue;
      collected.push({
        sourceId: t.id || `${collected.length}`,
        title: String(t.name).trim(),
        artist: Array.isArray(t.artists) && t.artists.length ? t.artists.map((a) => a.name).join(', ') : 'Unknown Artist',
        album: t.album?.name || '',
        durationMs: Number(t.duration_ms || 0),
        artworkUrl: t.album?.images?.[0]?.url || '',
        explicit: Boolean(t.explicit),
        isrc: t.external_ids?.isrc || ''
      });
    }
    if (page.next && collected.length < 1000) {
      const nextResp = await fetchImpl(page.next, { headers: { Authorization: `Bearer ${token}` } });
      if (!nextResp.ok) break;
      page = await nextResp.json();
    } else {
      page = null;
    }
  }

  return {
    id: meta.id,
    name: meta.name || 'Imported Spotify Playlist',
    description: meta.description || '',
    owner: meta.owner?.display_name || '',
    coverUrl: meta.images?.[0]?.url || '',
    totalTracks: Number(meta.tracks?.total || collected.length),
    tracks: collected
  };
}

export function createBackendServer({ env = process.env, fetchImpl = fetch } = {}) {
  return http.createServer(async (req, res) => {
    if (req.method === 'OPTIONS') {
      res.writeHead(204, {
        'Access-Control-Allow-Origin': '*',
        'Access-Control-Allow-Headers': 'Content-Type, Authorization',
        'Access-Control-Allow-Methods': 'GET, POST, OPTIONS'
      });
      res.end();
      return;
    }

    const config = resolveAiConfig(env);
    const reqUrl = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);

    if (config.backendToken && reqUrl.pathname.startsWith('/api/') && reqUrl.pathname !== '/api/health') {
      const auth = req.headers.authorization || '';
      if (auth !== `Bearer ${config.backendToken}`) {
        sendJson(res, 401, { error: 'UNAUTHORIZED', message: 'Invalid or missing backend authorization token.' });
        return;
      }
    }

    if (req.method === 'GET' && reqUrl.pathname === '/api/health') {
      sendJson(res, 200, {
        status: 'ok',
        service: 'sonance-ai-backend',
        aiConfigured: config.configured,
        provider: config.provider,
        model: config.model,
        spotifyConfigured: config.spotifyConfigured
      });
      return;
    }

    if (req.method === 'GET' && reqUrl.pathname === '/api/import/spotify') {
      try {
        const rawUrl = reqUrl.searchParams.get('url') || '';
        const playlistId = extractSpotifyPlaylistId(rawUrl);
        if (!playlistId) {
          sendJson(res, 400, { error: 'INVALID_SPOTIFY_URL', message: 'Invalid Spotify playlist URL.' });
          return;
        }
        const playlist = await fetchSpotifyPlaylist(playlistId, config, fetchImpl);
        sendJson(res, 200, playlist);
      } catch (err) {
        sendJson(res, err.statusCode || 500, {
          error: err.code || 'SPOTIFY_IMPORT_FAILED',
          message: err.message || 'Could not fetch Spotify playlist.'
        });
      }
      return;
    }

    if (req.method === 'POST' && reqUrl.pathname === '/api/playlists/generate') {
      try {
        const body = await readJsonBody(req);
        const excludedSet = new Set(
          (Array.isArray(body.excludeTracks) ? body.excludeTracks : []).map((t) =>
            normalizeKey(t?.title, t?.artist)
          )
        );
        const { systemPrompt, userPrompt, targetCount } = buildGeneratePrompt(body);
        const rawAi = await callAiProvider(config, systemPrompt, userPrompt, fetchImpl);
        const playlist = validateAndNormalizePlaylist(rawAi, excludedSet, targetCount);
        sendJson(res, 200, {
          ...playlist,
          provider: config.provider,
          model: config.model
        });
      } catch (err) {
        const status = err.statusCode || 500;
        sendJson(res, status, {
          error: err.code || 'GENERATION_FAILED',
          message: err.message || 'Failed to generate AI playlist.'
        });
      }
      return;
    }

    if (req.method === 'POST' && reqUrl.pathname === '/api/playlists/refine') {
      try {
        const body = await readJsonBody(req);
        const excludedSet = new Set(
          (Array.isArray(body.excludeTracks) ? body.excludeTracks : []).map((t) =>
            normalizeKey(t?.title, t?.artist)
          )
        );
        const { systemPrompt, userPrompt, targetCount } = buildRefinePrompt(body);
        const rawAi = await callAiProvider(config, systemPrompt, userPrompt, fetchImpl);
        const playlist = validateAndNormalizePlaylist(rawAi, excludedSet, targetCount);
        sendJson(res, 200, {
          ...playlist,
          provider: config.provider,
          model: config.model
        });
      } catch (err) {
        const status = err.statusCode || 500;
        sendJson(res, status, {
          error: err.code || 'REFINEMENT_FAILED',
          message: err.message || 'Failed to refine AI playlist.'
        });
      }
      return;
    }

    if (req.method === 'POST' && reqUrl.pathname === '/api/playlists/regenerate-track') {
      try {
        const body = await readJsonBody(req);
        const avoid = new Set([
          ...(Array.isArray(body.existingTracks) ? body.existingTracks : []).map((t) =>
            normalizeKey(t?.title, t?.artist)
          ),
          ...(Array.isArray(body.excludeTracks) ? body.excludeTracks : []).map((t) =>
            normalizeKey(t?.title, t?.artist)
          )
        ]);
        const { systemPrompt, userPrompt } = buildSingleTrackPrompt(body);
        const rawAi = await callAiProvider(config, systemPrompt, userPrompt, fetchImpl);
        const title = String(rawAi?.title || '').trim();
        const artist = String(rawAi?.artist || '').trim();
        if (!title || !artist) {
          throw Object.assign(new Error('AI returned an invalid replacement track'), {
            statusCode: 502,
            code: 'INVALID_AI_OUTPUT'
          });
        }
        if (avoid.has(normalizeKey(title, artist))) {
          throw Object.assign(new Error('AI suggested a duplicate track'), {
            statusCode: 502,
            code: 'DUPLICATE_AI_OUTPUT'
          });
        }
        sendJson(res, 200, {
          track: {
            title,
            artist,
            reason: String(rawAi?.reason || 'Fresh track matching your playlist vibe.').trim(),
            genre: String(rawAi?.genre || '').trim(),
            estimatedBpm: Number.isFinite(Number(rawAi?.estimatedBpm)) ? Number(rawAi.estimatedBpm) : null,
            estimatedDurationSec: Number.isFinite(Number(rawAi?.estimatedDurationSec))
              ? Number(rawAi.estimatedDurationSec)
              : 210
          },
          provider: config.provider,
          model: config.model
        });
      } catch (err) {
        const status = err.statusCode || 500;
        sendJson(res, status, {
          error: err.code || 'REGENERATE_TRACK_FAILED',
          message: err.message || 'Failed to regenerate track.'
        });
      }
      return;
    }

    sendJson(res, 404, { error: 'NOT_FOUND', message: 'Endpoint not found' });
  });
}

const isEntryPoint = (() => {
  try {
    return process.argv[1] && import.meta.url === pathToFileURL(fs.realpathSync(process.argv[1])).href;
  } catch {
    return false;
  }
})();

if (isEntryPoint) {
  const server = createBackendServer();
  server.listen(DEFAULT_PORT, '0.0.0.0', () => {
    const cfg = resolveAiConfig();
    console.log(
      `[Sonance AI Backend] Listening on http://0.0.0.0:${DEFAULT_PORT} (provider=${cfg.provider}, configured=${cfg.configured}, spotifyConfigured=${cfg.spotifyConfigured})`
    );
  });
}
