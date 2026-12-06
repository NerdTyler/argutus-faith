# The Vampire Church — cure refusal + bestowal (DESIGN ONLY)

**Rulings:** Tyler, 2026-11-29 17:33 EST ("Does it make sense for
vampire created religions or led factions to allow curing of
vampires — Imo no") and 17:38 EST ("Also, allow vampire churches
to instead bestow vampirism"). Build order "Make it work" 17:51
EST. This brief is the implementation design; no code is written
by it, and neither SPEC is edited yet.

**Build shape in one line:** Faith **1.2.6** + Races **1.4.9**
(1.2.5 became the pre-deploy fix wave after this brief was
first drafted; the renumber changes nothing else here), built
on the release train's trees, in the post-train wave alongside
§68/§69. New law lands as FAITH-SPEC **§F14** with a
cross-reference subsection in the Races SPEC's vampire-overlay
chapter. The Races repo keeps no design-docs folder (SPEC +
README only), so this brief lives here alone and the Races
side is specified from here.

**Rulings update (2026-11-29 18:09–18:10 EST):** Tyler ruled
on §10's questions — Q1 and Q2 CONFIRMED, Q4 confirmed by
silence, and Q3 **superseded twice in two minutes**: the
anti-vampirism blessing is REMOVED under vampire law and
REPLACED with an undead-related blessing in the same slot.
The full record, the blessing-slot settlement, and the ward
blessing Tyler ordered in the same breath are in **§11**;
where §4 or §10 still show the pre-ruling text, §11 governs
and the old text is marked superseded, not silently edited.

**GO (2026-11-29 18:16 EST):** Tyler — *"do it, with the
churches urging conversion among its npcs."* The package
builds as designed (Faith 1.2.6 + Races 1.4.9, post-train
wave), plus one mechanic ruled in the same sentence: a
vampire church is not a passive altar — its priests actively
proselytize the citizens around it. The urging mechanic is
designed in **§12** and joins §F14 with the rest of the law.

**Amendment (2026-11-29 18:19 EST):** Tyler — *"npcs are
allowed if no players present."* The officiant law is
amended: an NPC PRIEST citizen may officiate a rite when no
player is present to do it. Until this ruling, every shipped
rite method takes a `Player` officiant and a priest citizen
is presence-only (§13.1 verifies this against the code). The
amendment is designed in **§13** — scope per rite, the
presence definition, the daily rite pass, the treasury rail,
NPC sire pacing — and joins §F14 with the rest of the law.
Where §5's flows describe a player officiant, they stand for
the player path; §13 adds the second pair of hands, it does
not move the first.

---

## 0. The law, restated exactly as it will be implemented

1. **A religion founded by a vampire never performs the cure.**
   The founder's state is stamped at founding and the stamp is
   permanent for that religion — it does not lift if the founder
   is later cured elsewhere. At that religion's temples the cure
   rite REFUSES (a refusal, not a price).
2. **A faction led by a vampire does not allow curing in its
   churches while that leadership stands.** This gate is LIVE:
   it reads whoever leads now, and lifts the day a non-vampire
   leads.
3. **A vampire church instead BESTOWS.** A temple of a
   vampire-founded religion offers the mirror rite: turning a
   willing recipient, officiated at the temple, the officiant
   standing as sire, governed end to end by the existing
   deliberate-turning consent law.
4. **Vampirism stays reversible.** Nothing here touches the
   cure's existence — only which churches perform it. A member
   of a vampire church or a vampire-led faction who wants out
   travels to a foreign, non-vampire church. The journey to a
   willing church was already the ordeal (Races SPEC); this law
   makes the journey real.
5. **The anti-vampirism blessing is removed under the same
   law** (Tyler, 18:09 EST, §11.2): a vampire church does not
   bless against vampirism — founder-stamped religions never
   offer the blessing; a vampire-led holder suspends it while
   that leadership stands. Everywhere else it stands exactly
   as shipped, the standing defense against accidental
   turning.
6. **The blessing slot is not left empty** (Tyler, 18:10 EST,
   §11.3–11.4): where the blessing is removed, the church
   speaks the ward in its undead form — the **Mantle of the
   Dead** — and every church may speak the ward in its plain
   form. One rite, two forms, one mechanic: for a while, the
   hostile world does not trouble the blessed.
7. **A vampire church urges conversion** (Tyler, 18:16 EST,
   §12): its priests proselytize the citizens of the faction
   that holds its temples, on the shipped drift rails, at a
   strengthened rate — sustained pressure that moves citizens
   toward the vampire faith, and so toward willingness at the
   rite. Urging moves hearts over time; it never overrides
   consent. The rite's willingness evaluation is untouched.
8. **NPC priests may officiate when no player is present**
   (Tyler, 18:19 EST, §13): a PRIEST citizen of a temple's
   faith may work that temple's citizen rites — bestowal at
   a vampire church, the cure at a curing church — when no
   player stands at the temple to do it. The church serves
   its citizens when no player is there to serve them.
   Officiation changes whose hands work the rite, never who
   must agree to it: every willingness axis, availability
   standing, and consent rule in §§4–5 binds the NPC
   officiant exactly as it binds a player.

## 1. Grounding — what the code already does (verified 2026-11-29)

- **The cure is Faith's.** `FaithManager.performCure(Player,
  Player)` and `performCureOnCitizen(Player, UUID)` run one
  envelope: temple near the patient (`cure.temple-radius` 16),
  officiant standing at a temple (the 1.2.3 parity envelope),
  tier by vampirism age (`CureMath.tierForAge`: SHRINE ≤1d,
  TEMPLE ≤30d, CATHEDRAL older; citizens fixed at TEMPLE),
  tenet posture (`CureMath.posture`: UNDEATH/DEATH → REFUSE,
  SUN → MISSION ×0.5, else STANDARD), `priestPresent`, offering
  paid by the patient (players) or the officiant (citizens),
  deposited into the temple faction's treasury, then
  `races.cureVampire(...)`, Theocracy prestige, and the §F13.7
  CURED-UNCONFIRMED mark. Refusals are `"FAILED: ..."` strings
  and `CURE_REFUSED` events — the two new gates slot into this
  exact shape.
- **Religions already record their founder.** `Religion`
  carries `founderType` ("PLAYER" / "NPC" / "SEEDED"),
  `founderId` (the founding player's UUID for player foundings
  — both `/faith found` and the hub pass it), and `createdAt`,
  all persisted through the record's map codec. Nothing reads
  the founder's race today.
- **Faith already reads everything the leader gate needs.**
  `FactionsHook.FactionInfo` exposes `leader()` (UUID) and
  `byId(UUID)`; `RacesHook` exposes `isVampire(UUID)`. The live
  gate is a composition of two existing hook reads — **no new
  Factions hook is needed.**
- **Temples know their holder.** `Temple` carries `factionId`
  (the registering faction; offerings deposit there) and
  `custodianFactionId` (the current holder after conquest /
  occupation, defaulting to `factionId`).
- **Turning is Races', behind one grant door.**
  `RaceManager.grantSubrace(uuid, VAMPIRE, source, sire,
  accidental)` is the only grant path; `GrantSource` today is
  {SELECTION, TURNING, MOD_HOOK, ADMIN, MIGRATION,
  ACCIDENTAL_FEEDING, RELAPSE, RITUAL}. Door 2 consent:
  `createOffer` / `offerOf` with a 60s expiry, the target's
  prompt discloses the trait consequences incl. the
  signature-slot override, accept runs `beginTurning` (period
  default 20 min), decline is unpunished. Door 4 (the Rite of
  the First Night) is the precedent for an **instant rite
  grant**: confirm → offerings consumed → `grantSubrace(...,
  RITUAL, self)` at once, no turning period.
- **Citizens' subrace is an NPCs field**, written through
  `NpcsHook.setCitizenSubrace(id, "VAMPIRE" | "")` — the same
  write Races' citizen turning and Faith's citizen cure use.
  Citizens carry no Races lineage.
- **The blessing already bars turning.** Faith owns blessing
  state (`blessingActive` / `citizenBlessingActive`); Races
  reads it fail-closed for Door 4 (`FaithHook.blocksTurning`).
  A blessed person cannot be turned by any door.
- **Drift is citizen machinery.** `addCureDriftStep(citizenId,
  faith, points)` accumulates progress toward a faith
  (100 = conversion); the cure delivers its step 50 at the
  rite + 50 on confirmation (§F13.7 split). Players declare
  their own faith (§F6) and have no mechanical drift.

## 2. The founder stamp

**Data.** `Religion` gains one persisted field:
`founder-vampire` (boolean, map codec, absent = *not yet
derived* — see §3). Read as `founderVampire()`.

**Stamped at founding, in the manager.** `foundReligion(...)`
is the one founding path both legs call; the stamp is computed
there, at the moment of founding, from the founder's CURRENT
state:

- `founderType == "PLAYER"` → `races.isVampire(founderUuid)`
  (the Races read covers both the subrace and a legacy
  standalone-Vampire record). If the Races hook is unavailable
  at that moment, the founding still succeeds and the field is
  left *absent* — derivation (§3) picks it up on a later boot
  rather than guessing.
- `founderType == "NPC"` with a citizen founderId (prophet
  heresies, `spawnHeresy`) → the citizen's vampire read
  (`NpcsHook.citizenById(id).vampire()`).
- Seeded religions and the Cult of the State
  (`foundStateCult` builds its record directly, founderType
  "NPC", founderId "") → **never founder-stamped.** A cult has
  no founding person; it is governed by the live leader gate
  (§4) instead. Named, deliberate.

**Permanence.** The stamp is a founding fact, like `createdAt`.
No code path ever recomputes it for a record that carries it.
A founder cured the next day changes nothing; a founder turned
the next day stamps nothing. This is Tyler's "created by a
vampire" — a fact about the creation, not a live status.

## 3. Backfill — religions that already exist

The law ships into worlds where religions were founded before
the stamp existed — Tyler's own (founded 2026-11-29 on vanilla,
by Tyler, while a vampire) first among them. On first load
under 1.2.6, every religion whose stored record **lacks** the
`founder-vampire` key is derived once, by this ladder, and the
result is persisted. Derivation runs only when the hook a rung
needs is actually available; if Races is absent at that boot
the record stays un-derived (and reads as not-vampire-founded
to the gates, §4) until a later boot derives it — never guessed
false out of a missing hook.

1. **No founder person** (SEEDED, or blank founderId) →
   **false.** There is nobody who could have been a vampire.
2. **Founder currently a vampire, turned on or before the
   founding** (`isVampire(founder)` and
   `vampireSinceMillis(founder) <= createdAt`) → **true,
   proven.** (Tyler's religion lands here: turned 2026-11-27,
   founded 2026-11-29.)
3. **Founder currently a vampire, turned after the founding**
   (`vampireSinceMillis > createdAt`) → **false, proven** —
   with one ambiguity: a founder who was a vampire at founding,
   was cured, and was re-turned after also presents this way
   (the cure clears `vampireSince`; the re-turn restarts it).
   Rung 4 exists for exactly this shadow.
4. **History check** (needs one additive RacesHook read,
   §7): if the founder has vampire history (`hasVampireHistory`
   — the sire-line record Races already keeps) and their
   lineage turning time predates `createdAt` → **true.**
   A cured founder whose turning predates the founding is
   proven by the lineage even though the subrace is gone.
5. **Unknowable** (founder has vampire history but no datable
   turning before the founding, or the history seam is
   unavailable) → **fallback: stamp FALSE, and list the
   religion as UNRESOLVED** in the boot log and the Faith event
   log (`FOUNDER_STAMP_UNRESOLVED faith=<id> founder=<id>`).

**Why the fallback falls toward false.** The stamp is
permanent and one-directional: a false stamp brands a faith
forever, with no in-game act that can lift it. A false
negative leaves the world exactly as it is today and can be
corrected by ruling. We do not brand on suspicion. An admin
surface corrects the record: `/faith founderstamp <religionId>
<vampire|mortal>` (admin permission, text leg — the §F13.11
precedent for admin/RCON text surfaces in this plugin), which
sets the stamp and logs `FOUNDER_STAMP_SET`. (Flagged for
Tyler as a cuttable extra in Q2's shadow — the unresolved list
is the load-bearing part.)

Citizen-founded records (NPC founderType with a citizen id)
derive from the citizen's CURRENT subrace read only — citizens
keep no `vampireSince`, so rung 2/3 collapse to: citizen is a
vampire now → true; otherwise unknowable → the rung-5
fallback. Prophet heresies are the only realistic members of
this class.

## 4. Cure refusal — the two gates

**One availability read, one home.** A new pure function
(working name `CureMath.availability(...)`, composed in the
manager from the reads below) returns the temple's rite
standing, and EVERY surface — the cure methods, the directory,
the hub panels — reads it. Nobody re-derives the gates.

```
enum RiteStanding {
  CURES,               // willing church, as today
  REFUSES_TENETS,      // today's posture REFUSE (UNDEATH/DEATH)
  REFUSES_FOUNDER,     // gate (a): vampire-founded religion
  SUSPENDED_LEADER,    // gate (b): holding faction is vampire-led
  BESTOWS              // vampire church: bestowal offered, cure refused
}
```

**Gate (a) — the religion.** In both cure methods, beside the
existing posture check: if `religion(temple.religionId())`
carries the founder stamp → refuse, event
`CURE_REFUSED ... reason=FOUNDER_VAMPIRE`, message in the
existing shape: *"<faith> will not cure vampirism — it is a
vampire's church, founded by one of the blood. Its rite runs
the other way."* A vampire-founded faith whose tenets are also
UNDEATH/DEATH reports the FOUNDER reason (the truer one; the
tenet refusal remains for non-vampire faiths).

**Gate (b) — the faction, scoped.** The gate reads the faction
that **holds the temple**: `custodianFactionId` (falling back
to `factionId` when no custodian is recorded). If that
faction's current leader (`FactionsHook.byId(...).leader()`)
is a vampire (`RacesHook.isVampire(leader)`) → refuse, event
`CURE_REFUSED ... reason=LEADER_VAMPIRE`, message: *"The
churches of <faction> do not cure while <leader>'s kind rules
them."* Evaluated fresh at every rite — no caching, no record:
leadership changes flip it the moment they happen. If Factions
is unavailable, or the faction has no leader, the gate is open
(vampire leadership cannot be proven; the rite's other gates
still apply).

Scope readings considered and **rejected**:
- *The patient's faction* (a vampire-led faction's members
  cannot be cured anywhere): extraterritorial — it would
  punish the one act the law wants to preserve, fleeing to a
  foreign church, and no foreign altar can be made to enforce
  another faction's house rule. Tyler's words are about what a
  faction **allows** — in its own churches.
- *The officiant's faction*: the officiant is already gated by
  `priestPresent`; the house's rules govern the house's altar.
  Where a visiting priest officiates at someone else's temple,
  it is the temple-holder's law that is being exercised.
- *The religion's state-faction / every temple of the state
  religion wherever it stands*: the religion-level refusal is
  gate (a)'s job, and it is total. Gate (b) is political, and
  politics is territorial — the temple's holder is the
  jurisdiction every other temple rule in the code already
  keys on (offerings, priest fallback, directory government).

**Order of checks** inside the cure methods: temple →
officiant envelope → patient-is-vampire → tier → **gate (a) →
gate (b)** → tenet posture → priest → offering. The new gates
sit before the offering moves, like the posture refusal: a
refused rite never touches money.

**The blessing — SUPERSEDED, see §11.2.** As first drafted,
this paragraph left the blessing untouched (the 17:33/17:38
rulings named curing only) and flagged it as Q3. Tyler settled
Q3 at 18:09–18:10 EST: under vampire law the anti-vampirism
blessing is **removed** on these same rails — founder-stamped
religions never offer it, vampire-led holders suspend it — and
the slot is **replaced** with an undead-related blessing. The
blessing's standing joins the availability reads (§11.2);
everywhere vampire law does not reach, the blessing stands
exactly as shipped.

## 5. Bestowal — the mirror rite

**Where it is offered.** At a temple whose religion carries
the founder stamp — full stop. Not at temples of other faiths
in vampire-led factions (the parked reading; Q1 asks Tyler to
confirm). Tenet posture does not gate bestowal: the stamp
governs, so a vampire-founded faith of any tenet mix bestows.

**Tier and price.** A bestowal has no vampirism age to scale
(the recipient carries none), so the tier is fixed at
**TEMPLE** — the citizens'-cure precedent for the
no-onset-record case. The offering prices on the cure table's
**MISSION row**: `CureMath.cost(baseCureCost(TEMPLE), MISSION,
multiplier)` — bestowal is the vampire faith's mission work
exactly as curing is the Sun faith's. New config block so the
rite tunes independently:

```yaml
bestowal:
  cost: 100            # TEMPLE-tier base, before the mission multiplier
  mission-multiplier: 0.5
