const http = require("node:http");
const crypto = require("node:crypto");

const DIFFICULTY_ORDER = ["NORMAL", "HARD", "VERY_HARD", "HELL", "NIGHTMARE"];
const TEAMS = ["BLUE", "RED", "GREEN", "GOLD"];
const MISSILE_COOLDOWN_MS = 4000;
const DIVINE_DURATION_MS = 3000;
const EVIL_DURATION_MS = 3000;
const MBG_BOSS_DURATION_MS = 4000;
const ARENA_WIDTH = 3600;
const ARENA_HEIGHT = 2400;

function difficultyRank(tier) {
  const idx = DIFFICULTY_ORDER.indexOf(tier);
  return idx >= 0 ? idx : 0;
}

function normalizeRoomDifficulty(players) {
  const humans = players.filter((p) => !p.isBot && p.connected);
  if (humans.length === 0) return "NORMAL";
  let minRank = DIFFICULTY_ORDER.length - 1;
  for (const h of humans) {
    const r = difficultyRank(h.personalDifficulty || "NORMAL");
    if (r < minRank) minRank = r;
  }
  return DIFFICULTY_ORDER[minRank];
}

class AuthoritativeRoom {
  constructor({
    roomId = "room_default",
    arena = "MOUNTAIN_WARFARE",
    mode = "TEAM_DEATHMATCH",
    minBots = 2,
    maxBots = 12,
    botsPerPlayer = 4,
    dynamicBotReduction = true,
    autoBalance = true,
    friendlyFire = false,
  } = {}) {
    this.roomId = roomId;
    this.arena = arena;
    this.mode = mode;
    this.minBots = minBots;
    this.maxBots = maxBots;
    this.botsPerPlayer = botsPerPlayer;
    this.dynamicBotReduction = dynamicBotReduction;
    this.autoBalance = autoBalance;
    this.friendlyFire = friendlyFire;
    this.status = "ACTIVE";
    this.units = new Map();
    this.drops = new Map();
    this.projectiles = [];
    this.effectiveDifficulty = "NORMAL";
    this.mbgBossEvent = null; // { bossId, startedAtMs, expiresAtMs }
    this.evilBossEvent = null; // { bossId, startedAtMs, expiresAtMs }
    this.divineEvents = new Map(); // unitId -> { startedAtMs, expiresAtMs }
    this.botCounter = 0;
    this.dropCounter = 0;
    this.projCounter = 0;
    this.reconcileBots(Date.now());
  }

  assignTeam(requestedTeam) {
    if (this.mode === "FREE_FOR_ALL" || this.mode === "CONTINUOUS_PLAY") {
      return "NONE";
    }
    if (requestedTeam && TEAMS.includes(requestedTeam) && !this.autoBalance) {
      return requestedTeam;
    }
    const counts = { BLUE: 0, RED: 0, GREEN: 0, GOLD: 0 };
    for (const u of this.units.values()) {
      if (counts[u.team] !== undefined) counts[u.team] += 1;
    }
    if (requestedTeam && TEAMS.includes(requestedTeam)) {
      const minCount = Math.min(...Object.values(counts));
      if (counts[requestedTeam] <= minCount + 1) return requestedTeam;
    }
    let best = TEAMS[0];
    for (const t of TEAMS) {
      if (counts[t] < counts[best]) best = t;
    }
    return best;
  }

  findSafeSpawn() {
    let best = { x: ARENA_WIDTH / 2, y: ARENA_HEIGHT / 2 };
    let bestMinDist = -1;
    for (let i = 0; i < 20; i++) {
      const cx = 240 + ((i * 577) % (ARENA_WIDTH - 480));
      const cy = 240 + ((i * 431) % (ARENA_HEIGHT - 480));
      let minDist = 999999;
      for (const u of this.units.values()) {
        if (u.hp <= 0) continue;
        const d = Math.hypot(u.x - cx, u.y - cy);
        if (d < minDist) minDist = d;
      }
      if (minDist > bestMinDist) {
        bestMinDist = minDist;
        best = { x: cx, y: cy };
      }
    }
    return best;
  }

