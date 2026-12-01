const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  AuthoritativeRoom,
  MISSILE_COOLDOWN_MS,
  DIVINE_DURATION_MS,
  EVIL_DURATION_MS,
  MBG_BOSS_DURATION_MS,
} = require("./server");

test("Difficulty normalization selects lowest member difficulty and restores on leave", () => {
  const room = new AuthoritativeRoom({ minBots: 2, maxBots: 8, botsPerPlayer: 2 });
  room.joinPlayer({ playerId: "p1", callsign: "AceNightmare", personalDifficulty: "NIGHTMARE" }, 1000);
  assert.equal(room.effectiveDifficulty, "NIGHTMARE");

  room.joinPlayer({ playerId: "p2", callsign: "RookieNormal", personalDifficulty: "NORMAL" }, 1100);
  assert.equal(room.effectiveDifficulty, "NORMAL");

  room.leavePlayer("p2", 1200);
  assert.equal(room.effectiveDifficulty, "NIGHTMARE");
});

test("Missile cooldown enforces strict 4000ms server gate", () => {
  const room = new AuthoritativeRoom();
  room.joinPlayer({ playerId: "p1", callsign: "Valkyrie" }, 10000);
  const first = room.fireMissile("p1", 10000);
  assert.equal(first.ok, true);

  const tooSoon = room.fireMissile("p1", 10000 + MISSILE_COOLDOWN_MS - 1);
  assert.equal(tooSoon.ok, false);
  assert.equal(tooSoon.reason, "MISSILE_COOLDOWN_ACTIVE");

  const afterCooldown = room.fireMissile("p1", 10000 + MISSILE_COOLDOWN_MS);
  assert.equal(afterCooldown.ok, true);
});

test("Divine and Evil drops reject bots and expire at exact 3000ms", () => {
  const room = new AuthoritativeRoom({ minBots: 2, maxBots: 4, botsPerPlayer: 2 });
  room.joinPlayer({ playerId: "human1", callsign: "Pilot" }, 1000);
  const bot = Array.from(room.units.values()).find((u) => u.isBot);
  assert.ok(bot);

  const d1 = room.spawnDrop("DIVINE_DROP", 500, 500);
  assert.equal(room.attemptPickup(bot.id, d1.id, 1000).ok, false);
  assert.equal(room.attemptPickup("human1", d1.id, 1000).ok, true);
  assert.equal(room.units.get("human1").isDivine, true);

  room.step(0.016, 1000 + DIVINE_DURATION_MS - 1);
  assert.equal(room.units.get("human1").isDivine, true);
  room.step(0.016, 1000 + DIVINE_DURATION_MS);
  assert.equal(room.units.get("human1").isDivine, false);

  const d2 = room.spawnDrop("EVIL_DROP", 600, 600);
  assert.equal(room.attemptPickup(bot.id, d2.id, 5000).ok, false);
  assert.equal(room.attemptPickup("human1", d2.id, 5000).ok, true);
  assert.equal(room.units.get("human1").isEvilBoss, true);
  room.step(0.016, 5000 + EVIL_DURATION_MS);
  assert.equal(room.units.get("human1").isEvilBoss, false);
});

test("MBG Tray Magnet is bot-only, chases bots, lasts 4000ms, never damages humans", () => {
  const room = new AuthoritativeRoom({ minBots: 4, maxBots: 6, botsPerPlayer: 4 });
  room.joinPlayer({ playerId: "human1", callsign: "HumanAce" }, 1000);
  const bots = Array.from(room.units.values()).filter((u) => u.isBot);
  const botBoss = bots[0];
  const otherBot = bots[1];

  const tray = room.spawnDrop("MBG_TRAY_MAGNET", botBoss.x + 20, botBoss.y);
  assert.equal(room.attemptPickup("human1", tray.id, 2000).ok, false);
  const res = room.attemptPickup(botBoss.id, tray.id, 2000);
  assert.equal(res.ok, true);
  assert.equal(botBoss.isMbgBoss, true);

  // MBG Boss can damage any bot, even same team, NEVER human
  assert.equal(room.canDamage(botBoss, otherBot), true);
  assert.equal(room.canDamage(botBoss, room.units.get("human1")), false);

  // Late joiner reduces non-boss bots, never removes active MBG Boss
  const lateRes = room.joinPlayer({ playerId: "human2", callsign: "LateJoiner" }, 2500);
  assert.equal(lateRes.lateJoined, true);
  assert.ok(room.units.has(botBoss.id));

  room.step(0.016, 2000 + MBG_BOSS_DURATION_MS);
  assert.equal(botBoss.isMbgBoss, false);
});
