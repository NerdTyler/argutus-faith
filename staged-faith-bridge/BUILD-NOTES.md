# BUILD NOTES — ArgutusFaith 1.2.17: FAITH_EVENT bridge announcements (§F19)

Tyler's order (2026-12-06): "add faith foundings to be added to the
mc bridge like the company founding." Faith foundings now announce
on the MC Bridge exactly the way company foundings do. LOCAL ONLY:
built and tested, not pushed, not deployed.

## Jars (this directory)

- ArgutusFaith-1.2.17.jar        sha256 9f2bf8d92d09a78a0e9c20d5bd45aeb6fe4064983025a9a592435f940f7d5fd5
- ArgutusFaith-1.2.17-hybrid1.jar sha256 2e0678656063fded671796338a2dd2d0c3cdd1ef1e72e4ebfd959f07fc1e2e51
- Version strings verified inside both jars' plugin.yml.

## Emitter design (faith half)

New class `hook/FaithEvents` (both trees, byte-identical), the ONLY
FAITH_EVENT emitter, mirroring ArgutusCompanies' `CompanyEvents`
(which itself mirrors Factions' `FactionEvents`):

    FAITH_EVENT|type=founded|faith=<name>|actor=<playerName or ->|detail=<free text, no pipes>

- One type: `founded`. Detail: "A new faith is founded: <name>
  (<tenet1>, <tenet2>) by <founder>" — the "by" clause is dropped
  when no founder name exists. Detail sanitized exactly like the
  mirrors (pipes -> /, newlines -> space). Like the mirrors, the
  faith NAME field is not sanitized (company/faction names aren't
  either — same exposure, same choice, format stays compatible).
- Actor resolution follows the RECORD, never invented:
  `FaithManager.founderDisplayName` returns the PLAYER founder's
  Bukkit name (getOfflinePlayer, the manager's existing pattern),
  or the NPC citizen founder's name via NpcsHook.citizenById, or
  null -> the emitter prints "-".
- Deliberate deviation from the mirrors, format-identical:
  the line is built by a package-private `line(...)` helper that
  `emit()` logs verbatim, so the stable format is unit-testable.
  CompanyEvents/FactionEvents carry NO format test (only a
  source-contains assertion in one Factions test);
  `FaithEventsTest` pins the exact bytes instead.

## Choke-point proof (grep evidence)

`new Religion(` occurs exactly 4 times in FaithManager (vanilla
line numbers; hybrid identical):

- L791  seedReligions — founderType SEEDED, boot data. SILENT by
  design (not a founding).
- L1618 foundReligion — EMITS (call at L1633, after save(), on the
  single success path; every refusal returns earlier).
- L1660 foundStateCult record-creation block — EMITS (call at
  L1668). foundStateCult does NOT funnel through foundReligion
  (it builds the record directly, then switchStateFaith), so the
  two emission points are disjoint and each founding announces
  exactly once. Re-raising an existing cult record creates nothing
  and does not re-announce.
- L3993 spawnHeresy — SILENT by design (Tyler asked for foundings;
  heresies are not foundings).

All founding routes in the codebase funnel into those two methods:
FaithHub (GUI) L1685 -> foundReligion, L1638 -> foundStateCult;
FaithCommand (text) L123 -> foundReligion, L99 -> foundStateCult.
No other callers exist (grep over both trees).

Cult actor note: the Cult of the State record is stamped
founderType "NPC" with a BLANK founderId by design (see
stampAtFounding's javadoc), so its bridge line carries actor "-"
and no "by" clause — the name the record offers is none.

Live proof from the test harness runs: existing manager-level
tests that found "Church of Dawn" now log
`FAITH_EVENT|type=founded|faith=Church of Dawn|actor=Sire|detail=A new faith is founded: Church of Dawn (SUN, HARVEST) by Sire`
(Sire = the harness's stubbed OfflinePlayer name).

## Test counts

- Vanilla tree (JDK 25): 226 run, 0 failures, 0 errors, 0 skipped.
  FaithEventsTest 4/4.
- Hybrid tree (JDK 21): 225 run, 0 failures, 0 errors, 0 skipped.
  FaithEventsTest 4/4. (The 1-test tree delta pre-dates this
  change; the test sources are byte-identical.)
- SPEC: FAITH-SPEC.md gains §F19 + the 1.2.17 changelog entry.

## Bridge half (mc-bridge) — STAGED, NOT DEPLOYED

Consumer located: the bridge is a Rust binary; the COMPANY_EVENT
consumer is `src/mcparse.rs` in ~/workspace/mc-bridge (parser +
renderer; main.rs/delivery.rs never match on event variants, so
mcparse.rs is the only touch point). The parser is NOT generic —
each event family has its own anchored parser, type whitelist and
emoji arm — so FAITH_EVENT gets its own leg, mirroring
parse_company_event:

- `McEvent::FaithEvent { event_type, faith, actor, detail }`
- `FAITH_EVENT_TYPES = ["founded"]` (unknown/future types ignored,
  never rendered — same safety rule as the other families)
- `parse_faith_event`: payload must lead the body or sit behind an
  ArgutusFaith logger tag (chat-typed tokens cannot spoof); all
  four fields required, non-empty, at most once; extra fields
  reject the line.
- Dispatch in parse_mc_line after the COMPANY_EVENT leg; render
  arm in format_for_armada: founded -> ⛪ (fallback ⚜️ like the
  other families). [Vanilla]/[Hybrid] prefixing and the in-game
  cross-relay ride the existing generic format_for_armada_prefixed
  / format_for_ingame paths unchanged.
- Two tests added mirroring company_events_all_types /
  company_events_malformed_ignored: full parse+render of a player
  founding and a cult founding (actor "-"), plus malformed /
  unknown-type (schism) / extra-field / chat-spoof / wrong-tag
  rejections.

Staged copy: ~/workspace/mc-bridge-staging-faith/ (full source
copy; the live repo ~/workspace/mc-bridge is UNTOUCHED, and
nothing on the ThinkPad was modified, restarted or deployed).
Diffs against the live source are in that dir:
faith-event-mcparse.diff (200 lines) and faith-event-main.diff
(13 lines — the main.rs module doc now names the faith leg).

Bridge verification: `cargo test` in the staging copy —
71 passed, 0 failed (includes the 2 new faith tests).

Deploy sequence for the coordinator (not done here): deploy the
1.2.17 jars to both servers AND rebuild/deploy the bridge from
the staged source; either half alone is harmless (the plugin's
lines are ignored by the old bridge parser; the new bridge simply
never sees FAITH_EVENT lines until the plugin ships).