  joinPlayer({ playerId, callsign, aircraft = "STARSHIP_ENTERPRISE", personalDifficulty = "NORMAL", requestedTeam = "BLUE" }, nowMs = Date.now()) {
    const existing = this.units.get(playerId);
    if (existing) {
      existing.connected = true;
      existing.personalDifficulty = personalDifficulty;
      this.recalculateDifficulty();
      return { unit: existing, lateJoined: true, reconnected: true };
    }

    const team = this.assignTeam(requestedTeam);
    const spawn = this.findSafeSpawn();
    const unit = {
      id: playerId,
      callsign,
      isBot: false,
      connected: true,
      aircraft,
      team,
      personalDifficulty,
      x: spawn.x,
      y: spawn.y,
      vx: 0,
      vy: 0,
      angleDeg: 0,
      hp: 100,
      maxHp: 100,
      armor: 60,
      maxArmor: 60,
      kills: 0,
      deaths: 0,
      score: 0,
      lastDamageAtMs: 0,
      lastMissileFiredAtMs: -MISSILE_COOLDOWN_MS,
      powerLevel: 0,
      speedLevel: 0,
      armorLevel: 0,
      isDivine: false,
      isEvilBoss: false,
      isMbgBoss: false,
    };
    this.units.set(playerId, unit);
    this.recalculateDifficulty();
    const removedBots = this.reconcileBots(nowMs);
    return { unit, lateJoined: true, reconnected: false, removedBots };
  }

  leavePlayer(playerId, nowMs = Date.now()) {
    const u = this.units.get(playerId);
    if (!u) return;
    u.connected = false;
    this.units.delete(playerId);
    this.divineEvents.delete(playerId);
    if (this.evilBossEvent && this.evilBossEvent.bossId === playerId) {
      this.evilBossEvent = null;
    }
    this.recalculateDifficulty();
    this.reconcileBots(nowMs);
  }

  recalculateDifficulty() {
    this.effectiveDifficulty = normalizeRoomDifficulty(Array.from(this.units.values()));
    return this.effectiveDifficulty;
  }

  reconcileBots(nowMs = Date.now()) {
    const humans = Array.from(this.units.values()).filter((u) => !u.isBot);
    const bots = Array.from(this.units.values()).filter((u) => u.isBot);
    let desiredBots;
    if (humans.length === 0) {
      desiredBots = this.minBots;
    } else if (this.dynamicBotReduction) {
      const baseBots = Math.max(this.minBots, this.botsPerPlayer > 0 ? this.botsPerPlayer : this.maxBots);
      desiredBots = Math.max(this.minBots, Math.min(this.maxBots, baseBots - Math.max(0, humans.length - 1)));
    } else {
      const base = this.botsPerPlayer > 0 ? humans.length * this.botsPerPlayer : this.maxBots;
      desiredBots = Math.max(this.minBots, Math.min(this.maxBots, base));
    }

    const removed = [];
    while (bots.length > desiredBots) {
      // Never remove active MBG Boss!
      const candidates = bots.filter((b) => !b.isMbgBoss && (!this.mbgBossEvent || this.mbgBossEvent.bossId !== b.id));
      if (candidates.length === 0) break;
      const victimIdx = Math.floor(Math.random() * candidates.length);
      const victim = candidates[victimIdx];
      this.units.delete(victim.id);
      const idxInBots = bots.indexOf(victim);
      if (idxInBots >= 0) bots.splice(idxInBots, 1);
      removed.push(victim.id);
    }

    while (bots.length < desiredBots) {
      this.botCounter += 1;
      const botId = `bot_${this.botCounter}`;
      const spawn = this.findSafeSpawn();
      const team = this.assignTeam(null);
      const bot = {
        id: botId,
        callsign: `BOT-${this.botCounter}`,
        isBot: true,
        connected: true,
        aircraft: ["VALKYRIE", "RAPTOR", "BORG_CUBE", "BLACK_BOAT"][this.botCounter % 4],
        team,
        x: spawn.x,
        y: spawn.y,
        vx: 0,
        vy: 0,
        angleDeg: 0,
        hp: 100,
        maxHp: 100,
        armor: 50,
        maxArmor: 50,
        kills: 0,
        deaths: 0,
        score: 0,
        lastDamageAtMs: nowMs,
        lastMissileFiredAtMs: -MISSILE_COOLDOWN_MS,
        isDivine: false,
        isEvilBoss: false,
        isMbgBoss: false,
      };
      this.units.set(botId, bot);
      bots.push(bot);
    }
    return removed;
  }

