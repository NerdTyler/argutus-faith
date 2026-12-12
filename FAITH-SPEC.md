# ArgutusFaith — SPEC (Phase 10 — IMPLEMENTED in ArgutusFaith 1.0.0, 2026-11-27)

A FOURTH stack addon: religion for the Argutus world. Same
architecture law as ArgutusNPCs — a **separate jar**, softdepend on
ArgutusFactions (plus NPCs / Companies / Core integrations when
present), graceful degradation when any of them is absent, GUI-first
management, every number a config key. **Runtime shipped in
ArgutusFaith 1.0.0 (2026-11-27)** from this spec; the pure-logic
foundation (`FaithMath` / `FaithSwitchMath` / `FaithHierarchyMath`,
first shipped tested in the ArgutusNPCs 1.0.0 tree) is now owned by
this repo as `FaithCoreMath` / `SwitchGate`. This file is the spec
of record for the `argutus-faith` repo.

## F1. Religions as objects

A religion has: a **name** (founder-chosen), a **founder** (a
player, an NPC citizen prophet, or seeded), **two tenets** chosen
from the tenet list — Undeath, Harvest, War, Wealth, Knowledge,
Sea, Sun, Darkness, Craft, Death — each carrying small capped
mechanical flavors in the house discipline (nothing uncapped,
nothing that prints money), a **stance** (proselytizing vs insular
— spread behavior), and a **holy text name** (flavor).

- **Seeded world religions**: at install, a config list of a
  handful of religions with distinct tenet pairs exists so the map
  is never faith-empty on day one.
- **Founding**: players may found a new religion at a tier-2+
  temple for a founding cost (config, burned or treasury-routed
  per config).
- **NPC prophets**: a rare citizen event (config, target ~1 per
  server per month) — a citizen becomes a PROPHET, founds a faith
  or a HERESY of an existing one, and their following starts among
  nearby citizens. A named server event: gazette + bridge theater.

## F2. Citizen faith (the ArgutusNPCs integration)

Every NPC citizen gains a **FAITH field** (religion id or none).
Faith drifts and converts through:

- **Temple presence** — citizens in a claim with a temple slowly
  convert toward the temple's faith.
- **PRIEST citizens** — a new service-desk role in ArgutusNPCs:
  staffs a temple, converts faster in a radius, performs funerals.
  A priest present reduces the funeral cost in the death-purse
  waterfall (SPEC §4.6.1) and the temple receives the Theocracy
  tithe properly where applicable.
- **Missionaries** — proselytizing faiths send missionary citizens
  along roads, caravans and transit: religion rides the transport
  network (§24.6) exactly like ideology (§26).
- **Household drift** — citizens drift toward the faith of their
  household/crew over time.
- **State pressure** — §F4 below.

Faith affects: **morale** (citizens of the ruler's faith strike
slower; persecuted faiths strike faster and migrate toward
co-religionist factions — a new input to migration destination
scoring, §22), **citizen requests** (build a shrine, hold a holy-day
observance — §24.3), and **barks** (§24.2).

## F3. Buildings — and the anti-duplication rule

Shrine → temple → cathedral tiers join the town-planner building
set (§9), with per-religion styling accents; a Theocracy's temple
IS its signature building.

**ANTI-DUPLICATION RULE (explicit):** the existing Factions ALTAR
mechanic is the foundation. ArgutusFaith EXTENDS the altar/temple
system — it does not duplicate it. Factions' altar buffs and the
Holy Homeland radius live where they live today; Faith adds faith
identity, membership and spread on top. Hook points: the altar's
claim/radius queries, the temple building records in the town
planner, and the Factions composition snapshot job (shared cadence,
§F4).

## F4. Government integration

**State religion**: any faction may adopt one (leader decision;
director decision in NPC factions). Effects scale by government:

- **Theocracy** — the state religion is LAW: its temple is the seat
  of government; non-adherents are second-class (the honorary-
  citizen pattern from ethnostates: no priest desks, higher
  effective tax). The **Cursed Theocracy** is a dark-tenet religion
  in this seat, using the existing inverted rules.
- **Monarchy** — crown faith: coronation flavor, moderate bonuses.
- **Fascist** — state church, OR state supremacy over churches: the
  state may SUBORDINATE a religion — its priests become state
  appointees and faith drift is steered by the state.
- **Collective** — a state-atheism option (temples convert to
  halls; faiths suppressed — drift down, grievance up among
  believers) OR free faith.
- **Republic** — religious freedom by default: no state-faith
  bonuses, no faith friction, all faiths may build.
- **Oligarchy** — faiths as chartered institutions: temples pay
  charter fees; Wealth-tenet faiths thrive.
- **Junta** — chaplaincy: War/Warlike tenets blessed by the regime,
  others tolerated.
- **Feudal** — the lord's faith per fief: different fiefs,
  different faiths — a patchwork realm with liege-faith pressure.
- **Warband** — trophy faith: conquered temples are rededicated —
  conversion by conquest events.
- **Anarchist** — wild faith: no state anything; prophets flourish,
  schisms are constant.

**Religious composition** mirrors the racial composition math
(weekly snapshots): **HOLY STATE** (90%+ one faith) — full
temple/altar synergy in own land + faith cohesion · **DOMINANT**
(75–89%) — half · **FREE FAITH** (no faith above 40%) — friction
low under Republic/tolerant governments, schism risk low, pilgrim
trade up.

**Government × faith synergies** (same style as Factions
synergies): **Holy Homeland** (already in Factions — cross-ref,
not re-implemented) · **Cursed Theocracy** (already in Factions —
cross-ref) · **Merchant Church** — Oligarchy + a Wealth-tenet state
faith: temple charter income ×2 · **Harvest Communion** —
Collective + a Harvest-tenet faith: communal food efficiency up ·
**Death Sanctified** — any government + an Undeath-tenet faith
adopted by an undead ethnostate: funeral costs waived, and the
estate temple share counts as the estate state share in the death
waterfall (§4.6.1) — Tyler's build, named plainly.

**Heresy + schism**: a faith above a size threshold with internal
tension (prophet events, an ideological government change, foreign
missionary success) may SCHISM — a heresy branch (name = parent +
epithet) that the parent calls heresy: co-existence friction,
temple contests, and in NPC factions a faith schism is a civil-war
fault line (plugged into the §25.9 split factors). Religions may
also MERGE / syncretize, rarely, by director/leader agreement (two
faiths with a shared tenet + allied host factions).

**Holy war**: a faith-based war justification in Factions
diplomacy — declaring on a faction holding your faith's holy site,
or persecuting your co-religionists (an atrocity against citizens
OF YOUR FAITH counts double grievance), is cheaper; crusade-style
calls let co-religionist factions (including NPC factions) join as
allies at a discount (ties to the §25.9 alliance system). This is
now a formal WAR TYPE with its own casus belli, goals and peace
terms — see **§F11**.

## F5. Faith × ideology

Two axes, interacting: ideology = government sympathy (§26), faith
= religion. A Theocracy pushes both as one package; secular
ideologies (Collective state atheism) push faith DOWN; a citizen
can be ideologically loyal but religiously heretic — friction the
director must manage. The math stays two separate distributions
sharing susceptibility inputs (misery radicalizes both).

## F6. Players

Affiliation is voluntary and self-declared: a **/faith panel**
(join/leave a faith, see tenets, temple directory). Player benefits
are the same capped homeland/temple effects Factions already
grants — **NO new player power**. Founding a religion is a player
prestige act with real upkeep: a faith with no temples and no
priests for X days (config) fades to a historical record in the
hall.

## F7. Death and funerals

Faith funeral rites flavor the estate waterfall (§4.6.1): a priest
present = funeral discount; the temple's faith receives the
Theocracy/temple share where applicable; faithless citizens get
the plain rite. Memorial records show the faith symbol / tenet
epithet.

## F8. Cadence, pacing, tests

Conversion is SLOW (temple drift at %/week scale), schisms are
season-scale events, prophets rare (~1/server/month target). Pure
logic (`FaithMath`, shipped + tested in the NPCs 1.0.0 tree):
religious composition bands, conversion drift composition (temple
+ priest + missionary + state pressure × susceptibility), schism
trigger scoring, synergy table integrity, funeral-cost interaction
with the waterfall. GUI: the /faith hub (religions directory, your
faith, temples, found-a-religion flow with informed confirm) plus
faith views in the /npc and /f panels (composition, state-religion
actions).

## F9. Choosing and switching the state religion (Tyler, 2026-11-27)

**Choice at founding.** Every faction, at creation, chooses its
religious settlement in the founding flow: adopt an existing
religion as state faith, declare NO state faith (a free/faithless
settlement per its government defaults), or — Theocracy only, see
below — found one. The choice is recorded as the faction's
**founding religious settlement** and displayed in /f info and the
/faith panel. Player factions choose freely at founding; NPC
faction seeds specify theirs.

**Theocracy founding privilege (Tyler's explicit rule).** A
faction founded as a THEOCRACY founds its religion as part of
faction creation: the founder designs the faith in the founding
flow (name, 2 tenets, proselytizing/insular) at **no separate
founding cost** — the normal temple-tier founding cost is waived
and the faction's first temple is its seat. Faith and faction are
born together: the founder is recorded as the faith's
founder/prophet-figure, the state faith is set automatically, and
the Cursed variant applies by tenet choice as specced (dark tenets
→ Cursed Theocracy). Non-Theocracy factions founding a religion
later use the normal temple + cost route. **Edge, specced
explicitly:** a faction that CONVERTS to Theocracy later
(government change) without a state faith gains a one-time
found-or-adopt prompt under the same privilege (cost waived).

**Switching — allowed, under conditions** (all config;
`FaithSwitchMath` coded + tested):

- **Authority by government** (mirror of its decision style):
  leader decree (Fascist/Monarchy) · decree with council (Junta) ·
  member vote (Republic/Collective) · conclave (Theocracy — a
  Theocracy switch is a REGIME event, see consequences) ·
  lord-by-lord assent (Feudal — fiefs may keep the old faith, so a
  switch can produce an instant patchwork) · tribunal review
  (Technocracy) · board charter amendment (Oligarchy) · consensus
  roll (Anarchist — mostly fails to bind anyone, flavorfully) ·
  the chief's word after a glory deed (Warband).
- **Presence condition:** the incoming faith needs a real
  foothold — ≥10% of citizens adherent OR an active temple/shrine
  of it in faction land. Waived when switching to NO state faith
  (secularization) and waived for the Theocracy founding privilege.
- **Cooldown:** minimum 30 days between state-faith changes
  (config), and **no wartime switches, period** — except
  government-change-forced ones (a flip/coup that changes the
  government drags the settlement with it).
- **Cost:** a treasury re-dedication cost scaled by temples held —
  each temple must be rededicated (real builder time to convert)
  or it stays with the old faith as a **contested temple**. Priests
  of the old faith leave their desks; they may migrate to
  co-religionist factions (wired into migration scoring as a
  priority cause).
- **Consequences** (the friction that makes switching a decision,
  not a toggle): adherents of the OLD faith take a loyalty shock —
  strike-speed up and migration-out pressure for a config period
  (the "abandoned faithful" window). If the old faith held ≥50% of
  citizens, a **LOYALIST REMNANT** movement forms (the §26 movement
  machinery defending the old faith — a schism seed and a civil-war
  fault line). Co-religionist foreign factions gain a grievance
  (you apostatized their faith); the NEW faith's factions gain a
  kindred bonus. The old faith may declare the faction's temples
  contested (a holy-war justification ingredient, §F4). A Theocracy
  switch additionally rolls the coup/legitimacy table once — the
  god changed; someone will object with a knife.
- **NPC factions:** the Director switches only when (a) the state
  faith's citizen share has fallen below a config floor (default
  <25%) AND another faith exceeds it for a sustained period
  (default 7 days), or (b) a PIOUS/REFORMER persona wins leadership
  and the presence condition is met, or (c) a civil-war settlement
  imposes it. NPC switches follow the same consequences — they are
  how faith maps actually change over a season.
- **History:** every faction's /faith view shows its religious
  settlement HISTORY (founded with X → adopted Y on date →
  secularized on date). Apostasy is remembered; memorial/hall
  records include it.

## F10. Hierarchy — who rules whom (Tyler's design lock, 2026-11-27)

The Fascist-state-religion vs Theocracy distinction is HIERARCHY,
and it is mechanical, not cosmetic (`FaithHierarchyMath` coded +
tested):

| | **Theocracy — the faith rules the state** | **Fascist — the state rules the faith** |
|---|---|---|
| Founding | **Free faith-founding at faction creation** (exclusive) | No free founding — normal cost/temple route, or adopt an existing faith |
| Priests | Sovereign priesthood; temple = seat of government | State appointees — the state replaces priest-desk citizens at will and steers drift strongly (ministry effect) |
| Tenet conflicts | The faith CONSTRAINS the ruler: tenet-compliance checks — state actions violating the tenets (a Harvest faith's state waging aggressive war in planting season; an Undeath faith's state banning undead citizens) trigger priesthood **censure**: strike pressure from the faithful + legitimacy/coup-table pressure. The god outranks the leader, mechanically | The faith CANNOT constrain the leader. Conflicting tenets are quietly "reinterpreted": a config chance per conflict for a **SCHISM** — the true believers split off as a heresy rather than bind the state |
| Switching | Conclave + legitimacy roll (§F9) | Easier: decree, shorter cooldown (config 14d vs standard 30d) — the church serves at the state's pleasure |
| Temple synergy | **Full** temple/altar synergies (Holy Homeland etc.) | **Half** the Theocracy's values — the building is a ministry office, not a seat of power |
| Holy war | Authority lives with the faith | The state faith CANNOT declare holy war on its own — only state wars with faith grievances as ingredients |
| Foreign faiths | — | Drift resistance bonus inside state-church territory (state media + church monopoly) |

**Cult of the State (Fascist unique path).** Instead of adopting a
god, a Fascist state may elevate ITSELF — the leader/nation — as
the state cult: it occupies the state-religion slot, its tenets are
fixed as **[Leader, Nation]** (a tenet pair unavailable to normal
founding), its priests flavor as commissars/celebrants, and it
carries the strongest foreign-faith resistance + strongest citizen
loyalty/strike suppression of any state faith. But: **every real
religion counts it as HERESY** — all faiths gain a standing
grievance ingredient against the cult-state, and Theocracies'
holy-war justification against it is cheaper. And **the cult dies
with the regime**: a government change away from Fascist (or a
successful coup) collapses it to a historical record instantly.

**ANTI-DILUTION RULE.** No other government gets the Theocracy's
three exclusives: (1) free faith-founding at creation, (2)
faith-over-ruler constraint, (3) full temple sovereignty synergies.
Fascist state religion is an INSTRUMENT row in the §F4 government
table — the hierarchy line ("who can overrule whom") is drawn in
the table itself.

## F11. Religious warfare — a formal WAR TYPE (Tyler, 2026-11-27)

Religious war is a distinct **war type** in the Factions war
system, declared and fought alongside (and sometimes stacked with)
the existing war types. It is NOT a flavor of territorial war: its
casus belli, its war goals, its scoring and its peace terms are
all faith-shaped. **Status (2026-11-27): runtime pulled forward into
the Faith 1.0.0 + Factions 1.3.0 build.** The Faith side (registry,
CB evidence evaluation, settlement application, holy-site registry)
is implemented in ArgutusFaith 1.0.0; the war itself (declaration
flow, war registry types, scoring, peace GUI) is implemented in the
Factions plugin.
**Hook points (Factions war system):** the war-declaration flow
(grounds picker + evidence), the war registry (a war carries a
TYPE set, §F11.6), war-score accrual, the peace-terms GUI, the
atrocity ledger (§13.1 of the NPC SPEC), the prisoner system
(v1.1 POW), and the alliance/join-war mechanics (§25.9).

### F11.1 Casus belli — faith-specific, evidenced

A religious CB exists only when the war registry can point at
evidence, shown in the declaration GUI like every other ground:

- **Persecution of co-religionists.** Atrocities against citizens
  OF YOUR FAITH by the target faction. The double-grievance rule
  (§F4) becomes a formal CB when the target's faith-ledger against
  your faith crosses a config threshold (atrocity points within a
  config window). Evidence: the atrocity ledger filtered by victim
  faith.
- **Seizure or desecration of temples / holy sites.** A target
  that holds, rededicated by force, damaged or destroyed a temple
  of your faith — or holds a HOLY SITE — grants a standing CB to
  every faction of that faith. **Holy sites (definition):** a
  religion's FOUNDING TEMPLE (the temple at which it was founded;
  for a Theocracy-founded faith, its seat temple) and its
  highest-tier CATHEDRAL(S) are registered as that faith's holy
  sites in the Faith registry at founding/raising; the registry is
  public (holy sites are famous places, not secrets).
- **Apostasy enforcement.** A faction that switched AWAY from a
  faith it previously shared with you, inside the §F9 switching
  cooldown window, may be declared on by factions of the abandoned
  faith to restore it. The CB lapses with the cooldown. Evidence:
  the target's settlement history (§F9).
- **Heresy suppression.** A parent faith holds a standing CB
  against its own SCHISM branch when the branch holds temples
  (contested-temple condition, §F4) — the parent may declare to
  suppress the heresy. The branch holds the mirror CB only while
  it is the one being persecuted (atrocity evidence), not for
  existing.
- **The cult-state CB.** Every real faith holds a standing,
  cheaper CB against a Fascist CULT OF THE STATE (§F10) — no
  further evidence needed; the cult's existence is the evidence.

### F11.2 Who may declare — the gate

The declaring faction's **state faith** must match the CB's faith,
OR the faction must be a **Theocracy** of that faith, OR the faith
must be the faction's **majority citizen faith** AND the faction
is a Theocracy or has that faith as state faith — there is no
fourth door: a faithless state may not borrow its citizens'
religion as a sword (its citizens' persecution still accrues
grievance and may be answered by co-religionist states). A faction
with NO state faith and no faith majority may never declare a
religious war.

- **Theocracy discount:** Theocracies declare religious wars at
  reduced cost (config multiplier on the Factions war-declaration
  cost) — defending the faith is their state's founding purpose.
- **Call to the Faithful:** a Theocracy (or any declarer, at full
  cost — config) may issue a CALL TO THE FAITHFUL at declaration:
  every faction whose state faith (or Theocracy faith) matches may
  JOIN as a belligerent at a discount (the §25.9 alliance join
  mechanics, discounted join cost), gaining the SAME war goals.
  Player and NPC factions both receive the call (NPC acceptance by
  director diplomacy scoring, §F11.5).
- **Non-co-religionists may NOT join** a religious war as
  belligerents. They may participate only as mercenaries or as
  ordinary allies under the normal Factions alliance rules — with
  no religious war goals and no claim on religious peace terms.

### F11.3 War goals and scoring — religious, not annexationist

The attacker's goals are limited to:

- **Control / rededication** of contested temples and holy sites
  of the faith (the site's religious administration transfers;
  the building is rededicated, never required to be demolished).
- **Liberation of co-religionist population centers:** claims
  whose citizen majority is the attacker's faith transfer
  RELIGIOUS ADMINISTRATION (temple rights, priest desks, faith
  drift direction). The LAND itself changes hands only if the
  peace settlement also satisfies the Factions territorial war
  rules (§F11.6) — a religious war alone does not annex soil.
- **A religious settlement on the loser** (§F11.4).

**War score** accrues from: holding/rededicating temples and holy
sites, defending co-religionist-majority claims, and the normal
Factions battle results. It does NOT accrue from civilian kills.
Killing the faithful of ANY faith during a religious war accrues
atrocity on the normal ledger (§13.1) — and killing YOUR OWN
faith's civilians in the enemy's land (your co-religionists, the
very people the war claims to defend) is the **worst ledger
class**: full atrocity, extra infamy multiplier (config), and it
feeds the ENEMY's persecution CB. A religious war fought by
massacring the faithful is self-defeating by construction.

**Morale of the faithful (no new buffs):** while their temple
claim is besieged in a religious war, faithful citizens strike at
ZERO (they will not strike against a state defending their
temple) and faith guards use the EXISTING defensive numbers
(claim-bound leash, war-only engagement, §4/§13.1) — flavor
through existing numbers only. The defender's faithful generate
NO Dread for defending temples (Dread is for purges, not piety).

### F11.4 Peace terms — the religious settlement

The peace GUI gains a religious-settlement block (available when
any belligerent war type is religious), chosen per the normal
peace rules and war-score entitlement:

- **Temple handover / rededication:** named temples or holy sites
  transfer religious administration to the winner's faith.
- **Holy-site custodianship:** a holy site's custodianship passes
  to the winner's faith (the site stays famous; its priests
  change). Custodianship of a founding temple is the deepest cut
  a faith can suffer short of extinction.
- **Forced religious freedom:** the loser adopts NO state faith
  and may not persecute any faith for a config term (a settlement
  lock in the §F9 switching machinery — the loser cannot re-adopt
  or switch state faith until the term lapses).
- **Forced conversion of the state faith (the nuclear option):**
  the loser adopts the winner's faith as state faith. Requires
  OVERWHELMING war score (config threshold, higher than any
  territorial term) — and the §F9 switching consequences apply IN
  FULL: temple rededications, abandoned-faithful backlash, the
  loyalist remnant (now with a foreign sponsor — the remnant may
  receive the OLD faith's factions' support, contracts and calls).
  A forced conversion plants the next war inside the peace.
- **Reparations to the faith:** money paid not to the winning
  faction but to the TEMPLES/treasuries of the faith's factions
  (split by the Faith registry), funding rebuilding of
  desecrated sites.
- **Prisoner release:** on any religious peace, co-religionist
  prisoners are freed FIRST (before any ransom accounting in the
  v1.1 POW system); a settlement may also mandate general release.

### F11.5 NPC factions and Directors

- NPC factions evaluate religious CBs through the same director
  diplomacy/war scoring as other wars, with the Phase 9 handicaps
  intact: an NPC faction may ANSWER a call to the faithful and
  fight beside a player declarer, but it may NOT declare an
  offensive religious war against a PLAYER faction on its own
  initiative (defensive and NPC-vs-NPC religious wars are
  unrestricted). An NPC Theocracy is the most likely NPC declarer
  against other NPC factions — the faith map churns without ever
  aiming itself at the players.
- **Player-faction Directors NEVER declare religious wars** —
  "declare a religious war" joins the §25.7 NEVER list explicitly.
  A Director may surface an available religious CB in its advisor
  briefing (evidence + projected cost), and may administer an
  ongoing religious war's standing orders like any war — the
  decision to declare is the leader's alone, always.

### F11.6 Interaction with other war types — stacked wars

A war carries a SET of types. A religious CB and a territorial CB
may be prosecuted in the SAME war (declare with both, pay both
costs, both evidence blocks shown): war goals then include the
territorial goals, and land annexation at peace is limited to
(the territorial goals) ∪ (holy sites + co-religionist-majority
claims tied to the religious goals). A purely religious war that
tries to annex beyond its goals at the peace table is refused by
the peace GUI — the terms must match the types declared. Wars of
other types gain NO religious terms unless a religious type is
added by a co-religionist belligerent joining with its own
declaration (and its own goals).

### F11.7 GUI

- The Factions war-declaration flow gains the **war-type
  picker**: each available type lists its grounds with LIVE
  evidence (faith-ledger totals, holy-site registry entries,
  settlement-history lines), costs (incl. the Theocracy discount
  and call-to-the-faithful cost), and the goals that type unlocks
  — the standing informed-confirm discipline: nobody declares a
  holy war by misclick.
- The **/faith panel** shows: active religious wars (belligerents,
  goals, score), open calls to the faithful with join buttons,
  your faith's holy sites and who currently holds them, and your
  available religious CBs with their evidence.

### F11.8 Tests (for the Faith phase build)

Pure-logic candidates, named now: CB evidence evaluation per
ground (threshold/window logic), declaration-gate matrix
(state faith / Theocracy / majority — and the faithless refusal),
join eligibility (co-religionist only), war-score source
filtering (civilian kills contribute nothing and flag atrocity),
peace-term entitlement (forced conversion's overwhelming-score
threshold; annexation limited to declared goal sets), and the
cult-state standing CB.


## F12. First-run migration, modularity and install order (Tyler, 2026-11-27)

**Modularity / install-order-independence principle.** ArgutusFaith
must work correctly no matter WHEN it is installed relative to the
rest of the stack and no matter which addons are present. No faction
may ever be stranded without a religious settlement because Faith
arrived late, and no system may hard-require another addon's jar.

**First-run migration.** On first enable — and re-checked on the
daily cycle — Faith scans `FactionsHook.allFactions()`. Every
faction with NO settlement record gets one with
`settlementPending = true`. The pending choice is offered to the
leader when they open /faith (a highlighted entry in the settlement
panel — NO nag popups): adopt a faith, declare NO state faith, or
found one; any of the three resolves the pending flag, and
dismissing the panel leaves it re-openable. A brand-new faction
appears in `allFactions()` with no record, so the SAME machinery
covers fresh creations — Faith cannot hook Factions' creation event
directly, and does not need to.