```

The recipient pays (players) / the officiant pays (citizens) —
the cure's payment rails, unchanged; the offering deposits
into the temple faction's treasury through the same
`depositOffering`.

**Officiant = sire, with sire's gates.** The officiant must
themselves be a vampire (`races.isVampire(officiant)`), on top
of the cure envelope (temple near recipient, officiant at a
temple, `priestPresent`). A non-vampire priest of a vampire
faith can witness but cannot bestow — there is no blood to
give. Tyler's parenthetical is the design: the officiant
**stands as sire**, and the lineage records exactly that.

### 5.1 Player flow — consent, end to end

Faith-side pending offer, Races-side grant. The offer/accept
shape replicates Door 2's four consent elements — recipient
acceptance, informed disclosure before commitment, unpunished
refusal, expiry — while the grant itself flows through Races'
ONE grant door. It deliberately does **not** route through
Door 2's offer/beginTurning machinery: that machinery's sire
is a field-sire paying a bite's costs over a 20-minute turning
period, and its pending state would strand the rite's money
and records across two plugins for the length of the period.
Door 4 already establishes the shape this rite follows: a
temple rite grants **at once**, on confirmed consent.

1. Officiant invokes the rite (hub Bestow panel click, or
   `/faith bestow <name>`). Manager checks, in order: Races
   hook + bestowal seam available → temple envelope →
   religion stamped → priest present → officiant is a vampire
   → recipient not already a vampire → recipient has no open
   cure state (§5.3) → recipient not blessed
   (`blessingActive` — the blessing bars the sickness taking
   root; it must lapse first, the Door 4 precedent) → offering
   quoted (not yet charged).
2. The manager records a **pending bestowal** (recipient →
   officiant, temple, faith, amount, expiry 60s — the
   TurningOffer shape) and the recipient is prompted: a Faith
   hub confirm view (Accept / Decline, lore carrying the Door 2
   disclosure in substance — the trait consequences and the
   signature-slot sentence: *"Becoming a vampire replaces your
   <base race> skill with Summon Thrall for as long as you
   carry the subrace"*) and, in text, *"The priest of <faith>
   offers you the gift at the <tier> of <faith> — /faith
   bestow accept, or /faith bestow decline."*
3. **Decline / expiry:** the pending record dies, nothing is
   charged, nothing is recorded against the recipient —
   refusal is never punished (Door 2 law). A `BESTOWAL_DECLINED`
   event names the faith and the decliner for the log only.
4. **Accept:** the manager charges the offering (recipient's
   Vault; failure to pay = the rite fails before any grant),
   then calls the Races seam (§7) `bestowVampire(recipient,
   officiant)`. Seam false → full refund, the cure's
   refund-on-failure pattern. Seam true → deposit the offering
   to the temple treasury, event
   `BESTOWAL faith=<id> recipient=<name> sire=<officiant>
   temple=<tier> offering=<n>`, result lines to both parties.
   The grant lands through `grantSubrace(..., BESTOWAL,
   officiant)` — lineage sire = officiant, progeny counts,
   Annals, and the SubraceGrantedEvent all follow from the one
   door, as for every other grant.

### 5.2 Citizen flow — the cure's willingness rule, mirrored

`performBestowalOnCitizen(officiant, citizenId)` mirrors
`performCureOnCitizen` part for part (TEMPLE tier, officiant
pays, unlocated citizen stands at the officiant's temple),
with willingness inverted along the cure's own axis — the
citizen's **own faith's posture toward the condition**:

- Own faith **is the bestowing faith**, or its posture is
  REFUSE-class (UNDEATH/DEATH — the faith embraces the
  condition) → the citizen **accepts**.
- Own faith's posture is **MISSION** (SUN — the faith whose
  mission is curing this) → the citizen **refuses**:
  *"<name> refuses the gift — their faith exists to cure this,
  not to bestow it."*
- Otherwise (STANDARD faith, or faithless) → the citizen is
  brought willingly, the cure's standing treatment of
  non-refusing citizens. The street-turning disposition roll
  (`SubraceLogic.citizenDisposition` — traits, flee/report)
  belongs to Door 2's field path and is **not** imported: a
  temple rite is a presented, officiated act, and the task's
  law for citizens here is the cure's rule.
- A **blessed** citizen (`citizenBlessingActive`) refuses —
  the blessing bars it, as for players.

The write is `npcs.setCitizenSubrace(citizenId, "VAMPIRE")`;
false → refund (cure pattern). Citizens carry no sire line —
the Faith event (above, `citizen=` form) is the record, as
with the citizen cure.

### 5.3 Interaction with the cure machinery (F13.7 / R49)

**A bestowed vampire owes nothing.** No CURED-UNCONFIRMED
state, no confirmation pilgrimage, no deadline, no relapse —
those exist because a cure is provisional; a bestowal is not
a cure running backwards, it is a turning, and turnings
(Doors 2 and 4) have never owed a road home. The bestowed
vampire is a vampire full stop; if they later seek a cure,
that cure enters §F13.7 normally, at whatever church will
have them.

**One gate the machinery does force:** bestowal **refuses** a
recipient with an **open cure state** — CURED-UNCONFIRMED, or
in RELAPSE at any stage. Their subrace is currently lifted
under a provisional cure that Faith's own daily driver is
tracking toward confirmation or staged restore; granting a
fresh subrace underneath it would corrupt the relapse record
(the stage-4 restore and the split-step drift both assume the
record they were written against). Refusal line names the
road they are already on. (A CURED-CONFIRMED person has no
open state and may be bestowed like anyone else — re-turning
after a confirmed cure is ordinary law: "the cured may be
RE-TURNED later.")

### 5.4 What the bestowal writes

- **Lineage (players):** a normal deliberate-turning entry —
  sire = the officiant, `when` = the rite, `cured=false`,
  `accidental=false`, `ritual=false` — plus a new marker
  `bestowed` (LineageEntry field + RaceStore codec field
  `lineage-bestowed`, round-tripped like the RITUAL marker),
  so `/race status` and the hub lineage line can read
  "(BESTOWED — temple rite)" beside the ACCIDENTAL and RITUAL
  markers. Progeny counts include the bestowed (they are the
  officiant's progeny in truth).
- **Grant source:** `GrantSource.BESTOWAL` joins the enum —
  the complete list of doors stays complete and honest;
  SubraceGrantedEvent consumers see the rite for what it is.
- **Faith drift (citizens):** the full step at the rite —
  `addCureDriftStep`'s machinery (generalized to a drift-step
  call) delivers **100 points toward the bestowing faith**,
  not the cure's 50. Reason: the cure splits its step because
  the cure is provisional — half the gift waits on the road
  home. A bestowal has no road home and no second delivery
  point; withholding half forever would make the rite's drift
  strictly weaker for no law's sake.
- **Faith drift (players):** none, deliberately. Players
  declare their own faith (§F6); no rite moves a player's
  declared faith mechanically, the cure included (its player
  drift is the split-step's narrative, delivered to citizens'
  records). The bestowal's result line tells the recipient
  they may `/faith join <faith>` — their choice, as always.
- **Events:** `BESTOWAL` / `BESTOWAL_CITIZEN` /
  `BESTOWAL_DECLINED` in the Faith event log (visible via
  `/faith events`), mirroring the CURE event family.
- **No prestige.** The Theocracy cure bonus prices *curing* in
  a theocracy's churches; no ruling extends any Crown input to
  bestowal, and none is invented.

### 5.5 Sire economics

Through the seam, the officiant pays the sire's standing
costs as Races defines them — the hunger cost
(`subrace.turning.sire-hunger-cost`, paid from the officiant's
food level inside the seam, where Races' config and
`SubraceLogic` live) and the sire cooldown stamp
(`subrace.turning.cooldown-seconds`). A church bestows at the
pace of its priests' blood, not at the pace of its offering
box; the rite cannot be milled. (Q4 flags the alternative —
temple rites exempt — for Tyler.)

## 6. The directory

The Races SPEC's directory law ("the FAITH DIRECTORY lists
which churches perform cures + their government") extends by
the same sentence's logic: **a vampire church advertises
bestowal, never cure.** Both directory legs read the one
availability function (§4):

- **Per religion** (GUI Directory item lore; `/faith list`
  line): a rites line — `Rites: cures vampirism` /
  `Rites: does not cure (tenets)` / `Rites: BESTOWS vampirism
  — a vampire's church; never cures`. (The leader gate is
  per-temple, not per-religion, so it does not appear here.)