  fireMissile(unitId, nowMs = Date.now()) {
    const u = this.units.get(unitId);
    if (!u || u.hp <= 0) return { ok: false, reason: "UNIT_UNAVAILABLE" };
    if (nowMs - u.lastMissileFiredAtMs < MISSILE_COOLDOWN_MS) {
      return {
        ok: false,
        reason: "MISSILE_COOLDOWN_ACTIVE",
        remainingMs: MISSILE_COOLDOWN_MS - (nowMs - u.lastMissileFiredAtMs),
      };
    }
    u.lastMissileFiredAtMs = nowMs;
    this.projCounter += 1;
    const rad = (u.angleDeg * Math.PI) / 180;
    const proj = {
      id: `msl_${this.projCounter}`,
      ownerId: u.id,
      ownerTeam: u.team,
      isMissile: true,
      damage: 42 + (u.powerLevel || 0) * 6,
      x: u.x + Math.cos(rad) * 32,
      y: u.y + Math.sin(rad) * 32,
      vx: Math.cos(rad) * 620,
      vy: Math.sin(rad) * 620,
      createdAtMs: nowMs,
    };
    this.projectiles.push(proj);
    return { ok: true, projectile: proj };
  }

  spawnDrop(type, x, y) {
    this.dropCounter += 1;
    const id = `drop_${this.dropCounter}`;
    const drop = { id, type, x, y };
    this.drops.set(id, drop);
    return drop;
  }

  attemptPickup(unitId, dropId, nowMs = Date.now()) {
    const u = this.units.get(unitId);
    const drop = this.drops.get(dropId);
    if (!u || !drop) return { ok: false, reason: "NOT_FOUND" };

    if (drop.type === "DIVINE_DROP") {
      if (u.isBot) return { ok: false, reason: "BOT_FORBIDDEN_DIVINE" };
      this.drops.delete(dropId);
      u.isDivine = true;
      this.divineEvents.set(u.id, { startedAtMs: nowMs, expiresAtMs: nowMs + DIVINE_DURATION_MS });
      return { ok: true, event: "DIVINE", expiresAtMs: nowMs + DIVINE_DURATION_MS };
    }

    if (drop.type === "EVIL_DROP") {
      if (u.isBot) return { ok: false, reason: "BOT_FORBIDDEN_EVIL" };
      this.drops.delete(dropId);
      u.isEvilBoss = true;
      u.maxHp = 260;
      u.hp = 260;
      u.maxArmor = 160;
      u.armor = 160;
      this.evilBossEvent = { bossId: u.id, startedAtMs: nowMs, expiresAtMs: nowMs + EVIL_DURATION_MS };
      return { ok: true, event: "EVIL_BOSS", expiresAtMs: nowMs + EVIL_DURATION_MS };
    }

    if (drop.type === "MBG_TRAY_MAGNET") {
      if (!u.isBot) return { ok: false, reason: "HUMAN_FORBIDDEN_MBG_TRAY" };
      this.drops.delete(dropId);
      u.isMbgBoss = true;
      u.maxHp = 320;
      u.hp = 320;
      u.maxArmor = 200;
      u.armor = 200;
      this.mbgBossEvent = { bossId: u.id, startedAtMs: nowMs, expiresAtMs: nowMs + MBG_BOSS_DURATION_MS };
      return { ok: true, event: "MBG_BOSS", expiresAtMs: nowMs + MBG_BOSS_DURATION_MS };
    }

    this.drops.delete(dropId);
    return { ok: true, event: drop.type };
  }

