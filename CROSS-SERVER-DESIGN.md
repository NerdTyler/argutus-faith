# Cross-Server Faith Registry — one registry, two worlds (DESIGN ONLY)

**Tyler's order, main chat, 2026-11-30:** "Finish it all" —
Wave 2 brief 4 of 5. Every open question in this brief is
DECIDED by recommendation and named as a judgment call in
§13 (each reversible later). No rulings are asked for.

**Status:** DESIGN ONLY — commissioned 2026-11-30. No code
is written by this brief and FAITH-SPEC.md is NOT edited by
it. This design builds as **Faith 1.2.13** (both variants:
1.2.13 / 1.2.13-hybrid1), in Wave 2, AFTER the vampire
package lands: live is Faith **1.2.11**; §F14 (the vampire
church — founder stamps, cure gates, bestowal, blessing
removal + Ward/Mantle of the Dead, urging, NPC officiation,
per `VAMPIRE-CHURCH-DESIGN.md`) builds as **1.2.12** in
Wave 1, in parallel with this brief. This brief designs
against the POST-§F14 Faith throughout: the founder-vampire
stamp is registry data, the cure/bestowal availability reads
(`CURES / REFUSES_* / SUSPENDED_LEADER / BESTOWS`) are §F14's,
and urging is §F14's religion-keyed drift at **0.5/day**.

**SPEC section RESERVED: §F15** — "Cross-server registry."
§F1–§F13 stand in the SPEC today, §F14 is the vampire
package's reserved chapter (changelog lineage 1.2.6→1.2.12
keeps it reserved and unwritten until that build), so §F15
is the next free section number. The 1.2.13 build writes
§F15 into FAITH-SPEC.md quoting this brief; until then the
number is reserved HERE and the SPEC is untouched.

**Sibling seams (Wave 2, same spine):** Brief 1 (Core shared
storage), Brief 2 (Companies + exchange), Brief 3
(Tournaments circuit), Brief 5 (Unitary factions). This
brief flags its two hard dependencies on Brief 5 where they
land (§4, §7.4): faction settlement records and citizen
denominators are faction/NPC facts, not Faith facts.

---

## 0. The shape at a glance

| Record | Home after 1.2.13 | Owner | Who may write |
|---|---|---|---|
| Religion (identity, tenets, founder, **founder-vampire stamp**, state, holy-site list) | **SHARED** — one file per religion id in the shared registry dir | Founding server (seeded: vanilla, §7) | Structural: owner only. Transactional: either server, revision-checked (§2) |
| Player membership + pilgrim/cure state (`playerFaith`, `PilgrimState`) | **SHARED** — one file per player UUID | Server of the player's last rite/join (§3.2) | Transactional: either server. Daily per-player beats: owner only |
| Citizen faith (`citizenFaith`, drift progress) | **LOCAL** — stays in each server's own Faith store (JC-1) | The citizen's world | That server only |
| Temple | **LOCAL** — stays per-server, gains nothing but a shared religion id it already carries | The temple's world | That server only |
| Per-server temple summary (counts per religion, per server) | **SHARED dir, single-writer** — one file per server, written only by that server | The server named in the file | That server only |
| Faction settlement (state faith, history) | **NOT Faith's** — faction data; Brief 5 owns its crossing | Brief 5 | Brief 5 |

**The one-sentence version:** religions and player faith
cross; temples and citizens stay home; every gate that
judged a religion yesterday judges the SAME record on both
servers tomorrow, because there is only one record to judge.

---

## 1. Grounding — what the code already does (verified 2026-11-30)