- **Per temple** (GUI Temples page; `/faith temples` line):
  the temple's rite advertisement from its standing —
  `cures vampirism` / `bestows vampirism` /
  `cures suspended — <faction> is vampire-led` — **plus the
  holding faction's name and government**, which the SPEC
  sentence asks for and the current text leg does not print
  (it prints raw faction UUIDs today; the rite line resolves
  name + government through the Factions hook when available
  and degrades to the UUID when it is not).
- **Hub panels:** the Cure panel gains a header line naming
  the standing of the temple the officiant stands at when it
  is not CURES (today the refusal arrives only at click time);
  the Bestow panel exists only where bestowal is possible and
  says why when it is not (no stamped temple near / officiant
  not of the blood). Click behavior and the manager envelope
  are unchanged — the panels report the same read the rite
  will run.
- **Blessing + ward lines (§11):** the same directory legs
  carry the blessing's standing (`blesses against the
  sickness` / removed / suspended, §11.2) and the ward's form
  at each temple (`speaks the Ward` / `speaks the Mantle of
  the Dead`, §11.4), and the Bless panel's header follows the
  Cure panel pattern for both. One availability family, read
  by every surface — no surface re-derives any of it.

## 7. Hooks — what exists, what is added (additive only)

| Seam | Status |
|---|---|
| Faith → Factions `byId().leader()` | **exists** — the leader gate needs nothing new |
| Faith → Races `isVampire(UUID)` | **exists** — founder stamp, leader gate, officiant/recipient checks |
| Faith → Races `vampireSinceMillis(UUID)` | **exists** (optional today) — backfill rungs 2–3 |
| Faith → Races `hasVampireHistory(UUID)` | **ADD** — public on RaceManager today; RacesHook resolves it in its own try/catch like `restoreVampire`; absence degrades backfill rung 4 to the fallback, nothing else |
| Faith → Races `hasRace(UUID)` | **ADD (optional)** — public on RaceManager; bestowal pre-check (recipient needs a base race); absence = skip the pre-check, the seam decides |
| Faith → Races `bestowVampire(UUID recipient, UUID sire)` | **ADD — the one new Races method (1.4.9).** On RaceManager: refuses (false) when the recipient already carries the subrace, has no base race, has a turning already in progress, or is blessed (Races' own FaithHook read, fail-closed per its 1.4.6 discipline); refuses when the sire cannot pay the hunger cost; otherwise pays the sire cost, stamps the sire cooldown, and grants through the one door as `grantSubrace(recipient, VAMPIRE, BESTOWAL, sire)` with the `bestowed` lineage marker. Faith resolves it in its own try/catch exactly like `restoreVampire`: an older Races without the seam = **bestowal OFF with a console note, cure and everything else unaffected** (the house degradation pattern) |
| Faith → Npcs `citizenById().vampire()`, `setCitizenSubrace` | **exist** — citizen stamp derivation + citizen bestowal |
| Races → Faith | **no change** — bestowal needs no new Faith read from Races; the seam's blessing check uses Races' existing FaithHook |

No signature anywhere changes. Every addition degrades the
way the house's optional seams already degrade.

## 8. Parity surfaces (from birth, both legs, one manager path)

**Faith 1.2.6**
- Hub root: **Bestow Vampirism** button beside Cure/Blessing.
- Hub **BESTOW panel**: nearby non-vampire players + citizens
  (the cure panel's enumeration inverted), paged like CURE;
  click a player = offer bestowal (consent prompt to them);
  click a citizen = perform citizen bestowal. Header states
  the local temple's standing.
- Recipient **consent prompt**: hub confirm view (Accept /
  Decline with disclosure lore) **and** text
  `/faith bestow accept` / `/faith bestow decline` answering
  the same pending record.
- Text: `/faith bestow [name]` (no name = candidate list near
  you, the cure leg's shape), `/faith bestow accept|decline`;
  help + tab completion gain `bestow` (name completion mirrors
  cure's).
- Cure legs: unchanged surfaces; the two new refusal reasons
  arrive through the manager both legs already share.
- Directory + Temples: rites lines on the GUI pages **and**
  `/faith list` / `/faith temples` (§6).
- Admin: `/faith founderstamp <id> <vampire|mortal>` (text;
  §F13.11 admin precedent) + backfill lines in boot log and
  `/faith events`.

**Races 1.4.9**
- No new player commands. `/race status` text leg and the hub
  identity view both read the lineage record — the BESTOWED
  marker renders on both (the RITUAL marker's existing path).
- `/race cure` info lines (`cureInfoLines` — the one source
  both legs mirror, V9 pattern) gain two sentences: vampire-
  founded churches do not cure (they bestow), and a
  vampire-led faction's churches do not cure while that
  leadership stands.

## 9. Build shape

**Faith 1.2.6** (both trees: `plugin-vanilla-build`,
`plugin-hybrid-1.21.1`):
- `model/Religion`: `founder-vampire` field + codec
  (absent-key = un-derived, distinguishable from false).
- `logic/CureMath` (or a sibling pure class): the availability
  composition + the backfill derivation ladder as pure
  functions of their reads; citizen bestowal willingness as a
  pure function of (own-faith posture, is-bestowing-faith,
  blessed).
- `FaithManager`: stamp at founding; one-time backfill at
  load (event-logged, unresolved listed); `cureStanding(...)`
  read; gates inside both cure methods; `performBestowal` /
  `performBestowalOnCitizen` + pending-bestowal map +
  accept/decline; directory rite lines' data.
- `hook/RacesHook`: `hasVampireHistory`, `hasRace`,
  `bestowVampire` resolutions (own try/catch each).
- `gui/FaithHub`: Bestow panel, consent prompt view, Cure
  header line, Directory/Temples rite lines, hub button.
- `command/FaithCommand`: `bestow` family, `founderstamp`,
  help/completion, list/temples rite lines.
- Config: `bestowal:` block; `drift.urging-percent-per-day`
  (§12). FAITH-SPEC: **§F14** chapter + changelog.
- **Urging (§12):** the urging term inside `driftDaily`
  (rate selection when the drift target faith is
  founder-stamped + active), the `urgingReadout(Temple)`
  manager read feeding both temple legs, config key above.
  No Races surface.
- **Tests pin:** derivation ladder (each rung incl. the
  re-turn shadow and the unknowable fallback); codec
  round-trip with absent/false/true stamp; availability
  composition (posture × stamp × leader, leader flip lifting
  SUSPENDED_LEADER); citizen willingness mirror (MISSION-faith
  citizen refuses, REFUSE-faith citizen accepts, blessed
  refuses); pending-bestowal expiry/decline charging nothing;
  urging (§12: rate selection, scope, no-stacking, blessed
  drift, convert-then-willing, stop conditions, readout
  counts).

**Races 1.4.9** (both trees: `plugin`, `plugin-hybrid-1.21.1`):
- `SubraceLogic`: `GrantSource.BESTOWAL`; the seam's refusal
  decision as a pure function (alreadyVampire, hasRace,
  pendingTurning, blessed, sireCanPay).
- `RaceManager`: `bestowVampire(UUID, UUID)`; `bestowed` on
  LineageEntry (grant door sets it for BESTOWAL grants).
- `RaceStore`: `lineage-bestowed` codec field.
- `RaceCommand` / `MenuManager`: BESTOWED marker in lineage
  readouts; `cureInfoLines` addition.
- SPEC: cross-reference subsection in the vampire-overlay
  chapter ("THE VAMPIRE CHURCH — see FAITH-SPEC §F14") +
  changelog.
- **Tests pin:** seam decision table; lineage round-trip with
  the bestowed marker (RaceStoreTest pattern); BESTOWAL grant
  records sire + marker and counts progeny; cure/restore
  behavior untouched by the new source.

**Sequencing:** one wave, both plugins, after the current
train lands (the trees it builds on — Faith 1.2.4, Races
1.4.8 — are the train's cargo). Faith without the new Races
degrades (bestowal off, cure gates live — the gates need only
existing seams); Races without the new Faith is inert (the
seam is never called). Either deploy order is safe.

## 10. Questions for Tyler — ALL SETTLED 2026-11-29 18:09–18:10 EST

- **Q1 — Bestowal's key. CONFIRMED (Tyler, 18:09 EST).** As
  designed: bestowal keys off the church's **religion** only,
  while the cure ban keys off both gates — so a non-vampire
  church inside a vampire-led faction is cure-forbidden there
  without gaining bestowal (its priests may still bestow
  nothing; the faction's own vampire church is where the gift
  is given). The rejected alternative — any church in a
  vampire-led faction bestows — would let a Sun-mission temple
  turn people under political pressure, which reads wrong
  against its own tenets.
- **Q2 — The unknowable founder. CONFIRMED (Tyler, 18:09
  EST).** As designed: stamp FALSE and list the faith
  UNRESOLVED for Tyler's ruling (with the admin stamp command
  to settle it), rather than branding on vampire history
  alone. Only pre-law records with a cured or re-turned
  founder can land here; on the live servers today the
  expected count is zero — Tyler's own faith derives
  proven-true at rung 2.
- **Q3 — The blessing at vampire churches. SETTLED, and the
  "leave it" recommendation below is SUPERSEDED.** The
  original recommendation was: leave the blessing exactly as
  shipped, since the rulings named curing. Tyler ruled
  otherwise at 18:09 EST — *"Anti vampirism blessing is
  removed under vampire law"* — and completed the settlement
  at 18:10 EST: *"and replaced with something undead
  related."* The blessing slot under vampire law is removed
  and replaced, on the cure's availability rails; the ward
  blessing Tyler ordered in the same exchange is the
  replacement's substance. The full settlement is §11. The
  superseded recommendation is kept visible here on purpose:
  the record shows what was recommended, what was ruled, and
  when.
- **Q4 — Sire economics on bestowal. CONFIRMED BY SILENCE
  (18:09 EST record).** Tyler answered Q1–Q3 and gave no word
  against Q4; under this brief's own stated terms (silence =
  the recommendation stands), it is settled as designed: the
  officiant pays Door 2's hunger cost and takes the sire
  cooldown (churches bestow at the pace of their priests'
  blood; no rite mills). The rejected alternative — temple
  rites exempt, offering-only — makes a staffed vampire
  cathedral a turning fountain for anyone with 50 coin and a
  pulse.

---

## 11. Tyler's rulings of 18:09–18:10 EST — the blessing slot settled, and the ward

This section is the record and the design for everything
Tyler ruled after the brief above was written. Timestamps are
EST, 2026-11-29. His words are quoted verbatim; nothing here
re-opens §§1–9, which stand as designed.

### 11.1 The rulings, as recorded

- **Q1 — CONFIRMED (18:09).** Bestowal keys off the church's
  religion only; the cure ban keys off both gates (§10).
- **Q2 — CONFIRMED (18:09).** Unknowable founders stamp FALSE
  and are listed UNRESOLVED for Tyler's ruling (§3, §10).
- **Q4 — CONFIRMED BY SILENCE (18:09).** No word against it;
  under the brief's stated terms the recommendation stands:
  on bestowal the officiant pays Door 2's hunger cost and
  takes the sire cooldown (§5.5, §10).
- **The ward — ORDERED (the message immediately before the
  Q3 settlement, 18:09).** Tyler, on the blessing: *"blessing,
  but give a blessing for people to not be affected by mobs
  (they dont attack) for a while."* A new blessing-family
  rite: hostile mobs do not attack the blessed, for a while.
  Designed in §11.4.
- **Q3 — CORRECTED (18:09).** *"Anti vampirism blessing is
  removed under vampire law."* This replaces the brief's
  original Q3 default ("the blessing stays exactly as
  shipped"), which is marked superseded in §4 and §10 rather
  than silently edited. Designed in §11.2.
- **Q3 — COMPLETED (18:10).** *"and replaced with something
  undead related."* The slot is not left empty where the law
  removes the blessing: an undead-related blessing stands in
  its place, the mirror rite as bestowal mirrors the cure.
  The relationship between that replacement and the ward is
  settled in §11.3.

### 11.2 The anti-vampirism blessing under vampire law

**The rule.** The blessing is removed on the SAME
availability rails as the cure (§4) — no new gate machinery:

- **Founder gate.** A founder-stamped (vampire-founded)
  religion never offers the anti-vampirism blessing, at any
  of its temples, permanently — the same stamp, the same
  permanence as the cure refusal. A vampire church does not
  bless against vampirism.
- **Leader gate.** At a temple whose holding faction
  (`custodianFactionId`, fallback `factionId`) is currently
  vampire-led, the blessing is SUSPENDED while that
  leadership stands — read live at every rite, exactly like
  gate (b) for the cure; it returns the day a non-vampire
  leads. No record, no cache.
- **Everywhere else, the blessing is byte-for-byte as
  shipped**: same envelope (temple near recipient, officiant
  at a temple, `priestPresent`), same tenet refusal
  (REFUSE-posture faiths — UNDEATH/DEATH — already decline to
  bless against the sickness, and still do), same flat
  offering (`blessing.offering` 25) into the temple treasury,
  same 30-day clock (`blessing.days`), recipient pays /
  officiant pays for citizens, same Faith-owned state and
  optional Races mirror. It remains the standing defense
  against accidental turning everywhere the vampire law
  doesn't reach.

**One read, like the cure's.** A second availability
composition beside §4's, in the same pure home, returning the
temple's blessing standing:

```
enum BlessingStanding {
  BLESSES,             // as shipped (posture permitting)
  REFUSES_TENETS,      // today's posture refusal (UNDEATH/DEATH)
  REMOVED_FOUNDER,     // vampire-founded religion: never blesses
  SUSPENDED_LEADER     // holding faction is vampire-led, for now
}
```

Order of checks inside both blessing methods mirrors the
cure's: envelope → **founder gate → leader gate** → tenet
posture → priest → offering. A removed/suspended rite never
touches money. Refusals are events in the cure's shape —
`BLESSING_REFUSED ... reason=FOUNDER_VAMPIRE` /
`reason=LEADER_VAMPIRE` — with messages in the house voice:
*"<faith> does not bless against the sickness — it is a
vampire's church, founded by one of the blood. Its blessing
runs the other way."* / *"The churches of <faction> do not
bless against the sickness while <leader>'s kind rules
them."*

**Readouts.** The directory (§6) gains the blessing line
beside the cure/bestowal lines, from this same read, on both
legs: per religion in `/faith list` + Directory lore —
`Blessing: blesses against the sickness` /
`Blessing: removed — a vampire's church` (the leader
suspension is per-temple, not per-religion, so it does not
appear here, exactly as with the cure); per temple in
`/faith temples` + the Temples page — `blesses against the
sickness` / `blessing removed — vampire church` /
`blessing suspended — <faction> is vampire-led`. The **Bless
panel header** names the local temple's standing when it is
not BLESSES — the Cure panel pattern from §6, so the refusal
never first arrives at click time. Existing blessings already
on people are NOT revoked by this law: removal governs the
rite, not grants already given — a blessing spoken by a
church that later falls under vampire law runs out its clock
(the leader gate is a suspension of the rite, and no ruling
reaches backward into a spoken blessing).

