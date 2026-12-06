package com.argutus.faith.merge;
import com.argutus.faith.logic.RegistryMath;
import com.argutus.faith.logic.VampireChurchMath;
import com.argutus.faith.model.*;
import com.argutus.faith.store.*;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.*; import java.nio.file.*; import java.util.*;
/** §F15 §7 OFFLINE merge tool — build-only in 1.2.13; NEVER run on live data by the build.
 * Both servers stopped. Unifies the two local FaithData stores into the shared registry:
 * seeded four per JC-8 (vanilla canonical, stamp present-FALSE, owner VANILLA), player
 * religions union by id, the §F14 backfill ladder run EXACTLY ONCE here (guarded by the
 * merged marker + an in-process flag), player records merged per JC-9 / §7.3 precedence.
 * The report is printed/written BEFORE anything installs and gates the install:
 * any unresolved religion aborts the install. */
public final class FaithRegistryMerge {
    public interface StampOracle{ VampireChurchMath.StampResult judge(Religion r); String rung(Religion r); }
    public static final List<String> SEEDED=List.of("harvest_mother","deep_call","smiths_creed","pale_vigil");
    public static final class Result{
        public final Map<String,Religion> religions=new LinkedHashMap<>();
        public final Map<UUID,PlayerRegistryRecord> players=new LinkedHashMap<>();
        public final Map<String,String> hybridReIds=new LinkedHashMap<>();
        public final List<String> report=new ArrayList<>(), unresolved=new ArrayList<>(), stampDecisions=new ArrayList<>();
        public FaithData hybridLocalRemapped;}
    private boolean ladderRan=false;
    public Result merge(FaithData vanilla,FaithData hybrid,StampOracle oracle){
        if(ladderRan) throw new IllegalStateException("§F14 ladder may run exactly once per merge");
        ladderRan=true;
        Result res=new Result(); res.hybridLocalRemapped=hybrid;
        // seeded (JC-8)
        for(String id:SEEDED){
            Religion v=vanilla.religions.get(id), h=hybrid.religions.get(id);
            if(v==null&&h==null){res.unresolved.add(id+" seeded missing on both");continue;}
            Religion base=v!=null?v:h;
            if(v!=null&&h!=null){Map<String,Object> vm=v.toMap(),hm=h.toMap();
                for(String k:List.of("name","founder-type","founder-id","tenets","proselytizing","marriage-plural","holy-text"))
                    if(!Objects.equals(vm.get(k),hm.get(k)))res.report.add("SEEDED DIVERGENCE "+id+" field="+k+" vanilla="+vm.get(k)+" hybrid="+hm.get(k)+" winner=VANILLA");}
            Religion r=Religion.fromMap(base.toMap()); r.setFounderVampire(false);
            r.setState(v!=null&&v.active()||h!=null&&h.active()?"ACTIVE":"HISTORICAL");
            r.setOwnerServer("VANILLA"); r.setRegistryRevision(1); r.setRegistryWriter("MERGE");
            res.religions.put(id,r); res.stampDecisions.add(id+" stamp=FALSE rung=1 (SEEDED, never founder-stamped)");}
        // player / other religions union by id
        Set<String> ids=new LinkedHashSet<>(); ids.addAll(vanilla.religions.keySet()); ids.addAll(hybrid.religions.keySet());
        for(String id:ids){ if(SEEDED.contains(id))continue;
            Religion v=vanilla.religions.get(id), h=hybrid.religions.get(id);
            if(v!=null&&h!=null&&!Objects.equals(v.founderId(),h.founderId())){
                // same minted id, different founders: vanilla keeps id, hybrid re-ids (§7.3)
                String newId=id+"-"+UUID.randomUUID().toString().substring(0,8); res.hybridReIds.put(id,newId);
                res.religions.put(id,stampOne(v,oracle,res,"VANILLA"));
                Religion hr=Religion.fromMap(h.toMap()); hr.setId(newId);
                res.religions.put(newId,stampOne(hr,oracle,res,"HYBRID"));
                remapHybrid(hybrid,id,newId); res.report.add("REID hybrid "+id+" -> "+newId+" (same name/id, different founder; vanilla keeps id)");
                continue;}
            Religion src=v!=null?v:h; String owner=v!=null?"VANILLA":"HYBRID";
            res.religions.put(id,stampOne(src,oracle,res,owner));}
        // players union (JC-9 / §7.3)
        Set<UUID> pids=new LinkedHashSet<>(); pids.addAll(vanilla.playerFaith.keySet()); pids.addAll(hybrid.playerFaith.keySet());
        pids.addAll(pilgrimPlayers(vanilla)); pids.addAll(pilgrimPlayers(hybrid));
        for(UUID pid:pids){res.players.put(pid,mergePlayer(pid,vanilla,hybrid,res));}
        res.report.add(0,"MERGE REPORT religions="+res.religions.size()+" players="+res.players.size()+" reids="+res.hybridReIds.size()+" unresolved="+res.unresolved.size());
        for(String s:res.stampDecisions)res.report.add("STAMP "+s);
        for(String u:res.unresolved)res.report.add("UNRESOLVED "+u);
        return res;}
    static Set<UUID> pilgrimPlayers(FaithData d){Set<UUID> out=new LinkedHashSet<>();for(PilgrimState s:d.pilgrims.values())if(!s.citizen()&&s.personId()!=null)out.add(s.personId());return out;}
    Religion stampOne(Religion src,StampOracle oracle,Result res,String owner){
        Religion r=Religion.fromRegistryMap(src.toRegistryMap()); r.setOwnerServer(owner); r.setRegistryRevision(1); r.setRegistryWriter("MERGE");
        if(r.founderVampire()!=null){res.stampDecisions.add(r.id()+" stamp="+r.founderVampire()+" rung=carried (§F14 stamp already present; ladder not re-run)");return r;}
        VampireChurchMath.StampResult v=oracle==null?VampireChurchMath.StampResult.UNRESOLVED_FALSE:oracle.judge(r);
        String rung=oracle==null?"5":oracle.rung(r);
        switch(v){case TRUE->r.setFounderVampire(true);case FALSE,UNRESOLVED_FALSE->r.setFounderVampire(false);case DEFER->{r.setFounderVampire(false);res.unresolved.add(r.id()+" stamp DEFERRED by ladder");}}
        if(v==VampireChurchMath.StampResult.UNRESOLVED_FALSE)res.report.add("FOUNDER_STAMP_UNRESOLVED faith="+r.id());
        res.stampDecisions.add(r.id()+" stamp="+r.founderVampire()+" rung="+rung+" verdict="+v); return r;}
    static void remapHybrid(FaithData h,String oldId,String newId){
        h.temples.values().forEach(t->{if(oldId.equals(t.religionId()))t.setReligionId(newId);});
        h.citizenFaith.replaceAll((k,v)->oldId.equals(v)?newId:v);
        h.playerFaith.replaceAll((k,v)->oldId.equals(v)?newId:v);
        h.pilgrims.values().forEach(s->{if(oldId.equals(s.faith()))s.setFaith(newId);if(oldId.equals(s.cureFaith()))s.setCureFaith(newId);if(oldId.equals(s.blessingFaith()))s.setBlessingFaith(newId);if(oldId.equals(s.wardFaith()))s.setWardFaith(newId);});
        // Fix wave (audit S5): driftProgress values embed the faith id as "target|progress"; remnants lines as "faction|faith|ts".
        h.driftProgress.replaceAll((k,v)->{int i=v.indexOf('|');return i>0&&oldId.equals(v.substring(0,i))?newId+v.substring(i):v;});
        for(int i=0;i<h.remnants.size();i++){String[] p=h.remnants.get(i).split("\\|",-1);if(p.length==3&&oldId.equals(p[1]))h.remnants.set(i,p[0]+"|"+newId+"|"+p[2]);}
        h.settlements.values().forEach(s->{if(oldId.equals(s.stateFaith()))s.setStateFaith(newId);});}
    static PlayerRegistryRecord mergePlayer(UUID pid,FaithData v,FaithData h,Result res){
        PlayerRegistryRecord out=new PlayerRegistryRecord(pid);
        String vf=v.playerFaith.get(pid), hf=h.playerFaith.get(pid);
        PilgrimState vp=v.pilgrim(PilgrimState.playerKey(pid)), hp=h.pilgrim(PilgrimState.playerKey(pid));
        // timestamps where present: pilgrim rite/cure instants proxy the faith-change time; else vanilla (JC-9)
        long vt=vp==null?0:Math.max(vp.riteAt(),vp.cureAt()), ht=hp==null?0:Math.max(hp.riteAt(),hp.cureAt());
        if(vf!=null&&hf!=null&&!vf.equals(hf)){String win=RegistryMath.declarationWinner(vt,ht);out.setFaith("VANILLA".equals(win)?vf:hf);res.report.add("PLAYER DECLARATION CONFLICT player="+pid+" vanilla="+vf+" hybrid="+hf+" winner="+win);}
        else out.setFaith(vf!=null?vf:hf!=null?hf:"");
        PilgrimState merged=mergePilgrim(pid,vp,hp); out.setPilgrim(merged);
        if(out.faith().isEmpty()&&merged!=null&&!merged.faith().isEmpty())out.setFaith(merged.faith());
        // JC-7: an active pilgrimage's world is the side it was walking on (a=vanilla, b=hybrid).
        if(merged!=null&&merged.active())out.setPilgrimWorld(vp!=null&&vp.active()?"VANILLA":hp!=null&&hp.active()?"HYBRID":"");
        out.setOwnerServer(hf!=null&&vf==null?"HYBRID":"VANILLA"); out.setRevision(1); return out;}
    static PilgrimState mergePilgrim(UUID pid,PilgrimState a,PilgrimState b){
        if(a==null)return b; if(b==null)return a;
        // Fix wave (audit S5): the ACTIVE side supplies the journey fields; EVERY other
        // field group merges from BOTH sides — the old shape let the active-side swap
        // discard the blessing/ward merges and silently dropped certainty/inspiration.
        PilgrimState journey=(a.active()?a:b.active()?b:a);
        PilgrimState base=PilgrimState.fromMap(journey.toMap());
        PilgrimState other=journey==a?b:a;
        // open cure state beats NONE (§7.3: a provisional cure is never merged away)
        PilgrimState cureSrc=VampireChurchMath.openCureState(other.cureState())&&!VampireChurchMath.openCureState(base.cureState())?other:base;
        base.setCureState(cureSrc.cureState());base.setCureFaith(cureSrc.cureFaith());base.setCureAt(cureSrc.cureAt());base.setRelapseStage(cureSrc.relapseStage());base.setCureTempleName(cureSrc.cureTempleName());base.setCureSiteName(cureSrc.cureSiteName());base.setConfirmationLapsed(base.confirmationLapsed()||other.confirmationLapsed());
        if(other.blessingUntil()>base.blessingUntil()){base.setBlessingFaith(other.blessingFaith());base.setBlessingUntil(other.blessingUntil());}
        if(other.wardUntil()>base.wardUntil()){base.setWardFaith(other.wardFaith());base.setWardUntil(other.wardUntil());base.setWardForm(other.wardForm());}
        if(other.certaintyUntil()>base.certaintyUntil()){base.setCertaintyUntil(other.certaintyUntil());base.setCertaintyMult(other.certaintyMult());}
        if(other.inspirationUntil()>base.inspirationUntil()){base.setInspirationUntil(other.inspirationUntil());base.setInspirationMult(other.inspirationMult());}
        base.setLastCountedAt(Math.max(base.lastCountedAt(),other.lastCountedAt()));
        base.setCompletions(Math.max(base.completions(),other.completions()));base.setCircuitCompletions(Math.max(base.circuitCompletions(),other.circuitCompletions()));
        for(String s:other.visited())if(!base.visited().contains(s))base.visited().add(s);
        return base;}
    // ---- offline entry point (NOT run by the 1.2.13 build) ----
    public static void main(String[] args)throws Exception{
        if(args.length<3){System.out.println("Usage: FaithRegistryMerge <vanillaDataDir> <hybridDataDir> <sharedRegistryDir> [stamps.properties]");return;}
        File shared=new File(args[2]);
        if(new File(shared,"merged.marker").exists()||new File(shared,"merge-report.txt").exists()){System.out.println("ALREADY MERGED — guard: merge-report/marker present in "+shared+"; refusing to re-run.");return;}
        FaithData v=new FaithStore(new File(args[0])).load(), h=new FaithStore(new File(args[1])).load();
        Properties stamps=new Properties(); if(args.length>3&&new File(args[3]).exists())try(FileInputStream in=new FileInputStream(args[3])){stamps.load(in);}
        StampOracle oracle=new StampOracle(){
            // Fix wave (audit S7): CITIZEN founders judge by §F14 §3's citizen collapse
            // (deriveCitizenStamp — the current-subrace read), NEVER the player ladder.
            // stamps.properties for a citizen founder carries just the current-vampire
            // boolean (field 2 of the player shape, or field 1 alone). No data -> the
            // rung-5 fallback (UNRESOLVED_FALSE + listing), never a guessed verdict.
            private Boolean citizenVampire(Religion r){
                String p=stamps.getProperty(r.founderId()); if(p==null)return null;
                String[] f=p.split(","); return Boolean.parseBoolean(f.length>1?f[1]:f[0]);}
            public VampireChurchMath.StampResult judge(Religion r){
                if(r.founderId()==null||r.founderId().isBlank()||!("PLAYER".equals(r.founderType())||"NPC".equals(r.founderType())))return VampireChurchMath.StampResult.FALSE;
                if("NPC".equals(r.founderType())){Boolean cv=citizenVampire(r); if(cv==null)return VampireChurchMath.StampResult.UNRESOLVED_FALSE;
                    VampireChurchMath.StampResult d=VampireChurchMath.deriveCitizenStamp(true,cv); return d==VampireChurchMath.StampResult.DEFER?VampireChurchMath.StampResult.UNRESOLVED_FALSE:d;}
                String p=stamps.getProperty(r.founderId()); if(p==null)return VampireChurchMath.StampResult.UNRESOLVED_FALSE;
                String[] f=p.split(","); long since=f.length>0?Long.parseLong(f[0]):0; boolean cur=f.length>1&&Boolean.parseBoolean(f[1]); boolean hist=f.length>2&&Boolean.parseBoolean(f[2]); long lineage=f.length>3?Long.parseLong(f[3]):0;
                return VampireChurchMath.derivePlayerStamp(true,true,cur,since,r.createdAt(),hist,lineage);}
            public String rung(Religion r){
                if(r.founderId()==null||r.founderId().isBlank())return "1";
                if("NPC".equals(r.founderType())){Boolean cv=citizenVampire(r); return cv!=null&&cv?"citizen-collapse":"5";}
                String p=stamps.getProperty(r.founderId()); if(p==null)return "5";
                String[] f=p.split(","); long since=f.length>0?Long.parseLong(f[0]):0; boolean cur=f.length>1&&Boolean.parseBoolean(f[1]); boolean hist=f.length>2&&Boolean.parseBoolean(f[2]); long lineage=f.length>3?Long.parseLong(f[3]):0;
                if(cur&&since<=r.createdAt())return "2"; if(cur&&!hist)return "3"; if(hist&&lineage>0&&lineage<r.createdAt())return "4"; return "5";}};
        Result res=new FaithRegistryMerge().merge(v,h,oracle);
        Files.createDirectories(shared.toPath());
        Path report=new File(shared,"merge-report.txt").toPath();
        Files.write(report,res.report); // REPORT FIRST — it is the boot gate
        res.report.forEach(System.out::println);
        if(!res.unresolved.isEmpty()){System.out.println("INSTALL ABORTED: unresolved religions present (see report). Nothing installed.");return;}
        // Fix wave (audit L5): EVERY install write is status-checked, and BOTH local
        // stores are written back (hybrid with its re-id remap, vanilla as merged).
        // Any failure aborts the install BY NAME — merged.marker is never written,
        // so a partial install is never presented as success.
        RegistryStore store=new RegistryStore(shared,30,250);
        List<String> failures=new ArrayList<>();
        for(Religion r:res.religions.values()){RegistryStore.Status s=store.writeReligion(r,0,"MERGE",false);if(s!=RegistryStore.Status.OK)failures.add("writeReligion "+r.id()+" -> "+s);}
        for(PlayerRegistryRecord pr:res.players.values()){RegistryStore.Status s=store.writePlayer(pr,"MERGE");if(s!=RegistryStore.Status.OK)failures.add("writePlayer "+pr.player()+" -> "+s);}
        if(!failures.isEmpty()){failures.forEach(f->System.out.println("INSTALL WRITE FAILED: "+f));System.out.println("INSTALL ABORTED: "+failures.size()+" registry write(s) failed (named above). merged.marker NOT written; local stores NOT saved back.");return;}
        try{new FaithStore(new File(args[1])).save(res.hybridLocalRemapped);}catch(IOException e){System.out.println("INSTALL ABORTED: hybrid local store save-back FAILED ("+e.getMessage()+") — the re-id remap exists only in the registry; merged.marker NOT written.");return;}
        try{new FaithStore(new File(args[0])).save(v);}catch(IOException e){System.out.println("INSTALL ABORTED: vanilla local store save-back FAILED ("+e.getMessage()+"); merged.marker NOT written.");return;}
        System.out.println("LOCAL STORES SAVED BACK: hybrid (re-id remapped), vanilla (as merged).");
        Files.writeString(new File(shared,"merged.marker").toPath(),"merged at "+System.currentTimeMillis()+"\n");
        System.out.println("INSTALL COMPLETE: "+res.religions.size()+" religions, "+res.players.size()+" players.");}
}