**Theocracy privilege, unified.** The §F9 founding privilege
attaches to exactly one condition: *a Theocracy that has never held
a state faith*. Whenever such a faction is first seen — pre-patch,
freshly created, or freshly CONVERTED to Theocracy — its record
carries `theocracyPrivilege = AVAILABLE`. Founding free through the
privilege (or adopting through it) consumes it exactly once and
sets the state faith. A Theocracy that has held a state faith at
any point never (re)gains it. Migration is idempotent: re-running
it changes nothing.

**Factions-only mode.** When ArgutusNpcs is absent, everything
faction-level works: the registry, settlement + migration,
switching, CB evidence, settlements, and temples registered by
PLAYERS (the /faith GUI "Register temple here" flow records the
targeted block's location + chosen tier against the claim owner
from `FactionsHook.claimOwnerAt` — Faith never reaches into
Factions altar internals beyond claim ownership). Citizen-level
effects (drift, prophets, composition from citizens) simply no-op
and composition/majority read as NONE/"" until NPCs is installed.
NPC-OWNED faction records live in the NPCs store and are NOT
Faith's to migrate — Faith skips them.

**v1 simplifications, stated plainly.** (1) Vote governments
(Republic/Collective): full vote machinery belongs to Factions; in
Faith v1 the leader initiates the switch, the history records
"vote passed", and the effective cooldown is the standard ×1.5 —
the vote is paid for in time. Junta's decree-with-council is
treated as decree. (2) Theocracy censure (§F10) is a standing
pressure VALUE accrued daily (at war + violated tenet) and exposed
via `censurePressure(factionId)`; the strike/legitimacy wiring that
consumes it is NPCs'. (3) Persecution evidence: NPCs' internal
atrocity events are not visible across the softdepend boundary, so
Faith keeps its OWN faith-atrocity ledger, fed by the public
`recordPersecution(religionId, byFaction, points)` method that
NPCs/Factions call. (4) Religious wars are READ-ONLY in the /faith
panel in v1 ("see /f diplomacy") — declaration, scoring and peace
live in Factions 1.3.0.


## INTERFACE LAW (Tyler 2026-11-27 — standing rule, all plugins in the stack)

Every player-facing function ships TWICE: (1) a GUI path in the
relevant hub/panel — the primary surface: buttons, lists, confirms,
progress displays — and (2) a TEXT COMMAND with FULL functional
parity: anything doable in the GUI is doable by command and vice
versa, never a stub, never read-only. Commands follow the house
pattern (hub command + subcommands, tab completion, help output).
Admin/RCON surfaces keep the house pattern (console status/override
commands) IN ADDITION, not instead. Controller parity rides on the
GUI side. Every release report carries an interface-parity line per
plugin; an exception is named explicitly as parity debt with the
release that closes it — silence is not a waiver.

CROSS-REF (2026-11-27, Races subrace redesign): the Undeath
tenet and the Death Sanctified synergy read the SUBRACE layer
(Races SPEC, Subraces section): an "undead citizen" is a
citizen of any base race carrying the VAMPIRE subrace; an
undead ethnostate = a VAMPIRE EFFECTIVE-RACE majority under
SUBRACE UNITY (Races SPEC: effective race = Vampire subrace
if present, else base race — one shared function).
Systematic FORCED CURING of co-religionists (curing a prisoner
citizen's subrace against their will, at scale) is PERSECUTION
EVIDENCE for the §F11 religious-war CB list.


## F13. Pilgrimage — the road is the rite (Tyler approved the system 2026-11-27; DESIGN chapter — implementation wave to be scheduled; all numbers DESIGN DEFAULTS awaiting Tyler / the balance audit)

(Appended at file end per this file's convention; nothing above
is renumbered. §F11's holy-site registry, §F2's drift and the
Races SPEC's cure are the load-bearing citations — this chapter
defines the pilgrimage side of each contract and redefines
nothing on the other side.)

### F13.1 What a pilgrimage is

A **pilgrimage** is a single, declared journey: a believer
travels — physically, in the world — from a home temple of
their faith to a **holy site of the same faith** (§F13.2), and
on arrival performs the **rite** at the site's altar. Departure
declared, road walked, rite performed: that is the whole act.
There is no pilgrimage meter to feed, no daily devotion to
maintain, no progress bar that decays — a pilgrimage is one
journey, undertaken rarely, and the no-maintenance law applies
to it in full: between pilgrimages the system asks nothing of
anyone.

**Who may go.** Any adherent of a faith: a **player** who has
declared the faith (§F6 — affiliation is voluntary and
self-declared) or a **citizen** whose FAITH field (§F2) names
it. The faithless cannot pilgrimage — no faith, no site, no
rite; they can still travel anywhere as tourists (§F13.9). A
pilgrim's destination faith is their faith **at departure**;
converting mid-road does not retarget the journey (§F13.9).

**One at a time.** A person holds at most one ACTIVE
pilgrimage. Starting one is a deliberate act (the departure
rite, §F13.3), abandoning one is free and unpunished (the road
simply ends; no record beyond the Annals-quiet fact that no
completion followed), and completing one starts the cooldown
(§F13.6) — pilgrimage is a major act, not a rotation.

### F13.2 Destinations — holy sites and relic temples

A valid destination is a place already sacred in the registry,
never a place a player merely nominates:

- **Holy sites (§F11.1, cited):** the faith's FOUNDING TEMPLE
  and its highest-tier CATHEDRAL(S), as registered in the Faith
  registry at founding/raising. The registry is public — a
  pilgrim always knows where their faith's sites are.
- **Relic temples:** a temple of the pilgrim's faith where a
  RELIC of that faith rests (Artifacts §A1.2 class RELIC, §A5.2
  — Artifacts supplies the single fact "relic of this faith
  rests here" through its hook; Faith reads it). A relic is a
  destination's DRAW: the founding temple is where the faith
  began, but the cathedral housing the saint's remains is where
  the faithful actually walk to. A relic that moves (theft,
  ransom, transfer — Artifacts §A7/§A8) moves the destination
  with it; the pilgrimage targets the relic's CURRENT home
  temple, re-validated at the rite (§F13.5).

**Tier floor.** Destinations are temple-tier or above by
construction: founding happens at a tier-2+ temple (§F1) and
cathedrals are the top tier (§F3). A SHRINE is never a
destination — the road must lead somewhere that matters. A
relic resting in a shrine-tier temple (a canonization at a
small temple, Artifacts §A3.2) makes that temple a valid
destination anyway — the relic outranks the tier; flagged here
as a deliberate exception, not an oversight.

**The cathedral case.** A cathedral raised as a Great Project
(NPCs §30.2 item 3) becomes a holy site on completion (the
§F11.1 registry rule — highest-tier cathedrals register at
raising). **Pilgrim traffic is the cathedral project's payoff:**
§30 builds the monument; this chapter is the road that fills
it. A faction that raises a cathedral and hosts a relic owns
the faith's greatest draw, and §F13.5's offerings and visitor
spending are the return on the project's staged bill.

### F13.3 The route — declaration, distance, honest travel

- **Departure.** The pilgrim declares at a **home temple**: any
  temple (shrine-tier suffices to START — the road begins at
  your local altar) of their own faith, via the departure rite
  (GUI or command, §F13.11). The declaration records: pilgrim,
  faith, home temple, chosen destination, departure day. A
  player with no reachable home temple of their faith may
  declare at any temple of their faith anywhere — the record
  names wherever they actually knelt.
- **Minimum distance.** The destination must be at least
  `pilgrimage.min-distance` (default **600 blocks**, straight-
  line between the home temple and the destination) from the
  declaration point, and may not BE the home temple. A shrine
  next door does not count; the road is the rite. Distance is
  checked at declaration (an ineligible destination is refused
  in the GUI with the distance shown — informed confirm, never
  a silent no) and re-checked at the rite.
- **Honest travel.** The journey is real traversal: walking,
  riding, the roads and highways (§24.6 transport network,
  NPCs §30 highways), ports and ships — the network exists to
  be ridden, and using it is intended, exactly as missionaries
  ride it (§F2). What voids a pilgrimage is **instantaneous
  displacement**: a position jump beyond
  `pilgrimage.teleport-jump-blocks` (default 100) in a single
  tick with no transport-network cause (no port/ship/rail
  transit state) breaks the journey — the pilgrimage lapses
  (not a completion, no penalty, may be re-declared). **Fast
  travel is not a transport cause (R50, Tyler 2026-11-27:
  "Fast travel voids it, not spiritual at all"):** waystones,
  waypoint mods, home/bed teleports, admin teleports — any
  displacement that is not traversal of the world by foot,
  hoof, hull or the cited network VOIDS the journey, explained
  or not; a mod's travel feature does not become legitimate
  by being installed. The rule is stated against the
  displacement, not the command, so any future travel system
  that moves a player without traversal voids the same way.
  Config may relax the rule to a warning for servers that want
  loose enforcement — the default is strict, by Tyler's word:
  the road is the rite, and a road not walked is not walked.
- **Death en route.** The pilgrimage ends (lapsed, as
  abandonment). The road's dangers are the world's own — mobs,
  weather, terrain, other players (§F13.8) — and this chapter
  scripts NONE of them: no ambush events, no blessed-weather
  rolls, no encounters table. Minecraft is already dangerous
  enough to make 600 blocks mean something.
- **No clock.** There is no time limit and no pace scoring. A
  pilgrimage declared in spring and completed in autumn is
  complete. (One exception, and it is not a pace rule: the
  cured vampire's confirmation, §F13.7, carries the cure's
  own deadline — R49 — because what expires there is not the
  journey but the cure itself.)

### F13.4 Citizen pilgrims — the request, the road, the empty desk

Citizens pilgrimage too, and their road runs on rails this
stack already laid:

- **Origin: a citizen REQUEST (§24.3).** Artifacts §A5.2 named
  the family: "citizen requests to visit the relic's temple."
  A citizen of a faith may request pilgrimage leave — to their
  faith's founding temple, its cathedral, or a relic's temple —
  with request pressure rising on faith events: a canonization
  (Artifacts §A3.2), a relic's arrival at a new home, a holy-day
  observance (§24.3/§24.4), or the citizen's own cure
  (§F13.7 — the confirmation request is the highest-priority
  member of the family). Grant policy is the owner's: players
  grant/deny in the /npc requests surface; the Director grants
  under its mandate using the faction's faith posture (a
  Theocracy grants readily — pilgrims are its state working;
  a Collective state-atheism settlement denies by default —
  government flavor through the existing request machinery,
  no new policy engine).
- **The road: transit, not teleportation.** A granted citizen
  pilgrim enters **transit** on the transport network — the
  same machinery as migration transit (§22) and caravan routing
  (§24.5/§24.6): duration from route distance and the best
  available mode (road → highway → rail → ship), tolls and fares
  paid from the citizen's purse on the normal rails (transfers,
  never faucets). Where a caravan already runs toward the
  destination town, the pilgrim travels WITH it (§24.5 — safety
  in the convoy); where none runs, pilgrims from one faction
  to one site travel as a **pilgrim party** (the daily cycle
  batches departures, config party window) — a handful of
  citizens on the road together, which is also the unit §F13.8
  protects and §F13.4's war paragraph endangers.
- **The empty desk is the price.** The pilgrim's post stands
  vacant for the whole journey (travel + the stay, §F13.5).
  No substitute spawns, no output continues — the owner feels
  the absence exactly as they feel a migrant's. This is the
  cost that keeps citizen pilgrimage honest without a fee:
  a faction that sends its priest on the road has no priest
  until she returns.
- **Caps.** Per-faction citizen pilgrims simultaneously en
  route are capped (`pilgrimage.citizen-concurrent-cap`,
  default 3) and completions per faction per period are capped
  (`pilgrimage.citizen-period-cap`, default 6 per 30 days) —
  pilgrimage seasons swell after a canonization; they do not
  empty the town.
- **Theater (R51, Tyler 2026-11-27).** Pilgrim parties are
  NEWS: a party's departure and its return are posted to the
  bridge and entered in the Gazette (the §24.1/§10 theater
  channels, cited) — who walks, to which site, and who came
  home. This is an explicit Tyler carve-out: the Gazette's
  on-demand standing rule and this chapter's original
  bridges-nothing stance are overridden for pilgrimage, by
  his ruling, because a road full of the faithful is exactly
  the kind of thing a living world announces. Completions
  carry the same theater (§F13.6).

### F13.5 Arrival and the rite — what the destination gains