  canDamage(attacker, target) {
    if (!attacker || !target || attacker.id === target.id) return false;
    // MBG Bot Boss NEVER damages human players, and humans are outside MBG Bot Boss conflict
    if (attacker.isMbgBoss && !target.isBot) return false;
    // When Evil Boss is active, everyone attacks Evil Boss
    if (this.evilBossEvent && (target.id === this.evilBossEvent.bossId || attacker.id === this.evilBossEvent.bossId)) {
      return true;
    }
    // When MBG Boss is active, all bots fight MBG Boss regardless of team
    if (this.mbgBossEvent && attacker.isBot && target.isBot && (attacker.id === this.mbgBossEvent.bossId || target.id === this.mbgBossEvent.bossId)) {
      return true;
    }
    if (!this.friendlyFire && attacker.team !== "NONE" && attacker.team === target.team) {
      return false;
    }
    return true;
  }

  step(dtSec, nowMs = Date.now()) {
    // Expire Divine events at exact 3000ms
    for (const [uid, ev] of this.divineEvents.entries()) {
      if (nowMs >= ev.expiresAtMs) {
        const u = this.units.get(uid);
        if (u) u.isDivine = false;
        this.divineEvents.delete(uid);
      }
    }
    // Expire Evil Boss at exact 3000ms
    if (this.evilBossEvent && nowMs >= this.evilBossEvent.expiresAtMs) {
      const b = this.units.get(this.evilBossEvent.bossId);
      if (b) {
        b.isEvilBoss = false;
        b.maxHp = 100;
        b.hp = Math.min(b.hp, 100);
        b.maxArmor = 60 + (b.armorLevel || 0) * 15;
        b.armor = Math.min(b.armor, b.maxArmor);
      }
      this.evilBossEvent = null;
    }
    // Expire MBG Boss at exact 4000ms
    if (this.mbgBossEvent && nowMs >= this.mbgBossEvent.expiresAtMs) {
      const b = this.units.get(this.mbgBossEvent.bossId);
      if (b) {
        b.isMbgBoss = false;
        b.maxHp = 100;
        b.hp = Math.min(b.hp, 100);
        b.maxArmor = 50;
        b.armor = Math.min(b.armor, 50);
      }
      this.mbgBossEvent = null;
    }

    // MBG Tray Magnetic Chasing: chases nearest BOT only, never humans
    for (const drop of this.drops.values()) {
      if (drop.type !== "MBG_TRAY_MAGNET") continue;
      let nearestBot = null;
      let nearestDist = 950;
      for (const u of this.units.values()) {
        if (!u.isBot || u.hp <= 0) continue;
        const d = Math.hypot(u.x - drop.x, u.y - drop.y);
        if (d < nearestDist) {
          nearestDist = d;
          nearestBot = u;
        }
      }
      if (nearestBot) {
        const dx = nearestBot.x - drop.x;
        const dy = nearestBot.y - drop.y;
        const dist = Math.max(1, Math.hypot(dx, dy));
        const speed = 260;
        drop.x += (dx / dist) * speed * dtSec;
        drop.y += (dy / dist) * speed * dtSec;
        if (dist <= 38) {
          this.attemptPickup(nearestBot.id, drop.id, nowMs);
        }
      }
    }

    // Health & Armor Regeneration
    for (const u of this.units.values()) {
      if (u.hp <= 0) continue;
      const sinceDamage = nowMs - (u.lastDamageAtMs || 0);
      if (sinceDamage >= 3200 && u.hp < u.maxHp) {
        u.hp = Math.min(u.maxHp, u.hp + 8 * dtSec);
      }
      if (sinceDamage >= 2200 && u.armor < u.maxArmor) {
        u.armor = Math.min(u.maxArmor, u.armor + (10 + (u.armorLevel || 0) * 2) * dtSec);
      }
    }

    // Projectile movement & collision
    for (let i = this.projectiles.length - 1; i >= 0; i--) {
      const p = this.projectiles[i];
      p.x += p.vx * dtSec;
      p.y += p.vy * dtSec;
      if (p.x < 0 || p.x > ARENA_WIDTH || p.y < 0 || p.y > ARENA_HEIGHT || nowMs - p.createdAtMs > 5000) {
        this.projectiles.splice(i, 1);
        continue;
      }
      const attacker = this.units.get(p.ownerId);
      for (const target of this.units.values()) {
        if (target.hp <= 0) continue;
        if (!this.canDamage(attacker, target)) continue;
        if (Math.hypot(target.x - p.x, target.y - p.y) <= 28) {
          target.lastDamageAtMs = nowMs;
          let remaining = p.damage;
          if (target.armor > 0) {
            const absorbed = Math.min(target.armor, remaining * 0.7);
            target.armor -= absorbed;
            remaining -= absorbed;
          }
          target.hp = Math.max(0, target.hp - remaining);
          if (target.hp <= 0 && attacker) {
            attacker.kills += 1;
            attacker.score += 150;
            if (this.mbgBossEvent && this.mbgBossEvent.bossId === target.id) {
              target.isMbgBoss = false;
              this.mbgBossEvent = null;
            }
            if (this.evilBossEvent && this.evilBossEvent.bossId === target.id) {
              target.isEvilBoss = false;
              this.evilBossEvent = null;
            }
          }
          this.projectiles.splice(i, 1);
          break;
        }
      }
    }
  }
}

