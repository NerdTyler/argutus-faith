# ArgutusFaith — Architecture

A map for agents and humans landing in this repo cold. The design
of record is `FAITH-SPEC.md` (sections §F1–§F13; §F14 is RESERVED
for the vampire-church package, Faith 1.2.12, and is deliberately
unwritten). This file is only about where things live.

## Layout

Two build trees with byte-identical sources — the ONLY permitted
difference is the `plugin.yml` version line:

- `plugin-vanilla-build/` — Paper 26.3 (JDK 25), version `X.Y.Z`
- `plugin-hybrid-1.21.1/` — MC 1.21.1 hybrid (JDK 21), version `X.Y.Z-hybrid1`

Package root: `com.argutus.faith`.

## Entry points

- `ArgutusFaith` (plugin main) — `onEnable` wires everything:
  builds the hooks, constructs `FaithManager`, runs `enable()` +
  `startScheduler()`, schedules the deferred §F12 migration
  re-check (+200t), starts the `HookRetryDriver`, registers the
  `FaithHub` and `PilgrimageEvents` listeners and the `/faith`
  command. Its public methods are the reflective API surface for
  Factions / NPCs / Crown consumers — signatures stay
  String/UUID/double/List<String>; every one delegates to the
  manager.
- `FaithManager.startScheduler` — a 60s timer whose `minuteTick`
  fires `runDaily` once per day at/after 04:00 America/Detroit
  (watermark `lastDailyDate`, stamped only on success).

## Manager map

- `FaithManager` — ALL business logic, one class by design: it is
  the single owner of the `FaithData` store, so every gate reads
  the same state the acts mutate. Sections inside: registry,
  persecution ledger, founding, §F9 switching (the ONE
  `SwitchGate.GateInput` construction lives in the private
  `gateVerdict` — execution and every panel read route through
  it), settlements (§F11.4), hierarchy reads (§F10), temples,
  cure rites, pilgrimage (§F13), blessing, and the daily passes
  (`runDaily`: migration, cult collapse, censure/schism, drift,
  heresy temple contest, prophet, relapse, citizen confirmation,
  citizen pilgrimage, similarity recheck).
- `gui/FaithHub` — the `/faith` inventory GUI + the Found flow's
  chat capture. Holds only per-player SESSION state (page,
  selection, armed captures); no game state.
- `gui/PilgrimageEvents` — Bukkit listener for §F13.3 honest
  travel (teleport / jump displacement) and §F13.6 home-land
  close-out.
- `command/FaithCommand` — the `/faith` text leg (console-safe
  for RCON) + tab completion + the text legs' repeat-to-confirm
  rite arms.

## Pure logic (`logic/`, no Bukkit types, all unit-tested)

- `FaithCoreMath` — composition bands, presence, drift,
  censure, persecution windows, synergy flags (§F4/F8/F10/F11).
- `SwitchGate` — the §F9 switch verdict over a `GateInput`.
- `CureMath` — cure-rite tier/posture/prestige math (§F13.7
  interlock).
- `PilgrimageMath` — §F13 route/phase/relapse/similarity math.
- `SettlementLogic` — §F11.4 peace-term application over a
  treasury port.
- `MigrationLogic` — §F12 settlement-pending records + privilege.
- `ParityRules` — the shared GUI/text gate predicates (one rule,
  both legs: aliveness, choosability, rite repeat-confirm, …).
- `RecordFormat` — the ONE provider of the directory-entry and
  pilgrim-record field sets both surfaces print (§F11.7/§F13.11).
- `HubFlow` — pure click-routing decisions for the hub.
- `ChatCapture` — the armed-chat-capture discipline (visible,
  expiring, quit-cleared; FAITH-SPEC 1.2.10 changelog).
- `HookRetryMath` — hook retry driver decisions (§F12).
- `Tenets` — the tenet list + pair validation (§F1).

## Seams (`hook/`, all reflective softdepends, all degrade to
"unavailable" rather than failing — §F12)

- `FactionsHook` → ArgutusFactions: faction info, treasury,
  wars, `factionOf`. 
- `NpcsHook` → ArgutusNpcs: the citizen census (`citizens()` is a
  full reflective census — callers on hot paths fetch it ONCE and
  index it), citizen locations, subrace write-back for relapse.
- `RacesHook` → ArgutusRaces: vampire checks, cure/restore seam;
  resolves lazily on first cure use.
- `ArtifactsHook` → ArgutusArtifacts: the §F13.2 relic fact only;
  falls back to `FaithData.relicTemples` when absent.
- `VaultHook` → Vault economy for player-paid costs.
- `HookRetryDriver` + `RetryableHook` — bounded retry (~15s × ~40)
  until each hook settles CONNECTED / FAILED / EXHAUSTED; a late
  connect re-runs the §F12 migration.

Inbound seams (other plugins calling Faith): the `ArgutusFaith`
public API (state faith, composition, faith of NPC, persecution
reporting, pending releases/remnants/theater/ledger drains for
NPCs and Crown).

## Where state lives

- `FaithData` (`store/`) — the entire state as a pure in-memory
  model: religions, settlements, temples, citizen faith + drift
  progress, player faith, pilgrim states, ledgers, events.
- `FaithStore` — moves `FaithData`'s codec map to/from
  `faith.yml` in the plugin data folder. The persisted key set
  is FROZEN (renaming a key orphans live server data).
- Settlement shards (1.2.16, §F15) — faction settlements do NOT
  live in `faith.yml` in registry mode: `RegistryStore` keeps one
  shard per faction at `<registry>/settlements/<factionId>.yml`
  (revision + writer envelope, per-record lock, atomic write), and
  `FaithStore` writes no `settlements` section once
  `FaithData.settlementsSharded` is set. `SettlementMigration`
  performs the one-time pre-shard move (backup + marker +
  report); `SettlementMerge` arbitrates local-vs-shard
  disagreements. Temples, citizen faith and drift stay local in
  `faith.yml` per §F15 JC-1. Local-only mode (registry disabled)
  still persists settlements in `faith.yml` as before — the one
  sanctioned exception to the frozen-key note above, and it is
  exactly the §F15/1.2.16 design change, not a rename.
- Config: `config.yml` (plugin resource) — every design number
  is a config key; code reads via `FaithManager.cfg()` /
  `pgLong/pgDouble/pgInt` for the `pilgrimage.*` subtree.

## Invariants a refactor must not break

1. Exactly ONE `new SwitchGate.GateInput` in production code
   (in `gateVerdict`); `switchStateFaith` executes through it.
2. Trees byte-identical except the `plugin.yml` version line.
3. Commands, permissions, config keys, persisted keys frozen.
4. Gates live in the manager / `logic/` rules, never only in a
   surface — GUI and text legs share every verdict.
