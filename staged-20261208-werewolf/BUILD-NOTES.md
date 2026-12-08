# ArgutusFaith 1.2.18 — WEREWOLF cure parity (BUILD-NOTES)

**Status: BUILD AND STAGE ONLY. No deploy, no push, no live-server changes.**
Branch: `gord/werewolf-faith` on top of `a0bafca` (Faith 1.2.17, `gord/faith-bridge-events`).
Versions: 1.2.18 (vanilla tree, JDK 25) / 1.2.18-hybrid1 (hybrid tree, JDK 21), in poms + plugin.ymls.
Live server remains on 1.2.16; 1.2.17 was published but not deployed — the §F19 bridge
founding events from 1.2.17 carry forward unbroken (see Tests).

## What changed

The temple cure rite generalizes from "vampire only" to "either curable subrace":
performing a cure on a target carrying VAMPIRE **or** WEREWOLF strips that subrace,
reverting the target to their base race exactly as a cured vampire reverts today.

- **Eligibility** (`CureMath.isCurableSubrace` / `normalizeSubrace`, `RacesHook.carriesCurableSubrace`,
  `NpcsHook.CitizenInfo.carriesCurableSubrace`): the cure paths' "is vampire" tests
  (`performCure`, `performCureOnCitizen`, both `cureQuote*`, `cureCandidates`, and the
  §F14.7 NPC-officiation cure leg) now test "carries a curable subrace".
- **Economics unchanged per cure kind**: same tiers (player cure priced by affliction
  age through `CureMath.tierForAge`; citizen cures fixed TEMPLE tier), same costs and
  posture multipliers, same payers (patient pays for player cures, officiant pays for
  citizen cures), same failure rules (CATHEDRAL-tier roll for player cures only;
  citizen cures at TEMPLE tier still have **no** failure roll). The §F14.1 gates
  (vampire-church standing, tenet REFUSE posture, priest presence) bind identically.
- **Prestige**: `grantCurePrestige` is untouched and subrace-blind — a werewolf cure
  (player or citizen, player-officiated or NPC-officiated) accrues/consumes Crown-facing
  cure prestige through `pendingCurePrestige`/`consumeCurePrestige` exactly like a
  vampire cure (test-pinned at the default 5 points, per-patient 30-day window).
- **Player-facing text**: quotes, rite results, `/faith cure` list + confirm prompts,
  and the FaithHub Cure panel (renamed "Cure the Cursed", rows name the candidate's
  subrace) name the actual curse — "vampirism" / "lycanthropy" via
  `CureMath.conditionDisplay`. `CureQuote` gained a 7th record component `subrace`
  (with a 6-arg convenience constructor kept for compatibility). Temple directory
  lines now read "cures vampirism and lycanthropy" (two existing tests updated to
  the new line). Generic text stays generic.
- **Spec**: FAITH-SPEC.md gained §F14.9 documenting the generalization.
  VAMPIRE-CHURCH-DESIGN.md untouched (noted in §F14.9: no substantive implication —
  the vampire church still bestows vampirism and never cures).

## The cure seam (Faith → Races), as generalized

Faith never writes a player's subrace itself; it calls ArgutusRaces' RaceManager
reflectively through `RacesHook`. New/changed reads, all additive and individually
degrading (the §F14 seam pattern):

| Purpose | Seam (in probe order) | Fallback |
|---|---|---|
| Eligibility / which subrace | `getSubrace(UUID)` → its `Subrace` enum name, read via `String.valueOf` + `CureMath.normalizeSubrace` | `isVampire(UUID)`, then optional `isWerewolf(UUID)` |
| Onset (tier-by-age) | `subraceSinceMillis(UUID)` | `vampireSinceMillis(UUID)` / optional `werewolfSinceMillis(UUID)`; unknown onset = ancient (CATHEDRAL), the standing rule |
| Strip the subrace | `cureSubrace(UUID)` | `cureVampire(UUID)` for VAMPIRE; optional `cureWerewolf(UUID)` for WEREWOLF |
| Full-relapse restore | `restoreSubrace(UUID, String)` | `restoreVampire(UUID)` / optional `restoreWerewolf(UUID)` |

`getSubrace(UUID)` already exists on shipped Races (verified in the Races tree:
`RaceManager.getSubrace` returning the `Subrace` enum with values VAMPIRE/WEREWOLF),
so eligibility works against the Races werewolf build as soon as it reports WEREWOLF.
If Races exposes `getSubrace` but no werewolf cure seam, Faith logs one console note
and a werewolf cure **refuses clean with the offering refunded** (the existing
"curse would not lift" path) — it never strips the wrong thing or fakes a cure.
Citizen cures need no Races seam: the NPC record's own subrace field is read for
eligibility and cleared (`setCitizenSubrace(id, "")`) to strip either curse, and
restored to the cured subrace's name on relapse.

## Cure-state contract — EXACT, for cross-checking against Races' FaithHook

**New vocabulary WAS needed** (a relapse must restore the werewolf, not the vampire),
added as follows:

