// Serveur relais Cosmyx : stocke le cosmetique de chaque joueur (par UUID) et le redistribue
// aux autres joueurs qui ont le mod. Aucune dependance : Node 18+ suffit.
//
//   node server.js                  -> ecoute sur le port 8787
//   PORT=9000 node server.js
//   DEV_AUTH=1 node server.js       -> SANS verification Mojang (tests en local uniquement !)
//
// En production, mets-le derriere HTTPS (Caddy, nginx, Cloudflare Tunnel...).

const http = require('http');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const PORT = parseInt(process.env.PORT || '8787', 10);
const HOST = process.env.HOST || '0.0.0.0';
const DATA_DIR = process.env.DATA_DIR || path.join(__dirname, 'data');
const DEV_AUTH = process.env.DEV_AUTH === '1';

const MAX_ITEMS = 5;                 // cosmetiques par emplacement
const MAX_BODY = 6 * 1024 * 1024;           // taille max d'une requete
const MAX_MODEL = 256 * 1024;        // taille max du JSON du modele
const MAX_PNG = 512 * 1024;          // taille max de la texture
const MAX_TEX_SIZE = 512;            // largeur/hauteur max de la texture
const MAX_CUBES = 128;
const TOKEN_TTL = 6 * 3600;          // secondes
const CHALLENGE_TTL = 60 * 1000;     // ms

fs.mkdirSync(DATA_DIR, { recursive: true });

const challenges = new Map();   // serverId -> { name, expires }
const sessions = new Map();     // token -> { uuid, expires }
const hits = new Map();         // ip -> { count, reset }

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const NAME_RE = /^[A-Za-z0-9_]{1,16}$/;

function dashed(id) {
  id = String(id).toLowerCase().replace(/-/g, '');
  if (!/^[0-9a-f]{32}$/.test(id)) return null;
  return `${id.slice(0, 8)}-${id.slice(8, 12)}-${id.slice(12, 16)}-${id.slice(16, 20)}-${id.slice(20)}`;
}

function send(res, status, obj, extra = {}) {
  const body = obj === undefined ? '' : JSON.stringify(obj);
  res.writeHead(status, { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(body), ...extra });
  res.end(body);
}

function rateLimited(req) {
  const ip = req.socket.remoteAddress || '?';
  const now = Date.now();
  let h = hits.get(ip);
  if (!h || now > h.reset) { h = { count: 0, reset: now + 60_000 }; hits.set(ip, h); }
  h.count++;
  return h.count > 1200; // 1200 requetes / minute / IP (beaucoup de joueurs peuvent partager une IP)
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on('data', (c) => {
      size += c.length;
      if (size > MAX_BODY) { reject(Object.assign(new Error('Requete trop grande'), { status: 413 })); req.destroy(); return; }
      chunks.push(c);
    });
    req.on('end', () => {
      try { resolve(chunks.length ? JSON.parse(Buffer.concat(chunks).toString('utf8')) : {}); }
      catch { reject(Object.assign(new Error('JSON invalide'), { status: 400 })); }
    });
    req.on('error', reject);
  });
}

function authedUuid(req) {
  const m = /^Bearer ([0-9a-f]{64})$/.exec(req.headers['authorization'] || '');
  if (!m) return null;
  const s = sessions.get(m[1]);
  if (!s || Date.now() > s.expires) { sessions.delete(m[1]); return null; }
  return s.uuid;
}

// ---- validation d'un cosmetique -------------------------------------------------------------

function validateCosmetic(body) {
  if (!body || typeof body !== 'object') throw bad('Corps invalide');
  const model = body.model;
  if (!model || typeof model !== 'object' || Array.isArray(model)) throw bad('model manquant');
  const modelStr = JSON.stringify(model);
  if (modelStr.length > MAX_MODEL) throw bad('Modele trop gros (max 256 Ko)');
  if (!Array.isArray(model.elements) || model.elements.length === 0) throw bad('Aucun element dans le modele');
  if (model.elements.length > MAX_CUBES) throw bad(`Trop d'elements (max ${MAX_CUBES})`);

  if (typeof body.texture !== 'string') throw bad('texture manquante');
  const png = Buffer.from(body.texture, 'base64');
  if (png.length < 33 || png.length > MAX_PNG) throw bad('Texture invalide ou trop lourde (max 512 Ko)');
  if (png.readUInt32BE(0) !== 0x89504e47 || png.toString('ascii', 12, 16) !== 'IHDR') throw bad('La texture doit etre un PNG');
  const w = png.readUInt32BE(16), h = png.readUInt32BE(20);
  if (w < 1 || h < 1 || w > MAX_TEX_SIZE || h > MAX_TEX_SIZE) throw bad(`Texture trop grande (max ${MAX_TEX_SIZE}x${MAX_TEX_SIZE})`);

  // On ne stocke pas les champs inutiles/gros de Blockbench (textures embarquees, animations, ...).
  const clean = {
    resolution: model.resolution,
    elements: model.elements,
    outliner: model.outliner,
  };
  return { model: clean, texture: png.toString('base64') };
}

function validateList(body) {
  if (!body || !Array.isArray(body.items) || body.items.length === 0) throw bad('items manquant');
  if (body.items.length > MAX_ITEMS) throw bad(`Trop de cosmetiques (max ${MAX_ITEMS})`);
  return body.items.map(validateCosmetic);
}

function bad(msg) { return Object.assign(new Error(msg), { status: 400 }); }

