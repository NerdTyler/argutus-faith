package com.argutus.faith.logic;
import com.argutus.faith.model.HolySiteRef;
import java.util.*; import java.util.function.Predicate;
/** §F15 pure logic (Shard-and-Refresh spine): lock steal, owner law, presence,
 * destinations, fade/beat claim, founding ids, declaration precedence. No Bukkit. */
public final class RegistryMath {
    private RegistryMath(){}
    public static final long DEFAULT_FAILOVER_HOURS=26, DEFAULT_LOCK_STALE_SECONDS=30;
    public static boolean lockStale(long ageMillis,long staleSeconds){return ageMillis>Math.max(0,staleSeconds)*1000L;}
    public static boolean mayStructural(String owner,String actor){return owner!=null&&owner.equals(actor);}
    public static boolean mayTransactional(String owner,String actor){return actor!=null&&!actor.isBlank();}
    /** One retry only: attempt 0 may retry, attempt 1+ fails honestly. */
    public static boolean mayRetry(int attemptsSoFar){return attemptsSoFar<1;}
    public static double presenceShare(int adherents,int total){return total<=0?0.0:(double)adherents/total;}
    public static boolean presenceGate(int adherents,int total,boolean localTemple,double percent){return localTemple||presenceShare(adherents,total)*100.0>=percent;}
    /** JC-6: only this server's sites are declare targets; the full list still reads identically. */
    public static List<HolySiteRef> destinationsFor(List<HolySiteRef> sites,String server){List<HolySiteRef> out=new ArrayList<>();if(sites!=null)for(HolySiteRef s:sites)if(s.server().equals(server))out.add(s);return out;}
    public static boolean fadeDue(int templesBoth,int priestsBoth){return templesBoth<=0&&priestsBoth<=0;}
    public enum BeatRunner{OWNER,FAILOVER,SKIP}
    /** JC-12: owner runs; a stale owner heartbeat (>threshold) lets the other server claim ONE cycle; a live lease blocks everyone else. Ownership never moves here. */
    public static BeatRunner beatRunner(String owner,String self,long ownerHeartbeatAgeMillis,long failoverHours,boolean leaseHeld){
        if(leaseHeld) return BeatRunner.SKIP;
        if(owner!=null&&owner.equals(self)) return BeatRunner.OWNER;
        return ownerHeartbeatAgeMillis>Math.max(0,failoverHours)*3_600_000L?BeatRunner.FAILOVER:BeatRunner.SKIP;}
    /** JC-5: suffix ONLY on collision. */
    public static String foundingId(String base,Predicate<String> exists,Random rng){
        if(!exists.test(base)) return base;
        String id; do{id=base+"-"+String.format("%04x",rng.nextInt(0x10000));}while(exists.test(id)); return id;}
    /** JC-9: later timestamp wins; tie (or no timestamps) -> VANILLA. Returns "VANILLA"|"HYBRID". */
    public static String declarationWinner(long vanillaTs,long hybridTs){return hybridTs>vanillaTs?"HYBRID":"VANILLA";}
    /** JC-3: a shared record lacking the stamp key is missing, never derived. */
    public static boolean stampMissing(Boolean stamp){return stamp==null;}
    /** JC-7 helper: a server hop voids an active pilgrimage's position (record world != current world). */
    public static boolean pilgrimageLapsesOnHop(String recordWorld,String currentServer,boolean active){return active&&recordWorld!=null&&!recordWorld.isEmpty()&&!recordWorld.equals(currentServer);}
}