### 11.3 The relationship, settled: ONE rite, two forms

**Decision: the ward and the undead replacement are one
rite with two forms — not two rites.** Flagged for the build
report in exactly these terms:

- **The Ward** — the form every church gives: a temple
  blessing under which the hostile world lets the blessed
  pass, for a while. This is Tyler's ward order, verbatim in
  substance.
- **The Mantle of the Dead** — the same rite as a vampire
  church speaks it: the dead do not trouble you; you walk
  under the church's mantle. Where vampire law removes the
  anti-vampirism blessing (founder-stamped faith, or a
  vampire-led holder), the Mantle is what the blessing slot
  offers instead — the replacement Tyler ordered at 18:10,
  standing in the slot the blessing vacated.

**Why one rite (the weighing, on the record):**

- *The slot is one slot.* The blessing family has one posture
  read, one offering posture, one panel, one command family,
  one availability line in the directory. Two rites would
  duplicate every one of those surfaces for a second record,
  a second timer, and a stacking question (a person holding
  both, overlapping on undead mobs) that has no Tyler ruling
  behind it — invented law, which this brief does not write.
- *The mechanic is one mechanic.* "The dead don't trouble
  you" is not a different effect from the ward's mob-calm
  wearing a costume — hostile-target suppression is the whole
  of both. An undead-ONLY variant would be the same code with
  a narrower filter, and the narrowing would make the vampire
  church's blessing strictly weaker than any village priest's
  — the mirror inverted. Bestowal is not a weaker cure; it is
  the cure at full strength, running the other way. The
  Mantle is the ward at full strength, spoken in the church's
  own idiom. What differs between the forms is the name, the
  words, and which churches speak which — not the protection.
- *What the player sees.* At a vampire church, the Bless
  panel shows the blessing section standing REMOVED (its
  header says why) and the ward section offering the **Mantle
  of the Dead** — one panel, one honest picture: this church
  does not bless against the sickness; it mantles its own.
  Under two rites the panel would carry two near-identical
  rite rows whose difference no readout could state plainly.
- *The directory stays honest.* One ward line per temple —
  `speaks the Ward` / `speaks the Mantle of the Dead` — means
  exactly one thing everywhere it prints: this temple will
  calm the hostile world for you, at the ward's price, for
  the ward's span. Two rites would force the directory to
  carry two lines whose effects overlap, and a traveler
  comparing churches could not tell what they would actually
  receive.