- **The rite.** On arrival the pilgrim performs the rite at
  the destination's altar (player: interact/GUI confirm while
  present in the temple; citizen: automatic after the stay
  below). The rite validates: same faith as departure,
  destination still a valid site of that faith (a relic
  re-validated at its current home, §F13.2), distance rule met.
  A destination **lost** mid-journey — temple destroyed,
  rededicated to another faith (§F9 contested temples), relic
  stolen — fails the rite honestly: the pilgrimage lapses at
  the door, and the pilgrim may re-declare to another site of
  their faith with NO cooldown (the road was walked; the
  failure was the world's, not theirs).
- **The stay (citizens).** A citizen pilgrim remains at the
  destination `pilgrimage.stay-days` (default 1 day) — praying,
  and spending: lodging/food purchases in the destination town
  through the normal money loop (§16 visitor tag — the same
  loop cure-seekers already feed, Races SPEC cure: "cure-
  seekers spend in the town as pilgrims"). Then the return
  transit (§F13.4 rails, reversed). The completion lands on
  RETURN (§F13.6) — a pilgrimage is a round trip; the saint
  is visited, and then you go home and live differently.
- **Offerings — transfers, always.** At the rite, an offering
  moves from the pilgrim's purse to the destination temple's
  faith economy (the temple receives offerings exactly as cure
  offerings are received, Races SPEC: paid INTO the temple,
  never burned, never spawned). Citizens offer
  `pilgrimage.offering-citizen` (default 10) drawn from the
  purse under the normal spending rules — a citizen too poor
  offers what they have, down to nothing; the rite is never
  refused for poverty. Players choose their offering in the
  rite GUI (default suggestion `pilgrimage.offering-player-
  default` 25, minimum 0) — for a player the journey is the
  cost; the offering is devotion, not a fee.
- **The destination's ledger of gains.** Offerings (above) +
  visitor spending (§16) + one quiet strategic fact: pilgrim
  arrivals are recorded per temple (a traffic count in the
  /faith temple view). A cathedral that draws the faithful is
  visibly worth its Great Project bill (§30) — and a holy site
  nobody visits is a fact its faction can read. No other money
  moves. Pilgrimage prints nothing.

### F13.6 Completion — what the pilgrim brings home

Completion is recorded at RETURN (players: returning to any
temple of their faith and closing the pilgrimage in the GUI/
command — or automatically on first entering their home
faction's land after the rite; citizens: on transit arrival
home). Effects, all capped, all through cited machinery:

- **The pilgrim record (identity).** Completions, destinations
  visited, and the road dates enter the pilgrim's record —
  shown in the /faith panel (players) and the citizen's sheet
  (citizens). Like heraldry (§28.15 precedent), the record is
  identity first: it is who this person has shown themselves
  to be.
- **Theater (R51, Tyler 2026-11-27).** A completion is
  ANNOUNCED: a bridge post and a Gazette entry name the
  pilgrim, the site, and the road (departure and return dates)
  — for citizen parties, the party as a body (§F13.4). The
  announcement is the completion's public face; the record
  above is its private one. (Tyler's carve-out from the
  on-demand Gazette rule — see §F13.4.)
- **Certainty (citizens).** A completed pilgrimage deepens the
  citizen's own faith: their conversion susceptibility
  (FaithMath composition input, §F8) is multiplied down
  (`pilgrimage.certainty-susceptibility-mult`, default 0.5)
  for `pilgrimage.certainty-days` (default 90 days). The
  pilgrim came back *sure*. This is a drift-resistance fact
  about one citizen, priced inside FaithMath's existing
  composition — no new conversion path.
- **The return — inspiration (drift).** The pilgrim comes home
  *inspiring*: for `pilgrimage.inspiration-days` (default 14)
  after return, the pilgrim acts as a household-scale missionary
  — a **returned-pilgrim term** added to FaithMath's drift
  composition (§F8: temple + priest + missionary + state
  pressure × susceptibility — this chapter adds the fifth
  input; Faith prices it) pushing the pilgrim's household and
  crew (§F2 household drift) toward the pilgrim's faith. A
  player pilgrim's household citizens receive the same term —
  players do not drift (§F6), their households do. Magnitude
  is Faith's config, sized against the missionary term: a
  returned pilgrim is a strong local witness, not a second
  priesthood.
- **The Crown ledger event (small, capped, ungrindable).**
  Completions append ONE event class to Crown's legitimacy
  ledger — PILGRIMAGE_COMPLETION, feeding the **faith-sanction**
  input (§C4: state faith's approval; Theocracy fusion).
  Crown's rules govern absolutely: legitimacy is derived and
  read-only, there is NO API path that adds it outside the
  event ledger (§C4 tested invariant) — a completion IS a
  ledger event, appended by the daily cycle from Faith's
  completion records, never by a player action at the altar.
  The delta is priced in CROWN's config (cited, not copied
  here). Anti-grind, mirroring the cure's anti-farm (Races
  SPEC): a completion counts toward the ledger **once per
  unique person per `pilgrimage.ledger-window-days`** (default
  90) and counted completions per faction are capped per
  period (`pilgrimage.ledger-faction-cap`, default 10 per 30
  days). Repeat roads inside the window are devotion, not
  statecraft — the record grows (§F13.6 identity), the ledger
  does not.
- **Cooldown.** After completion, the pilgrim may not declare
  again for `pilgrimage.cooldown-days` (default **30** — the
  §F9 switching cooldown's scale: the system's other "major
  religious act" interval). The confirmation pilgrimage
  (§F13.7) is exempt from the cooldown as a FIRST pilgrimage,
  and itself starts the cooldown when completed.

### F13.7 The confirmation pilgrimage — the cured walk back (the cure interlock)

Pilgrimage and the cure share the road by design (Races SPEC:
"the pilgrimage survives only as flavor — the journey to a
willing church is the ordeal"). This section makes the cured
vampire's first pilgrimage a designed beat of the cure itself:

- **The state.** A vampire cured at a temple (Races SPEC cure —
  shrine/temple/cathedral by the vampirism's age, officiated by
  a priest, offerings into the temple) leaves with the state
  **CURED-UNCONFIRMED** on their record (player record /
  citizen sheet; the sire line keeps it, as it keeps the cure
  itself — cured is a status in the lineage, not an erasure).
- **The split step.** The cure's conversion drift (Races SPEC:
  "the cured leaves with a real drift step toward the CURING
  faith") is delivered in two halves: **half at the rite**,
  and **the remainder on confirmation**. The TOTAL equals the
  Races cure step — this chapter changes the delivery, never
  the amount.
- **The confirmation.** The cured completes a pilgrimage
  (§F13.3–§F13.6, all rules) to a **holy site of the CURING
  faith** — its founding temple, a cathedral, or a temple
  where that faith's relic rests. On completion: the remaining
  drift lands in full, the state clears to CURED-CONFIRMED,
  and the Annals/sire-line record closes the arc in one line —
  *cured at <temple>, confirmed at <site>*. For a citizen, the
  confirmation is requested automatically (§F13.4's request
  family, highest priority; the citizen's disposition decides
  willingness, per the Races cure rule for citizens). For a
  player, it waits in their /faith panel as an open road —
  highlighted, un-nagged, exactly the settlement-pending
  pattern (§F12).
- **The deadline — the cure is PROVISIONAL (R49, Tyler
  2026-11-27, as amended 21:12).** The cured-unconfirmed have
  `pilgrimage.confirmation-deadline-days` (DESIGN DEFAULT
  **30** — a tunable default, NOT Tyler-locked) from the cure
  rite to complete the confirmation pilgrimage. What the
  deadline governs is not paperwork: **an unconfirmed cure
  does not hold.** (History, one line: until Tyler's 21:12
  amendment this chapter stated the opposite invariant — the
  subrace gone entirely and forever, confirmed or not. That
  invariant is dead; his words killed it: "if the pilgrmage
  doesnt happen the vampirism does come back — but in
  stages — slowly.")
- **The staged relapse.** A cured-unconfirmed person who
  passes the deadline enters RELAPSE: the vampirism returns
  **in stages, slowly**, one stage per
  `pilgrimage.relapse-stage-days` (DESIGN DEFAULT 7) on the
  daily cycle, up the ladder the vampire overlay's own trait
  structure (§Races subrace package, cited) supplies —
  `pilgrimage.relapse-stages` (DESIGN DEFAULT 4):
  1. **THE STIRRING** — the night senses creep back: night
     vision on the night package returns; the old hunger is
     felt again as appetite. Partial, deniable, unmistakable
     to the one it is happening to.
  2. **THE THIRST** — feeding returns: blood feeds again (the
     bite, the sustenance), and ordinary food fades toward
     the vampire rule. The body is voting.
  3. **THE SHADOW** — the sun axis returns: sunlight harms,
     shade shelters; sleep and phantom rules re-attach. The
     relapse is now visible to anyone who knows the signs.
  4. **FULL RELAPSE** — the VAMPIRE subrace is restored in
     full (Summon Thrall returns to the signature slot; the
     bespoke variant rules — Cursed Treant, Blood Demon —
     re-apply to their base races exactly as the overlay
     defines them). The state clears to plain VAMPIRE; there
     is no longer anything to confirm.
  Each stage is recorded on the person's record/sheet as it
  lands (the sire line keeps it, as it keeps everything), and
  the pilgrim is TOLD at each stage (GUI/record — this is a
  warning system, not an ambush: the road is still there to be
  walked at every stage but the last).
- **Confirmation halts the relapse (Gord's design read, not
  Tyler's words — flagged for his correction).** Completing
  the confirming pilgrimage at ANY point before the final
  stage lands HALTS the relapse where it stands and confirms
  the cure: the state clears to CURED-CONFIRMED and the
  landed stages are shed (the cure re-seals; the drift
  remainder lands as §F13.7's split step provides). Once the
  FINAL stage has landed there is nothing left to confirm —
  the person is a vampire again, and only a fresh Faith cure
  (Races SPEC, its own anti-farm window read from the new
  cure) starts the cycle over.
- **The drift remainder, reconciled.** The split step's
  second half is NOT delivered to a person in relapse — the
  deadline-miss does not stack two punishments: the relapse
  IS the consequence, and the undelivered remainder simply
  dies with the deadline (the half delivered at the rite is
  history and is never clawed back). If confirmation halts a
  relapse in progress, the remainder lands then, in full —
  the gift was waiting on the road, not on the calendar.
- **Lapse.** If the cured declares a DIFFERENT faith before
  confirming, the pending confirmation lapses (the remainder
  was the curing faith's to give). Re-declaring the curing
  faith later does not revive it — the road was offered once;
  ordinary pilgrimages remain.
- **Anti-farm alignment.** The confirmation counts as the
  person's counted completion for the Crown ledger cap
  (§F13.6), and the whole turn → cure → confirm cycle yields
  its ledger/drift value **once per unique person per the
  cure's own anti-farm window** (Races SPEC: prestige counts
  once per unique person per long config window; cycles are
  visible in the sire line). Theocracies' cure prestige (Races
  SPEC, Theocracy-only Crown input) is untouched by this
  section — it prices the cure, not the road home.

### F13.8 Pilgrim protection — law, not armor

The road crosses other people's land, and in wartime other
people's wars. Pilgrims therefore carry a **protected
non-combatant status**, modeled on — and deliberately weaker
than — ambassador immunity (§28.12):

- **The status.** A declared pilgrim (player or citizen) on an
  ACTIVE pilgrimage, traveling between their home temple and
  their destination (either leg, including the citizen's stay),
  is a non-combatant under the stack's law. Protection is a
  **ledger fact, not a forcefield**: nothing prevents the
  blow; everything prices it. (Player pilgrims can be attacked
  like any player in the world — what the status changes is
  what the attack COSTS the attacker, below. Citizen pilgrims
  are citizens, and §13.1 already prices killing them; this
  section raises the price and names the class.)
- **Killing a pilgrim** is ledgered on the atrocity ledger
  (§13.1) in its own class — PILGRIM KILL: reparation and
  infamy at `pilgrimage.kill-atrocity-mult` (default **2×**)
  the §13.1 civilian-kill values, the grievance recorded
  against the killer's faction by the pilgrim's faction — AND,
  because the victim died on their faith's road, the kill is
  fed to Faith's own faith-atrocity ledger as **persecution
  evidence** (`recordPersecution(religionId, byFaction,
  points)`, §F12) against the victim's faith: a pattern of
  pilgrim-killing builds a §F11.1 persecution casus belli for
  every faction of that faith. Killing pilgrims is how a
  faction talks a crusade into existence.
- **At war.** §13.1's rule stands (war softens nothing by
  default; `atrocity.war-exemption: false`). A belligerent
  that wants pilgrims of the enemy faith off its roads has
  lawful instruments: close the bridge (the §24.6 gatehouse is
  "the legal way to seal a border"), expel at the border,
  turn the party back. The sword is the expensive one.
- **Capture.** A pilgrim taken as a POW (v1.1 prisoner system)
  is held as a non-combatant: they join the **first-release**
  class at any peace (the §F11.4 co-religionist-first rule,
  extended by one named class) and may be ransomed at the base
  civilian rate at any time — holding a pilgrim past
  `pilgrimage.capture-grace-days` (default 3) accrues a daily
  grievance tick against the holder. Pilgrims are never
  valid forced-labor or forced-cure subjects; forcing either
  is ledgered under the existing classes (and systematic
  forced curing is already §F11 persecution evidence).
- **Voiding.** Protection is void for a pilgrim who: attacks
  anyone (self-defense below excepted), performs espionage,
  carries war cargo or a mercenary contract (§29 — a pilgrim
  under arms for pay is a soldier with a story), or enters a
  claim under active siege. A voided pilgrim is an ordinary
  traveler from that act onward (§13.1 ordinary classes).
- **Armed pilgrims — faiths differ.** Tenet posture, read from
  the pilgrim's faith (§F1 tenets): **War-tenet faiths** send
  ARMED pilgrims — they may carry arms openly and **defend
  themselves and their party without voiding protection**
  (defense is not the "attacks anyone" act above; the ledger
  reads who struck first, as it does everywhere in §13).
  An armed party's hired or assigned **escorts are combatants**
  (guards — killing them is legitimate under §13.1's guard
  rule, exactly as caravan escorts are, §24.5); the pilgrims
  among them remain protected at the full class. All other
  faiths' pilgrims travel STANDARD (unarmed by custom; a
  standard pilgrim who arms and fights is judged by the
  voiding rules on their acts, not their equipment). Escort
  contracts for pilgrim parties are ordinary §29 caravan-escort
  contracts — the protection upgrade a rich faith buys its
  faithful, priced by MercenaryMath like any escort.

### F13.9 Interfaith reality — tourism is not pilgrimage

Stated plainly, because the GUI will be asked: **you pilgrimage
to YOUR faith's sites.** A believer of another faith standing
in a cathedral is a **tourist** (their purse feeds the §16
visitor loop; the temple is glad of them; no rite is offered
and none is faked) or a **diplomat** (an accredited ambassador
on the §28.12 channel — a political act wearing travel
clothes). Neither completes a pilgrimage, earns the record, or
touches the ledger. Consequences that follow honestly:

- A faith's holy site held by a hostile faction is still its
  holy site — pilgrims of that faith may have to cross a war
  to reach it (§F13.8 prices their protection; §F11.4's
  custodianship terms exist because sites change hands).
- **Rededication and similarity (R53, Tyler 2026-11-27).**
  When a temple that WAS a holy site is rededicated (§F9
  contested temples / §F4 Warband trophy practice), the site
  normally leaves the conquered faith's registry and joins
  the CONQUEROR's — the road now leads to the new god's house.
  **Exception — kindred faiths:** if the conqueror's faith is
  SIMILAR to the conquered faith under the similarity test
  below, the site REMAINS a holy site of the ORIGINAL faith —
  an occupied site in the loser's registry — and the original
  faith's pilgrims may still complete there (the rite is
  theirs; the roof is the conqueror's; §F11.4 custodianship
  governs the terms). The similarity test reads Faith's
  existing doctrine structures, nothing new: two faiths are
  SIMILAR iff (a) one is a §F4 SCHISM BRANCH of the other or
  they share a schism parent (the heresy relation — a branch
  is its parent with an epithet, and its founders knelt at
  the same altars), or (b) their TENET sets overlap at or
  above `pilgrimage.similarity-tenet-overlap` (DESIGN DEFAULT
  0.75 of the smaller set — the doctrines are the faith's
  substance; near-identical tenets are near-identical faiths).
  A site held under the exception is marked OCCUPIED in the
  original registry; if the faiths later DIVERGE below the
  test (a further schism, a tenet reform), the exception
  lapses at the next daily cycle and the site transfers
  normally — similarity is a fact re-read, not a deed granted
  once.
- A **heresy branch** (§F4 schism) is its own religion record:
  its founding temple and cathedrals are ITS holy sites. A
  heretic at the parent faith's cathedral is an interfaith
  visitor, however it feels from inside.
- A **convert** pilgrimages to their new faith's sites from
  the declaration onward; a pilgrimage declared under the old
  faith and unfinished at conversion lapses (the road belonged
  to the old road's faith — re-declare under the new).
- The faithless at a cathedral are tourists with good taste.

### F13.10 NPC factions and Directors

NPC factions' citizens pilgrimage under §F13.4 unchanged —
the faith map's texture includes roads full of other people's
faithful, and a canonization in an NPC Theocracy draws its
citizens exactly as it draws a player's. The **Director**
administers citizen pilgrimage requests under its mandate
(grant/deny per §F13.4's posture rule); pilgrimage administration
is internal housekeeping, NOT a NEVER-list act — but two
Director limits are stated: a Director may never declare a
pilgrimage for a PLAYER (the road is the player's own act or
nobody's), and a player-faction leader may set their faction's
citizen-pilgrimage policy (open / leader-approved / closed) in
the /faith panel — the Director works inside the policy, as
with every other standing order. Pilgrim parties of an NPC
faction are soft targets under the same §F13.8 law; the Phase 9
handicaps are untouched (pilgrimage grants an NPC faction
nothing the caps in §F13.4 don't already bound).

### F13.11 Surfaces (INTERFACE LAW — full parity, no exceptions)

- **/faith hub gains a Pilgrimage page:** your pilgrim record
  (completions, sites visited, certainty/confirmation states),
  your faith's destinations (holy sites + relic temples, with
  distances from your position and eligibility read live —
  the informed-confirm surface), declare/abandon/close flows
  with confirms, the confirmation-pilgrimage entry when
  CURED-UNCONFIRMED (§F13.7, highlighted, un-nagged), your
  faction's citizen-pilgrimage policy (leaders), and per-temple
  pilgrim traffic in the temple view.
- **Text parity:** `/faith pilgrimage` hub subcommands —
  `destinations`, `declare <site>`, `abandon`, `close`,
  `record [player]`, `offer` is part of the rite flow in both
  surfaces (GUI prompt / command argument at the altar) — each
  with tab completion (site names complete from the caller's
  faith registry) and help output. Citizen pilgrimage requests
  ride the EXISTING /npc requests surface and commands (§24.3
  parity already shipped) — no second queue.
- **Admin/RCON:** console status (active pilgrimages, counted
  completions this period) and an override to lapse a stuck
  pilgrimage, in the house admin pattern — in addition, never
  instead.
- Controller parity rides the GUI side, per the standing law.

### F13.12 Config (ALL values DESIGN DEFAULTS — none Tyler-locked; awaiting Tyler / the balance audit)

| Key | Default | Meaning |
|---|---|---|
| `pilgrimage.min-distance` | 600 | minimum straight-line blocks, home temple → destination |
| `pilgrimage.teleport-jump-blocks` | 100 | single-tick displacement that voids the journey (no transport cause) |
| `pilgrimage.cooldown-days` | 30 | per-person post-completion cooldown |
| `pilgrimage.offering-citizen` | 10 | citizen rite offering (purse rules; never refused for poverty) |
| `pilgrimage.offering-player-default` | 25 | player rite offering suggestion (minimum 0) |
| `pilgrimage.stay-days` | 1 | citizen stay at the destination before return transit |
| `pilgrimage.citizen-concurrent-cap` | 3 | citizen pilgrims en route per faction |
| `pilgrimage.citizen-period-cap` | 6 / 30d | citizen completions per faction per period |
| `pilgrimage.certainty-susceptibility-mult` | 0.5 | pilgrim's conversion susceptibility multiplier after completion |
| `pilgrimage.certainty-days` | 90 | certainty duration |
| `pilgrimage.inspiration-days` | 14 | returned-pilgrim drift-term window (household/crew) |
| `pilgrimage.ledger-window-days` | 90 | once-per-person window for a ledger-counted completion |
| `pilgrimage.ledger-faction-cap` | 10 / 30d | counted completions per faction per period |
| `pilgrimage.kill-atrocity-mult` | 2.0 | pilgrim-kill reparation/infamy multiplier on §13.1 values |
| `pilgrimage.capture-grace-days` | 3 | POW holding grace before daily grievance ticks |
| `pilgrimage.similarity-tenet-overlap` | 0.75 | R53 kindred-faith test: tenet overlap (of the smaller set) at/above which a rededicated site stays in the original faith's registry |
| `pilgrimage.circuit-certainty-mult` | 0.35 | grand circuit (§F13.14) certainty susceptibility multiplier |
| `pilgrimage.circuit-certainty-days` | 150 | grand circuit certainty duration |
| `pilgrimage.circuit-inspiration-mult` | 1.5 | grand circuit returned-pilgrim drift-term magnitude multiplier |
| `pilgrimage.circuit-ledger-weight` | 2 | grand circuit Crown ledger-event weight (inside §F13.6's caps) |
| `pilgrimage.confirmation-deadline-days` | 30 | R49: days from the cure rite to complete the confirmation pilgrimage before relapse begins (DESIGN DEFAULT — tunable, NOT Tyler-locked) |
| `pilgrimage.relapse-stages` | 4 | R49 (as amended): staged-relapse ladder length (§F13.7) |
| `pilgrimage.relapse-stage-days` | 7 | R49 (as amended): days per relapse stage on the daily cycle |

(Crown's PILGRIMAGE_COMPLETION delta lives in CROWN's config;
the returned-pilgrim drift magnitude lives in FAITH's FaithMath
config — cited here, copied nowhere.)

### F13.13 Tests (build-time candidates, both variants)

Pure-logic, named now in the §F11.8 pattern: destination
eligibility (holy-site registry + relic-temple fact + tier
floor + the shrine-relic exception), distance gate at declare
and at rite, displacement-void classification (transport cause
vs unexplained jump), cooldown and one-active invariants,
ledger counting caps (per-person window, per-faction period —
a third road inside the window records but does not count),
confirmation state machine (CURED-UNCONFIRMED → CONFIRMED on
the right faith's site only; lapse on faith change; the R49
deadline clock and the staged relapse — stage cadence on the
daily cycle, confirmation halting relapse before the final
stage, full relapse restoring the VAMPIRE subrace and
clearing the cured states), drift-term composition
(the returned-pilgrim term enters FaithMath's composition and
no other), protection classification (active pilgrim / voided
by act / escort-combatant split / War-tenet self-defense),
and the rite-failure-at-a-lost-site rule (lapse with no
cooldown).

### F13.14 The grand circuit — two relics, one road (R52, Tyler 2026-11-27)

The epic form of the act, added by Tyler's ruling: a pilgrim
declares ONE journey that visits **two relic temples of their
own faith** in sequence — rite at the first, the road again,
rite at the second — and completes only on RETURN, as every
pilgrimage completes (§F13.6).

- **Declaration.** At the home temple the pilgrim names TWO
  destinations, both valid relic temples of their faith at
  declaration (§F13.2 — the relic is the draw; a circuit is a
  road between saints, so both stops must house relics —
  holy sites without relics do not chain). Each leg must meet
  the distance rule independently: home → first site and
  first site → second site each at least
  `pilgrimage.min-distance` (§F13.3's rule, applied per leg) —
  a circuit is two roads, not one road with a stop.
- **The road's law is unchanged.** Honest travel (§F13.3,
  R50's strict reading — fast travel voids the CIRCUIT, both
  legs, from the moment of the jump), death lapses it,
  abandonment is free, no clock. A destination lost mid-road
  (relic stolen, temple rededicated out of the faith) fails
  that leg honestly under §F13.5's rule: the pilgrim may
  re-declare the remaining leg as a single pilgrimage with no
  cooldown, or walk home uncompleted.
- **The greater completion.** A completed circuit is a
  GREATER completion tier, recorded distinctly in the pilgrim
  record (§F13.6 identity — the record names both sites):
  certainty susceptibility multiplier and duration scale up
  (`pilgrimage.circuit-certainty-mult` DESIGN DEFAULT 0.35,
  `pilgrimage.circuit-certainty-days` DESIGN DEFAULT 150 —
  against the single road's 0.5 / 90), the returned-pilgrim
  drift term runs at `pilgrimage.circuit-inspiration-mult`
  (DESIGN DEFAULT 1.5× the single-road magnitude, same 14-day
  window), and the Crown PILGRIMAGE_COMPLETION ledger event
  counts at `pilgrimage.circuit-ledger-weight` (DESIGN
  DEFAULT 2 counted completions' weight) — still inside
  §F13.6's anti-grind caps (the per-person window and the
  per-faction period cap count a circuit against the SAME
  caps; the greater tier is depth, not a second faucet).
  Offerings are made at BOTH rites, on §F13.5's rails.
- **Citizens** may be granted a circuit under §F13.4's request
  machinery (a circuit request is the family's grandest
  member); the empty desk lasts the whole circuit, and the
  §F13.4 caps count a circuit pilgrim once against the
  concurrent cap and its completion once against the period
  cap. The confirmation pilgrimage (§F13.7) is never a
  circuit — the cured walk ONE road back; grandeur is for the
  already-confirmed.
- **Theater** (§F13.4/§F13.6, R51) names both sites: a circuit
  completion is the Gazette's headline form of the act.

## Open questions — §F13 (for Tyler) — RULING PASS 2 (Tyler, 2026-11-27)

1. **Player close-out.** §F13.6 lets a player close a completed
   pilgrimage automatically on entering home-faction land after
   the rite, OR by an explicit close act at a home temple.
   Which reads better in play — the road ending itself, or the
   pilgrim kneeling at home to finish it? (Spec currently
   allows both; pick one as canonical.)
   **RESOLVED (R48, Tyler 2026-11-27): BOTH are law.** The
   road ending itself and the kneel at home are equally
   canonical close-outs; the pilgrim chooses by walking.
   No design change.
2. **The confirmation window.** §F13.7 sets NO deadline on the
   cured vampire's confirmation pilgrimage, by the
   no-maintenance law. If you want the curing faith's gift to
   feel time-pressured (a season, a year), name the window —
   the drift remainder waits forever until you say otherwise.
   **RESOLVED (R49, Tyler 2026-11-27, as amended 21:12): the
   deadline EXISTS, and the cure is PROVISIONAL.** The
   cured-unconfirmed have
   `pilgrimage.confirmation-deadline-days` (DESIGN DEFAULT 30,
   a tunable default, not Tyler-locked) to complete the
   confirming pilgrimage. Missing it does not merely forfeit
   the held-back drift half — **the vampirism RETURNS, in
   stages, slowly** (Tyler's amendment, verbatim: "if the
   pilgrmage doesnt happen the vampirism does come back —
   but in stages — slowly"): the staged relapse ladder of
   §F13.7 (DESIGN DEFAULT 4 stages, one per 7 days), the
   relapse itself being the whole consequence (the undelivered
   drift half dies with the deadline, unstacked). The draft's
   "vampirism never returns" invariant is dead — §F13.7
   records its one-line history. One piece is Gord's design
   read, flagged in §F13.7 for Tyler's correction: completing
   the pilgrimage at any point before the final relapse stage
   halts the relapse and confirms the cure; after the final
   stage, only a fresh cure starts over.
3. **Displacement enforcement.** The teleport-void rule
   (§F13.3) is stated strict (lapse) with a config relaxation
   to warning-only. On a friends-and-family server, is strict
   the right default — or should a mod-teleport (the hybrid's
   waystones/waypoints, if used) count as a transport cause?
   **RESOLVED (R50, Tyler 2026-11-27): strict, and stricter
   than drafted.** "Fast travel voids it, not spiritual at
   all." Waystones and mod travel are NOT transport causes;
   §F13.3's honest-travel rule now says so in terms.
4. **Pilgrim parties and the bridge.** Citizen pilgrim parties
   (§F13.4) departing/returning are natural Gazette/bridge
   theater (§24.1/§10), but the Gazette is on-demand only by
   Tyler's standing rule. Named here so the silence is a
   decision, not an omission: this chapter bridges NOTHING.
   **RESOLVED (R51, Tyler 2026-11-27): the theater is ADDED.**
   Departures, returns and completions are bridged and
   Gazette-entered (§F13.4, §F13.6) — Tyler's explicit
   carve-out from the on-demand rule, for pilgrimage only.
5. **Multiple relics, one road.** If two of a faith's relics
   rest in two temples, a pilgrimage targets one destination.
   Should visiting BOTH on one declared road (a grand circuit)
   exist? It complicates the distance/cooldown math; deferred
   unless you want the epic version.
   **RESOLVED (R52, Tyler 2026-11-27): it exists.** The grand
   circuit is designed at §F13.14 — two relic temples, per-leg
   distance rules, a greater completion tier inside the same
   anti-grind caps.
6. **Warband trophy faiths (§F4)** rededicate conquered
   temples — a rededicated temple that WAS a holy site: does
   the conquered faith's registry keep it as a (occupied) holy
   site for pilgrimage purposes? §F13.9 assumes yes (sites
   change hands; the road remains). Confirm or correct.
   **RESOLVED (R53, Tyler 2026-11-27): yes — with the
   similarity condition.** A rededicated site joins the
   conqueror's registry UNLESS the two faiths are kindred
   under §F13.9's similarity test (schism kinship, or tenet
   overlap ≥ `pilgrimage.similarity-tenet-overlap`), in which
   case it REMAINS an occupied holy site of the original
   faith. (The draft's flat yes is superseded by the
   conditional rule; the history is kept here deliberately.)

## F14. The Vampire Church — cure refusal, bestowal, the blessing slot, urging, and NPC officiation (Tyler, 2026-11-29; IMPLEMENTED in ArgutusFaith 1.2.12, 2026-11-30)

Tyler's rulings of 2026-11-29, in his words across one evening:
17:33 — vampire-created religions and vampire-led factions do not
allow curing ("Imo no"); 17:38 — "allow vampire churches to
instead bestow vampirism"; 18:09 — Q1 and Q2 confirmed, and "Anti
vampirism blessing is removed under vampire law"; 18:10 — "and
replaced with something undead related," with the ward ordered in
the same breath ("give a blessing for people to not be affected by
mobs (they dont attack) for a while"); 18:16 — "do it, with the
churches urging conversion among its npcs"; 18:19 — "npcs are
allowed if no players present." The design record is
VAMPIRE-CHURCH-DESIGN.md in this repo; this chapter is the law as
built. (The package was designed as 1.2.6 and renumbered through
the trains — the 1.2.10 changelog reserved 1.2.11 for it, the
1.2.11 code-quality pass took that number, and the package lands
as **1.2.12**.)

**The law, in one breath.** (1) A religion founded by a vampire
never performs the cure — the founder's state is stamped at
founding, permanently. (2) A faction led by a vampire does not
allow curing in its churches while that leadership stands — a
live gate that lifts the day a non-vampire leads. (3) A vampire
church instead BESTOWS: the mirror rite, turning a willing
recipient at the temple, the officiant standing as sire. (4)
Vampirism stays reversible — only which churches perform the cure
changes; the journey to a willing foreign church is the ordeal,
now made real. (5) The anti-vampirism blessing is removed on the
same rails and (6) the slot is not left empty: the ward stands in
it, in its undead form where vampire law reaches. (7) A vampire
church urges conversion among its faction's citizens on the
shipped drift rails. (8) When no player stands at a temple, its
NPC priests may work its citizen rites themselves.

### F14.1 The cure gates — one availability read

`VampireChurchMath.cureAvailability(posture, founderStamp,
holderLeaderVampire)` composes a temple's cure standing, and
EVERY surface reads it — both cure methods, both cure quotes, the
directory, the hub panels. Nobody re-derives the gates.

```
enum RiteStanding { CURES, REFUSES_TENETS, REFUSES_FOUNDER,
                    SUSPENDED_LEADER, BESTOWS }
```

- **Gate (a) — the religion.** A founder-stamped religion's
  temples stand BESTOWS: the cure refuses with event
  `CURE_REFUSED ... reason=FOUNDER_VAMPIRE` and the line *"<faith>
  will not cure vampirism — it is a vampire's church, founded by
  one of the blood. Its rite runs the other way."* A stamped faith
  whose tenets are also UNDEATH/DEATH reports the FOUNDER reason —
  the composition checks the stamp before posture, so the truer
  reason always wins. (REFUSES_FOUNDER remains in the enum for
  total coverage of the composition's shape; the manager's cure
  path reaches a stamped faith as BESTOWS, since bestowal is what
  that church offers instead.)
- **Gate (b) — the holder, live.** The gate reads the faction
  that HOLDS the temple — `custodianFactionId`, falling back to
  `factionId`. If its current leader (`FactionsHook.byId().leader()`)
  is a vampire, the cure refuses with `reason=LEADER_VAMPIRE` and
  *"The churches of <faction> do not cure while <leader>'s kind
  rules them."* Evaluated fresh at every rite — no cache, no
  record; a leadership flip lifts it the moment it happens. If
  Factions is unavailable or the faction has no leader, the gate
  is open (vampire leadership cannot be proven). Rejected scopes,
  on the record: the patient's faction (extraterritorial — it
  would punish the flight to a foreign church the law exists to
  preserve), the officiant's faction (the house's rules govern the
  house's altar), and the religion's state faction wherever its
  temples stand (that totality is gate (a)'s job; gate (b) is
  political, and politics is territorial).
- **Order of checks** inside both cure methods: temple →
  officiant envelope → patient-is-vampire → tier → gate (a) →
  gate (b) → tenet posture → priest → offering. A refused rite
  never touches money.

### F14.2 The founder stamp and the backfill ladder

`Religion` carries `founder-vampire` (map codec). The key is
written ONLY when a stamp exists: an ABSENT key is
*not-yet-derived*, distinguishable from a carried FALSE, and no
code path ever recomputes a carried stamp — the stamp is a
founding fact, like `createdAt`. A founder cured the next day
changes nothing; a founder turned the next day stamps nothing.

**Stamped at founding**, inside `foundReligion(...)` (and
`spawnHeresy`, the citizen-founding path), from the founder's
CURRENT state: PLAYER → `RacesHook.isVampire(founderUuid)`; NPC
with a citizen founderId → the citizen's vampire read. If the
needed hook is unavailable at that moment the founding still
succeeds and the field stays absent for derivation. SEEDED
religions and the Cult of the State (`foundStateCult` builds its
record directly, founderId blank) are NEVER stamped at founding —
a cult has no founding person and is governed by the live leader
gate instead.

**Backfill.** On first load under 1.2.12, every record lacking
the key is derived ONCE by this ladder (`VampireChurchMath.
derivePlayerStamp` / `deriveCitizenStamp`, pure) and persisted.
Derivation runs only when the hook a rung needs is available; if
Races is absent at that boot the record stays un-derived (DEFER)
until a later boot — never guessed false out of a missing hook.

1. No founder person (SEEDED, or blank founderId) → **false**.
2. Founder currently a vampire, turned on or before the founding
   (`vampireSinceMillis <= createdAt`) → **true, proven.**
3. Founder currently a vampire, turned after the founding →
   **false, proven** — subject to rung 4, because a founder who
   was a vampire at founding, was cured, and was re-turned after
   presents identically (the re-turn shadow).
4. History check: the founder has vampire history
   (`RacesHook.hasVampireHistory`, additive) and their lineage
   turning time (`lineageTurningMillis`, additive, 0 = nothing
   datable) predates `createdAt` → **true** — a cured founder is
   proven by the lineage even though the subrace is gone. A
   no-history read on a rung-3 presentation proves rung 3 (no
   shadow exists) → false.
5. Unknowable (history with no datable turning before the
   founding, or the history seam unavailable) → **stamp FALSE and
   list UNRESOLVED**: boot log line plus the Faith event
   `FOUNDER_STAMP_UNRESOLVED faith=<id> founder=<id>`. The
   fallback falls toward false on purpose: the stamp is permanent
   and one-directional, and the law does not brand on suspicion.

Citizen-founded records derive from the citizen's CURRENT
subrace read only (citizens keep no vampireSince and no
lineage): vampire now → true; otherwise unknowable → the rung-5
fallback. A citizen founder whose record no longer exists is
likewise rung-5.

**Admin surface.** `/faith founderstamp <religionId>
<vampire|mortal>` (argutusfaith.admin, text leg — the §F13.11
precedent) sets the stamp by ruling and logs `FOUNDER_STAMP_SET`.

**Expected live derivation.** On the live servers the ladder's
headline case is Tyler's own religion (vanilla): founded
2026-11-29 by Tyler, who was turned 2026-11-27 — rung 2 derives
it **TRUE, proven**, with no admin touch needed.

### F14.3 Bestowal — the mirror rite

**Where.** Temples of founder-stamped religions ONLY — keyed off
the church's religion, never its rulers (Tyler Q1, CONFIRMED): a
non-vampire church in a vampire-led faction bestows nothing, and
its priests may travel to the faction's vampire church like
anyone. Tenet posture does not gate bestowal; the stamp governs.

**Tier and price.** Fixed at TEMPLE (the citizens'-cure precedent
for the no-onset case; a lesser temple refuses). The offering
prices on the cure table's MISSION row from the rite's own config
block — `bestowal.cost: 100` × `bestowal.mission-multiplier: 0.5`
= **50** — paid by the recipient (players) or the officiant
(citizens), deposited into the temple faction's treasury through
the shipped `depositOffering` rail.

**Officiant = sire.** On top of the cure envelope (temple near
recipient, officiant at a temple, `priestPresent`), the officiant
must themselves be a vampire (`isVampire`). A mortal priest of a
vampire faith can witness but cannot bestow — there is no blood
to give. Through the Races seam the officiant pays the sire's
standing costs as Races defines them (hunger cost, sire cooldown
— Q4, confirmed by silence): a church bestows at the pace of its
priests' blood, not its offering box.

**Player flow — consent, end to end.** Faith-side pending offer,
Races-side grant, replicating Door 2's four consent elements
while the grant flows through Races' ONE grant door (the Door 4
instant-rite precedent; Door 2's field machinery is deliberately
not routed through — its 20-minute turning period would strand
the rite's money and records across two plugins). Pre-checks, in
order: Races hook + bestowal seam available → temple envelope →
religion stamped → priest present → officiant is a vampire →
recipient not already a vampire → recipient has a base race
(additive `hasRace` read; seam absent = skip the pre-check, the
seam decides) → recipient has NO OPEN CURE STATE → recipient not
blessed → quote. The manager records a **pending bestowal**
(recipient → officiant, temple, faith, amount, 60-second expiry —
the TurningOffer shape) and prompts the recipient two ways over
the ONE record: a hub confirm view (Accept / Decline, lore
carrying the Door 2 disclosure in substance, including the
signature-slot sentence — *"Becoming a vampire replaces your
<base race> skill with Summon Thrall for as long as you carry the
subrace"*) and the text answer `/faith bestow accept|decline`.
**Decline / expiry:** the record dies; nothing is charged,
nothing is recorded against the recipient — refusal is never
punished. A decline logs `BESTOWAL_DECLINED faith=<id>
decliner=<name>` for the log only. **Accept:** the recipient's
Vault is charged FIRST (failure = the rite fails before any
grant), then the seam `bestowVampire(recipient, officiant)` runs
— seam false → FULL refund; seam true → the offering deposits to
the temple treasury and `BESTOWAL faith=<id> recipient=<name>
sire=<officiant> temple=TEMPLE offering=<n>` is logged.

**A bestowed vampire owes nothing.** No CURED-UNCONFIRMED state,
no confirmation pilgrimage, no deadline, no relapse — those exist
because a cure is provisional; a bestowal is a turning, and
turnings have never owed a road home. The one gate the machinery
forces: bestowal REFUSES a recipient with an **open cure state**
— CURED-UNCONFIRMED, which is also the state every relapse stage
lives under (`VampireChurchMath.openCureState`). Granting a fresh
subrace underneath a provisional cure would corrupt the relapse
record. A CURED-CONFIRMED person has no open state and may be
bestowed like anyone else.

**Citizen flow.** `performBestowalOnCitizen` mirrors
`performCureOnCitizen` part for part (TEMPLE tier, officiant
pays, unlocated citizen stands at the officiant's temple, the
shared aliveness gate), with willingness inverted along the
cure's own axis (`VampireChurchMath.citizenBestowalWillingness`):
own faith IS the bestowing faith, or REFUSE-class posture
(UNDEATH/DEATH — the faith embraces the condition) → **accepts**;
MISSION posture (SUN) → **refuses** (*"<name> refuses the gift —
their faith exists to cure this, not to bestow it."*);
STANDARD/faithless → brought willingly. A **blessed** citizen
refuses — the blessing bars it, as for players. The street-turning
disposition roll is NOT imported: a temple rite is a presented,
officiated act. The write is `setCitizenSubrace(id, "VAMPIRE")`;
false → refund. On success the citizen takes the **full drift
step — 100 points toward the bestowing faith** at the rite (the
cure splits its step because the cure is provisional; a bestowal
has no second delivery point). Event `BESTOWAL_CITIZEN ...
paid-by=officiant`.

**Players get NO drift** from a bestowal — players declare their
own faith (§F6); the result line tells the recipient they may
`/faith join`. **No prestige** attaches to bestowal on either
path: the Theocracy cure bonus prices curing, and no ruling
extends any Crown input to bestowal.

**The seam (additive, Races side).** `RaceManager.bestowVampire
(recipient, sire)` refuses when the recipient already carries the
subrace, has no base race, has a turning in progress, or is
blessed (Races' own FaithHook read, fail-closed), and when the
sire cannot pay the hunger cost; otherwise it pays the sire cost,
stamps the sire cooldown, and grants through the one door as
`grantSubrace(recipient, VAMPIRE, BESTOWAL, sire)` with the
`bestowed` lineage marker — progeny counts, Annals and the
SubraceGrantedEvent follow from the one door. Faith resolves it
in its own try/catch like `restoreVampire`: an older Races
without the seam = **bestowal OFF with a console note; the cure
gates and everything else are unaffected.**

### F14.4 The blessing slot under vampire law — the ward and the Mantle

**The blessing removed.** The anti-vampirism blessing is removed
on the cure's SAME availability rails — a second pure composition
beside §F14.1's (`VampireChurchMath.blessingAvailability`):

```
enum BlessingStanding { BLESSES, REFUSES_TENETS,
                        REMOVED_FOUNDER, SUSPENDED_LEADER }
```

A founder-stamped religion NEVER offers the blessing (REMOVED_
FOUNDER — the same stamp, the same permanence); a vampire-led
holder SUSPENDS it while that leadership stands (read live at
every rite; it returns the day a non-vampire leads). Check order
inside both blessing methods mirrors the cure's: envelope →
founder gate → leader gate → tenet posture → priest → offering.
Refusals are `BLESSING_REFUSED ... reason=FOUNDER_VAMPIRE` /
`reason=LEADER_VAMPIRE` with *"<faith> does not bless against the
sickness — it is a vampire's church, founded by one of the blood.
Its blessing runs the other way."* / *"The churches of <faction>
do not bless against the sickness while <leader>'s kind rules
them."* Everywhere else the blessing is byte-for-byte as shipped
(flat `blessing.offering` 25, 30 days, renewal resets the clock).
**Blessings already granted are NOT revoked** — removal governs
the rite, not grants already given.

**ONE rite, two forms — the settlement, as implemented.** The
ward Tyler ordered and the undead replacement he ordered are ONE
rite with two forms, not two rites:

- **The Ward** — the form every church gives: for a while, the
  hostile world does not trouble the blessed.
- **The Mantle of the Dead** — the same rite as a vampire church
  speaks it. Where vampire law removes the blessing, the Mantle
  is what the slot offers instead.

One rite because the slot is one slot (one posture read, one
panel family, one directory line) and the mechanic is one
mechanic — hostile-target suppression is the whole of both, and
an undead-only narrowing would make the vampire church's blessing
strictly weaker than a village priest's, the mirror inverted.
What differs is the name, the words, and which churches speak
which — not the protection. **The form follows the church, never
the recipient**: it is a pure function of the granting temple's
standing at grant time (founder-stamped faith OR vampire-led
holder → Mantle; otherwise Ward — including at REFUSE-posture
faiths not under vampire law) and is STAMPED on the record
(`ward-form`), so a later leadership flip changes the NEXT grant
only and never rewrites a spoken one.

**The rite.** `performWard` / `performWardOnCitizen` under the
existing `blessing:` config block: `blessing.ward-offering: 25`
(the blessing's price posture, its own row), `blessing.ward-
minutes: 30` (real minutes — a full 20-minute day-night cycle and
a margin; the ward is the night's rite, renewed, not a state
lived in). Envelope = the blessing's verbatim (temple near
recipient via `cure.temple-radius`, officiant at a temple,
`priestPresent`, religion known). **No tenet-posture refusal and
no vampire-law gate apply to the ward itself** — the posture
table's REFUSE row refuses to bless *against the sickness*, and
the ward is against nothing. Recipient pays (players) / officiant
pays (citizens); the citizen path mirrors the blessing's
(aliveness gate, unlocated stands at the officiant's temple, NO
willingness invented — the blessing's citizen treatment has none,
and the ward inherits exactly that). State lives in `PilgrimState`
(`ward-faith` / `ward-until` / `ward-form`) with pure helpers in
`PilgrimageMath` (`wardUntil` / `wardActive`); deliberately NO
Races mirror — nothing in Races consumes the ward. Re-warding
REFRESHES from now, never stacks; the later grant's form and
faith replace the earlier record's. Events: `WARD faith=<id>
recipient=<name> form=<WARD|MANTLE> until=<n>` / `WARD_CITIZEN`.

**The effect — the hunt stops, not the hit.** A `WardEvents`
listener (registered beside `PilgrimageEvents`) on
`EntityTargetLivingEntityEvent`: when the targeting entity is a
hostile mob (`instanceof Enemy`) and the target is a warded
player, or a warded citizen's embodiment (matched via the census
`entityRef` → `citizenIdByEntity` — a blank entityRef is
unmatched, not an error), the event is cancelled and the target
cleared. The decision is a pure predicate
(`VampireChurchMath.targetSuppressed`): ACQUISITION reasons are
suppressed; retaliation reasons (`TARGET_ATTACKED_ENTITY`,
`TARGET_ATTACKED_NEARBY_ENTITY`) are NEVER suppressed — a mob you
struck may fight you, ward or no, and the ward itself is not
stripped. At grant, a sweep clears the target of every hostile
within 32 blocks already locked onto the recipient (citizens:
centered on the citizen's entity, when embodied). No damage event
is touched: a swing in flight, a hissing creeper, fire and area
harm land as they land. Neutral mobs target only through
provocation, so the retaliation rule is their whole story.
Summoned/commanded creatures follow their masters' law,
unchanged.

**Interactions.** The ward is NOT removed under vampire law (it
opposes nothing). Ward and blessing are independent timers,
neither implying the other. A vampire CAN be warded — the rite is
race-blind. The ward neither bars turning nor is barred by an
open cure state.

**Surfaces.** The Bless panel carries the blessing section (its
header naming the local temple's standing when not BLESSES) and a
Ward section over the same enumeration — its own page off the
panel, since a 54-slot inventory cannot hold two paged candidate
sections at once; its header carries the form and why (stamped
faith / vampire-led holder / plain), and each row names the form
this temple speaks ("Ward — 30 minutes" / "Mantle of the Dead —
30 minutes"). Text: `/faith ward [name]` with the bless command's
exact grammar and its quote-then-repeat discipline. The status
surfaces that print the blessing print the ward beside it, from
the shared `RecordFormat.pilgrimRecordLines`: *"Warded until
<date> — the hostile world lets you pass"* / *"Under the Mantle
of the Dead until <date>"*.

### F14.5 The directory

Both legs read the one availability family; no surface re-derives
any of it.

- **Per religion** (GUI Directory lore; `/faith list` — both from
  the shared `RecordFormat.directoryLines`): `Rites: cures
  vampirism` / `Rites: does not cure (tenets)` / `Rites: BESTOWS
  vampirism — a vampire's church; never cures`; plus `Blessing:
  blesses against the sickness` / `Blessing: removed — a vampire's
  church` (and `Blessing: does not bless (tenets)` for REFUSE-
  posture faiths — the line never claims a blessing the faith
  refuses). The leader suspension is per-temple, NOT per-religion,
  and never appears here.
- **Per temple** (GUI Temples page; `/faith temples` — both from
  `manager.templeRiteLines`): the rite advertisement from standing
  (`cures vampirism` / `bestows vampirism` / `cures suspended —
  <faction> is vampire-led` / `does not cure (tenets)`), the
  blessing line (`blesses against the sickness` / `blessing
  removed — vampire church` / `blessing suspended — <faction> is
  vampire-led` / `does not bless (tenets)`), the ward line
  (`speaks the Ward` / `speaks the Mantle of the Dead`), the
  urging line where it applies (§F14.6) — PLUS the holding
  faction's name and government, resolved through the Factions
  hook and degrading to the raw UUID when unavailable (the text
  leg printed raw UUIDs before 1.2.12; fixed here).
- **Hub panels:** the Cure panel header names the local temple's
  standing when it is not CURES; the Bestow panel exists wherever
  the hub opens and states the local temple's standing — why
  bestowal is possible here, or why it is not. The hub root gains
  **Bestow Vampirism** beside Cure/Blessing.

### F14.6 Urging — a vampire church preaches

A vampire church is not a passive altar: its priests proselytize
the citizens around it, on the shipped drift rails and no others
— no new system, store, or driver.

- **Trigger.** Inside `driftDaily`'s temple branch ONLY: when the
  citizen's drift target faith is founder-stamped AND `active()`,
  the temple rate is REPLACED by `drift.urging-percent-per-day:
  0.5` before composing — `step = FaithCoreMath.dailyDrift(urging
  ? urgingRate : templeRate, priest, 0)`. The predicate is pure
  (`VampireChurchMath.urgingApplies`). Against the shipped scale:
  ordinary temple presence ≈ 1 point/week; urging ≈ 3.5/week — a
  faithless citizen converts in ~200 days unpriested, ~100 with a
  priest of the faith in the faction (the shipped ×2 priest term
  is the urging church's engine). The rite stays the fast road.
- **Scope is exactly the shipped drift population**: the living
  citizens of the faction the temple is registered to
  (`Temple.factionId` — custodian divergence inherited from the
  shipped rail, NOT re-keyed). Citizens of other factions in the
  same town are not reached.
- **A temple of a non-vampire religion in a vampire-led faction
  does NOT urge** — not toward vampirism (drift has no such
  target) and not at the urging rate toward its own faith (the
  rate is the vampire faith's project; suspension is the leader
  gate's whole reach). Q1's logic, applied consistently.
- **No stacking**: one citizen, one drift target, one progress
  record — the rate is selected once per citizen-target, never
  summed per temple. The `proselytizing` flag is NOT consulted
  (it gates the missionary fallback; urging is temple ministry).
  **A leadership flip does NOT stop urging** — urging is
  religion-keyed; the mortal leader who inherits a vampire temple
  has political remedies, not a drift switch.
- **The consent bound.** Urging moves hearts; it never overrides
  consent. `driftDaily` never reads blessing state: a blessed
  citizen drifts and converts on the same schedule (the blessing
  wards the blood, not the mind), and the rite still refuses them
  until the blessing lapses. A MISSION-faith adherent drifts at
  the full rate and refuses at the rite while the faith is held;
  the day drift crosses 100, `citizenFaith` flips and the SAME
  willingness evaluation — reading current faith, as it always
  has — returns own-faith acceptance. Convert-then-willing is the
  shipped evaluation standing still while urging moves the
  citizen past it.
- **Readout.** `urgingReadout(Temple)` returns null unless the
  temple's faith is founder-stamped; else pure counts
  (`VampireChurchMath.urgingCounts`) over the temple faction's
  living citizens: adherents / drifting (progress target = the
  faith, points > 0, not adherent) / total. Both temple legs
  print: *"The priests urge conversion — <a> of <t> citizens
  adhere, <d> drifting toward the faith."* No daily logging;
  conversions fire the shipped CONVERSION event. No NPCs-side
  surface — every input lives in Faith's store.

### F14.7 NPC officiation — the priests work the rites

Tyler's amendment: *"npcs are allowed if no players present."*
A new daily step, `npcOfficiationDaily(now)`, runs in `runDaily`
AFTER `citizenConfirmationDaily` and BEFORE
`citizenPilgrimageDaily` — after `driftDaily`, so a citizen whose
urging crosses 100 this morning IS a bestowal candidate this
pass (same-pass conversion, ruled YES; willingness reads current
faith, and no tenure day exists in the willingness law to
invent).

- **Scope: citizens only; bestowal + cure IN; blessing + ward
  OUT.** The blessing has no demand signal — nobody's state asks
  for it, and an invented target rule would flatten a deliberate
  act into weather. The ward is a 30-minute traveler's rite; a
  daily pass's grant lapses before it can protect anyone.
  Players are served by players, as today.
- **Standing binds NPC hands identically**, from the same pure
  reads (`VampireChurchMath.npcMode`): a BESTOWS temple works
  bestowals and never cures; a CURES temple works cures;
  REFUSES_TENETS / REFUSES_FOUNDER / SUSPENDED_LEADER temples
  work nothing. A mortal temple in a vampire-led faction stands
  idle under both gates; a suspended church resumes the pass
  after leadership flips to a mortal.
- **Presence — at the temple.** Any player online, in the
  temple's world, within `npc-officiation.presence-radius`
  (default 48 — three times the rite radius; at the radius counts
  as present) of the temple anchor at the moment the pass
  processes that temple → the temple stands down, nothing logged.
  Any player counts — presence means someone is there who could
  serve. The predicate is pure
  (`VampireChurchMath.anyPlayerPresent`) over per-player
  (same-world, distance) samples, evaluated per temple in
  registry order; a player arriving mid-pass stands down only
  temples not yet processed, and rites already worked stand.
- **Officiant.** The first eligible PRIEST citizen in census
  order: of the temple's faith, owned by the temple's faction,
  living, at the temple (within `cure.temple-radius`, or
  unlocated — the shipped convention), NOT on pilgrimage
  (`PilgrimState.active()` for the citizen key), NOT injured.
  Bestowal additionally requires the priest to be turned
  (`CitizenInfo.vampire()`) and off his sire cooldown. Injury is
  one additive optional read on `NpcsHook.CitizenInfo`
  (`injured()`, NPCs §66): **if the NPCs build does not expose
  it, NPC officiation is OFF entirely, with a console note** —
  Faith will not guess at a priest's fitness. (Presence is a
  state, officiating is an act: `priestPresent` has never read
  injury and still doesn't — an injured priest's presence still
  qualifies a PLAYER's rite.) Recipient injury is NOT a gate.
- **Candidates.** The temple faction's living citizens
  (`Temple.factionId`), at the temple (located within the rite
  radius, or unlocated), census order. Bestowal: §F14.3
  willingness + not blessed + no open cure state + not already a
  vampire — the same `citizenBestowalBar` the player surface
  reads. Cure: a vampire citizen whose own faith does not refuse
  the cure (the shipped rule), at a temple of TEMPLE tier or
  better. **One rite per citizen per pass** — a citizen eligible
  at two temples of one faction is worked once, at the first
  temple in registry order.
- **Payment: the temple treasury pays, and the money is SPENT.**
  The offering is withdrawn from the temple faction's treasury
  (`FactionsHook.treasuryWithdraw(temple.factionId(), amount)`)
  at the rite's own shipped price (cure: `CureMath.cost` at the
  citizen TEMPLE tier with the temple faith's posture multiplier;
  bestowal: 50) and is NOT re-deposited — withdraw-and-redeposit
  would net to zero, and a gate that nets to zero is no gate.
  Balance < offering, or Factions unavailable → the rite is
  skipped: no debt, no partial, no event. (If the subrace WRITE
  itself fails after a successful withdrawal, the treasury is
  made whole — that is a refund of an unperformed rite, not a
  re-deposit of a performed one.) Theocracy cure prestige accrues
  identically for NPC-worked cures — it keys on the temple's
  faction and the patient, never the officiant.
- **Sire pacing** (the citizen-side analogue of Door 2's hunger +
  cooldown, which are player machinery with no citizen fields):
  per-priest cooldown `npc-officiation.sire-cooldown-days: 7`
  (the stamp map `npc-sire-bestowal-at` on FaithData, keyed by
  citizen id; day 6 no, day 7 yes — `VampireChurchMath.
  sireCooldownElapsed`); per-temple daily caps
  `npc-officiation.bestowal-daily-cap: 1` and
  `npc-officiation.cure-daily-cap: 3`. A priest who bestows in a
  pass is on cooldown from that instant, so one priest works at
  most one bestowal per pass regardless of the cap; the cap then
  rotates the work among priests across the week.
- **Events.** The shipped family, naming the officiant:
  `BESTOWAL_CITIZEN` / `CURE_CITIZEN` with `officiant=<priest
  name> (NPC priest)` and `paid-by=temple-treasury` (player-path
  events keep their existing `paid-by=officiant` fields unmoved).
  Skipped candidates log NOTHING — the pass is not an asking, and
  §F14.3's refusal lines are player-surface text with no one to
  say them to. The event log is the both-legs surface (text
  `/faith events` + the hub's Recent Events page read the one
  store); there is no stand-down surface and no rites counter on
  the urging readout, by design.
- **The player path is unmoved.** The citizen bestowal gate
  (`citizenBestowalBar`) is shared by the player surface, its
  quote, and the pass; the cure's willingness read is the shipped
  one. The differences between the paths are exactly three: who
  pays (treasury vs the officiant's purse), how presence is
  satisfied (the priest himself vs `priestPresent` for a player),
  and where the result goes (the event log vs a returned line).
  No player-visible refusal, price, or message moved — the
  existing suites hold the build to that.

### F14.8 Hooks — additive only

No signature anywhere changes. `RacesHook` gains, each in its own
try/catch like `restoreVampire`: `hasVampireHistory` (absence →
rung 4 falls to the rung-5 fallback), `lineageTurningMillis`
(absence → no datable turning), `hasRace` (absence → skip the
bestowal pre-check, the seam decides), `bestowVampire` (absence →
bestowal OFF with a console note, everything else unaffected),
and `raceDisplayName` (absence → the consent disclosure speaks of
"your base race" generically). `NpcsHook.CitizenInfo` gains the
optional `injured` read (absence → NPC officiation off, §F14.7).
The leader gate needs nothing new: `FactionsHook.byId().leader()`
and `RacesHook.isVampire` already exist. Races-side, the package's
other half (GrantSource.BESTOWAL, the `bestowed` lineage marker,
the seam itself) is specified from VAMPIRE-CHURCH-DESIGN.md §7/§9
and lands in the Races build; Faith without it degrades exactly
as above, and either deploy order is safe.

### F14.9 Werewolf cure parity (Tyler, 2026-12-08; IMPLEMENTED in ArgutusFaith 1.2.18)

Races gains a second subrace, WEREWOLF, in the SAME single subrace
slot as VAMPIRE (mutually exclusive by construction). The cure rite
generalizes to match: **a cure strips whichever curable subrace the
patient carries** — VAMPIRE or WEREWOLF — reverting them to their
base race, on the cure's existing rails with no new economics:

- **Eligibility** is `CureMath.isCurableSubrace` / the hooks'
  `carriesCurableSubrace` reads, replacing the cure paths'
  vampire-only tests. Player eligibility reads Races' shipped
  `getSubrace(UUID)` (falling back to `isVampire` / `isWerewolf`);
  the strip goes through `cureSubrace(UUID)` when Races exposes it,
  else the per-subrace seam (`cureVampire` / `cureWerewolf`).
  Citizen eligibility reads the NPC record's own subrace field;
  clearing that field strips either curse, exactly as before.
- **Tiers, costs, payers, failure rolls are unchanged per cure
  kind**: player cures price by the affliction's age (a werewolf
  onset read, or unknown = ancient, as for vampires) with the
  CATHEDRAL failure roll; citizen cures stay TEMPLE-tier with NO
  failure roll and the officiant paying. The §F14.1 cure gates
  (vampire-church standing, tenet posture, priest presence) bind
  identically — they gate the RITE, not the curse. NPC officiation
  (§F14.7) cures werewolf citizens on the same terms.
- **Prestige**: a werewolf cure accrues Theocracy cure prestige
  (`pendingCurePrestige` / `consumeCurePrestige`) exactly like a
  vampire cure — same points, same per-patient window.
- **Confirmation + relapse (§F13.7)**: the cure record stamps WHICH
  subrace was cured (`cure-subrace` on the pilgrim record;
  `ArgutusFaith#curedSubraceOf`). An unconfirmed werewolf cure
  relapses through the same staged ladder and, at full relapse,
  restores the WEREWOLF and lands in the new parallel cure state
  **WEREWOLF_AGAIN** (sibling to VAMPIRE_AGAIN; pre-1.2.18 records
  carry no stamp and read as vampire cures). The cure-state seam
  Races' FaithHook reads stays a String —
  `NONE | UNCONFIRMED | CONFIRMED | LAPSED | VAMPIRE_AGAIN |
  WEREWOLF_AGAIN` — and any *_AGAIN state reads as the full-relapse
  stage **4**, the number VAMPIRE_AGAIN has always produced; there
  is no new numeric code. (Races-side cross-check: FaithHook's
  relapse read must treat WEREWOLF_AGAIN like VAMPIRE_AGAIN.)
- **Bestowal stays vampire-only** (§F14.3 is the vampire church's
  rite): a werewolf carrier is refused as a bestowal recipient —
  the gift cannot take while another curse rides — and werewolf
  citizens are no longer bestowal candidates, since Faith writes
  the citizen subrace field directly on that path.
- **Player-facing text** names the actual curse being cured
  (vampirism / lycanthropy) in quotes, rite results, the /faith
  cure list and the FaithHub Cure panel; temple directory lines
  read "cures vampirism and lycanthropy".

VAMPIRE-CHURCH-DESIGN.md is unaffected in substance: the vampire
church still bestows vampirism and never cures; §F14.9 only widens
what the curing churches can lift.


## Changelog — 1.2.2 audit-fix sweep (2026-11-28)

Both variants (1.2.2 / 1.2.2-hybrid1). No locked design numbers or Faith
mechanics changed. Findings fixed from the 2026-11-28 codebase audit
(`~/workspace/argutus-audit-2026-11-28.md`):

- **HIGH-2** — `VaultHook` rewritten transient-never-cached: the economy
  latches only on successful resolution; Vault present with no economy
  provider registered yet (and Vault absent / not enabled) retries on
  the next call instead of breaking every Vault-paid rite forever.
- **MED-6a** — bounded `HookRetryDriver` added (mirrors NPCs 1.4.2:
  `RetryableHook` + pure `HookRetryMath`, ~15s interval / 300 ticks,
  ~40 attempts, stops on disable, self-cancels when settled), driving
  Factions / Npcs / Vault / Races / Artifacts; its late-connect callback
  re-runs the §F12 settlement migration check.
- **MED-6b** — `ArtifactsHook` dead retry branch fixed: plugin absent /
  not enabled no longer latches; the real manager is probed (accessor
  present but returning null = transient retry); only a genuine
  post-enable signature failure latches.
- **MED-6c** — `RacesHook`: `isEnabled()` guard added; enable-race
  exceptions are transient (no latch). Plugin-absent is likewise
  transient now (HIGH-1 census).
- **MED-6d** — seeded plural-marriage doctrines persist: the flag is
  stored on the Religion record in faith.yml (`marriage-plural`) and
  re-derived from config for seeded religions on every load, so a
  seeded `marriage: plural` religion survives restarts.
- **MED-7** — `FaithManager.minuteTick` stamps `lastDailyDate` only
  after the daily body succeeds; the body is wrapped so an exception is
  logged and the day is not marked done.
- **MED-8** — faith.yml saves via temp file + atomic rename.
- **LOW-4** — dead `ArgutusCompanies` softdepend removed from
  plugin.yml (no Companies hook ever existed in Faith); the
  ArgutusFaith javadoc claim corrected.
- **HIGH-1 (Faith census)** — every remaining hook class censused
  (Factions, Npcs, Races, Artifacts, Vault — the full hook package):
  all implement `RetryableHook` under the same discipline; Factions /
  Npcs catches now latch only with a manager in hand. FactionsHook and
  NpcsHook's 1.2.1 fixes were not regressed.

## Changelog — 1.2.3 interface-parity sweep (2026-11-29)

Both variants (1.2.3 / 1.2.3-hybrid1). No locked design numbers
changed; the §F9 switch gate, §F10 cult shape, §F13 caps and rite
costs are untouched. Findings fixed from the 2026-11-29 interface
parity audit (`~/workspace/parity-audit-20261129.md`, Faith part
V-01…V-18). The shared envelopes now live in the pure
`logic/ParityRules` (unit-pinned by `ParityRulesTest`) so the two
surfaces cannot quietly drift apart again.

- **V-04 (gate)** — Cult of the State: `foundStateCult` takes the
  actor and enforces `ParityRules.mayFoundCult` (Fascist +
  faction leader) in the manager for BOTH legs. The text leg no
  longer skips the Fascist check, and the null-actor bypass of
  the §F9 leader gate is closed. The cult switch runs under
  authority `CULT`; its §F9 gate evaluation is otherwise the
  NORMAL one.
- **V-03 (gate)** — `switchStateFaith`: existence is checked for
  every id (the `CULT_OF_STATE:` exemption is gone), and the
  NORMAL path refuses non-choosable targets (cults, inactive
  faiths) — the GUI adopt list's filter is now law for text too.
  FORCED settlement switches keep their imposed semantics.
- **V-12 (gate)** — `setPlayerFaith` refuses cults and inactive
  faiths; `join` completion offers only choosable ids.
- **V-06 (gate)** — temple registration validates tier
  (`ParityRules.validTempleTier`) and religion existence BEFORE
  any charge, in the shared `registerTempleHere` path and as a
  null-return backstop in `registerTemple`. `/faith temple BOGUS
  nosuchfaith` now charges nothing and registers nothing.
- **V-14 (gate + GUI flow)** — citizen pilgrimage dispatch: the
  §F13.10 caller-surface gate is implemented once as
  `FaithManager.citizenSendGate` (`ParityRules.maySendCitizen`:
  own faction only; OPEN any member, LEADER leader only, CLOSED
  nobody) and called by BOTH the text branch and the new GUI
  dispatch flow — Pilgrimage page → citizen picker (own faction,
  alive, faith-holding, not on the road) → destination picker
  (grand-circuit toggle) → confirm → the same
  `sendCitizenPilgrimage`. Pre-1.2.3 any player could dispatch
  any faction's citizens by text.
- **V-10/V-11 (rite envelope)** — ONE envelope in the manager:
  the recipient must be near a temple (as before) AND the
  officiant must stand near one (the GUI's old pre-gate, now
  universal law for cure + blessing, players + citizens). The
  GUI pages no longer refuse to open or enumerate their own
  eligibility; their candidate lists are pickers over the same
  enumerations the text leg lists.
- **V-02** — `/faith info`: text leg of the Settlement status
  item (government, state faith, composition band, synergies,
  censure pressure, pending/privilege banners; same reads).
- **V-07** — `/faith temples`: text leg of the Temples list and
  Holy Sites page (one listing over `temples()`, holy sites
  flagged).
- **V-08** — the Wars page is a faction picker running
  `religiousCBs` (the GUI leg of `/faith cbs`); declarations
  still live in /f diplomacy.
- **V-05** — `/faith found` takes multi-word names (the tenets
  are the last two tokens, `insular` last); the Found page's
  privilege badge now applies the full theocracy + AVAILABLE +
  never-held rule the charge applies.
- **V-09** — recent events: both legs present the same most
  recent `ParityRules.RECENT_EVENTS_LIMIT` (53) entries.
- **V-13** — the Pilgrimage rite button takes an offering:
  click = configured default, right-click = 0, shift-click =
  100. Exact amounts remain available by text.
- **V-01/V-18** — GUI list pages page instead of truncating:
  Directory (45), Declare (45), Cure (45), Bless (45), Holy
  Sites (45), Events (45), Temples (24), Pilgrimage
  destinations (25), Wars picker (36), Send picker (36) — with
  per-player page state and Prev/Next buttons.
- **V-15** — Settlement adopt slots are a per-player map
  replaced on every render (was a shared, never-cleared
  singleton: stale routes stayed clickable across players).
- **V-17** — Directory and Declare clicks resolve through
  per-player slot→id maps (was display-name substring matching,
  which could select/declare the wrong faith when one name was
  a substring of another).
- **V-16** — tab completion: `adopt` (choosable ids), `temple`
  tiers + religion ids, `cbs` faction names, `found` tenets +
  `insular`, pilgrimage `circuit` second site, `send` citizen +
  both sites (from the citizen's faith), `record`/`lapse`
  player names; plugin.yml usage covers every subcommand.

## Changelog — 1.2.4 parity re-audit mop-up (2026-11-29)

Both variants (1.2.4 / 1.2.4-hybrid1). No locked design numbers
changed; the §F9 switch gate, §F10 cult shape and §F13 caps are
untouched. The 2026-11-29 parity RE-audit verified all 18
original Faith violations closed and found three NEW
reachability gaps — two GUI list caps the first audit's V-01/
V-18 did not name, and one text tokenisation gap — all in
surfaces the 1.2.3 fix build itself touched. All three are
fixed here; no gates or rules moved.

- **NEW-1** — the citizen-dispatch destination picker
  (`openSendDest`, added by V-14) hard-broke at 36 destinations
  with no paging, so destinations past the cap were
  GUI-unreachable while `/faith pilgrimage send` reached them
  all. It now pages at 36 on the hub's generic pager
  (`pageSlice`/`pageButtons`, view key `SEND_DEST`), entering
  at page 0 from the citizen picker; the grand-circuit toggle
  and two-pick flow are unchanged.
- **NEW-2** — the Settlement adopt row silently stopped at 18
  religions (slots 27-44, no paging), so with more than 18
  active non-cult religions the rest were unadoptable from the
  GUI while `/faith adopt` accepted any of them. The row now
  builds the choosable list once — with the same
  `ParityRules.choosable` predicate the manager enforces —
  and pages it at 18 (Prev/Next at slots 47/48); the per-player
  `adoptSlots` map (V-15) is rebuilt for the visible page on
  every render, exactly as before.
- **NEW-3** — `/faith cbs` matched the target faction with a
  single token, so a faction whose name contains a space could
  be queried from the GUI Wars picker but never from text —
  even though `cbs` tab completion offered those full names.
  The text leg now joins every token after `cbs` as the
  faction name, the same name-joining `cure`/`bless` (and
  `found`, V-05) already use.

## Changelog — 1.2.5 parity pre-deploy fix wave (2026-11-29)

Both variants (1.2.5 / 1.2.5-hybrid1). No locked design numbers
changed; the §F9 switch gate, §F10 cult shape and §F13 caps are
untouched. The 2026-11-29 pre-deploy audit re-walked all 26
player-facing surfaces of 1.2.4: 22 parity-clean, all 18
original violations and the 1.2.4 mop-up items verified still
closed, zero regressions — and four NEW small violations, all
fixed here. (This is the pre-deploy fix wave only; the
vampire-church law is a separate later build.)

- **PD-1** — the cure rite could be performed by text on a
  DEAD/QUIT citizen: the text leg resolved citizens over the
  unfiltered census and `performCureOnCitizen` checked only
  existence + vampire state, while the GUI's `cureCandidates`
  enumeration filters the dead/quit out. A dead citizen's
  record still carries its subrace, so the rite proceeded —
  offering paid, cure state and a confirmation pilgrimage
  written for a corpse.
- **PD-2** — the blessing rite, same shape: text could bless
  a DEAD/QUIT citizen (officiant-paid offering, 30-day state)
  that the GUI Bless picker explicitly skips.
- **PD-3** — citizen pilgrimage dispatch, same family:
  neither `citizenSendGate` nor `sendCitizenPilgrimage`
  checked aliveness, so a faction leader could dispatch a
  DEAD/QUIT citizen by text, writing an ACTIVE pilgrimage
  for them; the GUI picker can never select one.
- **PD-1/2/3 fix** — ONE aliveness rule, in the manager: the
  definition itself moved into `ParityRules.citizenAlive`
  (state not DEAD/QUIT; `CitizenInfo.alive()` now delegates
  to it, so the GUI enumerations and the manager acts read
  the same predicate), and one manager refusal —
  `citizenAliveRefusal` — now stands at the head of
  `performCureOnCitizen`, `performBlessingOnCitizen`,
  `citizenSendGate`, and `sendCitizenPilgrimage` (the act
  itself refuses too, so the §F13.7 auto-grant path, which
  calls the act directly, cannot dispatch the dead either).
  Both legs of all three acts funnel through these methods,
  so the refusal is identical by construction. Pinned by
  `ParityRulesTest.citizenAlivenessExcludesOnlyDeadAndQuit`.
- **PD-4** — `/faith cbs` answered a query against the
  caller's OWN faction (a real PERSECUTION readout whenever
  the faction holds a state/majority faith), while the GUI
  Wars picker has never offered the viewer's own faction.
  Unified on the stricter leg: a faction cannot be its own
  religious-CB target — `ParityRules.mayQueryCbs` — and the
  text leg now refuses a self-query with the reason. Pinned
  by `ParityRulesTest.cbsTargetIsNeverSelf`.

## Changelog — 1.2.6 full-audit parity wave (2026-11-29)

Both variants (1.2.6 / 1.2.6-hybrid1). No locked design numbers
changed; no gate, price, posture, aliveness or eligibility rule
moved — the fresh full audit of the final 1.2.5 tree (622
surfaces stack-wide; Faith: 31 two-leg surfaces) found Faith
clean on every rule and divergent only in READ FIELD SETS and
COMPLETION SCOPING: 6 SMALL, all fixed here. This is the parity
wave only — §F14 (the vampire-church law) is untouched and
unbuilt; that package, previously numbered 1.2.6, renumbers to
**1.2.7** and ships separately on the post-train tree.

- **FA-01** — the religion directory's field sets differed:
  the GUI lore carried stance (Proselytizing/Insular) and
  founder type that `/faith list` never printed, while the
  text leg printed every entry's state and the GUI replaced a
  heresy's state line with "Heresy of <parent>", hiding its
  ACTIVE/HISTORICAL state. Unified on ONE provider:
  `RecordFormat.directoryLines` (exposed as
  `FaithManager.directoryLines`) — id, tenets, stance +
  founder type, state, and the parentage as an ADDITIONAL
  line for heresies. Both legs render those lines. Pinned by
  `RecordFormatTest`.
- **FA-02** — the GUI Temples page printed only a temple's
  custodian faction; `/faith temples` prints holder AND
  custodian. The Temples lore now names the holder beside the
  custodian (the Holy Sites page already did).
- **FA-03** — the pilgrim record's field sets differed four
  ways: cure state (text: any non-NONE state; GUI: only the
  UNCONFIRMED banner), the blessing's faith (text named it;
  GUI did not), the certainty susceptibility multiplier (GUI
  printed it; text did not), and the declared faith's id
  (text printed it; GUI did not). Unified on ONE provider:
  `RecordFormat.pilgrimRecordLines` (exposed as
  `FaithManager.pilgrimRecordLines`, which resolves the
  names) — the union set, both legs. The GUI's UNCONFIRMED
  banner remains as the highlighted alert; the record itself
  now carries every state. Pinned by `RecordFormatTest`.
- **FA-04** — `/faith cbs` tab completion still offered the
  caller's OWN faction after PD-4 made the act refuse a
  self-query. Completion now filters through the same
  `ParityRules.mayQueryCbs` the act enforces (a console sender
  has no own faction and is offered all, as before).
- **FA-05** — `/faith pilgrimage send` completion offered
  EVERY citizen on the server (other factions', dead/quit,
  faithless, already on the road), while the shared gate can
  only accept the caller's own faction's living, faith-holding,
  not-on-road citizens — exactly the GUI picker's set. The
  picker enumeration moved into the manager
  (`FaithManager.sendableCitizens`, predicate
  `ParityRules.sendableCitizen`); the hub picker and the
  completion both draw from it, and the site positions
  (args 4/5) resolve the named citizen within the same set,
  so they inherit the scoping. Pinned by
  `ParityRulesTest.sendableCitizenIsThePickerSet`.
- **FA-06** — admin subcommands were offered in tab
  completion to non-admins: `daily` at the root and
  `status`/`lapse`/`relic` under `pilgrimage`, though all
  four are `argutusfaith.admin`-gated at execution.
  Completion now offers them only to permission holders —
  the set is `ParityRules.adminSubcommand`, the house
  standard Companies 1.3.7 NEW-4 set. Pinned by
  `ParityRulesTest.adminSubcommandsAreTheScopedFour`.

Tests: 90/90 both variants (82 baseline + 8 new pins:
RecordFormatTest ×6, ParityRulesTest ×2).

## Changelog — 1.2.7 GUI-flow fix wave (2026-11-29)

Both variants (1.2.7 / 1.2.7-hybrid1). A FLOW wave, not a rules
wave: no gate, price, posture, aliveness or eligibility rule
moved — every manager rule the audit walked is enforced exactly
as in 1.2.6. What changed is what the GUI SHOWS and WHEN it
commits: prices printed before commitment, faction-defining acts
behind confirm screens, gates signposted before the click, Back
returning to the true parent, and the "join a faith" door where
a new player actually looks for it. Source: the GUI-flow audit of
the shipped 1.2.6 tree (14 screens walked; 2 LARGE + 10 SMALL),
Tyler's ruling (B) — fix all. §F14 (the vampire-church law)
remains untouched and unbuilt; that package, previously numbered
1.2.7, renumbers to **1.2.8**.

- **L1 — the cure rite shows its price and confirms.** The Cure
  panel's rows printed no offering at all and the click performed
  the rite (25/100/400 by required tier × the temple faith's
  posture multiplier). New manager reads `cureQuote` /
  `cureQuoteCitizen` replay the rite's pre-charge gates (temple,
  tier sufficiency, posture, priest presence) and compute the
  amount through the same `CureMath.cost` + `baseCureCost` the
  charge uses — the tier→base table itself moved into
  `CureMath.baseCost` so quote and charge share one function.
  Rows now print the exact offering and who pays it (patient for
  players, officiant for citizens) or the reason the rite cannot
  run; the click opens a CONFIRM screen restating recipient,
  temple, required tier and the figure (plus the cathedral
  failure warning), and only its confirm performs.
- **L2 — the Directory is the join door.** A plain Directory
  click now DECLARES the faith (§F6, via the same
  `setPlayerFaith` the Declare page and text leg run); the old
  every-click behaviour — silently arming temple registration
  and jumping to Temples — survives as the SHIFT-click, labelled
  on the row and on the Temples compass. A header item names the
  player's current declared faith and both click meanings. The
  routing is the pure rule `HubFlow.directoryClick`. The Declare
  page remains as the second door (Pilgrimage → Declare).
- **S1 — settlement's big moves confirm.** Adopt, Declare NO
  state faith and Cult of the State no longer execute from the
  Settlement panel; each opens a confirm screen restating the
  act and its consequences (rededication pricing for adopt), and
  only its CONFIRM runs the manager call. A refused §F9 gate
  renders the refusal ON the confirm item — there is no live
  confirm to click.
- **S2 — the §F9 gate is signposted, not discovered.** Adopt
  rows print leader status, the faction's presence share for
  that faith (or its temple), and the gate's verdict, all from
  new manager gate reads (`isFactionLeader`, `presenceShareOf`,
  `hasTempleOfFaith`, `switchVerdict`) — the verdict runs
  `SwitchGate.evaluate` on the identical GateInput the switch
  enforces, so the panel cannot promise what the manager would
  refuse. Declare-none and Cult rows carry their gate hints too.
- **S3 — blessing rows print the offering.** All three row types
  (self / other player / citizen) now show the offering amount;
  previously only the self row did, while the officiant
  committed someone else's money — or their own — blind.
- **S4 — Back returns to the true parent.** The one-rule
  Back→Hub handler now routes through `HubFlow.backTarget`:
  Declare and the dispatch chain return step-by-step
  (Confirm→Destination→Picker→Pilgrimage), the cure and
  settlement confirms return to their panels, History to
  Settlement, war CBs to Wars. Send Confirm also gains a Back
  distinct from its Cancel (which still aborts the dispatch).
- **S5 — war CBs render in-GUI.** The Wars faction click opens
  a CB results page (the same `religiousCBs` lines) instead of
  printing to chat behind the still-open inventory.
- **S6 — Settlement History renders in-GUI.** Slot 49 opens a
  History page over the settlement's own history lines; the
  close-and-run-`/faith history` ejection is gone.
- **S7 — Found's third-tenet click answers.** Clicking a third
  tenet now messages "Exactly 2 tenets — unpick one first"
  instead of silently doing nothing.
- **S8 — record rows say so.** Temple and holy-site rows carry
  "(Record only)" lore, and clicking one messages that it is a
  record instead of silence.
- **S9 — the faithless see signposts, not dead buttons.** On
  the Pilgrimage page, Abandon / Perform the Rite / Close /
  Grand Circuit render greyed for a player with no declared
  faith, with the remedy named (declare below, or click a faith
  in the Directory); their clicks refuse with the same
  directions.
- **S10 — the hub's rites sit together.** Blessing and Cure are
  adjacent at slots 24/25 and Pilgrimage joins the main block
  at 20; the Directory and Pilgrimage lore name the declare
  door so the faithless walk starts somewhere sensible.

Tests: 95/95 both variants (90 baseline + 5 new pins:
CureMathTest.baseCostByTier — the audit's 25/100/400 figures
through the posture multiplier; HubFlowTest ×4 — directory
declare-vs-select routing, back-target graph, settlement
confirm kinds, cure must-confirm rule).

## Changelog — 1.2.8 GUI-flow tail fix (2026-11-29)

Both variants (1.2.8 / 1.2.8-hybrid1). The tail of the 1.2.7
flow wave: the fresh-reader re-audit of the fixed code closed
all 12 original findings but exposed two NEW SMALLs on the new
surfaces; Tyler ruled (A) — fix the tail, then ship. Still a
FLOW fix, not a rules wave: no gate, price or eligibility rule
moved — both items are the GUI's word catching up with verdicts
the manager already reached. §F14 remains reserved and
unwritten; the vampire-church package, renumbered to 1.2.8 by
the 1.2.7 entry above, renumbers again to **1.2.9**.

- **NEW-2 — the Cult verdict is the gate's verdict.** The
  Settlement Confirm screen judged CULT on Fascist + leader
  alone and printed "§F9 gate: READY" with a live CONFIRM —
  but `foundStateCult` lands in `switchStateFaith`'s non-FORCED
  path, so execution also runs `SwitchGate.evaluate` (cooldown
  — 14 days for Fascist — wartime ban, freedom lock, presence)
  and could refuse at the confirming click. New manager read
  `cultVerdict` mirrors the execution path exactly: the
  `ParityRules.mayFoundCult` check with foundStateCult's own
  NOT_FASCIST / NOT_LEADER split, then the full gate — through
  `switchVerdict` when the cult's record exists, and, when it
  does not yet (foundStateCult creates it immediately before
  the switch), through the same gate computation on the exact
  inputs a fresh cult presents (zero adherents, no temple).
  The gate evaluation itself moved into one private
  `gateVerdict` behind both reads, so the screen and the
  confirming click now render and re-verify the verdict
  execution will reach; the CULT confirm also prints the
  cult's presence line, as ADOPT already did.
- **NEW-1 — Directory rows promise only what the manager
  performs.** Every row was stamped "Click: DECLARE this faith
  as yours", but `setPlayerFaith` refuses cults and inactive
  faiths (`ParityRules.choosable` — the Declare page filtered
  its list; the Directory did not). Rows now branch on the same
  predicate: choosable faiths keep the DECLARE promise;
  non-choosable rows state the refusal in the manager's own
  words ("a state imposition, not a declared faith" / "not an
  active religion") and offer the click that IS valid for every
  row — select for temple registration. **Named policy choice:**
  the rows are NOT filtered out of the Directory (the registrar's
  catalogue stays complete; temples may be registered to any
  faith) — only the promise is withdrawn, and
  `HubFlow.directoryClick(shift, choosable)` routes a
  non-choosable row's plain click to SELECT, so the button's
  word is again the act's result. The header item names the
  exception.

Tests: 96/96 both variants (95 + 1 new pin:
HubFlowTest.directoryClickSelectsNonChoosableRows).

## Changelog — 1.2.9 gate dedupe micro-fix (2026-11-29)

Both variants (1.2.9 / 1.2.9-hybrid1). A structural micro-fix,
not a rules wave: the targeted verification of 1.2.8 closed
NEW-2 functionally but returned PARTIAL on one point — the §F9
SwitchGate still had TWO `GateInput` constructions, execution's
inline one inside `switchStateFaith` and the reads' private
`gateVerdict` behind `switchVerdict`/`cultVerdict`. They were
field-identical, but two copies can drift; the item's whole
point was one computation that cannot.

- **One GateInput construction, called by execution itself.**
  `switchStateFaith`'s non-FORCED gate no longer builds its own
  `GateInput`; it obtains its verdict from `gateVerdict` — the
  same private method the §F9 reads use. A grep of the shipped
  sources finds exactly one `new SwitchGate.GateInput` in
  production code, inside `gateVerdict`. Behaviour is preserved
  exactly: same config keys and defaults
  (`switching.cooldown-days` 30, `switching.fascist-cooldown-days`
  14, `switching.presence-percent` 10), same wartime read, same
  share/temple inputs computed by the caller as before. One
  reading difference, semantically nil: `gateVerdict` reads the
  settlement through `data.settlement(...)` (null-safe) where
  execution previously used its `settlementOrCreate(...)`
  result — in the execution path the settlement has just been
  created-or-fetched by that very call, so it is present and
  every derived input (privilege, days-since from lastSwitchAt,
  freedom lock) is the identical value. No gate outcome, price
  or eligibility rule moved; no test needed to change, and none
  did.
- **Renumbering.** §F14 (the vampire-church law) remains
  reserved and unwritten. The vampire-church package, renumbered
  to 1.2.9 by the 1.2.8 entry above, renumbers again to
  **1.2.10**, because this micro-fix takes 1.2.9.

Tests: 96/96 both variants (unchanged — the dedupe is
behaviour-preserving by construction and the existing suite
pins the gate's outcomes).

## Changelog — 1.2.10 shipped-code audit fixes (2026-11-29)

Both variants (1.2.10 / 1.2.10-hybrid1). The post-ship full
audit of the flow-train code (both lenses, fresh readers)
returned every prior Faith finding CLOSED and three NEW ones;
this build fixes all three. No design number moved; no gate
outcome changed except where a finding names the defect.

- **NEW-1 (LARGE) — the Found name capture obeys the
  chat-capture discipline.** The plugin's one chat capture was
  armed as a bare Boolean: no timestamp, no expiry, and no
  PlayerQuitEvent handler anywhere in the plugin, so a player
  who clicked Found and logged off was still armed next week
  and their first chat message was silently swallowed as a
  religion name; 'cancel' also stranded the player with no
  panel open. The capture now stamps its arming time
  (`awaitingName` carries epoch millis) and is judged by the
  pure rule `logic/ChatCapture` (TTL 60 s — the Schemes
  standard): the arming message states the window, the cancel
  word, and that the next message is taken as the name instead
  of posting; an expired capture consumes NOTHING (the stamp
  drops and the message posts as ordinary chat); 'cancel'
  drops the draft and reopens the hub, the panel the capture
  was armed from. A new `onQuit` handler in FaithHub clears
  the capture and every per-player session map in the hub —
  nothing armed survives a relog.
- **NEW-2 (SMALL) — the text cure/bless legs quote before
  they charge.** `/faith cure <name>` and `/faith bless
  [name]` performed on the first call, with the price first
  stated in the result string after the withdrawal. Both legs
  are now REPEAT-TO-CONFIRM (the Artifacts text-rite shape,
  pinned by the pure `ParityRules.riteRepeatConfirms`, 60 s
  window): the first call quotes and arms, the identical
  repeat inside the window performs, and the manager re-runs
  every gate at the confirming call. The cure quote is the
  manager's own `cureQuote` / `cureQuoteCitizen` — the exact
  25/100/400 × posture figure the GUI confirm screen prints,
  naming who pays (the patient for a player cure; the
  officiant for a citizen cure or blessing; the recipient for
  a player blessing). A refused quote prints the refusal and
  arms nothing. The blessing quote is the `blessing.offering`
  figure `performBlessing` charges. The no-argument
  `/faith cure` list now prints the quote (or the refusal) on
  every candidate row. **Named choice:** blessing has no
  manager quote method (its gates live inside the perform
  methods), so its first call quotes the flat offering and
  arms without pre-judging the temple/priest gates — the
  repeat performs and the manager's verdict speaks, exactly
  as the Artifacts rite's repeat runs `startRite` cold.
- **NEW-3 (SMALL, pre-existing) — Wars paging counts what it
  renders.** `openWars` sliced the page first and skipped the
  viewer's own faction inside the render loop while
  `pageButtons` counted it, so a page holding the viewer's
  faction rendered 35 rows against a 36-row count. The
  exclusion now happens BEFORE slicing, through
  `ParityRules.mayQueryCbs` — the same rule the `/faith cbs`
  text leg enforces — and the page count is the filtered
  list's size. Slices and counts agree on every page.
- **Renumbering.** §F14 (the vampire-church law) remains
  reserved and unwritten. This audit-fix build takes 1.2.10,
  the number the 1.2.9 entry reserved for the vampire-church
  package; that package renumbers to **1.2.11**.

Tests: 102/102 both variants (96 + 6 new pins:
ChatCaptureTest ×4 — window, expiry edge, never-armed,
cancel word; ParityRulesTest ×2 — rite repeat confirms only
the same rite/target inside the window, and never on an
expired, future-stamped or null arming).

## Changelog — 1.2.11 code-quality pass (2026-11-29)

Both variants (1.2.11 / 1.2.11-hybrid1). Tyler's order:
"optimize the code and make it legible for agents and humans."
BEHAVIOUR-PRESERVING by construction: no design number moved,
no gate outcome changed, no surface changed; commands,
permissions, config keys and persisted keys untouched. Where
optimization and legibility fought, legibility won.

- **The daily drift pass indexes instead of rescanning
  (the one real hot path).** `driftDaily` built three indexes
  ONCE per pass — temples grouped by faction (registry order
  kept: the drift target is still the faction's FIRST temple),
  priest faiths per faction (same census, same unfiltered
  membership rule the inline scan used), and §F13.6 inspiration
  multipliers grouped per (faction, faith) in pilgrim-registry
  order, applied sequentially per citizen. The pre-1.2.11 loop
  re-scanned every temple per citizen, every citizen per
  citizen for the priest check, and every pilgrim per citizen
  for inspiration — calling the reflective
  `factions.factionOf()` up to twice per pilgrim per citizen
  (≤ 2·C·P calls/day; now ≤ P resolutions/day). Evidence:
  a loop-shape benchmark over the REAL `FaithCoreMath`
  (600 citizens / 240 temples / 120 pilgrims, 200 days,
  reflective call stubbed by a map lookup, so the old shape is
  UNDERSTATED): 2,305.9 ms → 310.7 ms, with bit-identical
  step checksums — the sequential `dailyDrift` applications
  (rounding included) are the same operations in the same
  order. The inspiration rate config read is hoisted out of
  the citizen loop with the other rates.
- **`heresyTempleContest` walks the settlements once** (it
  re-scanned every settlement and temple per heresy religion;
  `setContested(true)` is idempotent, so the marked set is
  unchanged).
- **`citizenConfirmationDaily` resolves destinations once per
  curing faith** for the whole pass (temple/relic state cannot
  change during it) instead of rebuilding `destinationsFor`
  per unconfirmed citizen; the home-temple pick takes the
  filtered list's first element instead of scanning past it.
- **`prophetDaily` fetches the citizen census once** and reads
  the prophet's record from an id index (the old second census
  existed only for that lookup; its no-break scan made the
  LAST record per id win, and the index's plain `put` keeps
  exactly that).
- **The Settlement panel's adopt page reads the §F9 gate in
  ONE batch.** New manager read `gateReads(faction, actor,
  targets)` → `GateRead(share, hasTemple, verdict)` per target,
  computed from one census + one temple pass; every verdict is
  `gateVerdict`'s own output over the same inputs
  `switchVerdict` computes, behind the same NOT_LEADER
  pre-check. The pre-1.2.11 page ran `presenceShareOf` +
  `hasTempleOfFaith` + `switchVerdict` per row — 36 censuses
  for an 18-row page; now one. A row the batch skips falls
  back to the single reads in the hub, so lore can never go
  blank. The 1.2.9 invariant stands: exactly ONE
  `SwitchGate.GateInput` construction in production code, in
  `gateVerdict`, and `switchStateFaith` still executes
  through it (grep-verified this pass).
- **`hasRelic` asks the relic hook once** (it probed the
  reflective Artifacts hook twice per call, and
  `destinationsFor` calls it per temple).
- **Removed, with grep proof:** the dead local
  `factionHasPriestOf` in `driftDaily` — declared with a
  comment promising a use the code never made; a repo-wide
  grep finds exactly one occurrence (the declaration). A
  tree-wide scan for unused private methods and unused
  imports found nothing else to remove.
- **Legibility:** the "Found a religion" javadoc sat on
  `marriageDoctrinePlural` (stacked over that method's own
  javadoc) — it now sits on `foundReligion`, where it always
  belonged. §-traceability completed for the classes that
  carried none: `CureMath` (§F13.7 interlock), `RecordFormat`
  (§F11.7/§F13.11 interface law), `HookRetryMath` +
  `RetryableHook` (§F12), `ChatCapture` (pointer to this
  changelog lineage), `FaithStore` (frozen-key note).
  `ARCHITECTURE.md` added at the repo root: entry points,
  manager map, seams, state homes, refactor invariants.
- **Deliberately left alone:** `FaithManager` is NOT split —
  it is the single owner of the one store, its public
  signatures are the reflective API other plugins bind to,
  and a split would churn every seam for no behavioural
  gain; the ARCHITECTURE map carries the navigation instead.
  `priestPresent`'s per-rite census scan stays (player-
  initiated rites only, early-exits on first match — not a
  loop hot path). `nearestTemple*` still parses locRefs per
  call (player-action paths; a location cache would need
  invalidation rules for no measured win). `citizenFaithCounts`
  keeps its per-call census contract — batching landed at the
  paged-render call site that actually multiplied it.
  The hub's five render-state session maps the 1.2.10
  re-audit noted surviving a relog stay as they are: nothing
  armed, monetary or gate-bearing reads them, and session
  lifecycle is not this pass's brief.
- **Renumbering.** §F14 (the vampire-church law) remains
  reserved and unwritten. This code-quality build takes
  1.2.11, the number the 1.2.10 entry reserved for the
  vampire-church package; that package renumbers to
  **1.2.12**.

Tests: 102/102 both variants — the same count as 1.2.10, no
test touched (the suite pins the pure logic and codecs; the
manager paths changed here are Bukkit-bound, and their
equivalence rests on the shared-rule construction above and
the benchmark's identical checksums). Trees byte-identical
except the plugin.yml version line.

## Changelog — 1.2.12 the Vampire Church (2026-11-30)

Both variants (1.2.12 / 1.2.12-hybrid1). Tyler's rulings of
2026-11-29 (17:33–18:19 EST) and his order "Finish it all": the
§F14 package, designed in VAMPIRE-CHURCH-DESIGN.md, built exactly
as designed. **Renumbering, on the record:** the package was
designed as Faith 1.2.6; the 1.2.10 changelog reserved 1.2.11
for it, the 1.2.11 code-quality pass took that number instead,
and the package therefore lands as **1.2.12**. §F14 — reserved
and unwritten through every train since — is now written in
full (cure gates, bestowal, founder backfill, the blessing-slot
subsection "The blessing slot under vampire law — the ward and
the Mantle", the urging subsection, the NPC-officiation
subsection).

- **The founder stamp (§F14.2).** `Religion` gains
  `founder-vampire` — written only when stamped, so ABSENT
  (not-yet-derived) is distinguishable from FALSE in the codec.
  Stamped inside `foundReligion` (and `spawnHeresy`) from the
  founder's current state; SEEDED religions and the Cult of the
  State are never stamped at founding. One-time backfill on
  first load derives every un-stamped record by the five-rung
  ladder (pure in `VampireChurchMath`): no founder person →
  false; turned on/before founding → true; turned after → false,
  subject to the rung-4 lineage check that resolves the re-turn
  shadow; unknowable → stamp FALSE + `FOUNDER_STAMP_UNRESOLVED`
  in the boot log and the event log. A missing hook DEFERS —
  never a guessed false. `/faith founderstamp <id>
  <vampire|mortal>` (admin) settles the record by ruling.
  Expected live result: Tyler's own faith (turned 2026-11-27,
  founded 2026-11-29) derives TRUE at rung 2.
- **The cure gates (§F14.1).** ONE availability composition
  (`CureMath.availability`'s home is `VampireChurchMath.
  cureAvailability`) returning {CURES, REFUSES_TENETS,
  REFUSES_FOUNDER, SUSPENDED_LEADER, BESTOWS}; both cure
  methods, both quotes, the directory and the hub panels read
  it. Gate (a): a stamped faith's cure refuses
  `reason=FOUNDER_VAMPIRE` (a stamped REFUSE faith reports the
  founder reason). Gate (b): the temple HOLDER (custodian,
  fallback factionId) currently vampire-led refuses
  `reason=LEADER_VAMPIRE`, read fresh at every rite. Check
  order: temple → officiant envelope → patient-is-vampire →
  tier → gate (a) → gate (b) → posture → priest → offering; a
  refused rite never touches money.
- **Bestowal (§F14.3).** Offered ONLY at temples of
  founder-stamped religions (religion-keyed; Q1 confirmed).
  Tier fixed TEMPLE; price on the cure table's MISSION row via
  the new `bestowal:` config block (100 × 0.5 = 50). The
  officiant must be a vampire, standing as sire. Player flow:
  Faith-side pending bestowal (60s, TurningOffer shape) answered
  by a hub confirm view AND `/faith bestow accept|decline` over
  the one record — the confirm lore carries the Door 2
  disclosure including the signature-slot sentence; decline /
  expiry charge nothing and record nothing against the
  recipient (`BESTOWAL_DECLINED` logged); accept charges the
  recipient first, then the Races seam — seam false → full
  refund, seam true → treasury deposit + `BESTOWAL`. Pre-checks
  refuse an open cure state (CURED-UNCONFIRMED / relapse) and a
  blessed recipient; a bestowed vampire owes NO confirmation or
  relapse. Citizen flow mirrors the citizen cure (officiant
  pays, TEMPLE tier) with willingness on the cure's own axis
  mirrored (own faith is the bestowing faith or REFUSE-class →
  accepts; MISSION → refuses; blessed → refuses), the write via
  `setCitizenSubrace`, and the FULL 100-point drift step at the
  rite. Players get no drift; no prestige attaches.
- **The blessing slot (§F14.4).** A second availability
  composition {BLESSES, REFUSES_TENETS, REMOVED_FOUNDER,
  SUSPENDED_LEADER} on the same rails: stamped faiths never
  bless; vampire-led holders suspend; refusals are
  `BLESSING_REFUSED ... reason=FOUNDER_VAMPIRE|LEADER_VAMPIRE`.
  Granted blessings are never revoked. The slot is filled by
  **one rite, two forms**: the Ward everywhere, the **Mantle of
  the Dead** where vampire law removes the blessing — the form a
  pure function of the granting temple's standing at grant time,
  stamped on the record (`ward-faith`/`ward-until`/`ward-form`
  on `PilgrimState`; `PilgrimageMath.wardUntil/wardActive`).
  `blessing.ward-offering: 25`, `blessing.ward-minutes: 30`;
  the blessing's envelope verbatim; NO posture refusal and NO
  vampire-law gate on the ward itself. `WardEvents` suppresses
  hostile ACQUISITION targeting of the warded (players and
  embodied citizens alike) — retaliation is never suppressed,
  no damage event is touched, and a grant-time sweep clears
  hostiles already locked on within 32 blocks. Re-warding
  refreshes, never stacks. A vampire can be warded.
- **The directory (§F14.5).** Per religion (shared
  `RecordFormat.directoryLines`, both legs): the rites line +
  the blessing line. Per temple (`manager.templeRiteLines`,
  both legs): rite advertisement, blessing line, ward line,
  urging line — plus the holding faction's name + government
  resolved through the Factions hook, degrading to the UUID
  (the text leg's raw-UUID print is fixed). The Cure panel
  header names the local temple's standing when not CURES; the
  Bless panel header names its blessing standing; the Bestow
  panel states why bestowal is or is not possible at the local
  temple. Hub root gains **Bestow Vampirism** beside
  Cure/Blessing.
- **Urging (§F14.6).** Inside `driftDaily`'s temple branch
  only: a founder-stamped, ACTIVE drift target REPLACES the
  temple rate with `drift.urging-percent-per-day: 0.5`
  (priest-doubled 1.0 by the shipped term) — selected once per
  citizen-target, never stacked; population is exactly the
  shipped drift population (the temple's registering faction;
  custodian divergence inherited, not re-keyed); the
  proselytizing flag is not consulted; a leadership flip does
  not stop it; drift never reads blessing state.
  `urgingReadout(Temple)` (null unless stamped) counts
  adherents / drifting / total for both temple legs.
- **NPC officiation (§F14.7).** New `runDaily` step after
  `citizenConfirmationDaily`, before `citizenPilgrimageDaily`.
  Citizens only; bestowal + cure IN, blessing + ward OUT. Per
  temple in registry order: standing from the same pure reads;
  presence = any player online in the temple's world within
  `npc-officiation.presence-radius: 48` at that temple's turn
  (pure predicate) → stand down, unlogged; officiant = first
  eligible PRIEST citizen (faith, faction, living, at the
  temple, not on pilgrimage, NOT INJURED; bestowal also needs
  the blood + an elapsed sire cooldown); candidates = the
  temple faction's citizens at the temple, census order, under
  the shipped willingness axes; payment = the temple treasury,
  withdrawn and SPENT (insufficient = skip, no debt, no event);
  caps `bestowal-daily-cap: 1` / `cure-daily-cap: 3` per temple,
  `sire-cooldown-days: 7` stamped on FaithData
  (`npc-sire-bestowal-at`); one rite per citizen per pass;
  same-pass conversions are candidates. Events carry
  `officiant=<priest> (NPC priest)` + `paid-by=temple-treasury`;
  Theocracy cure prestige accrues identically. If the NPCs
  build does not expose the injury read, officiation is OFF
  with a console note.
- **Hooks (additive only).** `RacesHook`: `hasVampireHistory`,
  `lineageTurningMillis`, `hasRace`, `bestowVampire`,
  `raceDisplayName` — each in its own try/catch, each degrading
  alone (no seam → bestowal OFF with a console note; the rest
  of §F14 unaffected). `NpcsHook.CitizenInfo`: optional
  `injured`. No signature anywhere changed. The Races-side half
  (GrantSource.BESTOWAL, the `bestowed` lineage marker, the
  seam) ships in the Races build; either deploy order is safe.
- **Config (new keys only — the rest frozen):** `bestowal:`
  block; `blessing.ward-offering` + `blessing.ward-minutes`;
  `drift.urging-percent-per-day`; `npc-officiation:` block.
  plugin.yml usage gains bestow/ward/founderstamp.

Tests: 135/135 both variants — the 102 shipped pins unmoved in
count and behaviour (two `RecordFormatTest` directory pins were
EXTENDED, not loosened: the directory field set lawfully grows
by the §F14 rites + blessing lines, and the pins now assert the
grown set) plus 33 new pins across `VampireChurchMathTest` and
`VampireChurchModelTest`: every ladder rung incl. the re-turn
shadow and the unknowable fallback; the stamp codec's
absent/false/true; both availability matrices incl. leader-flip
lift; the willingness mirror incl. convert-then-willing and the
blessed bar; pending expiry; ward duration/boundary,
refresh-not-stack, form selection, the suppression predicate,
citizen entity matching; urging rates, scope counts and the
no-stack shape; NPC presence boundaries, mode binding and the
sire day-6/day-7 boundary. The manager paths (Bukkit-bound, as
in every prior wave) rest on the shared pure compositions the
pins hold. Trees byte-identical except the plugin.yml version
line.

**Audit fixes (Wave 1 audit, 2026-11-30; version stays
1.2.12 — nothing had shipped).**

- **LARGE-1 — the NPC pass now enforces bestowal's TEMPLE
  tier.** The pass gated tier only for cures, so a
  founder-stamped SHRINE with an eligible vampire priest and a
  funded treasury auto-bestowed citizens daily — a rite no
  player officiant could perform there (§F14.3 fixes the tier;
  §F14.7 binds NPC hands identically). The tier comparison now
  has ONE home, `CureMath.tierAtLeast`, read by the player
  bestowal quote, the player bestowal perform and — through
  the new pure mode/tier judgement
  `VampireChurchMath.npcRiteTierOk` (BESTOW and CURE alike;
  IDLE works nothing) — the NPC pass. New pins:
  `CureMathTest.tierAtLeastMeetsOrExceeds`,
  `VampireChurchMathTest.npcTierGateBindsBestowBelowTemple`,
  `VampireChurchMathTest.npcTierGatePositivePathsStillWork`
  (TEMPLE/CATHEDRAL positive paths unmoved).
- **SMALL-2 — the grant-time ward sweep is a true 32-block
  radius.** `wardSweep` filtered only by the ±32 box of its
  candidate fetch, so hostiles up to ~55 blocks away on a
  diagonal could have their target cleared, where §F14.4 says
  "within 32 blocks". The box query stays as the candidate
  fetch; each candidate is now filtered by its true distance
  through the pure predicate
  `VampireChurchMath.wardSweepInRange` (radius in
  `VampireChurchMath.WARD_SWEEP_RADIUS`). New pin:
  `VampireChurchMathTest.wardSweepRadiusIsTrueDistanceNotBox`
  (at 32 swept; ~33.9 on a 24/24 diagonal and ~55.4 at the box
  corner NOT swept).

Tests: 139/139 both variants (135 shipped pins + 4 new).
Trees byte-identical except the plugin.yml version line.

## F15. Cross-server registry — one registry, two worlds (Tyler's "Finish it all" order, 2026-11-30; IMPLEMENTED in ArgutusFaith 1.2.13, 2026-11-30)

Designed in CROSS-SERVER-DESIGN.md (Wave 2 brief 4 of 5); this chapter
quotes that brief. The Shard-and-Refresh spine: shared state lives as ONE
FILE PER RECORD (named by immutable id/UUID) in `shared/faith-registry/`;
load-fresh-on-read for every standing/legal-effect read; atomic temp +
rename writes; revision + writer-stamped mutation under a per-record
lock (stale-steal after `registry.lock-stale-seconds`, default 30,
steal logged `REGISTRY_LOCK_STOLEN`); revision mismatch = abort, reload,
retry ONCE, then fail honestly; no cached second copy of any shared figure.

- **What crosses.** Religion records (identity, tenets, founder,
  founder-vampire stamp, state, holy-site REFERENCES) and player records
  (declared faith + full PilgrimState) are SHARED, one file per record.
  Citizen adherence, drift progress and NPC sire stamps stay LOCAL per
  world (JC-1): only the religion ids they name are shared. Temples stay
  LOCAL; each server publishes a single-writer per-server temple summary
  (`registry/summaries/<server>.yml`). Faction settlements are Brief 5's.
- **§F9 presence (JC-2).** Presence evidence is judged PER-WORLD against
  the shared registry: local census share (10%) or a local temple. The
  other world's citizens/temples never satisfy this world's gate.
- **Holy sites (JC-6).** Site entries `{server, temple-id, kind}` are
  global facts in the shared religion record; `destinationsFor` offers
  only THIS server's sites as declare targets.
- **Pilgrimage hop (JC-7).** An active pilgrimage LAPSES on server hop
  under §F13.3's displacement rule; the registry carries the record, not
  the road.
- **§F14 integrity (JC-3).** Every locked vampire-law number and gate
  from 1.2.12 stands unmoved (urging 0.5/day, ward 30 min / offering 25,
  NPC officiation radius 48, §F9 10% / 30d / 14d, §F13's table). The
  founder stamp is a property of the SHARED religion record, written
  ONCE (founding or the offline merge). A shared record with NO founder
  stamp is NEVER derived at boot: it reads not-stamped and logs
  `FOUNDER_STAMP_MISSING` until the merge/admin path writes one. The
  §F14 backfill ladder runs EXACTLY ONCE, inside the offline merge,
  never at boot on either server (in registry mode the manager's boot
  backfill is disabled for shared records).
- **Beats.** Citizen-local beats stay local on both servers. Religion-
  level beats (fade judged from BOTH servers' summaries, heresy
  resolution, ACTIVE transitions) are owner-run; beat duty is claimed
  per-cycle via a heartbeat failover lease (`registry.owner-failover-hours`,
  default 26, JC-12) — claimed per-cycle, never as ownership. Prophet
  rolls stay per-server (~1/world/month, JC-4); only the founding is a
  registry write. Founding ids gain a random suffix ONLY on collision
  (JC-5). Conflicting player declarations: later timestamp wins, vanilla
  on a tie, logged (JC-9).
- **Justice seam (JC-10).** `tenetsOf(String)` is ADDED to the Faith
  plugin class in 1.2.13 (absent in 1.2.12), registry-backed and loaded
  fresh; `stateFaithOf` / `majorityFaithOf` keep their signatures, the
  latter per-world.
- **Offline merge (`FaithRegistryMerge`, build-only in 1.2.13 — do NOT
  run on live data outside the deploy window).** Both servers stopped,
  backups first. Seeded four unify per id with stamp present-FALSE
  (seeded are never founder-stamped); VANILLA is canonical (scalar
  divergence → vanilla wins, logged; all four seeds owned by VANILLA,
  JC-8). Player religions union by id; same-id/different-founder keeps
  vanilla's id and re-ids hybrid's with local references remapped. The
  §F14 ladder runs ONCE inside the merge (guard: merged marker +
  report presence refuses any re-run; the tool instance refuses a
  second ladder pass). The merge report (counts, divergences +
  winners, every stamp decision with its rung, unresolved list) is
  written to `registry/merge-report.txt` BEFORE anything installs and
  acts as the boot gate: unresolved religions abort the install, and a
  1.2.13 boot without a merge report runs local-only degraded.
- **Admin.** `/faith registry status|verify|setowner <id> <VANILLA|HYBRID>`
  (text/console, §F13.11 pattern). No GUI panel for registry internals
  in 1.2.13 (JC-11 — named parity debt).
- **Config.** New `registry:` block: `enabled`, `shared-dir`,
  `server-id` (REQUIRED — blank/mismatched refuses registry mode),
  `lock-stale-seconds: 30`, `lock-wait-millis: 250`,
  `owner-failover-hours: 26`, `summary-refresh-minutes: 15`.
- **Failure modes.** Corrupt shared record → gates read ABSENT
  (fail-closed), `REGISTRY_RECORD_CORRUPT` logged, file quarantined by
  rename, nightly backup is the restore. Mount down / no merge report
  → local-only degraded mode; shared-state mutations refused.
  Persecution evidence stays per-server and there are no global
  adherent counts — named gaps, inherited from the brief.

### F15 fix addendum — registry wiring completion (2026-11-30, version STAYS 1.2.13; the fresh audit's HOLD lifted item by item)

The first 1.2.13 build's registry was write-frozen after the merge (audit
L1–L5). This addendum records the completion build that replaced it in
`staged-cross4/` before anything shipped. Suites: 169/169 counted per variant
(156 baseline + 6 fix-wave manager-level pins + 7 fix-wave-2 conflict
pins, the seventh — stamp-vs-cure in one window — added at the 2026-12-02
re-verification, which re-ran both suites green from surefire; the vanilla
tree additionally runs a 1-test HarnessProbeTest outside the count;
pins 11/13/14/16 rewritten at manager level — no pin asserts a
literal against itself).

- **L1 — full write coverage.** `FaithManager.save()` is the single
  persistence boundary, and in registry mode it now writes through:
  every religion/player content change since the last synced form is
  pushed via revision-checked registry writes (fresh-load comparison,
  STALE reload + retry once, failures logged `REGISTRY_SYNC_FAILED`
  and retried on the next save; CORRUPT records never overwritten).
  Player standing reads (`playerFaithOf`, `pilgrimState`, and the
  blessing/ward/cure seam reads) are load-fresh, as are the urging
  trigger's stamp+state in the drift pass (one fresh read per target
  faith per pass), the censure parent/state reads, the heresy parent,
  and the §F9 switch existence/choosability checks. Covered paths:
  founding (owner = founding server), cult founding, heresy spawn +
  resolution state, ACTIVE↔HISTORICAL transitions (incl. cult
  collapse), the admin founder-stamp correction (transactional; it can
  no longer self-revert on a refreshed read), holy-site registration
  and rededication/R53 transfer (transactional append/remove on both
  faiths' shared lists via the temple-diff in the same sync), and
  every player rite — join/leave, cure state changes, blessing
  grants, ward grants, bestowal effects, and the whole PilgrimState
  (declare/rite/close/lapse/confirmation/relapse). Genuinely
  LOCAL-ONLY by the brief, named with their calls: citizen adherence
  + drift progress + NPC sire stamps (JC-1); temples themselves
  (§3.4 — only their holy-site REFERENCES cross); faction
  settlements (Brief 5, §3.5); the persecution ledger (§3.5 named
  gap); per-server summaries/heartbeats (single-writer by design).
- **L1(c) — three-way conflict branch (fix wave 2, targeted re-audit).**
  The first fix wave's sync still overwrote a concurrent same-record
  change whole: when BOTH servers dirtied the same record between syncs
  (fresh registry revision ≠ baseline ≠ local), the second saver erased
  the first's change (stamp, cure state, blessing) with no trace. The
  sync now keeps each baseline as a CONTENT FIELD MAP beside the
  serialized form and, for any baselined record the registry has also
  moved, runs the pure three-way merge `logic/ThreeWayMerge` over
  baseline / fresh / local — on both the religion leg and the player
  leg (PilgrimState fields diff as `pilgrim.<key>`). **Merge rule:**
  a field changed ONLY locally applies onto the fresh record
  (field-level merge, written revision-checked, STALE re-merges once);
  a field changed ONLY in the registry is taken from fresh; a field
  changed on BOTH sides to the SAME value is not a conflict; a field
  changed on both sides to DIFFERENT values is a CONFLICT — the
  registry (fresh) version stands for that field. **Conflict surface:**
  the displaced local change is never silently dropped — the sync logs
  `REGISTRY_SYNC_CONFLICT` naming the record id, the field, both
  values, and their provenance (this server vs the fresh record's
  writer) to the console AND the local Faith event log, where an
  operator can see it and re-apply; the record then baselines to the
  merged result and the local picture is replaced by it, so a
  subsequent legitimate change syncs normally (no wedge, no repeat
  conflict). No new persistence format: the merge diffs the same
  content forms the sync already compares, and merged records rebuild
  through the existing codecs. Records with no sync baseline keep the
  original whole-record path; local-only mode is untouched (the sync
  exists only in registry mode). Pins (manager level, two real
  FaithManager instances over one shared dir): different-fields on
  the same religion record ⇒ both changes survive both syncs;
  same-field religion conflict ⇒ registry stands, conflict logged
  with the field named, displaced change in the event log, next
  change still syncs; the same pair on the player leg (faith vs cure
  state; faith vs faith). **Heresy ids (same collision shape):**
  child ids minted from the per-server `heresySeq` could collide
  across servers for different children; the candidate id is now made
  cross-server unique at mint time via the JC-5 founding pattern
  (`RegistryMath.foundingId` — checked against the local store AND
  the registry, random suffix only on collision). Pin: two instances
  heresying the same parent mint different ids, both records land in
  the registry.
- **L2 — degraded refusals wired.** Every shared-state mutation entry
  (founding, cult founding, heresy spawn, founder-stamp correction,
  join/leave, player cure/blessing/ward, bestowal offer/accept,
  player pilgrimage declare/rite/close/abandon/lapse) consults the
  refusal first: a CONFIGURED registry that is unreachable refuses
  with `FAILED: REGISTRY UNAVAILABLE … (§F15 §10)` and persists
  nothing shared; citizen/temple local function continues.
  `registry.enabled: false` remains plain local-only 1.2.12 (nothing
  is shared, so nothing refuses). Availability is re-read at WRITE
  time: a mount lost mid-run degrades the manager at the next
  mutation (logged `REGISTRY_DEGRADED`), and a returned mount
  re-verifies (§7.5 checks) before registry mode resumes
  (`REGISTRY_REVERIFIED`).
- **L3 — beats actually run.** `runDaily` gains the owner-run
  religion beat: the §F6 fade judged from BOTH servers' summaries
  (temple + priest counts summed; summaries now carry a priest count)
  with a templeless-day counter carried in the registry record
  (registry-map only — the local codec is untouched) against
  `fade.historical-days: 30` (JUDGMENT CALL: §F6 named the span
  "(config)" but no key ever shipped; 30 chosen, reversible). Only
  the owner or the failover leaseholder performs religion-level
  effects; cult collapse's ACTIVE→HISTORICAL transition is gated the
  same way (its settlement clearing stays local). The minute tick
  publishes heartbeats every tick and republishes summaries on the
  `registry.summary-refresh-minutes` cadence (read fresh, honoured);
  temple changes republish immediately. Heresy temple CONTEST
  marking stays per-server by design (§6: contested flags are local
  writes on the temple's own server; the resolution inputs are the
  local settlement + temple set, idempotent).
- **L4 — real pins.** Pins 11/13/14/16 now drive production paths
  through two real FaithManager instances over one shared directory
  (test harness: proxy Bukkit + fake Factions/Npcs/Races hooks):
  pin 11 asserts the urging RATE through `runDaily`→`driftDaily`
  (0.5 stamped+ACTIVE; 0.15 after an external HISTORICAL flip);
  pin 13 the fade beat (fresh owner heartbeat ⇒ peer performs no
  fade; stale >26h ⇒ peer claims the cycle lease, fades exactly
  once, owner unmoved; owner runs lease-free); pin 14 the shared
  holy-site list + production `destinationsFor` filtering; pin 16 a
  degraded manager's actual refusals (founding/stamp/join/rite)
  with local citizen drift still converting.
- **L5 — merge install completes.** `FaithRegistryMerge.main` checks
  EVERY install write's Status — any failure aborts by name with
  `merged.marker` unwritten — and saves BOTH local stores back
  (hybrid with its re-id remap incl. driftProgress + remnants,
  vanilla as merged) before the marker is written.
- **Smalls.** S1: corrupt reads ABSENT at the manager layer too
  (the boot cache no longer masks a quarantined record; MISSING
  drops a baseline-known record). S2: an unwritten lock meta reads
  YOUNG, never stale (the create-window steal race is closed), and
  the steal line names the victim from the meta; steals are drained
  into the local Faith event log as well as the shared one. S5:
  merge pilgrim field gaps closed (blessing/ward survive the
  active-side journey pick; certainty/inspiration merge by later
  `until`; driftProgress/remnants remap on re-id). S7: the merge
  stamp oracle judges CITIZEN founders by `deriveCitizenStamp`
  (current-subrace collapse), never the player ladder; absent
  citizen data lands UNRESOLVED, never a wrong verdict. S8:
  summary/heartbeat writes are atomic-move; lease claims are taken
  under the religion's per-record lock.
- **S6 — AWAITING TYLER'S RULING (not changed).** The §7.2-vs-§7.5
  contradiction stands as built: per §7.2, a rung-5 UNRESOLVED stamp
  writes FALSE + a `FOUNDER_STAMP_UNRESOLVED` report line and the
  install proceeds; only DEFER verdicts and missing seededs abort.
  §7.5's "names zero unresolved religions" sentence says the
  opposite. The build follows §7.2 until Tyler rules.
- **§F14 discipline held.** No §F14 number, gate, or rite rule moved
  (urging 0.5, ward 30 min / offering 25, radius 48, §F9 10% / 30d /
  14d verified in config); the registry wiring lives in the
  persistence/read layer around the rite logic. Bytecode signatures
  vs the held 1.2.13 build: purely additive. Local-only mode
  (`registry.enabled: false`) is behaviour-identical to 1.2.12:
  every fix-wave path is gated on registry activity/expectation.

### F15 addendum — settlement shards (2026-12-06, IMPLEMENTED in ArgutusFaith 1.2.16)

Brief 5's deferred item lands: **faction settlements join the registry
shards.** §F15 as shipped shared religions and player records but left
settlements in each server's LOCAL `faith.yml` (the L1 addendum named
them "genuinely local-only by the brief, §3.5") — and the two live
stores promptly contradicted each other (a faction RESOLVED with a
state faith on one server, still PENDING with none on the other; a
second faction's resolution present on one server and absent on the
other). A faction's state religion is ONE fact; it now lives in ONE
place.

- **Shard layout.** One file per faction inside the EXISTING registry
  root: `<registry>/settlements/<factionId>.yml`, written through the
  same RegistryStore protocol as religions/players — load-fresh-on-read,
  atomic temp + rename, revision + writer envelope (`revision`,
  `writer`, `resolved-at` ride the registry map only), per-record lock
  dir `settlement-<factionId>` with the same stale-steal law, corrupt
  files quarantined by rename and read ABSENT, never overwritten. No
  owner law: either world may resolve a settlement; arbitration is the
  merge rule below, not ownership. `RegistryStore` gains
  `loadSettlement / writeSettlement / mutateSettlement /
  loadAllSettlements` beside the religion/player legs — no parallel
  protocol was invented.
- **What crosses, what stays.** Settlements cross. Temples, citizen
  adherence, drift progress and NPC sire stamps stay LOCAL in
  `faith.yml` per JC-1 — unchanged. In registry mode `faith.yml`
  carries NO `settlements` section at all (the frozen-key set loses
  exactly that one key, by this design change); local-only mode
  (`registry.enabled: false`) persists settlements in `faith.yml`
  exactly as before.
- **Reads and writes.** Every standing settlement read is load-fresh
  from the shard: `stateFaithOf`, the §F9/§F10 gate (`gateVerdict` —
  still the ONE GateInput construction), switch-shock and censure
  reads, settlement-pending flags, and the §F12 first-sight scan
  (a record the other server created is seen, never re-created as a
  fresh PENDING). Every write — settlement resolution, `/faith adopt`
  and the whole switch machinery, founding-for-a-faction, §F11.4
  settlement terms — lands through `save()`'s registry sync, whose
  settlement leg is **merge-on-write**: the local record is compared
  against a FRESH shard load, and any divergence is arbitrated by the
  pure rule in `logic/SettlementMerge` and written revision-checked
  (STALE reloads, re-merges, retries ONCE). Both-resolved conflicts
  surface as `REGISTRY_SYNC_CONFLICT` in the console AND the local
  Faith event log, like the L1(c) three-way branch.
- **The merge rule (`logic/SettlementMerge`).** A RESOLVED settlement
  beats a PENDING one — a faction that has chosen is never un-chosen
  by a stale pending copy. Both RESOLVED naming DIFFERENT faiths is a
  CONFLICT: the later resolution timestamp wins (the `resolved-at`
  stamp, stamped by `MigrationLogic.resolvePending` from 1.2.16;
  pre-shard records fall back to their newest `SETTLEMENT_RESOLVED`
  history line, then `last-switch-at`); with no usable evidence the
  existing SHARD stands — the registry version stands, the L1(c)
  precedent. Both RESOLVED naming the same faith, or both PENDING:
  the shard stands. A record present on only one side carries over
  whole. Either way the winner's history is the UNION of both sides'
  histories, deduplicated and timestamp-sorted — the losing side's
  law is displaced, its story is not lost. Inputs are never mutated.
- **One-time migration (`store/SettlementMigration`).** In code, at
  first registry-active enable, idempotent via the marker file
  `settlements-shard-migrated.marker` in the plugin data dir (a
  degraded boot never runs it and leaves local records untouched).
  (a) `faith.yml` is FIRST copied to
  `faith.yml.bak-<timestamp>-preshard`. (b) Each local settlement is
  merged against any existing shard per the rule above (no shard →
  written as revision 1) and the winner written revision-checked;
  EVERY decision — faction, both sides' status/faith, rule applied,
  winner — is appended to `settlement-migration-report.txt` in the
  plugin data dir AND logged to the server log. (c) Only when every
  faction is written are the local settlements cleared and the marker
  set; the next save writes `faith.yml` with no settlements section.
  A CORRUPT shard or a failed write ABORTS the migration with no
  marker and no local change — the next boot retries. Second boot is
  a no-op (pin-tested: no revision bump, report untouched).
- **Expected live outcome (baseline read 2026-12-06, five factions).**
  Hybrid carries 62a99fa1 (PENDING), a0b08600 (RESOLVED →
  `the_church_of_resurection`, privilege CONSUMED), 75797a1d
  (PENDING), d9787768 (PENDING); vanilla carries d9787768 (RESOLVED
  via ADOPT → `CULT_OF_STATE:d9787768-e078-4fbb-bbe0-6082dcfc892f`,
  last-switch-at 1796005231061) and e1320d43 (PENDING). Whichever
  server boots 1.2.16 first writes its records as shards; the second
  server's migration merges: **five shards** — d9787768 RESOLVED →
  the Cult of Argutus record (vanilla's RESOLVED beats hybrid's
  PENDING, histories union-merged), a0b08600 RESOLVED → Church of
  Resurection carried whole from hybrid, the other three PENDING
  carried whole. No both-resolved conflict exists in the live data.
- **No law moved.** No §F9–§F14 number, gate, or rite rule changes;
  the change is storage + arbitration only. Local-only mode is
  behaviour-identical to 1.2.15. Suites: 221/221 counted per variant
  (202 baseline + 19 new pins: SettlementMerge rules incl. the five
  live shapes, RegistryStore settlement protocol + revision bump,
  migration union outcome + idempotency + section removal, and
  manager-level cross-server settlement reads). Trees byte-identical
  except the plugin.yml version line. NOT deployed — the coordinator
  deploys; the migration runs itself at the first 1.2.16 enable on
  each server.

## Changelog — 1.2.13 the Cross-Server Faith Registry (2026-11-30)

Both variants (1.2.13 / 1.2.13-hybrid1). Wave 2 item 4, per
CROSS-SERVER-DESIGN.md, folding into §F15 above. New: RegistryStore
(Shard-and-Refresh spine), RegistryMath, HolySiteRef,
PlayerRegistryRecord, the Religion registry envelope (revision /
writer / owner-server / holy-sites), FaithRegistryMerge offline tool,
registry config block, `/faith registry` admin leg, `tenetsOf(String)`
added (JC-10). §F14 (1.2.12) law untouched: no number or gate moved.
Suites: 169/169 counted per variant (139 baseline + 17 §F15 pins covering
brief §11 pins 1–16 + JC-5, + 6 fix-wave manager pins, + 7 fix-wave-2
conflict pins; pins 11/13/14/16
rewritten at manager level by the §F15 fix addendum above, which also
records the L1–L5 wiring completion and the L1(c) conflict branch). Trees byte-identical except the
plugin.yml version line. NOT deployed; the offline merge was built
but NOT run.

## F16. State cults follow the leader — the leader-derived vampire nature (Tyler, 2026-12-03; IMPLEMENTED in ArgutusFaith 1.2.14, 2026-12-03)

Tyler's law, stated as a general rule: **"Update state cults based on
the leader."** A faction's STATE cult derives its vampire nature from
the faction's CURRENT leader — a vampire leader makes the state cult
a vampire church; a mortal successor unmakes it. The Cult of Argutus
is the proof case: Tyler leads Argutus and is a vampire, yet the cult
read as a mortal faith.

Why §F14 could not see it: the cult record is raised by the state
itself (foundStateCult — founderType NPC, blank founderId), so the
§F14.2 ladder's rung 1 stamps it FALSE at derivation and no code path
ever recomputes a carried stamp. The §F14.1 holder-leader gate is a
TEMPLE gate — it suspends cures and blessings at temples HELD by a
vampire-led faction and lends them the Mantle — but it never makes
the cult itself a vampire church: no bestowal, and the directory
still advertised cures. The founder-stamp model has no founder to
read for a state cult; the leader is the only person the cult's
nature can follow.

The mechanism (one read, composed fresh, nothing stored):

- `VampireChurchMath.effectiveVampireChurch(stateCult,
  cultLeaderVampire, founderStamp)` is the pure verdict: non-cult →
  the founder stamp, exactly as §F14 wrote it; cult → the live
  leader read when it can be made, else the carried stamp as
  fallback (a dark hook degrades to §F14 behaviour, never a guess).
- `FaithManager.vampireChurch(Religion)` composes it: for a cult,
  the faction id is parsed from the record's own id
  (CULT_OF_STATE:<factionId>) and the leader's blood is read live
  through FactionsHook.byId + RacesHook.isVampire — the same seams
  the §F14.1 holder gate already reads. Because nothing is written,
  a leadership change re-derives the cult on the very next read;
  there is no stale flag to hunt down.
- Every §F14 consumer moved from the raw stamp to this read: the
  cure and blessing standings, the ward's form, all three bestowal
  gates (player offer, citizen quote, citizen rite), NPC
  officiation's mode, urging (the temple readout and the drift
  rate), the directory's rites/blessing lines (RecordFormat gained
  an overload taking the caller's verdict), and the hub's ward and
  bestow panels. Bookkeeping is untouched: the backfill, the
  registry merge's derivation, and /faith founderstamp still govern
  the STORED stamp — for a cult the stored stamp is now only the
  fallback for when the live read cannot be made.

Consequences, stated plainly: while Argutus is vampire-led, the Cult
of Argutus bestows and never cures, its blessing is removed, its
ward speaks the Mantle of the Dead, and its priests urge. The day a
mortal takes the faction, the cult returns to the ordinary law on
the next read — cures per its tenets, the blessing restored — with
no admin action and no data edit. The §F14.1 holder suspension is
unchanged and still applies independently at temples a vampire-led
faction holds for OTHER faiths. No §F14 number moved: costs, tiers,
radii, caps and cooldowns are exactly as 1.2.12/1.2.13 left them.

## F17. The corruption stance — a faith's doctrine on sorcery (Tyler's Sorcery train, 2026-12-05/06; IMPLEMENTED in ArgutusFaith 1.2.15, 2026-12-06)

The Sorcery design brief (§6.1 of
`~/workspace/argutus-sorcery/DESIGN-BRIEF.md`) gives every faith a
doctrinal stance toward corruption — whether its churches may be
corrupted, and what corruption means when it arrives — and assigns
the mechanics to Faith: "Sorcery proposes the three stances, Faith
owns the mechanics." This section is that ownership.

**The record.** Every religion carries a **corruption stance**:
`FORBID`, `TOLERATE`, or `EMBRACE` (`logic/CorruptionStance`). It
is a first-class field of the religion record — NOT a third tenet:
`Religion.tenets()` still returns exactly the founding pair, and
no existing tenet mechanic (cure posture, synergies, similarity)
ever sees the stance. It persists in the local codec
(`corruption-stance` in faith.yml) and in the §F15 registry codec
(the registry map rides `toMap`, so the stance is a shared field
under the ordinary three-way merge). The key is written ONLY for
a non-default stance — the §F14 founder-vampire absent-key
precedent — so a pre-1.2.15 record and a TOLERATE record are the
same bytes.

**Default.** A faith with no recorded stance reads **TOLERATE**
(the brief's and Sorcery's default). An unreadable stored value
also reads TOLERATE — never a crash, never a phantom FORBID.

**Meaning** (the arithmetic lives in Sorcery's ChurchLogic; Faith
publishes the doctrine): FORBID — the dark rite is unavailable to
the faith's churches, absorption/top-down corruption gains are
halved. TOLERATE — all routes at base rates. EMBRACE — the dark
rite is available and cheaper, gains run faster, and the church
cannot reconsecrate ITSELF: only an outside church or faction can
work its §5.4 reconsecration.

**Who sets it.** Faith has no general tenet-change surface
(tenets are fixed at founding), so the stance has its own set
path in the founderstamp style: `/faith corruption <religionId>
<FORBID|TOLERATE|EMBRACE>`, gated by the faith's own authority —
its recorded PLAYER founder, or an `argutusfaith.admin` holder
(console/RCON included, as with founderstamp). It is a
shared-state mutation: refused outright while the registry is
degraded (§F15 §10), and it lands through `save()`'s registry
sync like every shared mutation. Every change is event-logged
(`CORRUPTION_STANCE_SET`). The stance prints in the faith
directory (`RecordFormat.directoryLines`: "Corruption stance:
X (§F17)") — the same lines `/faith list` and the hub Directory
carry.

**The published read (the Sorcery seam).** Sorcery consumes
doctrine through its reflective `FaithHook` — the chain
`ArgutusFaith#manager()` → `FaithManager#religion(String)` →
`Religion#tenets()`. 1.2.15 publishes the stance on exactly that
shape, additively:

- `FaithManager.tenetNamesOf(String religionId)` →
  `List<String>`: the faith's tenet names PLUS the stance as the
  synthetic tenet name **`CORRUPTION_FORBID` /
  `CORRUPTION_TOLERATE` / `CORRUPTION_EMBRACE`**, stance last;
  empty list for an unknown religion. This is the method
  Sorcery's prepared `FaithHook.tenetNamesOf()` seam consumes:
  pass a temple's `religionId`, scan the returned names for the
  `CORRUPTION_` prefix (`CorruptionStance.fromTenetName` is the
  reference parse).
- `Religion.publishedTenets()` → the same list at the record
  level (what `tenetNamesOf` returns).
- `FaithManager.corruptionStanceOf(String religionId)` →
  `CorruptionStance` (the DEFAULT for unknown/unrecorded), and
  `Religion.corruptionStance()` at the record level, for direct
  consumers.

Until Sorcery's wiring lands, Sorcery's per-shrine stance record
(default TOLERATE, admin-set) remains its working source; the
moment it reads `tenetNamesOf`, the Faith record governs and the
Sorcery-side record is a cache. Faith never writes Sorcery's
stores.

## F18. The compliance law — one law, three directions (Tyler, 2026-12-06; IMPLEMENTED in ArgutusFaith 1.2.15, 2026-12-06)

Tyler's rulings of 2026-12-06 00:07–00:10: churches may force
compliance on the people in their parish; a faith may force
compliance on its own churches; and a sustained campaign of
players may force a church itself to convert. One law, three
directions. Severity was delegated ("slight — or big, whatever
seems natural"); the calibration below is the shipped one, and
every number is a config key. Each direction has its own master
switch (`compliance.enabled`, `doctrine.enabled`,
`forced-conversion.enabled`) in the family pattern.

### F18.1 Compliance pressure — church → people

A **held temple** (a registered temple of a faction — village
churches included; their parishes are their holding faction's
territory, cf. the village church of the NPCs spec §64, an
external reference) projects compliance over its parish — in the
§F8 drift machinery's terms, the citizens of the holding faction,
whose drift target is the faction's first temple.

- **Citizens.** A non-adherent citizen under a held temple drifts
  toward the holding faith with the composed §F8 step MULTIPLIED
  (`logic/ComplianceMath`, applied after temple/priest/urging/
  inspiration/certainty composition — compliance composes, it
  never replaces; the §F14.6 urging pin now reads 0.5 × 1.5 =
  0.75 on day one for exactly this reason). While unconverted the
  citizen carries a **sim-side compliance debuff** (a
  contentment/output fraction), published per citizen as
  `FaithManager.ComplianceState(citizenId, faithId, tier,
  debuffStrength, pressureMultiplier)` via
  `complianceStateOf(UUID)` / `complianceStates()` — rebuilt by
  every daily drift pass; a citizen with no entry is under no
  parish pressure. **NPCs consumption is a SEAM**: Faith publishes
  the state read-only and never writes NPCs' stores; the NPCs
  wiring crew applies `debuffStrength` inside the sim when it
  chooses to consume it.
- **Players.** A non-adherent PLAYER standing in the holding
  faction's claims carries the configured potion debuff
  (default **Mining Fatigue I** — `compliance.player-debuff.*`:
  toggle, effect name, amplifiers), refreshed on the minute tick
  while inside and REMOVED the minute they leave the parish,
  convert (declare the holding faith), or the switch turns off.
  Adherents of the holding faith are exempt.
- **Tiers.** SLIGHT (ordinary held temple): drift ×
  `compliance.slight-pressure-multiplier` (1.5), debuff
  `compliance.slight-debuff` (0.25), player amplifier
  `compliance.player-debuff.amplifier` (0). BIG (the temple's
  faith is the faction's STATE faith and the faction is a
  THEOCRACY — the church is the law): ×
  `compliance.big-pressure-multiplier` (3.0), debuff
  `compliance.big-debuff` (0.5), player
  `compliance.player-debuff.big-amplifier` (0 as shipped — tuner
  headroom). `compliance.citizen-pressure` toggles the citizen
  leg alone.

### F18.2 Doctrinal compliance — faith → its churches

Every registered temple carries a **standing** with its faith:
**COMPLIANT / LAX / DEFIANT** (`logic/DoctrineMath`, a pure state
machine; the standing and the discipline marks persist on the
temple record — temples are local data, §F15 JC-1).

- **Causes** are judged once per daily beat, ONLY from published
  state — Faith reads, never writes, across the boundary:
  (a) the church is corrupted — Sorcery's shrine record through
  the read-only reflective `SorceryHook` (the published chain
  `ArgutusSorcery#shrineStore()` → `ShrineStore#all()` →
  `ShrineRecord` public fields; a temple's shrine key is built
  from its own locRef exactly as Sorcery's sync builds it);
  corruption ≥ `doctrine.corruption-threshold` (250) is a cause,
  and ANY corruption inside a faith whose §F17 stance is FORBID
  is a cause and **ACUTE** (the church is doing the very thing
  its faith forbids — cause (c), refusal of the recorded stance,
  read in its only cleanly-readable form); (b) the shrine's
  recorded leader's Effective Warp ≥
  `doctrine.leader-warp-threshold` (500), read through Sorcery's
  published `peekRecord`. Seam dark (Sorcery absent or its
  signature drifted) = no cause can be seen: churches hold or
  recover on schedule, and the hook logs its state once.
- **Drift.** Cause present: COMPLIANT → LAX at once; LAX →
  DEFIANT after `doctrine.defiant-days` (3) consecutive cause
  days — 1 day when ACUTE. Cause absent: one step back per
  `doctrine.recover-days` (2) consecutive clean days.
- **Discipline** (the faith's authority — its founder or an
  admin, the §F17 gate — via `/faith discipline <templeId>
  <admonish|interdict|lift|compel>`, temple ids in tab
  completion; standings and marks print in `/faith temples`):
  (1) **ADMONITION** — the church is marked; while admonished its
  recovery runs at half the clean-days (rounded up): admonition
  works because the church knows it is watched. (2)
  **INTERDICT** — needs the admonition first (or a DEFIANT
  standing; escalation is law). A church under interdict is
  SUSPENDED: it is skipped by the §F8 drift index (it stops
  spreading — and stops projecting §F18.1 compliance), and by
  the rite temple lookups (`nearestTemple`,
  `nearestTempleOfFaith` — cures, blessings, bestowals, wards and
  pilgrimage home-temple reads find no church there). It stops
  earning because it stops serving. The interdict lifts — by the
  authority's `lift`, or automatically in the beat — only when
  the church is COMPLIANT again. (3) **FORCED RECONSECRATION
  PATH** — `compel`, available only while Sorcery's record shows
  the church actually corrupted, marks the temple
  `compelledReconsecration` (the published read
  `FaithManager.reconsecrationCompelled(Temple)`). The faith's
  authority thereby offsets part of the §5.4 source-resistance —
  but the SOURCE (land, leadership, anchor) must still be dealt
  with; discipline forces the process, it does not waive the
  cost. **SEAM**: the reconsecration mechanics live in Sorcery
  (§5.4 of its brief); Sorcery 1.0.0 exposes no entry point to
  begin or discount a compelled reconsecration, so 1.2.15 ships
  the Faith-side mark + published read, and the Sorcery wiring
  crew adds the entry point that consumes it.
- **SCHISM.** A church DEFIANT under interdict for
  `doctrine.schism-days` (14; `doctrine.schism-enabled`)
  SCHISMS on the existing heresy rails: `spawnHeresy` mints a
  heresy of its faith (inheriting its tenets and its §F17
  stance), the temple's registry entry moves to the heresy with
  a clean disciplinary slate, and the split is event-logged
  (`TEMPLE_SCHISM`). The registry's own shared-state refusal
  still governs the mint — a refused mint leaves the church
  DEFIANT under interdict, to be judged again tomorrow.
- **NPCs seam.** Priest replacement at a disciplined church is
  NPCs' affair: the published facts NPCs needs are the temple
  record itself (`interdicted()`, `compliance()`) and the
  `INTERDICT` / `INTERDICT_LIFTED` event lines. Faith assigns no
  priests and modifies no NPCs state.

### F18.3 Forced conversion — players → churches

A church carries a **pressure ledger per challenger faith**
(`FaithData.conversionPressure`, the driftProgress string
pattern; `logic/ForcedConversionMath` owns the arithmetic;
`FaithManager.conversionPressureOf(templeId, faithId)` is the
published read).

- **Accrual.** On the minute tick, adherent PLAYERS of a
  challenger faith present in the parish — standing in the
  holding faction's claims, or within
  `forced-conversion.parish-radius` (48) of the seat — add
  presence weight: the challenger faith's founder
  `forced-conversion.leader-weight` (3), an ordinary adherent
  `forced-conversion.adherent-weight` (1), all ×
  `forced-conversion.accrual-per-weight-minute` (1), and ×
  `forced-conversion.proselytizing-multiplier` (1.5) when the
  challenger proselytizes. (A priest-role weight exists in the
  design for citizen missionaries — see the seam below; players
  have no priest role record in Faith, so player accrual uses
  leader/adherent.) **Missionary citizens: SEAM** — NPCs
  publishes no missionary-assignment read across the softdepend
  boundary, so citizens add no trickle in 1.2.15; the seam is
  this paragraph and the ledger's shape, which already accepts
  pressure from any source the manager is later taught to read.
- **Decay.** A challenger that applies no pressure in a minute
  loses `forced-conversion.decay-per-minute` (0.5) from its
  ledger, to zero. A drive-by accomplishes nothing; the campaign
  must be sustained.
- **Threshold.** `base-threshold` (100) × (1 + incumbent
  congregation share × `congregation-weight` 2.0) ×
  `holy-site-multiplier` (3.0 — a holy-site/founding church is
  the hardest target in the system) × `state-multiplier` (1.5
  when the incumbent is the holding faction's state faith) ×
  `theocracy-multiplier` (2.0 more when that faction is a
  theocracy — the law pushes back). The congregation share is
  the incumbent's share of the holding faction's resident
  citizens. A church with NO resident congregation uses the flat
  `empty-threshold` (25) with no scaling at all — an empty
  pulpit is easy to take (cf. the §64 waiting pulpit, NPCs
  spec, external reference).
- **At threshold** the church enters the **contested interval**:
  the §F9 contested state (`Temple.contested`) plus a
  shock-style deadline `forced-conversion.interval-days` (3) —
  the §F9 machinery's own shapes, no parallel timer system. At
  the interval's end (judged by the daily beat) the church
  **converts to the challenger — even if the incumbent's
  congregation share is still higher**. That is what makes this
  FORCED, distinct from the §64 earning rule, which still exists
  in parallel and is untouched. **The congregation does NOT
  convert with the building**: no citizen-faith entry changes;
  the flipped church's §F18.1 compliance pressure now works on
  the same citizens from the other side. The new faith inherits
  a clean disciplinary slate (§F18.2 marks do not follow the
  roof).
- **Visibility.** Pressure is NOT secret: at 25/50/75% of the
  threshold the incumbent faith's founder and the holding
  faction's leader (when online) are warned in-game, and every
  crossing is event-logged (`FORCED_CONVERSION_WARNING`);
  warnings re-arm when pressure decays back below a band.
  Standings also print on `/faith temples`.
- **Consequences.** A completed forced conversion feeds the
  grievance rails: `recordPersecution` against the incumbent
  faith by the carrier's faction
  (`forced-conversion.persecution-points`, 50; §F11.1), and
  fires the published **`ForcedConversionEvent`**
  (`com.argutus.faith.event`, article `FORCED_CONVERSION`,
  Sorcery-offense pattern: actor, temple, from/to faiths, seat,
  territory faction, evidence line) for Justice to consume — a
  faction may outlaw forced conversion in its law code.
  Justice-side consumption is NOT built here.
- **Guards.** A church under INTERDICT (§F18.2) cannot be
  pressed at all — its own faith's discipline resolves first.
  The incumbent's own adherents never press their own church
  (they are not challengers by construction). A church already
  in its forced interval is frozen: no new accrual, no decay.

## F19. Bridge announcements — faith foundings are server stories (Tyler, 2026-12-06; IMPLEMENTED in ArgutusFaith 1.2.17, 2026-12-06)

Company foundings post to the bridged channel as `COMPANY_EVENT`s
(Companies §11, Theater); faith foundings were silent log-side.
They no longer are. `hook/FaithEvents` is the ONLY emitter of the
structured line, in the same pipe-delimited stable format as
`CompanyEvents` / `FactionEvents`:

```
FAITH_EVENT|type=founded|faith=<name>|actor=<playerName or ->|detail=<free text, no pipes>
```

- **Type `founded` only.** Emitted exactly once per founding, at
  the two record-birth points: `FaithManager.foundReligion` (every
  founding route that creates a religion — GUI, text, privilege
  foundings) and inside `foundStateCult`'s record-creation block
  (the Cult of the State is built there directly and never funnels
  through `foundReligion`; re-raising an existing cult record is a
  switch, not a founding, and does not re-announce). Heresy spawns
  (`spawnHeresy`) are NOT foundings and never announce. Seeded
  religions are boot data, not foundings, and never announce.
- **Detail** names the faith, its tenets and — when the record
  carries one — its founder: `A new faith is founded: <name>
  (<tenet1>, <tenet2>) by <founder>`. The detail is sanitized
  (pipes → `/`, newlines → space) like the mirror emitters.
- **Actor** is the founder's display name resolved from the
  record: a PLAYER founder's Bukkit name, an NPC founder's citizen
  name via the Npcs hook. A founding whose record offers neither
  (the Cult of the State is stamped NPC with a blank founderId by
  design) announces with actor `-` — never an invented name.
- The MC Bridge tails the server log and renders the `detail`
  with a per-type emoji, on the same rails and prefixes as the
  company/faction events ([Vanilla] on the vanilla leg). The
  bridge-side parser whitelists type `founded`; any future
  FAITH_EVENT type is ignored bridge-side until it is vetted
  there, exactly like the other event families.

## Changelog — 1.2.14 state cults follow the leader (2026-12-03)

Both variants (1.2.14 / 1.2.14-hybrid1). §F16 above: the vampire
church law gains the leader derivation for state cults. New:
VampireChurchMath.effectiveVampireChurch (pure verdict),
FaithManager.vampireChurch (THE read — cult faction parsed from the
record id, leader's blood read live through the Factions/Races
hooks), RecordFormat.directoryLines overload taking the caller's
verdict. Every §F14 gate moved from the raw founder stamp to the
effective read: cure/blessing standings, ward form, the three
bestowal gates, NPC officiation mode, urging (readout + drift), the
directory lines, the hub ward/bestow panels. Stamp bookkeeping
(backfill, registry merge, /faith founderstamp) untouched; for a
cult the stored stamp is now only the dark-hook fallback. No §F14
number moved. Suites: 174/174 counted per variant (169 baseline +
4 §F16 VampireChurchMath pins + 1 RecordFormat pin). Trees
byte-identical except the plugin.yml version line. Commit 5513b2a,
pushed to all three homes (GitHub + ngit + Forgejo mirror, heads
verified equal) — the same commit also carries the §F15 registry
wave (1.2.13), which had been built and deployed but never pushed.
DEPLOYED to both servers 2026-12-03 through the empty-server gate:
boots verified (Done, SEVERE 0) and /faith list on BOTH servers
reads the Cult of Argutus as "Rites: BESTOWS vampirism — a vampire's
church; never cures · Blessing: removed — a vampire's church" while
Tyler leads Argutus. The registry record itself is unchanged
(founder-vampire: false, revision 2) — the derivation is live, by
design.

## Changelog — 1.2.15 the corruption stance + the compliance law (2026-12-06)

Both variants (1.2.15 / 1.2.15-hybrid1). Two laws land together
(the Sorcery seam-fix train + Tyler's compliance rulings of
2026-12-06 00:07–00:10):

§F17 — the corruption stance: `logic/CorruptionStance`
(FORBID/TOLERATE/EMBRACE, default TOLERATE) as a first-class
Religion field, codec-written only when non-default, published
to Sorcery as `FaithManager.tenetNamesOf` /
`Religion.publishedTenets` (the synthetic tenet name
`CORRUPTION_<STANCE>` rides the existing tenet-names shape;
`tenets()` itself unchanged). Set surface
`/faith corruption` (founder-or-admin, founderstamp style,
registry-degraded refusal), directory line added.

§F18 — the compliance law, three directions: (1) compliance
pressure (church → people): `logic/ComplianceMath` tiers
multiply the composed §F8 drift step (the §F14.6 urging pin's
expectations updated for the composition: 0.5 × 1.5 = 0.75,
then 0.975), the published per-citizen `ComplianceState` for
NPCs (seam — NPCs consumes when it wires it), and the
config-gated player Mining Fatigue leg on the minute tick.
(2) Doctrinal compliance (faith → churches):
`logic/DoctrineMath` standing machine on the temple record,
causes read from Sorcery's published shrine state through the
new read-only `SorceryHook` (softdepend added), discipline via
`/faith discipline` (admonish / interdict / lift / compel),
interdict enforced at the drift index and the rite temple
lookups, schism onto the heresy rails, compelled-reconsecration
as a Faith-side mark + published read (Sorcery entry point is
the wiring crew's seam). (3) Forced conversion (players →
churches): `logic/ForcedConversionMath`, the per-challenger
pressure ledger on FaithData, minute accrual + decay, the
incumbent-scaled threshold, the §F9 contested interval, the
flip that does NOT convert the congregation, 25/50/75%
warnings, persecution-ledger grievance, and the published
`ForcedConversionEvent` for Justice. Missionary-citizen
trickle is a documented seam (no published NPCs read).

No §F1–§F16 number moved except where §F18.1's composition
multiplies a drift step by design. Trees byte-identical except
pom.xml + plugin.yml. LOCAL ONLY at ship time: built and tested,
not pushed, not deployed.

## Changelog — 1.2.16 settlement shards (2026-12-06)

Both variants (1.2.16 / 1.2.16-hybrid1). Storage-only change, per
the §F15 addendum above: faction settlements move out of local
`faith.yml` into per-faction shards in the shared registry
(`<registry>/settlements/<factionId>.yml`) on the existing
RegistryStore protocol. New: the RegistryStore settlement leg,
`logic/SettlementMerge` (RESOLVED-beats-PENDING arbitration,
both-resolved conflict by resolution timestamp, history union),
`store/SettlementMigration` (one-time, backup-first, marker-gated,
fully reported), the `resolved-at` stamp in
`MigrationLogic.resolvePending`, load-fresh settlement reads at the
standing seams (`stateFaithOf`, the §F9/§F10 gate, §F12 scan), and
merge-on-write in `save()`'s registry sync. Temples, citizen faith
and drift stay local (JC-1). Suites: 221/221 counted per variant.
Trees byte-identical except pom.xml + plugin.yml version lines.
LOCAL ONLY at ship time: built and tested, not pushed, not
deployed — the coordinator deploys, and the migration runs at the
first 1.2.16 enable on each server (expected live outcome in the
§F15 addendum).

## Changelog — 1.2.17 bridge announcements for faith foundings (2026-12-06)

Both variants (1.2.17 / 1.2.17-hybrid1). §F19 above: faith
foundings join company foundings on the MC Bridge. New:
`hook/FaithEvents` (the only FAITH_EVENT emitter, format mirroring
CompanyEvents), one `type=founded` emission at each record-birth
point — the end of `FaithManager.foundReligion` and the
record-creation block of `foundStateCult` — with the founder's
display name resolved from the record (player name, citizen name,
or `-`). Heresy spawns and seeded religions do not announce.
`FaithEventsTest` pins the line format (the mirror emitters carry
no format test). Bridge-side: the mc-bridge parser gains a
FAITH_EVENT leg (type whitelist: `founded`, ⛪ render) — staged
with this train, deployed separately by the coordinator. Suites:
see the staged BUILD-NOTES for the counted runs. LOCAL ONLY at
ship time: built and tested, not pushed, not deployed.

## Changelog — 1.2.19 no burned money (2026-12-11)

Tyler: "never let the money just disappear / make it go where it is
meant to go." Rite offerings (cure incl. cathedral failure path,
citizen cure, pilgrimage, blessing, bestowal, ward) land in the
temple faction treasury; if that deposit fails the offering is
refunded to the payer, never "consumed by the rite." Founding cost
and temple registration remain design sinks pending Tyler's ruling;
NPC officiation spend and state-faith rededication likewise flagged
in the wave BUILD-NOTES, not silently rerouted.

## Changelog — 1.2.20 route all sinks (2026-12-11)

Tyler ruling: route all sinks to recommended recipients, no burned
money. NPC officiation offering (bestowal 50 / cure 100 at defaults)
pays the officiating priest's citizen purse (queued loud + daily
retry if that credit fails). Founding 500, temple registration
100/300/1000 and rededication 100/temple credit the faith's
ENDOWMENT purse (`faithEndowment`, additive in faith.yml);
registration failing after payment refunds in full (queued if the
refund fails). Reparations shares to deleted/unreachable factions
refund to the loser, queued loud if the refund fails. Debit ==
credit everywhere; no amounts retuned. GUI + command announce the
endowment recipient.

## F20. Church-founded factions — a church charters a state (Tyler, 2026-12-11; IMPLEMENTED in ArgutusFaith 1.2.21)

Tyler: "allow a church to found a faction too" — the church twin of
company-founded factions, same wave. The sovereign-founding ENGINE is
NPCs' (`NpcManager.charterTownFaction(actor, townIdOrName, govId,
secede, dissolveCompany)`, reflective); Faith owns the faith-side law
and surface. Temple town becomes the capital and the faith leader the
founding ruler — those mechanics are the engine's; what Faith judges
and records is below.

**Who may charter.** Only the faith's recorded leader — its PLAYER
founder, the §F17/§F18.2 authority shape. A leader of several faiths
charters for their declared faith, or declares one first. A Cult of
the State cannot charter (a state's creature founding a state), an
inactive/faded faith cannot, and one church charters ONE faction:
`stateFaithFactionId` on the religion record (additive codec, written
only when set, so unchartered records are byte-identical to
pre-1.2.21) is both the mark and the once-only gate.

**Church-friendly governments** (`church-charter.governments`, default
`[theocracy, monarchy, feudal]`, theocracy first). Reasoning:
theocracy — the faith IS the state, and the §F9 state-faith premium /
§F18 compliance strength apply at full force from day one; monarchy —
a crown anointed by the church, sacred hierarchy under one
consecrated ruler; feudal — consecrated lordship, the church as the
realm's legitimating estate. Republics, oligarchies and technocracies
are the company/civic road, not the church's.

**Money (no burned money).** Price `church-charter.cost` = 25000
DESIGN DEFAULT. Faith does NOT debit locally: the NPCs engine debits
the faith ENDOWMENT (the 1.2.20 route-all-sinks purse where founding,
temple-registration and rededication money lands) through
`FaithManager.faithDebitEndowment(faithId, amount, reason)` and
credits the new faction's treasury — the charter endows the faction,
debit == credit. If founding fails after the debit, the engine
refunds through `faithCreditEndowment`. Debit is full-or-nothing:
absent faith, unreal amount, or insufficient endowment returns false
with nothing moved. Tithes and rite money keep flowing exactly as
before (temple treasury / endowment); the charter is the one bridge
from endowment to faction treasury, and the quote states the balance
against the price before anything moves. The engine's debit amount
and `church-charter.cost` must agree — Faith quotes and pre-gates on
its config; the integrator keeps the two configs in step.

**Published contract for NPCs** (exact signatures on FaithManager,
mirrored on ArgutusFaith): `faithFacts(faithId)` → Map with `name`,
`leaderId` (founder UUID string, "" when the faith has no
person-leader — seeded/cult), `leaderName`, `endowment`,
`templeTownId`, plus extras `founderType`, `active`,
`stateFaithFactionId`, `templeFactionId`, `templeLocRef`,
`templeTier`, `charterCost`, `charterGovernments`. Faith keeps NO
town registry (towns are NPCs'), so `templeTownId` is honestly "";
the principal temple's (holy site first, then highest tier) holding
faction/location/tier ride as the extras for the engine to match its
town against. Unknown faith = empty map. NPC-founded faiths publish
their citizen founder as leaderId, so an NPC church is charterable by
the engine on the same contract; the player surface is leader-only.

**Surface.** `/faith charter <town> <government> [secede]` — town may
be multi-word; `secede` asks the engine for the host-land carve
(consent/cost judged engine-side). Two-step confirm on the rite
rails: first call quotes faith, government, price, endowment balance
and recipient; the identical repeat within 60s forwards
(`dissolveCompany=false` — a church is not a company). If the NPCs
build lacks `charterTownFaction`, the refusal says so and nothing
moves. GUI parity: hub tile "Charter a Faction" (slot 22) reads
eligibility (leader / endowment vs price / governments / already
chartered) and hands over the exact command — no town picker, because
the town registry is NPCs', and Faith will not invent one.

**State faith.** ONLY on engine success (house `OK:` verdict; anything
else is not success): the religion is marked `stateFaithFactionId`
and the new faction's settlement state faith is set to the chartering
faith (resolved via `CHURCH_CHARTER`), so the theocracy premium and
§F18 law see it immediately. The faction id is read from the engine
result's UUID when named, else resolved as the one new faction led by
the actor of the chartered government; if neither resolves, the
success is reported, the mark is NOT laid, and the log says so —
never a guessed mark. Registry-degraded servers refuse the charter
outright (the mark is shared state, §F15 §10).

## Changelog — 1.2.21 church-founded factions (2026-12-11)

Both variants (1.2.21 / 1.2.21-hybrid1). §F20 above: Tyler's "allow a
church to found a faction too". New `logic/ChurchCharterMath` (pure
charter law), the NPCs reflective contract on FaithManager
(`faithFacts` / `faithDebitEndowment` / `faithCreditEndowment`,
mirrored on ArgutusFaith), `/faith charter` two-step surface, hub
tile, additive `stateFaithFactionId` on Religion, `church-charter`
config (cost 25000 DESIGN DEFAULT, governments
theocracy/monarchy/feudal). LOCAL ONLY at ship time: built, tested,
staged — not pushed, not deployed; the NPCs engine lands in the same
wave and the integrator aligns the charter-cost configs.
