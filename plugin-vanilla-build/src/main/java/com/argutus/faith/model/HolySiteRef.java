package com.argutus.faith.model;
import java.util.*;
/** §F15 (§3.1): a holy-site REFERENCE inside the shared religion record.
 * The temple itself stays local to its world; this entry is the global fact. */
public final class HolySiteRef {
    private String server, templeId, kind;
    public HolySiteRef(String server, String templeId, String kind){this.server=server==null?"":server;this.templeId=templeId==null?"":templeId;this.kind=kind==null?"FOUNDING":kind;}
    public Map<String,Object> toMap(){Map<String,Object> m=new LinkedHashMap<>();m.put("server",server);m.put("temple-id",templeId);m.put("kind",kind);return m;}
    public static HolySiteRef fromMap(Map<String,Object> m){return new HolySiteRef(String.valueOf(m.getOrDefault("server","")),String.valueOf(m.getOrDefault("temple-id","")),String.valueOf(m.getOrDefault("kind","FOUNDING")));}
    public String server(){return server;} public String templeId(){return templeId;} public String kind(){return kind;}
    public boolean equals(Object o){return o instanceof HolySiteRef h&&server.equals(h.server)&&templeId.equals(h.templeId)&&kind.equals(h.kind);}
    public int hashCode(){return Objects.hash(server,templeId,kind);}
    public String toString(){return server+":"+templeId+":"+kind;}
}