function encodeWsFrame(text) {
  const payload = Buffer.from(text, "utf8");
  const len = payload.length;
  let header;
  if (len < 126) {
    header = Buffer.alloc(2);
    header[0] = 0x81;
    header[1] = len;
  } else if (len < 65536) {
    header = Buffer.alloc(4);
    header[0] = 0x81;
    header[1] = 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.alloc(10);
    header[0] = 0x81;
    header[1] = 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }
  return Buffer.concat([header, payload]);
}

function decodeWsFrames(buffer) {
  const messages = [];
  let offset = 0;
  while (offset + 2 <= buffer.length) {
    const firstByte = buffer[offset];
    const opcode = firstByte & 0x0f;
    const secondByte = buffer[offset + 1];
    const masked = (secondByte & 0x80) !== 0;
    let payloadLen = secondByte & 0x7f;
    let headerLen = 2;
    if (payloadLen === 126) {
      if (offset + 4 > buffer.length) break;
      payloadLen = buffer.readUInt16BE(offset + 2);
      headerLen = 4;
    } else if (payloadLen === 127) {
      if (offset + 10 > buffer.length) break;
      payloadLen = Number(buffer.readBigUInt64BE(offset + 2));
      headerLen = 10;
    }
    const maskOffset = headerLen;
    const dataOffset = headerLen + (masked ? 4 : 0);
    if (offset + dataOffset + payloadLen > buffer.length) break;
    const payload = Buffer.alloc(payloadLen);
    if (masked) {
      const mask = buffer.subarray(offset + maskOffset, offset + maskOffset + 4);
      for (let i = 0; i < payloadLen; i++) {
        payload[i] = buffer[offset + dataOffset + i] ^ mask[i % 4];
      }
    } else {
      buffer.copy(payload, 0, offset + dataOffset, offset + dataOffset + payloadLen);
    }
    if (opcode === 0x8) {
      messages.push({ type: "close" });
    } else if (opcode === 0x1) {
      messages.push({ type: "text", data: payload.toString("utf8") });
    }
    offset += dataOffset + payloadLen;
  }
  return { messages, remaining: buffer.subarray(offset) };
}