- **One store, one file, today.** Faith persists everything
  in a single `faith.yml` per server (temp-file + atomic
  rename since 1.2.2, MED-8): `data.religions` (id →
  `Religion`), `data.playerFaith` (player UUID → religion
  id), `PilgrimState` per player (blessing, ward, cure state,
  pilgrimage), `data.citizenFaith` (citizen id → religion
  id, Faith-owned — the citizen's FAITH field of §F2 lives
  in Faith's store, keyed by NPCs citizen id), drift
  progress, settlements (`FactionSettlement` per faction),
  temples (`Temple` records: id UUID, religionId, factionId,
  custodianFactionId, locRef, tier, contested).
- **Religion ids are strings, not names.** `Religion.id` is
  the immutable key everywhere: temples, membership,
  settlements, CB evidence all store the id; the name is a
  display field (`setName` exists; nothing keys on it).
  Seeded ids come from config (`seeded-religions:`);
  player-founded ids are minted at founding.
- **Seeding is per-server and first-run only.** On enable,
  if the registry is empty, the four config seeds are
  created: `harvest_mother` (HARVEST/SUN, proselytizing),
  `deep_call` (SEA/DARKNESS, insular), `smiths_creed`
  (CRAFT/WEALTH, proselytizing), `pale_vigil` (DEATH/UNDEATH,
  insular) — all `founderType` SEEDED, marriage monogamous.
  Both live servers did this independently at their own
  installs: **the same four ids exist twice today**, each
  copy with its own drifted adherents, temples and history.
  That is the collision §7 merges.
- **Tyler's religion exists on vanilla only.** Founded
  2026-11-29 on vanilla by Tyler (a vampire since
  2026-11-27). Under §F14's backfill ladder it derives
  founder-stamped TRUE at rung 2 (proven: turned on/before
  founding). Today that derivation would run PER SERVER at
  1.2.12's first boot on each — two derivations of one fact.
  §7 makes it one.
- **Citizen faith counts are census-shaped.**
  `citizenFaithCounts(factionId)` counts Faith's local
  `citizenFaith` map against the local NPCs census;
  `majorityFaithOf`, `presenceShareOf` (§F9 gate),
  composition bands all read it. Citizens are per-world
  entities owned by NPCs; a citizen id names a citizen of
  ONE world.
- **The Justice seam is reflective and narrow.** Justice's
  `FaithHook` resolves `stateFaithOf(UUID)` on the Faith
  plugin class and tries `tenetsOf / religionTenets /
  tenets (String)` for the §J14.1 faith overlay (oaths,
  heresy/apostasy offenses, trial-by-combat tenet reads).
  Whatever 1.2.13 does internally, those resolutions must
  keep answering — identically from either server (§8.4).
- **The share mechanism already exists.** Wallet, skills and
  renown cross servers today through bind-mounted shared
  directories (hybrid's store mounted into vanilla). The
  registry rides the same mount, a new shared directory:
  `shared/faith-registry/` beside the existing shares.

---

## 2. The spine — Shard-and-Refresh (the Wave 2 discipline, applied verbatim)

Shared state lives as **ONE FILE PER RECORD** (named by
immutable record UUID/id, never by name) in a shared
directory both servers bind-mount (same mechanism as
today's wallet/skills/renown shares).

1. **Load-fresh-on-read:** no long-lived in-memory copy of a
   shared record; any read that judges membership, standing,
   gates, or rites loads fresh from disk.
2. **Atomic write:** temp file in same directory + atomic
   rename.
3. **Revision-checked mutation:** each record carries
   `revision` + `writer`; mutation = read-fresh → modify →
   write only if on-disk revision still matches, under a
   per-record lock (lock dir, stale-lock steal after a named
   timeout, steal logged). Mismatch = abort, reload, retry
   once, then fail honestly.
4. **Single logical owner per record:** the record names its
   owner server; structural writes only by the owner;
   transactional writes by either server under rule 3 (this
   brief says which per record type — §3).
5. **No cached second copy of any shared figure anywhere.**

**Why this spine, briefly:** the two servers are separate
JVMs on one host sharing a filesystem, not a network — so
the filesystem IS the database, and the failure that must
be impossible is two copies of one fact disagreeing (that
is exactly today's seeded-religion disease). One file per
record keeps contention per-record instead of per-store
(today's single `faith.yml` would make every rite on both
servers contend on one lock); load-fresh makes §F14's gates
— which are only honest if both servers read the same
stamp — true by construction rather than by cache TTL.

**Failure modes the spine names, and this design's answers:**

- **Stale lock after crash** — a server dies holding a
  record lock: the lock dir carries owner + timestamp; the
  other server steals it after `registry.lock-stale-seconds`
  (default **30**), and the steal is logged to BOTH servers'
  Faith event logs (`REGISTRY_LOCK_STOLEN record=<id>
  from=<server>`). A stolen lock never silently succeeds:
  the victim's pending write fails its revision check on
  retry because the stealer's write bumped `revision`.
- **Both-claim race** — both servers found/claim the same
  record in the same instant: creation is create-if-absent
  under the lock (temp + rename-if-absent semantics via the
  lock dir as the claim); the loser of the race reloads the
  winner's record and treats its own founding as a
  name-collision (§3.1's id rule makes this unreachable for
  new foundings; the merge tool handles the historical case,
  §7.3).
- **Clock skew** — the two JVMs share one host clock, but
  correctness never rests on it: `revision` counters carry
  correctness (monotonic per record, compared for equality,
  never ordered across records); wall-clock fields
  (`createdAt`, lock timestamps, lease expiries) are
  advisory — a stale-lock steal or a beat-lease expiry
  firing early/late by seconds changes WHEN work happens,
  never WHAT is true.
- **Record loss/corruption** — a torn or unparsable record
  file: the reader refuses the record (gates read it as
  ABSENT, fail-closed for rites, §10), logs
  `REGISTRY_RECORD_CORRUPT`, and never overwrites it; the
  nightly backup of the shared dir (both servers already
  back up nightly) is the restore path, and the corrupt file
  is quarantined by rename, not deleted.
- **Same-record same-second contention** — serializes on the
  per-record lock, or the revision retry fires once, or the
  act fails honestly with the shipped refusal shape. Never
  both win silently: there is no write path that skips the
  revision check, and the test pins (§11) hold that line.

---

## 3. Data model — per record type

### 3.1 Religion records — SHARED (`registry/religions/<id>.yml`)

One file per religion, named by its **id** (the immutable
string key every reference already stores — never the
display name). The record is today's `Religion` map codec
plus the registry envelope:

- All existing fields verbatim: `id, name, founder-type,
  founder-id, tenets, proselytizing, created-at,
  marriage-plural, parent-id, state, holy-text`.
- **`founder-vampire`** (§F14, Wave 1): a PRESENT key from
  birth — stamped at founding in the manager (§F14 §2), or
  written by the merge for pre-§F14 records (§7). In the
  registry there is no "absent = un-derived" state: a shared
  record whose stamp key is absent is treated as CORRUPT
  for gate purposes (fail-closed, §10), because an
  un-derived stamp in a shared world means the merge or the
  founding path was bypassed. This kills §F14's per-server
  derivation for shared records entirely — see §7.2.
- **Envelope:** `revision` (long, starts 1), `writer` (last
  writing server: `VANILLA` | `HYBRID`), `owner-server`
  (structural owner: the founding server; seeded religions:
  `VANILLA`, §7.1), `holy-sites` (list of site references,
  below).
- **Holy sites (§F11.1 registry):** a site entry is
  `{server, temple-id, kind: FOUNDING|CATHEDRAL}` — a
  REFERENCE to a temple that lives in one world. The list is
  religion-level registry data (it must read identically on
  both servers for CB evidence, §F11.7, and pilgrimage
  destination lists, §F13.2); the temple record itself stays
  local (§3.4). A pilgrimage DESTINATION is only walkable
  in its own world: `destinationsFor` filters the shared
  site list to sites whose `server` is THIS server (plus
  local relic temples as today) — the other world's sites
  display in the directory as the faith's sites, marked with
  their world, and are never offered as a declare target
  from the wrong side (JC-6).
- **Writes.** STRUCTURAL (owner only): name, tenets,
  stance, holy text, parentage (heresy creation writes the
  CHILD record; the parent's record is not structurally
  edited), state transitions ACTIVE ↔ HISTORICAL (run by
  the owner's beat duty, §6), holy-site list changes (a
  raising/rededication ON the other server is a
  TRANSACTIONAL append/remove under rule 3 — the temple
  physically rose there; the owner-only rule governs the
  faith's identity, not facts other worlds create).
  TRANSACTIONAL (either server, rule 3): holy-site
  append/remove, the §F14 admin `founderstamp` correction
  (any server, logged both sides), merge-written fields.
  The founder-vampire stamp itself is written ONCE — at
  founding or by the merge — and no runtime path rewrites
  it except the §F14 admin correction, exactly as §F14 §2's
  permanence law already states.
- **Founding (new, post-registry):** the founding server
  mints the id as today PLUS a short random suffix when the
  bare id is already taken in the registry (checked fresh
  under the founding lock) — two faiths may share a NAME
  (§7.3); they may never share an id (JC-5). The founder
  stamp is computed at founding (§F14 §2) and written in
  the creation write: one write, one stamp, both servers
  read it forever.
- **Cult of the State (§F10):** cult records
  (`CULT_OF_STATE:<factionId>`) are religion records and
  cross like any other — the cult's founding faction is
  unitary under Brief 5, so its record must read identically
  wherever the faction is judged. Owner = founding server.
  The cult's death on regime change (§F10) is a state
  transition: owner-run, or transactional by whichever
  server processes the government change first, under rule
  3 — the transition is idempotent, so a double attempt
  resolves as one success + one honest no-op.

### 3.2 Player membership records — SHARED (`registry/players/<uuid>.yml`)

One file per player UUID holding what is per-player and
faith-shaped today: declared faith (`playerFaith`) and the
full `PilgrimState` (blessing faith/until, ward
faith/until/form, cure state + curing faith + cure time,
relapse stage, pilgrimage record — active pilgrimage,
completions, certainty, ledger windows), plus the
§13 NPC-officiation sire stamps are NOT here (they key by
citizen — local, §3.3).

- **Why the whole PilgrimState crosses, not just the
  declaration:** the cure's provisional machinery (§F13.7)
  is a single state machine — CURED-UNCONFIRMED, deadline,
  staged relapse, confirmation. A player cured on vanilla
  who logs into hybrid the next day must be the SAME
  cured-unconfirmed person there: same deadline, same
  curing faith, same remainder owed. Splitting declaration
  (shared) from cure state (local) would let one world
  confirm a cure the other world is relapsing. One record,
  one machine.
- **Owner:** the server of the player's most recent
  TRANSACTIONAL rite/join — ownership transfers as part of
  that write (the envelope's `owner-server` field is part of
  the mutation). A player who only ever plays vanilla has a
  vanilla-owned record; the day they bestow/cure/join on
  hybrid, hybrid owns the daily beats for it (§6).
- **Writes.** TRANSACTIONAL (either server, rule 3):
  join/leave (§F6), every rite's state write (cure,
  blessing, ward, bestowal-received, pilgrimage
  declare/rite/close), admin lapse. DAILY per-player beats
  (relapse staging, confirmation-deadline checks,
  certainty/inspiration expiry): OWNER ONLY (§6) — two
  servers must never stage the same relapse twice.
- **Active pilgrimage caveat (honest):** an ACTIVE
  pilgrimage is a journey in ONE world (§F13.3 honest
  travel is positional). The record crosses; the journey
  does not teleport: a player who hops servers mid-road
  finds their pilgrimage record intact and their position
  void-check (§F13.3 displacement rule) judged by the
  server they are on — a server hop IS an unexplained
  displacement beyond `pilgrimage.teleport-jump-blocks`
  unless the pilgrimage was declared cross-world, which
  §F13 does not contemplate. The pilgrimage lapses on hop,
  honestly, under the shipped rule — named here so nobody
  files it as a registry bug (JC-7).

### 3.3 Citizen adherence — STAYS LOCAL (the lower-risk split, JC-1)

**Decision: citizen faith does NOT enter the shared
registry.** Faith's `citizenFaith` map, drift progress
(`driftProgress`), and the §13 sire-cooldown stamps stay in
each server's own Faith store, exactly as shipped.

- **Why:** a citizen is a per-world entity owned by NPCs.
  A citizen id names a citizen of one world; that citizen
  never logs into the other server, never stands at its
  temples, never appears in its census. Sharing the record
  buys no read: every consumer of citizen faith (drift,
  urging, composition, presence share, priest presence,
  citizen rites) judges it against the LOCAL census and the
  LOCAL temple set. What sharing would buy is risk: two
  worlds' citizen-id namespaces in one directory, and a
  write path where one server's daily drift pass contends
  on records only it can see.
- **What crosses instead is the RELIGION the citizen
  adheres to** — the citizen's faith VALUE is a shared
  religion id, resolved against the shared registry on every
  read. A citizen of `harvest_mother` on hybrid and a
  citizen of `harvest_mother` on vanilla adhere to the SAME
  religion (§7's unified record) while being different
  people in different worlds. Adherence is local; the thing
  adhered TO is global. That is the whole split.
- **Consequence for counts:** every citizen count in Faith
  (composition, presence share, majority) is a PER-WORLD
  count, forever. There is no global adherent figure
  anywhere — rule 5 of the spine applied to arithmetic:
  nobody sums the two worlds' censuses into a cached
  "total faithful" number, because no shipped rule judges
  such a number (§4).

### 3.4 Temples — STAY LOCAL, reference the shared id

Temple records stay in each server's own store, byte-for-
byte as shipped (id, religionId, factionId,
custodianFactionId, locRef, tier, contested). A temple is a
place in one world; its locRef means nothing across the
mount. What changes is only what its `religionId` RESOLVES
to: the shared registry record, loaded fresh whenever a
gate judges it (§5).

- Presence / NO_PRESENCE, temple contests (§F9 switch
  consequences, heresy contests), and holy-site STATUS are
  judged from the LOCAL temple set against the shared
  registry: "a temple of faith X in faction F" is a local
  scan (as shipped: `templesOfFaction`, `hasTempleOfFaith`)
  whose religion ids now resolve globally. A temple on the
  other server never satisfies THIS server's presence gate —
  §4.
- Rededication (§F9) and trophy rededication (§F4/§F13.9)
  rewrite the LOCAL temple's religionId and transactionally
  update the shared holy-site lists of both faiths (old and
  new), under rule 3 — the one temple act with a registry
  write, named as such.
- **Per-server temple summary (the one new shared file
  class):** each server publishes `registry/summaries/
  <server>.yml` — for each religion id: this server's temple
  count by tier, cathedral count, and founding-temple
  presence — rewritten (atomic rename, single-writer: its
  own server only, no lock, no revision protocol beyond a
  `written-at` stamp) whenever its local temple set changes
  and on each daily cycle. This is NOT a cached copy of a
  shared figure (spine rule 5): it is a local fact (MY
  temples) published by its only knower, consumed by the
  religion-level beats (§6) that must judge "temples on
  BOTH servers" without reading another world's store. The
  other server's summary is read fresh, never merged into
  this server's own numbers.

### 3.5 What does NOT become a record

- **Faction settlements** (`FactionSettlement`: state faith,
  history, privilege, locks) stay where Brief 5 puts them.
  Faith's reads (`stateFaithOf`) resolve through the
  Factions settlement wherever it lives after Brief 5; the
  religion the settlement NAMES is a shared id. §7.4 flags
  the merge half Brief 5 owns.
- **Faith's atrocity ledger / persecution evidence (§F12)**
  stays local per server in this wave: CB evidence is
  gathered where atrocities happen, and §F11's declaration
  gate judges the DECLARING faction's evidence. A
  cross-server persecution total is a real future want and
  a named gap (§10), not a silent omission.

---

## 4. The state-faith adoption gate — per-world citizens, shared registry (Brief 5 dependency flagged)

§F9's presence condition — the incoming faith needs ≥10%
of the faction's citizens as adherents
(`switching.presence-percent: 10`) OR a registered temple
of that faith in the faction — under unitary factions:

- **The faction is one record across both servers (Brief
  5); its citizens are NOT.** A unitary faction has citizens
  in BOTH worlds — two populations, two censuses, one
  faction id. There is no merged census and this brief
  invents none.
- **The gate read, as designed:** presence is judged
  PER WORLD, on the server where the switch is attempted:
  `presenceShareOf(faction, faith)` = this world's citizens
  of this faction (local NPCs census) whose local
  `citizenFaith` names the faith (a shared id) ÷ this
  world's citizen count of the faction; the temple arm =
  a temple of that faith in this faction IN THIS WORLD
  (local temple set). The switch, if the gate passes, writes
  the faction's settlement — one unitary record (Brief 5's
  store) — so the adoption itself is instantly true on both
  servers, while the EVIDENCE for it was the attempting
  world's.
- **Why per-world evidence is right (JC-2):** the
  alternative — gate passes if EITHER world's share passes,
  judged by reading the other world's census — requires a
  cross-server citizen census Faith does not have and NPCs
  does not expose; and a faith with 40% of the faction's
  hybrid citizens and 0% of its vanilla citizens adopting
  as state faith of the whole unitary faction on the hybrid
  share alone would impose a god on a world that has never
  seen its temple. Per-world evidence keeps the gate's
  meaning ("a real foothold") where the foothold must be
  real: in the world whose leader is switching. The other
  world's remedy is the shipped one — build the temple,
  drift the citizens, switch again (the cooldown is
  Brief 5's settlement field, unchanged).
- **Dependency, flagged plainly:** this read works ONLY
  once Brief 5 makes the settlement record unitary. Until
  then (or if Brief 5 slips), 1.2.13's gate reads the LOCAL
  settlement exactly as shipped and the registry crossing
  still lands — religions and player faith do not depend on
  Brief 5; only the adoption's cross-server visibility does.
  Build order inside Wave 2: registry first, gate
  integration second, each independently shippable.

---

## 5. §F14 consistency — one stamp, both servers, no exceptions

Everything in this section is a consequence of §3.1 + spine
rule 1, stated explicitly because §F14's law is only Tyler's
law if it cannot differ by world:

- **Founder stamps.** The stamp is registry data, written
  ONCE (founding, or the §7 merge). There is no per-server
  derivation of a shared record, ever: §F14 §3's ladder runs
  in exactly two places after 1.2.13 — (a) inside the
  offline merge tool, once, for pre-§F14 records; (b) at a
  founding, as the founding write's stamp computation
  (§F14 §2). A 1.2.13 boot that finds a shared religion
  record with NO stamp key does NOT derive one: it logs
  `FOUNDER_STAMP_MISSING faith=<id>` and the gates read the
  faith as NOT founder-stamped until the merge/admin path
  writes one — §F14's own "never guessed" discipline,
  promoted to the registry (JC-3).
- **Cure availability (`CureMath.availability` →
  CURES / REFUSES_TENETS / REFUSES_FOUNDER /
  SUSPENDED_LEADER / BESTOWS) and blessing standing**
  (`BLESSES / REFUSES_TENETS / REMOVED_FOUNDER /
  SUSPENDED_LEADER`) compose from: the temple (local), the
  religion record (SHARED, loaded fresh at the rite), and
  the holder faction's leader's vampire state (Races —
  already cross-server via shared race picks). Every input
  is either local-physical or single-sourced, so the
  composed standing is IDENTICAL on both servers at the
  same moment, up to the leader gate's own liveness (§F14
  §4: read fresh at every rite, no caching — unchanged).
  The directory's per-religion and per-temple rite lines
  (§F14 §6) read the same composition on both servers.
- **Urging (§F14 §12).** Urging runs PER SERVER against
  local citizens and local temples — its population is the
  temple faction's citizens OF THIS WORLD (§3.3) — but its
  trigger (`urgingApplies(founderStamp, active)`) reads the
  SHARED stamp and the SHARED state, loaded fresh at the
  daily pass. Rate untouched: `drift.urging-percent-per-day`
  **0.5/day**, replacement-not-stacking, priest ×2 inside
  `dailyDrift` — all §F14 numbers, unmoved. A founder-
  stamped faith ACTIVE with a temple on hybrid urges on
  hybrid; the same faith with no temple on vanilla urges
  nobody on vanilla. Same law, local reach — that asymmetry
  is physical, not a divergence.
- **Bestowal / cure rites performed on either server** write
  the SHARED player record (§3.2) transactionally: the
  cured player's CURED-UNCONFIRMED state, deadline and
  curing faith exist once; the bestowed player's record
  carries no cure state on either server (§F14 §5.3). The
  citizen legs write the LOCAL citizen subrace/faith via
  the NPCs hook of that world, as shipped.
- **What Faith must still guarantee at the Races seam:**
  the seam itself (`bestowVampire`, `isVampire`,
  `vampireSinceMillis`, `hasVampireHistory`) is already
  cross-server because race picks and sire records are
  shared (Wave 1 / existing shares) — a vampire is a vampire
  on both servers today. Faith's remaining guarantees are:
  (1) the stamp read feeding the seam's context is the
  shared one (above); (2) a bestowal's sire-cooldown and
  hunger costs are paid in Races' shared state, so a sire
  cannot bestow on vanilla and again on hybrid inside the
  cooldown — Faith must not keep any per-server bestowal
  pacing of its own for PLAYERS (§F14 §13.6's NPC sire
  pacing is citizen-side and stays local with its citizens);
  (3) `blocksTurning` (the blessing read Races consumes
  fail-closed) must resolve from the SHARED player record —
  a blessing spoken on hybrid bars a turning on vanilla.
  That read becomes load-fresh like every gate read; Races'
  existing FaithHook mirror, if it caches, is superseded by
  the shared record as the source and the mirror becomes a
  read-through (named as a Races-side seam bump, §12).

---

## 6. Daily beats — what stays local, what runs once

Both servers run `runDaily` at the 04:00 Detroit beat
today. Under the registry the beats split by WHAT they
mutate:

**STAY LOCAL (run on both servers, each on its own world):**

- Citizen drift, including the §F14 urging term — mutates
  local `citizenFaith` / drift progress against local
  temples and the local census.
- Household drift, missionary fallback, returned-pilgrim
  inspiration composition — all citizen-local inputs.
- Citizen pilgrimage dispatch + confirmation dispatch
  (§F13.4/§F13.7 citizen legs) — citizens are local.
- NPC officiation pass (§F14 §13) — temples, priests and
  citizens are all local; its treasury is the local
  faction's (Brief 5 makes the TREASURY unitary — the pass
  spends through the Factions hook as shipped, and Brief
  5's store carries the consequence; flagged, not solved
  here).
- Censure accrual (§F10) — reads the local settlement +
  local war state; settlement crosses via Brief 5.
- Per-player beats for player records THIS server owns
  (§3.2): relapse staging, confirmation deadlines,
  certainty expiry.

**SINGLE-RUNNER (mutate religion-level state — owner runs):**

- **Fade check (§F6):** a faith with no temples and no
  priests for X days fades to HISTORICAL. "No temples" now
  means no temples on EITHER server: the owner server's
  pass sums BOTH servers' temple summaries (§3.4) + priest
  presence from both summaries before judging. A faith
  templeless on hybrid but cathedral'd on vanilla does NOT
  fade — the pre-registry per-server fade would have killed
  it on hybrid, which is precisely the bug class this wave
  exists to remove.
- **Heresy contest resolution / contested-temple marking**
  (§F4/§F9 consequences that write RELIGION-level state):
  the PARENT religion's owner runs contests touching its
  branches; temple `contested` flags themselves are local
  writes on the temple's own server (the temple is local) —
  the RESOLUTION (which temples, whether the heresy holds)
  is computed once by the owner from both summaries +
  local reads, and applied to local temples by each server
  on its next pass from the owner's published resolution in
  the parent record (transactional append, rule 3).
- **Religion ACTIVE transitions** generally (fade, cult
  collapse on regime change where the change is processed
  remotely, merge/syncretism state writes if the Director
  proposes them): owner only, under rule 3.
- **Prophet events — SPLIT (JC-4):** the prophet is a
  CITIZEN event (§F1: a citizen becomes a prophet), so the
  daily prophet ROLL stays per-server against the local
  census (two worlds, two citizenries — the ~1/server/month
  target of §F8 becomes ~1/world/month, and the brief names
  that rather than silently halving it). What the prophet
  DOES — founding a faith or a heresy — is a registry write:
  a founding transaction (§3.1) any server may perform under
  the lock. No single-runner is needed for the founding
  itself because creation is create-if-absent; the roll is
  local because the prophet is.

**Single-runner rule + failover:** the religion record's
`owner-server` runs its single-runner beats in its daily
pass. FAILOVER: each server stamps a heartbeat file
(`registry/heartbeats/<server>.yml`, own file, atomic
rename) every minute tick. If the owner's heartbeat is
older than `registry.owner-failover-hours` (default **26**
— one full daily cycle + margin) when the other server's
daily pass reaches a single-runner beat, the other server
CLAIMS beat duty for that cycle only: it writes a lease
record (`registry/leases/<religion-id>.yml`, create-if-
absent, expiry = this cycle) under the religion's lock,
runs the beat, logs `REGISTRY_BEAT_FAILOVER faith=<id>
owner=<server> runner=<server>`, and does NOT take
ownership — `owner-server` changes only by founding, by
the merge, or by the admin surface (§9). A lease that
exists and is unexpired = the beat is done or being done;
the second runner skips. Two daily passes in the same
minute therefore produce exactly one fade judgment.

---

## 7. Migration — the one-time merge (offline, both servers stopped, backup first)

The merge is a one-time, offline tool run (working name
`FaithRegistryMerge`, run from the Faith jar's admin main
or a standalone script in the repo — build's choice, the
PROCEDURE is the design): both servers STOPPED, both
`faith.yml` stores + both Races stores backed up to a
dated directory first, merge report written to
`registry/merge-report.txt` in the shared dir and kept
forever. No server boots on the registry until the report
exists and names zero unresolved religions (§7.5's gate).

### 7.1 Seeded religions — the collision case, unified

For each of `harvest_mother`, `deep_call`, `smiths_creed`,
`pale_vigil`:

- **One registry record per id.** Scalar fields (name,
  tenets, stance, marriage doctrine, holy text) are taken
  from the config seed definition — both servers seeded
  from the same config, so the fields are identical by
  construction; the tool VERIFIES byte-equality of the two
  copies' scalar fields and, on any divergence, takes
  VANILLA's and logs the divergence line by line (JC-8).
- **Founder:** the seed — `founderType` SEEDED, founderId
  blank — and **founder-vampire stamp FALSE, written
  explicitly** (present key, value false). Seeded religions
  are NEVER founder-stamped: there is no founding person
  who could have been a vampire (§F14 §3 rung 1, applied
  by the merge, once, forever). `pale_vigil` keeps its
  REFUSES_TENETS cure posture from its DEATH/UNDEATH
  tenets — posture is tenet math, not the stamp, and the
  merge does not confuse them.
- **State:** ACTIVE if ACTIVE on either server; HISTORICAL
  only if historical on both (a faith faded in one world
  but alive in the other is alive — §6's fade logic applied
  retroactively, once).
- **Owner:** `VANILLA` for all four (JC-8).
- **Adherents unioned:** player memberships union by player
  UUID (§7.3); citizen adherents are NOT merged — each
  world's `citizenFaith` map keeps naming the (now unified)
  id in its own local store (§3.3). Nothing about a citizen
  changes; the id they already hold simply resolves to the
  one record now.
- **Temples:** nothing moves. Each world's temples of the
  seeded faith stay in that world's store, pointing at the
  unified id they already point at. This is why the seeded
  case is the EASY collision: the ids already agree; only
  the records behind them duplicated.

### 7.2 Tyler's religion — the stamp is the merge's ONE result

Tyler's player-founded religion exists only in vanilla's
store. The merge carries it over WHOLE (every field) and
runs §F14's backfill ladder ONCE, inside the tool, against
VANILLA's Races store (the founder's world of record):
turned 2026-11-27 ≤ founded 2026-11-29 → rung 2, **stamp
TRUE, proven** — written into the registry record as
present-key true. When hybrid first boots 1.2.13 it reads
that record and Tyler's faith BESTOWS on hybrid from the
first minute, identically — there was never a hybrid-side
derivation to disagree. Owner: `VANILLA` (founding server).
The same rule covers every pre-§F14 player/NPC-founded
religion on either server: ladder runs once in the tool,
against the FOUNDING server's Races/NPCs data (citizen
founders: §F14 §3's citizen collapse — current subrace
read, else rung-5 fallback FALSE + UNRESOLVED listing);
the result is registry data from then on. Any religion the
ladder cannot prove lands FALSE + `FOUNDER_STAMP_UNRESOLVED`
in the merge report for Tyler's ruling via the §F14 admin
`founderstamp` surface — the merge never brands on
suspicion (§F14 §3's discipline, inherited verbatim).

### 7.3 Player records + the same-NAME case

- **Player membership union:** for each player UUID present
  in either store, one shared record. Declared faith: if
  both stores agree, that. If they disagree, the record
  with the LATER faith-change wins — judged by each store's
  pilgrim/faith timestamps where present, else VANILLA wins
  and the conflict is logged (JC-9). PilgrimState fields
  merge field-wise toward the MORE CONSEQUENTIAL state:
  an open cure state (CURED-UNCONFIRMED / in-RELAPSE, with
  its curing faith, cure time and stage) on either side
  beats NONE on the other — a provisional cure is never
  merged away; blessing/ward take the LATER `until`; an
  ACTIVE pilgrimage beats none (its world is named in the
  record; §3.2's hop caveat applies from day one);
  completion history unions by pilgrimage id/date.
- **Same NAME, different founders, both servers:** two
  religions, two records — SAFE because every reference in
  the stack (temples, memberships, settlements, CB
  evidence, drift targets) stores the ID, never the name;
  the name is display text and the Directory already lists
  founder + tenets beside it. Where the two foundings
  minted the SAME id (name-derived), the merge keeps
  VANILLA's record under that id and re-ids HYBRID's to
  `<id>-<short-uuid>`, remapping hybrid's LOCAL references
  (its temples, its local `citizenFaith` values, its player
  records merged above) in the same offline pass, all
  logged. Post-registry, §3.1's suffix rule makes a repeat
  impossible. The Directory on both servers shows both
  faiths; players pick by founder/tenets as they already do
  for heresies with near-identical names.

### 7.4 State-faith adoptions — flagged to Brief 5

Adoptions live in `FactionSettlement` records — FACTION
data. The merge of SETTLEMENTS (which world's adoption
wins for a faction adopted on both, history concatenation,
cooldown fields) is **Brief 5's merge, not this one**, and
this brief deliberately designs none of it. What THIS merge
guarantees for Brief 5's: every settlement's `stateFaith`
value, on either server, names an id that EXISTS in the
 unified registry after §7.1–7.3 (seeded ids unchanged;
re-ided hybrid faiths remapped in hybrid's settlement
records by THIS tool as a courtesy write, listed in the
report, because a settlement pointing at a dead id is a
Faith-shaped breakage). §F9's history lines survive as
Brief 5 merges them; Faith reads the result through
`stateFaithOf` unchanged.

### 7.5 Boot gate + rollback

- After the merge, the FIRST 1.2.13 boot on each server
  verifies: registry reachable, every local temple's
  religionId resolves, every local `citizenFaith` value
  resolves, merge report present. Failure = Faith enables
  in LOCAL-ONLY degraded mode (today's behaviour, shared
  reads off) with a console alarm — never a half-registry.
- Rollback is the backups: stop both, restore both
  `faith.yml` backups, remove the shared registry dir,
  boot 1.2.12. The merge writes NOTHING into the local
  stores except the §7.3/§7.4 remaps, and the tool lists
  every one of them in the report so the rollback knows
  exactly what it is restoring over.

---

## 8. Seams — per plugin

### 8.1 Factions (state faith read)
`stateFaithOf(factionId)` keeps its signature and its
degradation ("" when unknown). Its settlement source is
Brief 5's store; the religion it names resolves against the
shared registry for every consumer (switch gate §4, CB
evidence §F11, censure, hierarchy reads). No new Factions
hook is needed — the §F14 leader gate already composes
`byId().leader()` + `isVampire`, both unchanged.

### 8.2 NPCs (citizen adherence + priest presence)
NO seam change. `citizenFaith` stays Faith-local (§3.3);
priest presence (`priestPresent`) keeps reading the local
census + local temples — a priest is present in a WORLD.
NPCs gains one indirect fact: the faiths its citizens
adhere to now resolve to cross-server religions, so NPC
panels printing a faith name print the registry's name,
loaded fresh by Faith's existing reads. The §F14 §13.6
`injured()` optional read is untouched by this wave.

### 8.3 Races (vampire status — already shared)
No new Races method for the registry itself. The one seam
bump (§12): Races' FaithHook blessing read (`blocksTurning`)
must resolve against the SHARED player record (§5,
guarantee 3) — if Races 1.4.x's mirror caches blessing
state per server, 1.2.13's Faith side publishes the shared
record as the only source and the mirror read becomes
load-fresh; bestowal's sire pacing stays wholly in Races'
shared state (§5, guarantee 2).

### 8.4 Justice (oaths / majority faith — reflective, must not break)
Justice's `FaithHook` resolves methods ON THE FAITH PLUGIN
CLASS and reads their answers as verdict inputs (oath
faith, heresy/apostasy offense gates, state-faith tenet
checks for trial by combat). The methods that MUST keep
working, with identical signatures, on the 1.2.13 plugin
class — and now with registry semantics behind them:
- `stateFaithOf(UUID)` → the faction's state faith id —
  Brief 5's settlement, shared id space, same "" contract.
- `tenetsOf(String)` (and its fallback names
  `religionTenets` / `tenets`) → the religion's tenets —
  now answered from the SHARED record, loaded fresh, so a
  tenet set Justice reads on hybrid is the set Faith judges
  on vanilla. (If 1.2.12 does not yet expose a tenet
  accessor and Justice is reading its config supplement,
  1.2.13 ADDS `tenetsOf(String)` as a public method —
  additive, closing Justice's documented best-effort gap
  with a real answer; JC-10.)
- Any majority/faith-composition read Justice binds
  (`majorityFaithOf(UUID)`, `citizenFaithCounts(UUID)` where
  resolved) → PER-WORLD answers (§3.3), computed from the
  local census against shared ids — a majority faith verdict
  is a fact about a world's citizens and is allowed to
  differ by world; the RELIGION it names is the same
  religion. Named explicitly so nobody "fixes" a differing
  majority into a bug.

### 8.5 Crown / Artifacts / Bridge (read-only consumers)
Crown's faith-sanction input (§F13.6 ledger) and Artifacts'
relic-faith reads resolve religion ids against the shared
registry through Faith's existing public reads — no
signature changes; a relic of a faith rests in ONE world
(Artifacts is per-world physical, like temples) and §F13.2's
destination rule (§3.1) already handles the consequence.

---

## 9. Config — new keys, all in a `registry:` block

```yaml
registry:
  enabled: true                 # false = local-only degraded mode (§7.5)
  shared-dir: "shared/faith-registry"   # resolved against the server root; the bind-mount target
  server-id: ""                 # VANILLA | HYBRID — REQUIRED, no default guess: a blank/mismatched id refuses registry mode (a server that does not know which server it is must not write as one)
  lock-stale-seconds: 30        # spine rule 3: stale-lock steal threshold (steal always logged)
  lock-wait-millis: 250         # contention wait before the one revision retry gives up honestly
  owner-failover-hours: 26      # §6: heartbeat age at which the other server claims one cycle of beat duty
  summary-refresh-minutes: 15   # §3.4 temple summary republish cadence (also on any temple change)
```

Admin surface (INTERFACE LAW — text leg + console, the
§F13.11 pattern): `/faith registry status` (records,
owners, heartbeats, leases, last steals/corruptions),
`/faith registry setowner <religionId> <VANILLA|HYBRID>`
(the ownership correction surface; logged both sides),
`/faith registry verify` (the §7.5 checks on demand).
No GUI panel is built for registry internals in this wave —
the registry is plumbing, and the /faith panels already show
its RESULTS (one directory, one rite standing, both
servers) — named as parity debt with the closing release
being the first wave that adds a registry-facing player
feature, if one ever exists (JC-11).

**Numbers NOT moved (locked, restated):** urging
`drift.urging-percent-per-day` **0.5**; ward
`blessing.ward-minutes` **30** / `blessing.ward-offering`
**25**; NPC officiation presence radius **48**
(`npc-officiation.presence-radius`); §F9 presence
**10%** / cooldowns **30d / 14d**; §F13's whole table.
This brief adds timing for LOCKS and LEASES only — plumbing
constants, not game numbers.

---

## 10. Failure modes + honest gaps

- **Corrupt shared record** → gates read ABSENT (fail-closed:
  no cure, no bestowal, no join at that faith until repaired),
  `REGISTRY_RECORD_CORRUPT` logged, file quarantined by
  rename, nightly backup is the restore. A corrupt PLAYER
  record fails that player's rites closed and their beats
  skip — never a guessed reconstruction.
- **Shared mount down / one server in degraded mode** → that
  server runs local-only (§7.5): its rites judge its LAST
  LOCAL picture — which after 1.2.13 is the pre-registry
  store it no longer writes shared state into. Rites that
  need shared records (any gate reading a stamp) REFUSE
  with the registry-named reason rather than judging stale
  data. When the mount returns, the server re-verifies
  (§7.5 checks) before resuming registry mode. Divergence
  created during an outage is bounded by the refusal rule:
  degraded mode performs NO shared-state mutations, so
  there is nothing to reconcile — only local citizen/temple
  facts, which were never shared.
- **Owner down > 26h** → §6 failover runs the beats; if BOTH
  servers are down past a fade window, the fade judges on
  the first boot's daily pass with both summaries — late,
  never wrong.
- **GAP — persecution evidence stays per-server (§3.5).**
  A §F11 persecution CB assembled on vanilla does not see
  atrocities ledgered on hybrid. Accepted for this wave:
  atrocities are witnessed where they happen and the
  declaring world judges its own ledger. The fix (a shared
  per-religion evidence record under this same spine) is a
  follow-on design, not a silent TODO in code.
- **GAP — no global adherent counts (§3.3).** Any future
  feature wanting "the faith's total faithful across both
  worlds" must design a published-counts mechanism (the
  §3.4 summary pattern extended to citizens, NPCs-owned);
  1.2.13 does not smuggle one in.
- **GAP — active pilgrimage server hop lapses the journey**
  (§3.2, JC-7). Physical honesty over record portability.

---

## 11. Test pins (numbered; pure-logic first, both variants)

1. **Codec round-trip:** religion record with envelope
   (revision/writer/owner/holy-sites) + present-true,
   present-false stamps round-trips; a record file MISSING
   the stamp key reads as gate-absent + corruption-flagged,
   never as derived.
2. **Revision discipline:** mutation with a stale revision
   aborts, reloads, retries ONCE, then fails; two writers
   racing one record produce exactly one success + one
   honest failure — never two successes at one revision.
3. **Lock steal:** a lock older than
   `registry.lock-stale-seconds` is stolen and logged; a
   younger lock is not; the stolen-from writer's pending
   write fails its revision check afterward.
4. **Atomicity:** a temp file without rename is invisible to
   readers; a torn record file reads corrupt (§10), never
   half-parsed.
5. **Owner law:** structural writes by the non-owner are
   refused; transactional writes by either server succeed
   under rule 3; ownership transfer on a player record rides
   the rite write that causes it.
6. **Seeded merge:** the four seeded ids unify to one record
   each; scalars verified equal (divergence → vanilla +
   logged); stamp present-FALSE on all four; state ACTIVE
   if active on either side; adherent union by UUID.
7. **Stamp-once:** Tyler's-religion fixture (founded after
   turning, vanilla-only) merges to stamp TRUE via rung 2;
   a cured-before-founding fixture resolves via rung 4; an
   unknowable fixture lands FALSE + UNRESOLVED; NO boot
   path re-derives any merged stamp.
8. **Same-name merge:** two player faiths, same name,
   different founders, same minted id → vanilla keeps the
   id, hybrid's is re-ided and its local references
   (temples, citizenFaith, player records) remap; same
   name with differing ids → both records untouched.
9. **Player merge precedence:** conflicting declarations
   resolve by later timestamp (vanilla on tie, logged); an
   open cure state on either side survives the merge; the
   later blessing/ward `until` wins.
10. **§F14 identity:** `CureMath.availability` and blessing
    standing composed from a SHARED record fixture return
    identical standings for both server contexts across the
    posture × stamp × leader matrix (the §F14 availability
    pins, re-run against registry reads).
11. **Urging trigger:** `urgingApplies` reads the shared
    stamp + state; a stamped faith with a temple on ONE
    server urges only that server's citizens; rate composed
    at 0.5, unmoved.
12. **Presence gate (§4):** share computed from the LOCAL
    census + shared ids; the other world's temples/citizens
    never satisfy this world's gate; the temple arm reads
    the local temple set only.
13. **Fade single-runner:** owner judges fade from BOTH
    summaries (temple on the other server blocks the fade);
    a live lease blocks the second runner; failover at
    heartbeat age > `owner-failover-hours` claims exactly
    one cycle and does not move `owner-server`.
14. **Holy-site split:** the shared site list reads
    identically on both servers; `destinationsFor` offers
    only this-server sites as declare targets.
15. **Justice seam:** `stateFaithOf` + `tenetsOf` resolve on
    the plugin class with the shipped signatures and return
    registry-backed answers; `majorityFaithOf` stays
    per-world.
16. **Degraded mode:** registry unreachable at boot →
    local-only, shared-state mutations refused with the
    registry reason, citizen/temple local function intact;
    mount return triggers re-verify before registry mode
    resumes.

---

## 12. Version plan

- **Faith 1.2.13** (both variants) — this design, complete:
  registry store + spine machinery, record migrations,
  gate/rite read-through, beat split + failover leases,
  temple summaries, admin surfaces, §8 seam guarantees.
  SPEC: **§F15** chapter written at build time, quoting
  Tyler's "Finish it all" order of 2026-11-30.
- **Sibling seam bumps this design names:**
  - **Races** (next patch after 1.4.9, number at its build):
    `blocksTurning` / blessing mirror read-through to the
    shared player record (§8.3) — ONLY if the shipped mirror
    caches per-server; if it already resolves live against
    Faith, no bump and the build report says so.
  - **Justice** (patch, number at its build): none required —
    §8.4 is a Faith-side guarantee. If `tenetsOf` must be
    ADDED on the Faith class, it lands inside 1.2.13 and
    Justice picks it up with no Justice release at all.
  - **Factions / NPCs:** no bump. Brief 5 owns the settlement
    crossing; §4's gate integration ships inside 1.2.13
    against whatever settlement store is live, degrading to
    local settlements until Brief 5 lands (§4 dependency).
- **Sequencing inside Wave 2:** §F14 (1.2.12) lands FIRST
  (the registry must carry the stamp as a born field, not
  retrofit it); the offline merge runs in the 1.2.13 deploy
  window with both servers stopped; 1.2.13 boots vanilla
  first (registry owner of the seeds), verifies (§7.5),
  then hybrid.

---

## 13. JUDGMENT CALLS — every recommendation, each reversible

- **JC-1 — Citizen adherence stays LOCAL.** Citizen faith,
  drift progress and NPC sire stamps remain in each server's
  own Faith store; only the religion ids they name are
  shared. Citizens are per-world; sharing their records buys
  risk, not reads. *Reversible by:* a future design moving
  `citizenFaith` into per-citizen shared files — no consumer
  in this wave needs it.
- **JC-2 — §F9 presence evidence is PER-WORLD.** The
  adoption gate judges the attempting world's citizens and
  temples against the shared registry; the adoption itself
  is unitary via Brief 5. *Reversible by:* an NPCs-published
  cross-world census, if one is ever built.
- **JC-3 — A shared record with no founder stamp is NEVER
  derived at boot.** It reads not-stamped + logs
  `FOUNDER_STAMP_MISSING` until the merge/admin path writes
  one. *Reversible by:* re-admitting §F14's ladder as a
  boot-time derivation for shared records (not recommended:
  it reopens the two-derivations problem).
- **JC-4 — Prophet ROLLS stay per-server; only the founding
  is a registry write.** §F8's ~1/month becomes ~1/world/
  month. *Reversible by:* a shared prophet-rate lease if
  Tyler wants the global rate halved back.
- **JC-5 — Founding ids gain a random suffix ONLY on
  collision.** Existing id shapes are untouched; the suffix
  exists solely to make same-name foundings un-collidable.
  *Reversible by:* suffixing every new founding id.
- **JC-6 — Holy sites are global facts, local destinations.**
  The other world's sites display (world-marked) but are
  never declare targets from the wrong side. *Reversible
  by:* a cross-world pilgrimage design, if one is ever
  wanted — §F13's honest-travel law argues against it.
- **JC-7 — An active pilgrimage LAPSES on server hop** under
  §F13.3's existing displacement rule; the registry carries
  the record, not the road. *Reversible by:* a hop-aware
  travel cause in §F13, Tyler's call as R50's author.
- **JC-8 — Vanilla is canonical for the seeded merge**
  (scalar divergence → vanilla wins, logged; all four seeds
  owned by VANILLA). Vanilla is Tyler's founding server and
  the registry's first boot. *Reversible by:* re-running the
  merge choices from the kept backups + report.
- **JC-9 — Conflicting player declarations: later timestamp
  wins, vanilla on a tie (logged).** *Reversible by:* the
  merge report lists every conflict for manual correction
  via the shipped join/leave surfaces.
- **JC-10 — `tenetsOf(String)` is ADDED to the Faith plugin
  class if 1.2.12 lacks it,** closing Justice's best-effort
  tenet read with a registry-backed answer, additively.
  *Reversible by:* nothing to reverse — additive only.
- **JC-11 — No GUI panel for registry internals in 1.2.13;**
  admin text/console surfaces only, named here as parity
  debt against the first registry-facing player feature.
  *Reversible by:* building the panel in any later wave.
- **JC-12 — Failover threshold is 26 hours and beat duty is
  claimed per-cycle, never as ownership.** Ownership moves
  only by founding, merge, or `/faith registry setowner`.
  *Reversible by:* the two config keys
  (`registry.owner-failover-hours`) and the admin surface.
