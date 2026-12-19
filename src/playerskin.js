// Runs in Node (server.js) and, in the mobile app, in the page through Capacitor's native fetch.
// Mojang's API sends no CORS headers, so a plain browser page cannot call it directly.
export const SKIN_ERRORS = {
  missing: (name) => `No skin found for the player "${name}". Check the spelling.`,
  offline: 'Could not reach the skin servers. Check your internet connection and try again.',
};

/** @returns {Promise<Uint8Array|null>} PNG bytes, or null when the player or their skin does not exist */
export async function playerSkin(name, fetch) {
  const get = (url) => fetch(url, { signal: AbortSignal.timeout(8000) });
  const profile = await get(`https://api.mojang.com/users/profiles/minecraft/${name}`);
  if (profile.status === 404 || profile.status === 204) return null;
  if (!profile.ok) throw new Error(`profile lookup failed: ${profile.status}`);
  const { id } = await profile.json();
  if (!/^[0-9a-f]{32}$/.test(id)) throw new Error('unexpected profile id');
  const session = await get(`https://sessionserver.mojang.com/session/minecraft/profile/${id}`);
  if (!session.ok) throw new Error(`session lookup failed: ${session.status}`);
  const prop = (await session.json()).properties?.find((p) => p.name === 'textures');
  const skin = prop && JSON.parse(atob(prop.value)).textures?.SKIN?.url;
  if (!skin) return null;
  const url = new URL(skin);
  if (url.hostname !== 'textures.minecraft.net') throw new Error('unexpected texture host');
  url.protocol = 'https:';
  const png = await get(url.href);
  if (!png.ok) throw new Error(`texture download failed: ${png.status}`);
  const body = new Uint8Array(await png.arrayBuffer());
  if (body.length > 1 << 20) throw new Error('texture too large');
  return body;
}