- *The form follows the church, never the recipient.* The
  form is decided by the granting temple's standing at grant
  time (founder-stamped faith, or vampire-led holder →
  Mantle; otherwise Ward) and is **stamped on the record**
  (`ward-form`), so a leadership change the next day does not
  rewrite blessings already spoken — a Mantle spoken under a
  vampire lord stays a Mantle in the readout until it lapses,
  and the next grant at that temple speaks the Ward again.
  (The stamp is permanent, so a stamped faith's form can
  never drift; only the leader-gate case can flip, and the
  record keeps each grant's own truth.)

### 11.4 The ward — full design

**Name.** The rite is **the Ward**; its vampire-church form
is **the Mantle of the Dead** (§11.3). In code and config it
is one rite: `performWard` / `performWardOnCitizen`, config
under the existing `blessing:` block.

**Duration — one full turning of the world, and a margin.**
`blessing.ward-minutes: 30` (real minutes). Reason: a
Minecraft day-night cycle is 20 real minutes, and the ward's
work is the night — 30 minutes guarantees a ward spoken at
any hour covers the entire coming night through dawn, while
staying short enough to be a traveler's rite you renew, not
a state you live in (the anti-vampirism blessing's 30 days is
the long defense; the ward is the night's). Stored as
wall-clock millis on the blessing's own pattern:
`wardUntil = now + minutes × 60,000`, computed by a pure
sibling in `PilgrimageMath` (`wardUntil(now, minutes)` /
`wardActive(until, now)` — the blessing's functions' shape,
its own keys).

**Cost — the blessing's price posture, its own row.** The
blessing's price posture in code is a flat standard offering
paid into the temple economy (the blessing is not
posture-multiplied; posture gates it, it does not price it).
The ward prices on that same posture with its own row so the
rite tunes independently, the bestowal-block precedent:
`blessing.ward-offering: 25` — the same 25 as the blessing's
offering by default, paid INTO the temple treasury through
the same `depositOffering`. Payment rails are the blessing's,
unchanged: the recipient pays (players); the officiant pays
for citizens (citizens hold no Vault coin).

**Envelope — the blessing's, verbatim.** Temple near the
recipient (`cure.temple-radius`), officiant standing at a
temple (`officiantTempleRefusal`), `priestPresent`, religion
known. **No tenet posture refusal and no vampire-law gate
apply to the ward itself**: the posture table's REFUSE row is
a refusal to bless *against the sickness*, and the ward is
against nothing — it is a mantle of passage. A REFUSE-posture
faith that is not vampire-stamped (the Pale Vigil) speaks the
plain Ward; a vampire church speaks the Mantle (§11.5 states
the interaction in full).

**Recipients — players and citizens** (Tyler: "for people").
The citizen path is the blessing's citizen path, mirrored
part for part: the aliveness gate (`citizenAliveRefusal` —
the dead/quit cannot be warded, both legs), an unlocated
citizen stands at the officiant's temple, the officiant pays.
**Citizen willingness: none is invented.** The blessing's
citizen treatment has no consent or willingness roll — a
citizen is blessed on the officiant's invocation — and the
ward inherits exactly that. (Player recipients likewise need
no accept step: the blessing is officiant-invoked today, and
the ward follows; bestowal's consent machinery belongs to
turning, not to blessings.)

**The effect — the hunt stops, not the hit.** A new Faith
listener (working name `WardEvents`, registered in
`ArgutusFaith` beside `PilgrimageEvents`, following the
in-family precedent of Races' `RaceListener.onTarget`):

- On `EntityTargetLivingEntityEvent`: when the targeting
  entity is a hostile mob (`instanceof Enemy` — the
  hostility-driven targeting class) and the target is a
  **warded player**, or a **warded citizen's embodiment**,
  cancel the event and clear the target (`setTarget(null)` —
  the Races precedent's exact shape). The mob never acquires
  the warded.
- **Grant-time sweep:** a pack already chasing the recipient
  into the temple is not left locked on. On a successful
  grant, every hostile mob within 32 blocks of the recipient
  whose current target is the recipient has its target
  cleared. (Citizens: the sweep centers on the citizen's
  entity, when embodied.) New acquisitions afterward are
  suppressed by the event rule for the ward's whole span.
- **Edges, named:**
  - *A swing already launched resolves.* The ward suppresses
    targeting — acquisition and re-acquisition. It is not a
    shield and touches no damage event: a blow in flight, a
    creeper already hissing, fire, potions, and every other
    area or indirect harm land as they land. The blessing's
    sentence, mirrored: the blessing stops the sickness, not
    the bite; **the ward stops the hunt, not the hit.**
  - *Provocation is not covered.* The event's
    `TargetReason` decides: acquisition reasons (closest
    entity/player, random target, and their kin) are
    suppressed; retaliation reasons (`TARGET_ATTACKED_ENTITY`,
    `TARGET_ATTACKED_NEARBY_ENTITY`) are NOT — a mob you (or
    your companions) struck may fight you, ward or no. So
    striking a mob voids the ward's calm *against that mob
    and its answering packmates*, by the game's own
    retaliation targeting, with no per-mob state to keep —
    and the ward itself is not stripped: it still calms
    everything you haven't provoked. This is Races' vampire
    rule ("hostile mobs leave vampires alone **unless
    provoked**") restated for a blessing.
  - *Neutral mobs* (enderman, zombified piglin, bees, wolves,
    golems) target only through provocation, so the
    retaliation rule above is their whole story: unprovoked,
    there is nothing to suppress; provoked, the ward does not
    hide you.
  - *Summoned and commanded creatures follow their masters'
    law.* The ward calms natural hostile targeting; a
    creature under another system's orders (a vampire's
    thrall, governed by Races' own targeting rules) is that
    system's to govern, unchanged.
  - *Citizen embodiment is the honest limit.* Citizens are
    matched to events through the NPCs census `entityRef`
    (the spawned entity's UUID — the same read
    `citizenLocation` parses). A citizen record with no
    resolvable embodiment cannot be matched to a targeting
    event, so mobs cannot be calmed *for that record* — the
    same degraded case the census's optional fields already
    define for citizen effects; on the live NPCs build,
    spawned citizens carry entityRefs. The lookup is the
    manager's (`citizenIdByEntity(uuid)` over the census),
    correctness-first, like every other census read in this
    plugin.

**State — Faith's own record, no new seam.** The ward lives
where the blessing lives: `PilgrimState` gains `wardFaith`,
`wardUntil`, `wardForm` (codec `ward-faith` / `ward-until` /
`ward-form`, absent = never warded), with manager reads
`wardActive` / `citizenWardActive` / `wardUntil(...)` beside
`blessingActive`'s family. It deliberately does **not**
mirror to Races: the blessing mirrors because Races consumes
it (transmission checks); nothing in Races consumes the
ward — Faith's own listener does. If a future Races rule
wants the read, the blessing's optional-mirror pattern is the
precedent, additive then as now. Events in the family shape:
`WARD faith=<id> recipient=<name> form=<WARD|MANTLE>
until=<n>` / `WARD_CITIZEN ...`, visible via `/faith
events`.

**Renewal: refresh, never stack.** Re-warding resets the
clock from the new grant (`wardUntil` recomputed from now) —
the blessing's documented rule ("Renewal resets the clock"),
one timer per person, the later grant's form and faith
replacing the earlier record's.

### 11.5 Interactions — stated so the rulings can't be confused later

- **The ward is NOT removed under vampire law.** It is not an
  anti-vampirism rite: nothing in it opposes the sickness,
  the blood, or the church. A vampire church may ward — and
  does, in the Mantle form (§11.3). The 18:09 removal reaches
  the anti-vampirism blessing only. The two blessing-family
  rulings are different rulings about different rites: the
  sickness-blessing is removed-and-replaced under vampire
  law; the ward is universal, and its undead form IS the
  replacement.
- **Ward + anti-vampirism blessing: independent timers,
  neither implies the other.** A person at a willing church
  can hold both (the blessing bars the sickness for 30 days;
  the ward calms mobs for 30 minutes). A person at a vampire
  church can hold only the Mantle — the blessing isn't
  offered there at all. Neither rite reads the other's state.
- **A vampire can be warded.** The rite is race-blind: it
  checks the temple, the priest, and the offering, never the
  recipient's blood. (For a vampire recipient it is largely
  ceremony — Races already calms hostile mobs for the undead
  unless provoked — but no rule is invented to refuse it, and
  the ward's provocation rule and Races' are the same shape,
  so the two never contradict.)
- **The ward does not interact with bestowal or the cure.**
  It neither bars turning (the anti-vampirism blessing's job)
  nor is it barred by an open cure state; a CURED-UNCONFIRMED
  traveler can be warded for the road home like anyone else.
- **Form is the granting church's, stamped at grant**
  (§11.3): founder-stamped faith OR vampire-led holder at
  grant time → Mantle; otherwise Ward — including at
  REFUSE-posture faiths not under vampire law.

### 11.6 Surfaces (parity from birth) and build pins

Extends §8's lists; both legs, one manager path throughout.

- **Hub:** the Bless panel gains a **Ward section** under the
  blessing section: same enumeration (nearby players +
  citizens), each row naming the form this temple speaks
  ("Ward — 30 minutes" / "Mantle of the Dead — 30 minutes"),
  click = `performWard` / `performWardOnCitizen`. The
  blessing section's header carries the §11.2 standing; the
  ward section's header carries the form and why (stamped
  faith / vampire-led holder / plain).
- **Text:** `/faith ward [name]` — the bless command's exact
  grammar (no name = ward yourself; a player name = that
  player; a citizen name = the citizen act, officiant pays).
  Help + tab completion gain `ward` (name completion mirrors
  bless's). `/faith bless` is unchanged in meaning.
- **Readouts:** the status surfaces that print the blessing
  today print the ward beside it — the hub identity lore
  (`Warded until <date> — the hostile world lets you pass`
  / `Under the Mantle of the Dead until <date>`) and the
  `/faith status`-family text line (same fields, same read).
  Directory/Temples rite lines per §11.2 + §6's pointer.
- **SPEC placement:** the ward, the blessing removal, and
  the Mantle join **§F14** as their own subsection (working
  title *§F14.x The blessing slot under vampire law — the
  ward and the Mantle*): one law, ruled in one breath
  (18:09–18:10), specced in one place. No Races SPEC change
  for the ward (no seam); the Races cross-reference in §9
  gains one sentence noting the Mantle is a Faith rite with
  no Races read.
- **Config:** `blessing.ward-offering` (25),
  `blessing.ward-minutes` (30) — defaults in the shipped
  config beside `blessing.offering` / `blessing.days`.
- **Tests pin:** ward duration math (grant → `wardUntil`;
  active window opens and closes on the boundary); refresh-
  not-stack (second grant recomputes from its own now, form
  and faith replaced); form selection as a pure function of
  (founderStamp, holderLeaderIsVampire) — stamped → Mantle,
  unstamped + vampire-led holder → Mantle, unstamped +
  mortal-led → Ward, leader flip changes the NEXT grant's
  form and never rewrites a stamped record; blessing standing
  composition (posture × stamp × leader, mirroring §9's
  availability pins, incl. leader flip lifting
  SUSPENDED_LEADER for the blessing exactly as for the cure);
  the target-suppression decision as a pure predicate
  (warded × reason-class → suppress: acquisition suppressed,
  retaliation never, unwarded never) so the rule is pinned
  without a server; citizen entity matching (entityRef →
  citizen → ward read; blank entityRef = unmatched, not an
  error); posture pricing (the ward charges
  `blessing.ward-offering` from its own key at REFUSE-posture
  and vampire-stamped temples alike — the rite is offered and
  priced identically in both forms); the citizen ward path
  (officiant pays, aliveness gate shared with the blessing).

---

## 12. Urging — the vampire church preaches (Tyler, 18:16 EST)

Tyler's GO order carried one addition, verbatim: *"do it,
with the churches urging conversion among its npcs."* The
vampire church is not a passive altar waiting for volunteers:
its priests proselytize, on an ongoing basis, and the pressure
moves citizens toward the vampire faith — and so, over time,
toward willingness at the bestowal rite. This section designs
that mechanic **on the shipped drift rails and no others**:
§F2's temple-presence drift, composed in `FaithCoreMath`,
accumulated in Faith's own store, stepped by the daily cycle.
No new system, no new store, no new driver.

**SPEC placement:** §F14 gains a subsection beside the ward's
(working title *§F14.z Urging — a vampire church preaches*):
one law, ruled across one evening, specced in one place.

### 12.1 What already ships (verified 2026-11-29, the rails urging rides)

- **The drift loop.** `FaithManager.driftDaily`, called from
  `runDaily`, walks every living citizen with an owning
  faction. If the citizen's faction has temples
  (`templesOfFaction(ownerFactionId)` — keyed on
  `Temple.factionId`, the registering faction), the drift
  target is the first temple's faith and the step is
  `FaithCoreMath.dailyDrift(templeRate, priest, 0)`; a faction
  with no temples falls back to the missionary term (the
  largest `proselytizing` faith, `drift.missionary-percent-per-day`
  0.02). Progress is ONE record per citizen
  (`driftProgress`: `faith|points`); at 100 points
  (`FaithCoreMath.driftConverts`) the citizen's faith flips
  wholesale (`citizenFaith`) and a `CONVERSION` event fires.
- **The scale.** Points on a 100-point conversion scale:
  temple drift `drift.temple-percent-per-day` **0.15/day**
  (§F8's %/week scale made literal), doubled by the priest
  term (`dailyDrift` ×2 when a PRIEST citizen of the target
  faith serves in the faction), the returned-pilgrim
  inspiration term (+0.05 × mult) composed on top, and the
  certainty multiplier (`driftStepWithCertainty`) dividing
  drift *away from* a completed pilgrim's own faith. The
  cure's rite step is 50 points — half a conversion in one
  act. That is the whole economy urging prices itself against.
- **Citizens cross the hook with a faction, not a town.**
  `NpcsHook.CitizenInfo` carries `ownerFactionId`, role,
  anchor, state — no town field. Faith has no read by which a
  citizen belongs to a *town*; towns are NPCs' internal
  geography. Any design scoped "the temple town's citizens"
  would need a new radius or a new hook field — a new system,
  which this section is forbidden to build.

### 12.2 Scope ruling — urging follows the religion (Q1's logic, applied)

**Urging applies exactly where the citizen's shipped drift
target is a founder-stamped faith**: the faction's temple
presence already points at a vampire-founded religion, and
that church preaches. The stamp is the trigger; nothing else
is.

**The second case, argued and settled: a temple of a
NON-vampire religion held by a vampire-led faction does NOT
urge — not toward vampirism, and not at the urging rate
toward its own faith.** Three reasons, in §F14's own logic:

- *Consistency with Q1 (CONFIRMED).* Bestowal keys off the
  church's religion only, precisely so a Sun-mission temple
  under political pressure does not become an instrument of
  the blood. Urging is the same instrument at lower pressure:
  a mortal church in a vampire's realm keeps its own
  character. What the vampire leadership does to that church
  is already law — its cure is suspended, its blessing is
  suspended (§4, §11.2). Suspension is the leader gate's whole
  reach; it does not consecrate the altar to a new faith.
- *There is no drift target "vampirism."* Drift moves
  citizens between FAITHS; willingness at the rite follows
  the faith a citizen holds (§5.2). A non-vampire temple
  urging "toward vampirism" would need a target that is not a
  religion — a mechanic the drift scale does not have.
- *Its own faith, at the urging rate?* Also no. The urging
  rate is not a generic "strong church" bonus; it is the
  vampire faith's project — a church whose god is the blood
  preaching the blood. A mortal faith under a vampire lord
  drifts its people at the ordinary temple rate, exactly as
  shipped, neither helped nor hindered by who rules.

**Corollary, named:** urging does not consult the religion's
`proselytizing` flag. That flag gates the *missionary*
fallback (the road); urging is temple ministry, and Tyler's
order attaches to vampire churches as such — a stamped faith
urges from its temples whether or not it also sends
missionaries.

### 12.3 Population — the holder faction's citizens

**Urging reaches the living citizens of the faction the
urging temple is registered to** (`Temple.factionId`) — the
exact population the shipped drift loop already visits for
that temple, no wider and no narrower:

- Citizens of other factions standing in the same town are
  NOT reached. (Their own faction's temples — or its lack of
  them — decide their drift, as shipped.)
- The temple town's citizens are reached *insofar as they
  belong to that faction*, which on the live servers is the
  ordinary case — a town's citizens are its faction's
  citizens. The design names the faction as the unit because
  the faction is the unit the rail reads (§12.1); it does not
  pretend a town read exists.
- **Custodian divergence, stated honestly:** shipped drift
  keys on `factionId`, not `custodianFactionId`, so a
  conquered vampire temple keeps urging the *registering*
  faction's citizens on the shipped rail, even while another
  faction holds the stones. Re-keying drift to custodians is
  a drift refactor with consequences far beyond this law;
  §F14 does not smuggle it in. Urging inherits the shipped
  scoping, quirk included, and the build report should say so
  if it is ever asked.

### 12.4 Mechanism and rates

Inside `driftDaily`'s temple branch, one change: when the
target faith is founder-stamped **and** `active()`, the
temple rate is REPLACED by the urging rate before the step is
composed:

```
step = FaithCoreMath.dailyDrift(urging ? urgingRate : templeRate, priest, 0)
```

- **Rate:** `drift.urging-percent-per-day: 0.5` — beside the
  other `drift.*` keys, tuned independently. Against the
  shipped scale: ordinary temple presence ≈ 1 point/week;
  urging ≈ 3.5 points/week. A faithless citizen of the
  faction converts in ~200 days unpriested, ~100 with a
  priest of the faith in the faction (the shipped ×2 priest
  term — the urging church's priests are its engine, exactly
  as the flavor says). Still §F8-slow — conversion remains a
  season-scale fact — but a church that preaches daily is
  felt inside a season, where 0.15/day is not felt inside a
  year. And the rite stays the fast road: one bestowal's
  drift consequence (the §5.4 full step for the turned
  citizen themselves aside, a cure's 50 points ≈ 100 days of
  preaching) — urging is the tide, never the shortcut.
- **Erosion is the same motion.** The shipped scale has no
  separate "away" meter: a citizen of another faith holds
  that faith in full while progress toward the target
  accumulates, and converts wholesale at 100. So yes — every
  point of urging toward the vampire faith is a point of the
  journey away from the citizen's current faith, on exactly
  the shipped semantics; urging invents no erosion rule.
- **No stacking — the cap is structural.** One citizen has
  one drift target and one progress record (§12.1). Two
  vampire temples in one faction urge at the same single
  rate as one: the rate is a *replacement* of the temple
  term, selected once per citizen per day, never summed per
  temple. The only multipliers are the shipped ones — priest
  ×2 inside `dailyDrift`, the inspiration term on top, the
  certainty divisor after — all inherited by riding the loop,
  none restated.
- **What stops urging.** (a) The faction no longer has a
  temple of the stamped faith — the target selection moves
  on to another temple's faith or the missionary fallback,
  and the urging term simply never composes; progress already
  banked lives and dies by the shipped single-record rules,
  exactly as when any drift target changes. (b) The religion
  leaves ACTIVE state (a faded faith, §F6, has no living
  church to preach) — an urging-side condition on the new
  term only; shipped temple drift's own treatment of faded
  faiths is untouched. (c) A contested temple urges as it
  drifts — shipped drift ignores `contested`, and urging
  inherits that too. **What does NOT stop it: a leadership
  flip.** Urging is religion-keyed (§12.2); a mortal leader
  who inherits a faction containing a vampire temple still
  has its priests preaching — his remedies are the political
  ones §F4/§F9 already give him, not a drift switch. Named,
  so nobody files it as a bug.

### 12.5 The consent bound (Tyler's law, restated as design)

**Urging moves hearts over time; it does NOT override
consent.** The bestowal rite's willingness evaluation (§5.2)
is byte-for-byte unchanged: a pure function of the citizen's
own faith's posture, whether that faith is the bestowing
faith, and the blessing — read at rite time. Urging touches
only one input to that function: which faith the citizen
holds when the day comes. The two edges, settled:

- **(a) A blessed citizen under urging — drift moves them;
  the rite still refuses.** The blessing's entire shipped
  footprint is anti-*turning*: Races reads it fail-closed for
  transmission and Door 4, §5.2 makes it a bestowal refusal —
  and `driftDaily` has never consulted it. The blessing wards
  the blood, not the mind: a blessed citizen hears preaching
  like anyone, accumulates urging drift like anyone, and can
  convert like anyone. The friction is honest and intended —
  the church's own preaching may win a blessed adherent it
  then cannot turn until the blessing lapses (30 days at
  most), because §5.2's blessing bar is a separate, earlier
  refusal than the willingness axis, and converting does not
  lift it. Only time lapses a blessing; urging cannot dissolve
  one. To rule otherwise — blessing resists drift — would
  silently promote the blessing into a mind-lock no ruling
  ever described, and would make `driftDaily` read blessing
  state for ALL faiths' drift, a change reaching far beyond
  vampire law.
- **(b) A mission-class adherent under urging — drift applies
  in full; the rite refuses while the faith is held; the axis
  follows CURRENT faith.** Posture is a rite concept; the
  shipped drift composition has no posture input (its only
  susceptibility term is pilgrim certainty, which urging
  inherits untouched). So a SUN-faith citizen in a vampire
  temple's faction drifts at the full urging rate — and at
  the rite, while `citizenFaith` still names the Sun faith,
  §5.2 refuses on the MISSION axis, unchanged. The day drift
  crosses 100, `citizenFaith` flips to the vampire faith, and
  the SAME evaluation — reading current state, as it always
  has — returns own-faith acceptance (the blessing bar aside).
  Convert-then-willing is not a new path; it is the shipped
  evaluation standing still while urging moves the citizen
  past it. That is the whole design of the pressure: the
  church cannot take anyone, but given seasons, it may not
  need to ask twice.

### 12.6 Surfaces — one read, both Faith legs, none elsewhere

The pressure is visible where its inputs live — Faith's
temple readouts — from ONE manager read:

- **The read:** `urgingReadout(Temple)` returns null unless
  the temple's faith is founder-stamped; otherwise, over the
  temple's faction's living citizens: **adherents** (citizen
  faith = the temple's faith), **drifting** (drift progress
  target = the temple's faith, points > 0, not yet adherent),
  **total**. Pure counting over `citizenFaith` +
  `driftProgress` + the census — no stored state.
- **GUI:** the Temples page item for an urging temple gains
  the lore line: *"The priests urge conversion — <a> of <t>
  citizens adhere, <d> drifting toward the faith."*
- **Text:** `/faith temples` prints the same line for the
  same temple, from the same read — the §6 rite-line pattern,
  one source, both legs.
- **No per-day noise:** urging logs nothing daily. A
  conversion under urging fires the shipped `CONVERSION`
  event like any other; the event log already tells the story
  at the resolution the story happens.
- **No NPCs-side surface, argued:** every input to the
  readout — the stamp, the temple registry, citizen faith,
  drift progress — lives in Faith's store; none of it crosses
  the NPCs hook, so an NPCs panel could not print the number
  without a new hook read (a new system by the back door).
  §F8's faith views in /npc panels are composition views over
  data NPCs already holds; urging pressure is not such data.
  The readout lives in Faith, where a player asking "what is
  that church doing to this town?" is already looking.

### 12.7 Build shape and test pins

**Build shape (adds to §9's Faith 1.2.6 list; Races 1.4.9
untouched by §12):** the rate-selection inside
`FaithManager.driftDaily`'s temple branch (stamp + active
reads on the already-resolved target religion — two field
reads, no new hook); a pure predicate in the CureMath /
FaithCoreMath family — `urgingApplies(founderStamp, active)`
— so the selection is pinnable without a server;
`urgingReadout(Temple)` in the manager; the lore/line in
`FaithHub.openTemples` and `FaithCommand`'s temples leg;
config `drift.urging-percent-per-day` (0.5) beside the other
drift keys. FAITH-SPEC §F14 subsection per §12's placement.

**Tests pin:**

1. **Rate application:** the composed daily step for a
   citizen whose faction target is a stamped, active faith
   uses the urging rate (`dailyDrift(0.5, priest, 0)`), with
   the priest term doubling it (1.0) and without (0.5); an
   unstamped target composes at the temple rate (0.15) —
   the selection predicate and the composed values both
   pinned.
2. **Population scope:** a citizen of the temple's faction
   receives the urging term; a citizen of another faction —
   including one whose anchor stands in the same town —
   does not; a citizen whose faction's temples point at an
   unstamped faith receives no urging term even if a stamped
   temple exists elsewhere on the server.
3. **Stacking cap:** two temples of the same stamped faith
   in one faction produce the identical daily step as one —
   the rate is selected once per citizen-target, never
   summed per temple.
4. **Blessed interaction (ruling §12.5a):** a blessed citizen
   accumulates urging drift and converts on the same schedule
   as an unblessed one (drift never reads blessing state);
   and, cross-pinned with §5.2, the converted-but-still-
   blessed citizen's bestowal evaluation refuses on the
   blessing bar.
5. **Convert-then-willing, end to end (§12.5b):** a
   MISSION-faith citizen under urging refuses bestowal on the
   MISSION axis before conversion; after accumulated drift
   crosses 100 and `citizenFaith` flips, the same evaluation
   returns own-faith acceptance — pinning that willingness
   reads current faith and urging changed nothing but the
   input.
6. **Stop conditions:** the temple leaves the faction (no
   temple of the stamped faith registered to it) → the next
   daily pass composes no urging term for its citizens; the
   religion leaves ACTIVE → no urging term; a leadership flip
   in the holder faction → the urging term is UNCHANGED
   (religion-keyed, §12.4).
7. **Readout:** `urgingReadout` counts adherents / drifting /
   total correctly over a fixed census + store fixture; a
   temple of an unstamped faith returns no readout; both
   legs render from the one read (parity by construction —
   single source, as with the §6 rite lines).

---

## 13. NPC officiation — the church works its own rites (Tyler, 18:19 EST)

Tyler's amendment, verbatim: *"npcs are allowed if no players
present."* Three minutes after the GO order, the last piece
of the institution falls into place: §12's priests preach,
the preaching makes citizens willing, and now — when no
player stands at the altar — a priest can complete the rite
himself. Without this section the vampire church is a
recruitment office that can never close: every conversion it
wins still waits on a player's free evening. With it, the
church is a working institution on its own.

**SPEC placement:** §F14 gains a subsection beside urging's
(working title *§F14.w NPC officiation — the priests work the
rites*): one law, ruled across one evening, specced in one
place.

### 13.1 Grounding — the shipped shape this amends (verified 2026-11-29)

- **Every rite takes a Player officiant.** `performCure`,
  `performCureOnCitizen`, `performBlessing`,
  `performBlessingOnCitizen` — and §5's bestowal flows, built
  on the same envelope — all open with a `Player officiant`
  parameter. There is no NPC-officiant path anywhere in the
  shipped code; the 18:17 answer to Tyler's "can players act
  as a priest" reported exactly this.
- **A priest citizen today is presence, not hands.**
  `priestPresent(officiant, temple, templeLoc, radius)` is
  satisfied by the officiant's faction holding the temple's
  faith as state faith, OR by a living PRIEST citizen of the
  faith near the temple (or, location unknown, owned by the
  temple's faction with matching faith). The citizen priest
  qualifies the player's rite; he never works one.
- **The act layer already knows how to run without a
  player.** `sendCitizenPilgrimage(citizenId, dest, dest2)`
  takes NO officiant: the player-facing gate
  (`citizenSendGate`) is a separate surface method, and
  `citizenConfirmationDaily` — the §F13.7 auto-grant — calls
  the act directly on the daily cycle, in the code's own
  words, as *"the faction's own standing order, not a player
  surface."* NPC officiation follows this exact architecture:
  player surfaces gate; the daily driver calls the act.
- **The daily driver's order is fixed.** `runDaily` runs
  `driftDaily` (where §12's urging term lives, and where
  conversions land inline) before `citizenConfirmationDaily`
  and `citizenPilgrimageDaily`. The rite pass designed below
  slots into that order at a named point (§13.4).
- **The treasury rail runs both ways.** `depositOffering`
  pays INTO `temple.factionId()`'s treasury
  (`FactionsHook.treasuryDeposit`); the same hook exposes
  `treasuryBalance` and `treasuryWithdraw` (the
  SettlementLogic treasury port already composes them).
  Drawing an offering back out of the temple treasury is a
  shipped rail, not a new one.
- **Citizen injury is an NPCs record fact Faith does not yet
  read.** NPCs §66's record exposes `injured()`
  (`injDays > 0` — the citizen is recovering and off work)
  and the `injCount` third-strike mark. `NpcsHook.CitizenInfo`
  reads name/race/subrace/entityRef as OPTIONAL record reads;
  injury joins that family (§13.6).

### 13.2 Scope — which rites NPC hands may work, ruled per rite

NPC officiation covers **citizen recipients only** — players
are served by players; a player who wants a rite walks to a
temple and asks, as today. Per rite:

- **Bestowal-on-citizen — IN. This is the driving case.**
  The demand signal is the citizen herself: willing under
  §5.2's unchanged axes, of the temple's faction, present at
  a founder-stamped temple (§13.4). A citizen who has come
  to the faith — by urging (§12), by drift, by birth — and
  stands willing before a vampire altar is the exact
  parishioner Tyler's sentence describes. The priest who
  preached her there completes the gift.
- **Cure-on-citizen — IN, on the same shape.** The demand
  signal is a turned citizen whose own faith accepts the
  cure under the shipped willingness rule (own faith not
  REFUSE-posture — §5.2's axis read the other way, exactly
  as `performCureOnCitizen` already evaluates it), in a
  faction holding a temple whose standing is CURES (§4).
  Citizens are turned by accident and by doors they did not
  choose, and citizens cannot make the journey §0.4 sets
  before players — a mortal church that watches its own
  parishioner carry the sickness and does nothing until a
  player logs in is the same dead altar, mirrored. The
  follow-through already exists: an NPC-worked cure marks
  CURED-UNCONFIRMED like any cure, and
  `citizenConfirmationDaily` dispatches the confirmation
  pilgrimage on the next pass (unless the faction's policy
  is CLOSED — the faction's own shipped choice, whose
  relapse consequence is shipped law, not §13's to soften).
- **Blessing-on-citizen — OUT, named.** The blessing has no
  demand signal: it is a prophylactic gift over a named
  person, initiated today purely by an officiant's decision
  and priced to that officiant. Nobody's state asks for it —
  the unblessed are not sick, only at risk, as is everyone.
  An NPC pass would need an invented target rule (every
  unblessed citizen of the faction? at 25 a head from the
  temple treasury, daily, forever) that no ruling describes
  and that flattens a deliberate act of protection into
  weather. Where there is no demand, there is no standing
  order. Player-initiated only, exactly as shipped.
- **Ward / Mantle-on-citizen — OUT, named.** The same
  demand argument, and a harder one: the ward is a
  30-minute traveler's rite (§11.4). A daily pass firing at
  the 04:00 beat would grant a calm that lapses by 04:30,
  protecting no citizen from anything, at treasury cost —
  the rite's span and the driver's cadence cannot meet.
  Citizens who ARE traveling move under the pilgrimage
  standing orders, and §11.4 already lets a player ward a
  traveler for the road. Player-initiated only.

### 13.3 "No players present" — the definition, named

**The reading: present AT THE TEMPLE.** A temple stands
down for a pass when any player is **online, in the temple's
world, and within `npc-officiation.presence-radius`
(default 48 blocks) of the temple's anchor** at the moment
the pass processes that temple. Any player counts — member
or stranger — because under the shipped officiant law any
player standing at a temple with a priest present may work
its rites (§13.1); presence means *someone is there who
could serve*, and the ruling's own words are "if no players
present," not "if no member is present." 48 blocks is three
times the rite radius: it covers the temple grounds and its
square — everywhere a player must be to see the altar and
step in — and it is a config key, not a constant, so the
reading tunes without a rebuild.

The rejected readings, one line each:

- **(a) No players online server-wide** — a player mining a
  continent away freezes every church on the server; on any
  populated server the institution simply never works. The
  ruling's picture is a church serving its town, not a
  server waiting for an empty hour.
- **(b) No player within the rite radius (16)** — too
  narrow: a player standing across the square, 20 blocks
  from the altar, is present in every sense the word carries,
  and the priests would work the rite in front of him. The
  ruling excludes exactly that picture.
- **(c) No player in the temple's town** — the intent's own
  geography, but Faith has no town read: towns are NPCs'
  internal geography and no hook exposes a citizen's or a
  temple's town (§12.1's finding). Building one is a new
  system; the 48-block presence radius is this reading's
  honest approximation, and the config key is where a wider
  "town" gets dialed in if Tyler ever wants it.
- **(d) No member of the temple's faction online** — wrong
  in both directions: the faction's leader online from
  another continent stands the priests down in a town he is
  not in, while a non-member player standing at the altar
  counts as nobody. Presence is a place, not a roster.

**Evaluation discipline:** presence is read per temple, at
the moment the pass reaches that temple, in temple-registry
order. A player who logs in mid-pass stands down the temples
processed after his arrival and none before; rites already
worked stand — there is no rollback of a completed rite, as
there is none anywhere in this plugin. A player the server
reports as online is present; the pass reads no intent, no
AFK state, no vanish flags.

### 13.4 The trigger — the daily rite pass

**One new step in `runDaily`: `npcOfficiationDaily(now)`,
called after `citizenConfirmationDaily` and before
`citizenPilgrimageDaily`.** The day's order, whole:

1. `driftDaily` — urging moves hearts (§12); conversions
   land inline, so by the time the pass runs, every
   citizen's faith is today's faith.
2. `citizenConfirmationDaily` — the §F13.7 standing order
   keeps its priority: yesterday's cured are dispatched on
   their roads before any new rite is worked.
3. **`npcOfficiationDaily`** — the rite pass (this section).
4. `citizenPilgrimageDaily` — general dispatch reads the
   state the rite pass left, as every step reads the state
   the step before it left (the shipped `prophetDaily`
   already reads conversions the same morning they land).

**The pass, per temple** (temples in registry order):

1. **Standing.** Compose the temple's standings from the
   same pure reads the player rites use (§4 cure standing,
   §5 bestowal = founder-stamped faith). A temple standing
   BESTOWS works bestowals and never cures; a temple
   standing CURES works cures; REFUSES_TENETS /
   REFUSES_FOUNDER / SUSPENDED_LEADER temples work nothing.
   There is no NPC-specific standing.
2. **Presence.** Any player present at the temple (§13.3)
   → the temple stands down for this pass. Nothing is
   logged; a stand-down is a non-event (§13.8).
3. **Officiant.** An eligible PRIEST citizen (§13.6). None
   → the temple works nothing this pass.
4. **Candidates.** The temple faction's living citizens
   (`Temple.factionId` — §12's population, custodian
   divergence inherited and named there), present at this
   temple: located within `cure.temple-radius` of it, or
   unlocated (the shipped convention — an unlocated
   citizen's temple stands in for their location, exactly
   as `performCureOnCitizen` falls back to the officiant's
   temple). For each candidate, in census order, evaluate
   the rite the temple offers:
   - *Bestowal temple:* the citizen is willing under §5.2
     (own faith is the bestowing faith or REFUSE-class;
     MISSION refuses; STANDARD/faithless brought willingly),
     not blessed, no open cure state (§5.3), not already a
     vampire.
   - *Cure temple:* the citizen is a vampire whose own
     faith does not refuse the cure (shipped rule), with no
     other bar the shipped citizen cure checks.
5. **Caps and payment.** Per-temple daily caps (§13.5,
   §13.6) and the treasury (§13.5) gate each act; a failed
   gate skips that candidate and the pass moves on — a poor
   temple works its first rites and leaves the rest for
   tomorrow, in deterministic census order.
6. **One rite per citizen per pass.** A citizen worked by
   the pass is done for the day — the candidate sets are
   disjoint in practice (the turned seek cures, the
   unturned seek the gift), and the rule is stated so no
   future rite can double-work a citizen in one dawn.

**Same-pass conversion — ruled YES, and pinned.** A citizen
whose urging drift crosses 100 in this morning's
`driftDaily` IS a bestowal candidate in this morning's rite
pass: willingness reads current faith (§12.5b's settlement —
the evaluation standing still while urging moves the citizen
past it), and a tenure day exists nowhere in the willingness
law for §13 to invent. The pipeline is the institution
working as Tyler described it — preach, convert, turn, one
dawn — and its pace is bounded not by an artificial lag but
by the real gates: ~100–200 days of urging to convert
(§12.4), the sire cooldown and temple cap to turn (§13.6).

**What gets logged.** The shipped rite event family, naming
the officiant: NPC-worked acts fire the same events a
player-worked act fires (`BESTOWAL_CITIZEN`, `CURE_CITIZEN`),
with the officiant field carrying the priest —
`officiant=<priest name> (NPC priest)` — beside the fields
the events already carry (faith, citizen, tier, offering),
plus `paid-by=temple-treasury`. One store, read by both
event legs (§13.8). A candidate refused by a willingness
axis logs nothing (the pass is not an asking; §5.2's refusal
LINES are player-surface text, and the pass has no one to
say them to) — the citizen simply is not worked, and remains
workable by any player who comes to the temple.

### 13.5 The offering — the temple treasury pays, and the money is spent

**The rail:** the offering is withdrawn from the temple
faction's treasury — `FactionsHook.treasuryWithdraw(
temple.factionId(), amount)` — the same treasury
`depositOffering` pays into. The amount is the rite's own
offering, priced exactly as the shipped citizen rites price
it (cure: `CureMath.cost` at the citizen TEMPLE tier with
the temple faith's posture multiplier; bestowal: the §5
block, 100 × 0.5 = 50). The NPC path invents no price.

**The offering is SPENT, not cycled.** On the player path a
citizen rite moves money officiant → temple treasury: the
church gains. On the NPC path the treasury pays and the
offering is consumed by the rite — candles, wine, the
priest's keep — and is NOT re-deposited. This is the load-
bearing choice of the section, stated plainly: withdraw-and-
redeposit would net to zero, and a gate that nets to zero is
no gate — any treasury holding one offering's worth would
fund infinite rites, paced only by §13.6's caps. Spent, the
offering makes the treasury the institution's real budget:
a rich church's priests work, a poor church's priests
preach and wait, and the faction that wants its church
active funds it the way factions fund everything — through
the treasury offerings already flow into.

**Insufficiency is a skip, never a debt.** Treasury balance
below the offering (or the Factions hook unavailable) →
that rite is not performed. No partial payment, no negative
balance, no IOU record, no event — the candidate waits for
a later pass. There is no reserve floor beyond the balance
itself: the rule is *balance ≥ offering, or no rite*, and if
a faction lets its church's treasury empty, its priests stop
working rites until offerings refill it. That is the design
working, not a failure state.

**Bookkeeping symmetry, named:** Theocracy cure prestige
(`grantCurePrestige`) keys on the temple's faction and the
patient, once per patient per window — it has never read the
officiant. An NPC-worked cure accrues prestige identically
to a player-worked one: the church did the curing, whichever
hands held the rite. Bestowal carries no prestige (§5.4),
on either path. The one asymmetry between the paths is the
payer — a player's purse versus the church's treasury — and
it is recorded in the event (`paid-by=officiant` /
`paid-by=temple-treasury`), so the ledger story stays
readable.

### 13.6 The NPC officiant — eligibility and sire pacing

**Eligibility (all reads over the shipped census):** a
PRIEST citizen of the temple's faith, owned by the temple's
faction, living (`citizenAlive`), at the temple (located
within `cure.temple-radius`, or unlocated — the §13.4
presence convention), **not on pilgrimage** (a priest on the
road is not at his altar — `PilgrimState.active()` for the
citizen key), and **not injured** (§66, below). This is
`priestPresent`'s citizen branch with the officiant and the
presence being the same person — the presence definition the
player rite already trusts, promoted to hands. Where
several priests qualify, the pass takes the first in census
order (deterministic; the registry order the whole plugin
already iterates).

**Bestowal adds the blood:** the officiant-priest must
themselves be turned — the citizen subrace read
(`CitizenInfo.vampire()`), the same read the founder-stamp
derivation uses for citizen founders (§3). A mortal priest
of a vampire faith can preach (§12 needs no blood) and can
witness, but cannot bestow: there is no blood to give (§5's
officiant rule, unchanged by whose hands these are). At a
stamped temple with only mortal priests, the pass works no
bestowals — the church must first gain a turned priest,
which on the player path is one bestowal away, and that is
the honest bootstrap the law intends.

**Sire pacing — the citizen-side analogue, named rates.**
Door 2's hunger cost and sire cooldown are player machinery
(a food level, a per-player stamp) with no citizen fields
behind them, and citizens have no hunger system to charge.
The pacing therefore lives on Faith's own store and carries
the same spirit — *no turning fountain* — at institution
scale:

- **Per-priest cooldown: `npc-officiation.sire-cooldown-days:
  7`.** After an NPC priest bestows, the pass will not use
  that priest as a bestowal officiant for 7 days. The stamp
  lives in Faith's store keyed by citizen id
  (`npc-sire-bestowal-at`, beside `driftProgress` — Faith
  keeps the record because the pacing is Faith's law; NPCs
  records are not Faith's to annotate beyond the subrace
  write the house already makes). Seven days, against the
  player cooldown's hours: a player sire logs off and his
  cooldown runs in real time against a life; a priest is a
  permanent fixture who is always there at the dawn pass, so
  his recovery is priced in days. Flavor, for the report:
  the priest must feed and recover between givings — the
  cooldown IS the hunger analogue, and there is no separate
  hunger charge.
- **Per-temple daily cap: `npc-officiation.bestowal-daily-cap:
  1`.** At most one NPC bestowal per temple per pass,
  however many fresh priests stand there — a stacked
  priesthood cannot burst-turn a town on its first morning;
  the congregation grows by ones. (The priest cooldown then
  rotates the work among priests across the week.)
- **Cure pacing: treasury + `npc-officiation.cure-daily-cap:
  3` per temple per pass.** The player path has no officiant
  cooldown for cures, and the NPC path adds none per priest —
  but an auto-act that spends a faction's money needs a
  daily bound the faction can predict, so cures cap at 3 per
  temple per dawn (each still paid in full from the
  treasury). Three is a parish emergency answered in a day;
  thirty is a treasury decision no dawn pass should make
  alone. Bestowal's cap is 1 because turning is graver than
  curing — the asymmetry is deliberate and named.

**The priest's condition — injury bars officiating,
§66.** NPCs §66 is explicit that a recovering citizen does
not work: injured citizens draw a stipend and their days are
excused. Officiating is work — standing at the altar for the
rite is the priest's labor exactly as the mine is the
miner's — so a priest with `injured()` true officiates
nothing that pass; if he is the temple's only priest, the
temple works no NPC rites (player officiation is untouched —
and note the shipped asymmetry this preserves:
`priestPresent` has never read injury, so an injured priest's
PRESENCE still qualifies a player's rite today, and §13 does
not change that. Presence is a state — the faith is served
here; officiating is an act. §13 gates the act, not the
state.) The read is one additive optional on `NpcsHook` —
`CitizenInfo.injured`, resolved from the record's `injured()`
like the other optional reads — and it degrades by the house
pattern (§7): **an NPCs build that does not expose it leaves
NPC officiation OFF, with a console note** — Faith will not
guess at a priest's fitness, and on the live servers (NPCs
§66 shipped) the read exists. Recipient injury is NOT a
gate, named for completeness: receiving is not working, and
the §13.4 presence rule already decides who is at the altar.

### 13.7 What does not change — restated

- **Consent and willingness are untouched.** §5.2's citizen
  willingness evaluation, the blessing bar, the open-cure-
  state bar (§5.3) — the pass reads them exactly as the
  player surfaces do. NPC officiation changes whose hands
  work the rite, never who must agree to it. A citizen the
  axes refuse is not worked, full stop; there is no
  pressure override, and §12's urging reaches the rite only
  by moving the citizen's faith over seasons, as designed.
- **The standings bind NPC hands identically.** Founder
  stamp, leader suspension, tenet posture — composed from
  the same pure functions (§4, §11.2), read by the pass the
  same way the panels read them. A vampire church's priest
  bestows and never cures; a mortal church's priest cures
  where the standing allows and never bestows; a suspended
  church's priest does neither while the suspension stands.
- **The player path is untouched.** Every shipped rite
  method, refusal, price, and surface stands as-is. The
  build factors the citizen-rite cores so the pass and the
  player surfaces share the envelope and the act — the
  differences are exactly three: who pays (treasury vs the
  officiant's purse), how presence is satisfied (the priest
  himself vs `priestPresent` for a player), and where the
  result goes (the event log vs a returned line) — and the
  refactor must not move a single player-visible refusal,
  price, or message. The pins below hold it to that.

### 13.8 Parity — surfaces the pass creates, and the ones it refuses to

- **Rite event lines — both legs, by construction.** The
  events land in the one store behind `/faith events`
  (text) and the hub's Recent Events page — both legs
  already read `recentEvents()` from the same source, so an
  NPC-worked rite is visible in both, naming the priest, the
  citizen, the faith, and `paid-by=temple-treasury`, with no
  new surface built and none needed. This is the gazette
  pattern the brief was asked to confirm: confirmed — the
  event log IS the both-legs surface, for player rites today
  and NPC rites alike.
- **The urging readout gains NO rites count — considered
  and rejected.** §12.6's readout answers "what is that
  church doing to this town?" in population terms
  (adherents / drifting / total) from pure counting over
  current state. A "rites worked by priests" figure is
  history, not state — printing it needs a new persisted
  per-temple counter, new state invented to display a number
  the event log already tells act by act. The readout stays
  as designed; the log carries the acts.
- **No stand-down surface — argued.** A player never needs
  to see that a temple's priests stood down because he was
  present: the stand-down is a non-event (nothing was
  refused, nothing failed — a citizen simply was not
  auto-served today, and stands servable by the very player
  whose presence caused it, which is the ruling's whole
  intent); it is evaluated at the 04:00 beat, when the
  player in question is almost never watching; and logging
  daily non-events ("nothing happened at <temple> because
  <player> was nearby") would flood the event log with the
  absence of news. The absence of an NPC rite line on a
  morning a player stood at the temple IS the record.

### 13.9 Build shape (adds to §9's Faith 1.2.6 list; Races 1.4.9 untouched by §13)

- `FaithManager`: `npcOfficiationDaily(now)` in `runDaily`
  at §13.4's slot; the citizen-rite cores factored under an
  officiant abstraction (player | NPC priest) shared by the
  player surfaces and the pass (§13.7's three differences,
  nothing else moves); `npc-sire-bestowal-at` stamp map on
  `FaithData` with codec; the presence read as a pure
  predicate over (online players, temple world, temple
  anchor, radius) so it pins without a server.
- `hook/NpcsHook`: `CitizenInfo.injured` — one additive
  optional record read (`injured()`), absence = NPC
  officiation off with a console note (§13.6).
- Config block, beside the `bestowal:` block:

  ```yaml
  npc-officiation:
    presence-radius: 48
    sire-cooldown-days: 7
    bestowal-daily-cap: 1
    cure-daily-cap: 3
  ```

- FAITH-SPEC: §F14 subsection per §13's placement. No new
  player command, no new hub panel — §13.8's surfaces are
  the ones that already exist.

**Tests pin:**

1. **Presence, each boundary:** a player online in the
   temple's world at exactly the presence radius stands the
   temple down (≤ counts as present — the house's radius
   convention); one block beyond it, the pass proceeds; a
   player at the temple's coordinates in another world does
   not stand it down; no players online, it proceeds; a
   player present at temple A leaves temple B (beyond radius)
   working; temples processed in registry order — a player
   arriving mid-pass affects only temples not yet processed
   (the predicate is evaluated per temple at its turn).
2. **Scope:** a willing citizen at a stamped temple is
   bestowed by the pass; a turned, cure-willing citizen at a
   CURES temple is cured (and marked CURED-UNCONFIRMED);
   an unblessed citizen at a willing temple with a rich
   treasury is NEVER auto-blessed across any number of
   passes; a citizen is NEVER auto-warded.
3. **Treasury:** balance ≥ offering → the rite works and the
   treasury falls by exactly the offering (withdrawn, not
   re-deposited — net −offering); balance < offering → no
   rite, no debt, no partial, no event; Factions unavailable
   → the pass works nothing; one temple's empty treasury
   does not block another faction's temple.
4. **Sire pacing:** a priest who bestowed is ineligible as
   bestowal officiant until the cooldown lapses (day 6 no,
   day 7 yes — boundary pinned to the config); a second,
   fresh priest at the same temple is blocked in the same
   pass by the per-temple daily cap (1), and is the working
   officiant the next pass while the first priest cools
   down; cure cap: a fourth cure candidate at one temple in
   one pass waits for the next pass.
5. **Pass ordering / same-pass conversion:** a citizen whose
   drift crosses 100 in the pass's own `driftDaily` (urging,
   priest-doubled) is a bestowal candidate in the same pass
   and is worked (own-faith willingness, §13.4's ruling);
   the same citizen, blessed, is NOT worked (the blessing
   bar outranks the fresh conversion); a citizen with an
   open cure state is never a bestowal candidate.
6. **Standings bind NPC officiants:** a stamped temple's
   pass never cures, even with a turned cure-willing citizen
   present; a SUSPENDED_LEADER temple works no NPC cures
   while vampire-led and resumes the pass after leadership
   flips to a mortal; a mortal temple in a vampire-led
   faction bestows nothing (no stamp) and cures nothing
   (suspended) — its priest stands idle under both gates.
7. **Willingness unchanged:** a MISSION-faith citizen is not
   bestowed by the pass; a REFUSE-faith citizen is; a
   blessed citizen is not; the pass writes no refusal events
   for citizens it skips.
8. **Officiant eligibility:** an injured priest officiates
   nothing (and a healthy second priest at the same temple
   works in his place); a priest on pilgrimage officiates
   nothing; a mortal priest at a stamped temple bestows
   nothing; with the injury read unexposed (pre-§66 NPCs
   shape), NPC officiation is off entirely; a recipient's
   own injury does not bar them from being worked.
9. **One rite per citizen per pass; player path unmoved:**
   a citizen eligible at two temples of one faction is
   worked once, at the first temple in registry order; and
   the §9 suites for the player rite surfaces pass
   unchanged against the factored cores (no refusal, price,
   or message moved).
