# ArgutusFaith — an addon for ArgutusFactions

Religion for the Argutus Minecraft stack: a registry of faiths,
state religions with real switching rules, temples and holy sites
layered over the Factions altar, theocracy-vs-state-church hierarchy,
and the evidence + settlement machinery for religious warfare — all
as an **optional addon**. ArgutusFactions runs fully and unchanged
without this jar; drop ArgutusFaith in alongside it and the faith
layer turns on. Full design record in [FAITH-SPEC.md](FAITH-SPEC.md).

**Install:** put `ArgutusFaith.jar` in `plugins/` next to
ArgutusFactions. Optional unlocks:

- **+ ArgutusNpcs** → citizen faith, conversion drift, prophets,
  composition bands, majority faiths. Without it, Faith runs in
  **factions-only mode** (FAITH-SPEC §F12): everything faction-level
  works, citizen-level effects no-op.
- **+ Vault** → player-balance founding/temple costs.
- Install order does not matter: the first-run migration (§F12)
  flags every existing faction `settlementPending` and grants the
  Theocracy founding privilege to any Theocracy that has never held
  a state faith.

## Status (2026-11-27): v1.0.0 — IMPLEMENTED

- Religion registry (seeded world faiths + player/NPC founding,
  2 tenets, proselytizing stance, heresy branches, Cult of the State).
- Faction settlements: state faith, switching under the §F9 gate
  (authority by government, presence, 30-day cooldown / Fascist 14,
  wartime ban, rededication-or-contested temples, abandoned-faithful
  shock, loyalist remnants), settlement history per faction.
- Temples & holy sites registry over the Factions altar (first
  TEMPLE of a faith + every CATHEDRAL = holy site).
- Religious warfare, Faith side (§F11): CB evidence evaluation
  (persecution ledger, holy sites, apostasy, heresy, cult-state
  standing CB) and peace-settlement application (temple handover,
  holy-site custodianship, forced freedom, forced conversion,
  reparations to the faith, prisoner-release markers). The war
  itself lives in ArgutusFactions 1.3.0.
- Daily 04:00 Detroit processing: conversion drift (temple / priest
  / missionary), Theocracy censure pressure, Fascist schism rolls,
  cult collapse on regime change, prophet events (~1/month).
- Public API on `ArgutusFaith` for reflective consumers (Factions,
  NPCs): `stateFaithOf`, `majorityFaithOf`, `religionName`,
  `isHolySiteHeldBy`, `religiousCBs`, `persecutionPoints`,
  `recordPersecution`, `applyReligiousSettlement`,
  `pendingPrisonerReleases`, `faithOfNpc`, `censurePressure`,
  `compositionBand`, `synergyFlags`, `pendingRemnants`,
  `recentEvents`, `switchShockUntil`, `priestsAppointedByState`.

## Builds

- `plugin-vanilla-build/` — Paper 26.3 (JDK 25), version `1.0.0`
- `plugin-hybrid-1.21.1/` — MC 1.21.1 / Youer (JDK 21 target), version `1.0.0-hybrid1`

Build (per variant, from its directory):

```bash
export JAVA_HOME=~/workspace/jdks/jdk-25.0.5.1+2
export MAVEN_OPTS="-Djava.net.preferIPv4Stack=true"
~/workspace/tools/apache-maven-3.9.11/bin/mvn \
  -s /home/hatch/.m2/settings.xml \
  -Dmaven.repo.local=/home/hatch/.m2/repository \
  clean package
```

The unit tests per variant cover the pure logic (composition bands,
drift, synergy flags, persecution/apostasy windows, the switching
gate matrix + cooldowns, the §F12 migration + privilege lifecycle,
every §F11.4 settlement term, and the store codec round-trip).
