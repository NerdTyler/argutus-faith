package com.argutus.faith.event;

import org.bukkit.Location;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/**
 * §F18.3 (1.2.15) — the Justice seam, following the Sorcery
 * offense-articles pattern (SorceryOffenseEvent): a witnessed ACT
 * a faction's law code may criminalize. Faith emits; ArgutusJustice
 * (or any consumer) owns charging, evidence, courts, sentences.
 * Fired ONCE, when a forced conversion completes (the church flips
 * at the end of its contested interval). The article is
 * FORCED_CONVERSION; actor is the challenger player whose pressure
 * carried the ledger over the threshold (null when the crossing
 * tick had no single carrier — e.g. the threshold fell as the
 * incumbent weakened); territoryFactionId is the faction holding
 * the church. The grievance itself is ALSO recorded in Faith's
 * persecution ledger (§F11.1) whether or not Justice listens.
 */
public final class ForcedConversionEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    /** The law-code article this event reports (§F18.3). */
    public static final String ARTICLE = "FORCED_CONVERSION";

    private final UUID actor;
    private final UUID templeId;
    private final String fromFaithId, toFaithId;
    private final Location location;
    private final UUID territoryFactionId;
    private final String evidence;

    public ForcedConversionEvent(UUID actor, UUID templeId, String fromFaithId, String toFaithId,
                                 Location location, UUID territoryFactionId, String evidence) {
        this.actor = actor;
        this.templeId = templeId;
        this.fromFaithId = fromFaithId;
        this.toFaithId = toFaithId;
        this.location = location;
        this.territoryFactionId = territoryFactionId;
        this.evidence = evidence;
    }

    public String article() { return ARTICLE; }
    public UUID actor() { return actor; }
    public UUID templeId() { return templeId; }
    public String fromFaithId() { return fromFaithId; }
    public String toFaithId() { return toFaithId; }
    public Location location() { return location; }
    public UUID territoryFactionId() { return territoryFactionId; }
    public String evidence() { return evidence; }

    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