function createServer() {
  const rooms = new Map();
  const defaultRoom = new AuthoritativeRoom({ roomId: "global_arena_1" });
  rooms.set(defaultRoom.roomId, defaultRoom);
  const clients = new Set();

  const httpServer = http.createServer((req, res) => {
    if (req.url === "/health") {
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ ok: true, rooms: rooms.size, clients: clients.size }));
      return;
    }
    res.writeHead(200, { "Content-Type": "text/plain" });
    res.end("Skyshift Arena VI Authoritative WebSocket Server");
  });

  httpServer.on("upgrade", (req, socket) => {
    const key = req.headers["sec-websocket-key"];
    if (!key) {
      socket.destroy();
      return;
    }
    const accept = crypto
      .createHash("sha1")
      .update(key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")
      .digest("base64");
    socket.write(
      [
        "HTTP/1.1 101 Switching Protocols",
        "Upgrade: websocket",
        "Connection: Upgrade",
        `Sec-WebSocket-Accept: ${accept}`,
        "\r\n",
      ].join("\r\n")
    );

    const client = { socket, playerId: null, room: defaultRoom, buffer: Buffer.alloc(0) };
    clients.add(client);

    socket.on("data", (chunk) => {
      client.buffer = Buffer.concat([client.buffer, chunk]);
      const { messages, remaining } = decodeWsFrames(client.buffer);
      client.buffer = remaining;
      for (const msg of messages) {
        if (msg.type === "close") {
          socket.end();
          return;
        }
        try {
          const payload = JSON.parse(msg.data);
          handleClientMessage(client, payload, rooms);
        } catch (_) {
          // Ignore malformed JSON frames
        }
      }
    });

    socket.on("close", () => {
      clients.delete(client);
      if (client.playerId && client.room) {
        client.room.leavePlayer(client.playerId, Date.now());
      }
    });
  });

  const tickInterval = setInterval(() => {
    const nowMs = Date.now();
    for (const room of rooms.values()) {
      room.step(1 / 30, nowMs);
    }
    for (const c of clients) {
      if (c.room) {
        const snapshot = {
          type: "SNAPSHOT",
          serverTimeMs: nowMs,
          roomId: c.room.roomId,
          effectiveDifficulty: c.room.effectiveDifficulty,
          units: Array.from(c.room.units.values()),
          drops: Array.from(c.room.drops.values()),
          mbgBossEvent: c.room.mbgBossEvent,
          evilBossEvent: c.room.evilBossEvent,
        };
        try {
          c.socket.write(encodeWsFrame(JSON.stringify(snapshot)));
        } catch (_) {
          // Ignore closed socket
        }
      }
    }
  }, 33);

  httpServer.on("close", () => clearInterval(tickInterval));
  return { httpServer, rooms };
}

function handleClientMessage(client, msg, rooms) {
  const nowMs = Date.now();
  if (msg.type === "JOIN") {
    const roomId = msg.roomId || "global_arena_1";
    let room = rooms.get(roomId);
    if (!room) {
      room = new AuthoritativeRoom({ roomId, arena: msg.arena || "MOUNTAIN_WARFARE", mode: msg.mode || "TEAM_DEATHMATCH" });
      rooms.set(roomId, room);
    }
    client.room = room;
    client.playerId = msg.playerId;
    const res = room.joinPlayer(msg, nowMs);
    client.socket.write(
      encodeWsFrame(
        JSON.stringify({
          type: "JOIN_ACK",
          serverTimeMs: nowMs,
          effectiveDifficulty: room.effectiveDifficulty,
          unit: res.unit,
          removedBots: res.removedBots || [],
        })
      )
    );
  } else if (msg.type === "INPUT" && client.playerId && client.room) {
    const u = client.room.units.get(client.playerId);
    if (u) {
      u.x = Math.max(0, Math.min(ARENA_WIDTH, Number(msg.x) || u.x));
      u.y = Math.max(0, Math.min(ARENA_HEIGHT, Number(msg.y) || u.y));
      u.angleDeg = Number(msg.angleDeg) || u.angleDeg;
    }
  } else if (msg.type === "FIRE_MISSILE" && client.playerId && client.room) {
    const res = client.room.fireMissile(client.playerId, nowMs);
    client.socket.write(encodeWsFrame(JSON.stringify({ type: "MISSILE_ACK", ...res })));
  }
}

if (require.main === module) {
  const port = Number(process.env.PORT || 8080);
  const { httpServer } = createServer();
  httpServer.listen(port, () => {
    console.log(`Skyshift Arena VI server listening on port ${port}`);
  });
}

module.exports = {
  AuthoritativeRoom,
  createServer,
  normalizeRoomDifficulty,
  MISSILE_COOLDOWN_MS,
  DIVINE_DURATION_MS,
  EVIL_DURATION_MS,
  MBG_BOSS_DURATION_MS,
};
