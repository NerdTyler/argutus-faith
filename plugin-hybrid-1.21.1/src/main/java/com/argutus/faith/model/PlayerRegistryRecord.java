package com.argutus.faith.model;
import java.util.*;
/** §F15 (§3.2): the SHARED per-player record — declared faith + full PilgrimState. */
public final class PlayerRegistryRecord {
    private UUID player; private String faith=""; private PilgrimState pilgrim;
    private long revision=1; private String writer="", ownerServer="";
    /** §F15 fix wave (JC-7): the server world in which the ACTIVE pilgrimage was declared.
     * The record crosses; the road does not — a read on any other server lapses the journey. */
    private String pilgrimWorld="";
    public PlayerRegistryRecord(UUID player){this.player=player;}
    public Map<String,Object> toMap(){Map<String,Object> m=new LinkedHashMap<>();m.put("player",player==null?"":player.toString());m.put("faith",faith);m.put("pilgrim",pilgrim==null?new PilgrimState(PilgrimState.playerKey(player)).toMap():pilgrim.toMap());m.put("revision",revision);m.put("writer",writer);m.put("owner-server",ownerServer);m.put("pilgrim-world",pilgrimWorld);return m;}
    @SuppressWarnings("unchecked") public static PlayerRegistryRecord fromMap(Map<String,Object> m){PlayerRegistryRecord r=new PlayerRegistryRecord(m.get("player")==null||String.valueOf(m.get("player")).isEmpty()?null:UUID.fromString(String.valueOf(m.get("player"))));r.faith=String.valueOf(m.getOrDefault("faith",""));if(m.get("pilgrim") instanceof Map<?,?> mm)r.pilgrim=PilgrimState.fromMap((Map<String,Object>)mm);r.revision=m.get("revision") instanceof Number n?n.longValue():1;r.writer=String.valueOf(m.getOrDefault("writer",""));r.ownerServer=String.valueOf(m.getOrDefault("owner-server",""));r.pilgrimWorld=String.valueOf(m.getOrDefault("pilgrim-world",""));return r;}
    public UUID player(){return player;} public String faith(){return faith;} public void setFaith(String v){faith=v==null?"":v;}
    public String pilgrimWorld(){return pilgrimWorld;} public void setPilgrimWorld(String v){pilgrimWorld=v==null?"":v;}
    public PilgrimState pilgrim(){return pilgrim;} public void setPilgrim(PilgrimState v){pilgrim=v;}
    public long revision(){return revision;} public void setRevision(long v){revision=v;}
    public String writer(){return writer;} public void setWriter(String v){writer=v==null?"":v;}
    public String ownerServer(){return ownerServer;} public void setOwnerServer(String v){ownerServer=v==null?"":v;}
}