- `ArgutusFaith#cureStateOf(UUID)` returns a **String**, now:
  `NONE | UNCONFIRMED | CONFIRMED | LAPSED | VAMPIRE_AGAIN | WEREWOLF_AGAIN`
  - `WEREWOLF_AGAIN` is **new in 1.2.18**: the full-relapse state of a cured werewolf.
  - All pre-1.2.18 state names are unchanged.
- **There is no numeric cure-state code on the seam.** The number Races derives is the
  **relapse stage**: Races' `FaithHook.relapseStageOf` maps `VAMPIRE_AGAIN` → **4**
  (full-relapse stage). **`WEREWOLF_AGAIN` must read the same 4** — it is a sibling
  state at the same stage, NOT a new code 5. Faith pins this mapping in
  `CureMath.relapseStageForCureState` + tests.
  - ⚠️ **RACES-SIDE CROSS-CHECK REQUIRED**: the current Races FaithHook (read in the
    Races tree during this build) special-cases only `"VAMPIRE_AGAIN".equals(cureState)`
    → 4; any other non-UNCONFIRMED state reads 0. Races needs the one-line sibling
    check for `"WEREWOLF_AGAIN"` or a werewolf full relapse will read stage 0 there
    (Faith's own record, cure state, and subrace restore are all correct regardless —
    Faith performs the restore itself through the seams above).
- Faith-internal `PilgrimageMath.CureState` enum: `WEREWOLF_AGAIN` appended LAST
  (ordinal 5); pre-1.2.18 ordinals unchanged (NONE=0, UNCONFIRMED=1, CONFIRMED=2,
  LAPSED=3, VAMPIRE_AGAIN=4). The enum is not part of the cross-plugin seam (the
  seam is the String), the append order just keeps Faith's own ordinals stable.
- **Cured-subrace stamp**: `PilgrimState` gains a persisted field `cure-subrace`
  (`"" | VAMPIRE | WEREWOLF`) recording which subrace a cure lifted; the relapse
  restores that subrace and lands in the matching `*_AGAIN` state. Pre-1.2.18 records
  have no stamp — a blank stamp on a cured record reads as **VAMPIRE** (every earlier
  cure was a vampire cure). New additive plugin API: `ArgutusFaith#curedSubraceOf(UUID)`
  → `"" | VAMPIRE | WEREWOLF` (same legacy rule), for Races' relapse traits.

## Judgment calls

1. **WEREWOLF_AGAIN added** rather than generalizing VAMPIRE_AGAIN away: renaming or
   reusing the vampire state for werewolves would corrupt the Races reading contract
   and the historical record. Parallel state + stamp is the smallest honest change.
2. **NPC officiation (§F14.7) cure leg generalized too**: it is a citizen cure path;
   leaving it vampire-only would make werewolf citizens curable by players but not
   by priest citizens for no design reason. (Its bestowal leg stays vampire-only.)
3. **Bestowal guards**: bestowal (§F14.3) remains the vampire church's vampire rite,
   but a werewolf carrier is now refused as a recipient on every Faith path
   (player offer, citizen quote/perform, NPC pass, candidate listings) — "the gift
   cannot take while another curse rides (cure it first)". This matters most on the
   citizen paths, where Faith writes the NPC subrace field directly and would
   otherwise have overwritten WEREWOLF with VAMPIRE, breaking the one-slot rule.
4. **Vampire-church law untouched**: founder stamp, vampire-leader gates, blessing/
   ward/urging remain vampire-specific by design — §F14 is about the vampire church,
   and the task's generalization is the cure rite only.
5. `CureMath.normalizeSubrace` also accepts "lycan…" forms defensively; Races'
   actual values are the enum names VAMPIRE/WEREWOLF, and NPC records use the same.

## Tests

Baseline (a0bafca, before changes): **225 tests/tree**, 0 failures/errors/skips.
Final (clean package): **232 tests/tree**, 0 failures/errors/skips — +7 new per tree:
- `CureMathTest` +2: curable-subrace vocabulary/eligibility; relapse-state mapping
  (incl. WEREWOLF_AGAIN → stage 4, legacy ordinals pinned).
- `WerewolfCureManagerTest` +4 (new, manager-level through the production paths):
  werewolf player cure (strips subrace, stamps record, quote names WEREWOLF, cure
  prestige 5 → consumed to 0); werewolf player full relapse (restores WEREWOLF,
  lands WEREWOLF_AGAIN, never VAMPIRE); werewolf citizen cure at TEMPLE tier with
  officiant-pays + prestige, candidate enumeration, and citizen full relapse
  restoring "WEREWOLF" on the NPC record; non-carrier refusals for both kinds.
  (Citizen relapse test injures the priest record to isolate the relapse beat —
  otherwise the §F14.7 pass correctly re-cures the relapsed citizen in the same
  daily cycle, which the debug run proved it does.)
- `PilgrimageCodecTest` +1: `cure-subrace` + WEREWOLF_AGAIN codec round-trip,
  legacy map without the key reads blank.
- §F19 regression: `FaithEventsTest` run explicitly in both trees — **4/4 green**
  (also green inside the full suites). §F19 code untouched.