// La tete garde l'ancien nom de fichier : les cosmetiques deja publies restent valables.
function fileFor(uuid, slot) { return path.join(DATA_DIR, uuid + (slot === 'head' ? '' : '.' + slot) + '.json'); }

// ---- routes ---------------------------------------------------------------------------------

async function handle(req, res) {
  const url = new URL(req.url, 'http://x');
  const p = url.pathname;

  if (req.method === 'GET' && p === '/') return send(res, 200, { ok: true, name: 'cosmyx-relay' });

  // 1) challenge
  if (req.method === 'POST' && p === '/auth/start') {
    const b = await readBody(req);
    if (!NAME_RE.test(b.name || '')) throw bad('Pseudo invalide');
    const serverId = crypto.randomBytes(16).toString('hex');
    challenges.set(serverId, { name: b.name, expires: Date.now() + CHALLENGE_TTL });
    return send(res, 200, { serverId });
  }

  // 2) verification aupres de Mojang (hasJoined), puis token de session du relais
  if (req.method === 'POST' && p === '/auth/finish') {
    const b = await readBody(req);
    const c = challenges.get(b.serverId);
    challenges.delete(b.serverId);
    if (!c || Date.now() > c.expires || c.name !== b.name) throw Object.assign(new Error('Challenge invalide ou expire'), { status: 401 });

    let uuid;
    if (DEV_AUTH) {
      // Mode test : UUID "offline" derive du pseudo. NE PAS utiliser en production.
      const h = crypto.createHash('md5').update('OfflinePlayer:' + c.name).digest();
      h[6] = (h[6] & 0x0f) | 0x30; h[8] = (h[8] & 0x3f) | 0x80;
      uuid = dashed(h.toString('hex'));
    } else {
      const r = await fetch(`https://sessionserver.mojang.com/session/minecraft/hasJoined?username=${encodeURIComponent(c.name)}&serverId=${c.serverId}`,
        { signal: AbortSignal.timeout(8000) });
      if (r.status !== 200) throw Object.assign(new Error('Mojang n\'a pas confirme ton compte'), { status: 401 });
      const j = await r.json();
      uuid = dashed(j.id);
      if (!uuid) throw Object.assign(new Error('Reponse Mojang invalide'), { status: 502 });
    }
    const token = crypto.randomBytes(32).toString('hex');
    sessions.set(token, { uuid, expires: Date.now() + TOKEN_TTL * 1000 });
    return send(res, 200, { token, uuid, expiresIn: TOKEN_TTL });
  }

  // 3) lire le cosmetique d'un joueur (public)
  let m = /^\/cosmetic\/([0-9a-f-]{32,36})\/(head|torso|left_arm|right_arm|left_leg|right_leg)$/.exec(p);
  if (req.method === 'GET' && m) {
    const uuid = dashed(m[1]);
    if (!uuid) throw bad('UUID invalide');
    let stored;
    try { stored = JSON.parse(fs.readFileSync(fileFor(uuid, m[2]), 'utf8')); }
    catch { return send(res, 404, { error: 'Pas de cosmetique' }); }
    if (url.searchParams.get('rev') === stored.rev) return send(res, 304);
    // Ancien format (un seul cosmetique) : on le presente comme une liste.
    const items = stored.items || [{ model: stored.model, texture: stored.texture }];
    return send(res, 200, { rev: stored.rev, items }, { 'Cache-Control': 'no-cache' });
  }

  // 4) publier / supprimer SON cosmetique (authentifie)
  const own = /^\/cosmetic\/(head|torso|left_arm|right_arm|left_leg|right_leg)$/.exec(p);
  if (own && (req.method === 'PUT' || req.method === 'DELETE')) {
    const slot = own[1];
    const uuid = authedUuid(req);
    if (!uuid) throw Object.assign(new Error('Non authentifie'), { status: 401 });
    if (req.method === 'DELETE') {
      try { fs.unlinkSync(fileFor(uuid, slot)); } catch { /* deja absent */ }
      return send(res, 200, { ok: true });
    }
    const body = await readBody(req);
    const items = validateList(body);
    const rev = crypto.createHash('sha1').update(JSON.stringify(items)).digest('hex');
    const tmp = fileFor(uuid, slot) + '.tmp';
    fs.writeFileSync(tmp, JSON.stringify({ rev, items }));
    fs.renameSync(tmp, fileFor(uuid, slot));
    return send(res, 200, { ok: true, rev });
  }

  return send(res, 404, { error: 'Route inconnue' });
}

const server = http.createServer((req, res) => {
  if (rateLimited(req)) return send(res, 429, { error: 'Trop de requetes' });
  handle(req, res).catch((e) => {
    if (!res.headersSent) send(res, e.status || 500, { error: e.status ? e.message : 'Erreur interne' });
    if (!e.status) console.error(e);
  });
});

setInterval(() => {
  const now = Date.now();
  for (const [k, v] of challenges) if (now > v.expires) challenges.delete(k);
  for (const [k, v] of sessions) if (now > v.expires) sessions.delete(k);
  for (const [k, v] of hits) if (now > v.reset) hits.delete(k);
}, 60_000).unref();

server.listen(PORT, HOST, () => {
  console.log(`Cosmyx relay sur http://${HOST}:${PORT}  (donnees: ${DATA_DIR})${DEV_AUTH ? '  [DEV_AUTH: AUCUNE verification Mojang]' : ''}`);
});
