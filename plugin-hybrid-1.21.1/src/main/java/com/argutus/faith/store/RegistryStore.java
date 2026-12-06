package com.argutus.faith.store;
import com.argutus.faith.logic.RegistryMath;
import com.argutus.faith.model.*;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.*; import java.nio.file.*; import java.util.*; import java.util.function.Function;
/** §F15 Shard-and-Refresh store: one file per record in the shared dir.
 * Load-fresh-on-read, atomic temp+rename, revision-checked mutation under a
 * per-record lock dir (30s stale-steal, logged). Corrupt files are quarantined
 * by rename and read ABSENT — never overwritten, never half-parsed. */
public final class RegistryStore {
    public enum Status{OK,MISSING,CORRUPT,REFUSED_OWNER,STALE,LOCKED}
    public record Loaded<T>(Status status,T value,long revision){}
    private final File root; private final long staleSeconds, waitMillis;
    private final List<String> stealLog=new ArrayList<>();
    public RegistryStore(File root,long staleSeconds,long waitMillis){this.root=root;this.staleSeconds=staleSeconds<=0?30:staleSeconds;this.waitMillis=waitMillis<=0?250:waitMillis;}
    public File root(){return root;} public List<String> stealLog(){return stealLog;}
    static String safe(String id){return id.replaceAll("[^A-Za-z0-9._-]","_");}
    File religionFile(String id){return new File(new File(root,"religions"),safe(id)+".yml");}
    File playerFile(UUID u){return new File(new File(root,"players"),u+".yml");}
    File settlementFile(UUID u){return new File(new File(root,"settlements"),u+".yml");}
    // ---- locks ----
    public boolean tryLock(String kind,String id,String server){
        File lock=new File(new File(root,"locks"),safe(kind+"-"+id)+".lock");
        long deadline=System.currentTimeMillis()+waitMillis;
        while(true){
            try{Files.createDirectories(lock.toPath().getParent());Files.createDirectory(lock.toPath());
                Files.writeString(new File(lock,"meta").toPath(),server+"|"+System.currentTimeMillis());return true;}
            catch(FileAlreadyExistsException e){
                // Fix wave (audit S2): a lock whose meta is not yet written (creator between
                // createDirectory and writeString) is YOUNG, never stale — age 0, wait it out.
                // The steal line names the VICTIM recorded in the meta, not the stealer.
                long age=0; String victim="";
                try{String meta=Files.readString(new File(lock,"meta").toPath());int bar=meta.lastIndexOf('|');age=System.currentTimeMillis()-Long.parseLong(meta.substring(bar+1));victim=bar>0?meta.substring(0,bar):"";}catch(Exception ignored){}
                if(RegistryMath.lockStale(age,staleSeconds)){deleteTree(lock);String line="REGISTRY_LOCK_STOLEN record="+id+" from="+(victim.isEmpty()?"?":victim)+" by="+server;stealLog.add(line);appendEvent(line);continue;}
                if(System.currentTimeMillis()>=deadline)return false;
                try{Thread.sleep(25);}catch(InterruptedException ie){Thread.currentThread().interrupt();return false;}
            }catch(IOException e){return false;}
        }}
    public void unlock(String kind,String id){deleteTree(new File(new File(root,"locks"),safe(kind+"-"+id)+".lock"));}
    static void deleteTree(File f){if(f.isDirectory()){File[] k=f.listFiles();if(k!=null)for(File c:k)deleteTree(c);}try{Files.deleteIfExists(f.toPath());}catch(IOException ignored){}}
    void appendEvent(String line){try{Files.createDirectories(root.toPath());Files.writeString(new File(root,"registry-events.log").toPath(),line+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(IOException ignored){}}
    static void atomicWrite(File file,Map<String,Object> map,String key)throws IOException{
        Files.createDirectories(file.toPath().getParent());
        YamlConfiguration y=new YamlConfiguration();y.set(key,List.of(map));
        File tmp=new File(file.getParentFile(),file.getName()+".tmp");y.save(tmp);
        try{Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
        catch(AtomicMoveNotSupportedException e){Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING);}}
    @SuppressWarnings("unchecked") static Map<String,Object> readMap(File file,String key){
        List<Map<?,?>> l=YamlConfiguration.loadConfiguration(file).getMapList(key);
        if(l.isEmpty())throw new IllegalStateException("empty record");
        return (Map<String,Object>)l.get(0);}
    void quarantine(File f){try{Files.move(f.toPath(),new File(f.getParentFile(),f.getName()+".corrupt-"+System.currentTimeMillis()).toPath());}catch(IOException ignored){}}
    // ---- religions ----
    public Loaded<Religion> loadReligion(String id){
        File f=religionFile(id); if(!f.exists())return new Loaded<>(Status.MISSING,null,0);
        try{Religion r=Religion.fromRegistryMap(readMap(f,"religion"));return new Loaded<>(Status.OK,r,r.registryRevision());}
        catch(RuntimeException e){appendEvent("REGISTRY_RECORD_CORRUPT record="+id);quarantine(f);return new Loaded<>(Status.CORRUPT,null,0);}}
    public List<Religion> loadAllReligions(){List<Religion> out=new ArrayList<>();File d=new File(root,"religions");File[] fs=d.listFiles((a,b)->b.endsWith(".yml"));if(fs!=null)for(File f:fs){Loaded<Religion> l=loadReligion(f.getName().replaceFirst("\\.yml$",""));if(l.status()==Status.OK)out.add(l.value());}return out;}
    /** Revision-checked write. structural=true enforces owner law. Returns status; on success revision bumps by 1. */
    public Status writeReligion(Religion r,long expectedRevision,String server,boolean structural){
        if(!tryLock("religion",r.id(),server))return Status.LOCKED;
        try{Loaded<Religion> cur=loadReligion(r.id());
            if(cur.status()==Status.CORRUPT)return Status.CORRUPT;
            if(cur.status()==Status.OK){
                if(cur.revision()!=expectedRevision)return Status.STALE;
                if(structural&&!RegistryMath.mayStructural(cur.value().ownerServer(),server))return Status.REFUSED_OWNER;
                r.setRegistryRevision(cur.revision()+1);
            } else r.setRegistryRevision(1);
            r.setRegistryWriter(server); if(r.ownerServer()==null||r.ownerServer().isEmpty())r.setOwnerServer(server);
            atomicWrite(religionFile(r.id()),r.toRegistryMap(),"religion");return Status.OK;
        }catch(IOException e){return Status.CORRUPT;}finally{unlock("religion",r.id());}}
    /** read-fresh -> modify -> write; on STALE reload + retry ONCE, then fail honestly. */
    public Status mutateReligion(String id,String server,boolean structural,Function<Religion,Boolean> fn){
        for(int attempt=0;;attempt++){Loaded<Religion> cur=loadReligion(id);
            if(cur.status()!=Status.OK)return cur.status();
            Religion copy=Religion.fromRegistryMap(cur.value().toRegistryMap());
            if(!Boolean.TRUE.equals(fn.apply(copy)))return Status.OK;
            Status s=writeReligion(copy,cur.revision(),server,structural);
            if(s!=Status.STALE||!RegistryMath.mayRetry(attempt))return s;}}
    // ---- players ----
    public Loaded<PlayerRegistryRecord> loadPlayer(UUID u){
        File f=playerFile(u); if(!f.exists())return new Loaded<>(Status.MISSING,null,0);
        try{PlayerRegistryRecord r=PlayerRegistryRecord.fromMap(readMap(f,"player"));return new Loaded<>(Status.OK,r,r.revision());}
        catch(RuntimeException e){appendEvent("REGISTRY_RECORD_CORRUPT record="+u);quarantine(f);return new Loaded<>(Status.CORRUPT,null,0);}}
    public Status writePlayer(PlayerRegistryRecord r,String server){
        if(!tryLock("player",String.valueOf(r.player()),server))return Status.LOCKED;
        try{Loaded<PlayerRegistryRecord> cur=loadPlayer(r.player());
            if(cur.status()==Status.CORRUPT)return Status.CORRUPT;
            if(cur.status()==Status.OK&&cur.revision()!=r.revision())return Status.STALE;
            r.setRevision(cur.status()==Status.OK?cur.revision()+1:1);r.setWriter(server);
            atomicWrite(playerFile(r.player()),r.toMap(),"player");return Status.OK;
        }catch(IOException e){return Status.CORRUPT;}finally{unlock("player",String.valueOf(r.player()));}}
    public List<PlayerRegistryRecord> loadAllPlayers(){List<PlayerRegistryRecord> out=new ArrayList<>();File d=new File(root,"players");File[] fs=d.listFiles((a,b)->b.endsWith(".yml"));if(fs!=null)for(File f:fs){try{Loaded<PlayerRegistryRecord> l=loadPlayer(UUID.fromString(f.getName().replaceFirst("\\.yml$","")));if(l.status()==Status.OK)out.add(l.value());}catch(IllegalArgumentException ignored){}}return out;}
    /** read-fresh -> modify -> revision-checked write for a player record; STALE retries ONCE (spine rule 3). */
    public Status mutatePlayer(UUID u,String server,Function<PlayerRegistryRecord,Boolean> fn){
        for(int attempt=0;;attempt++){Loaded<PlayerRegistryRecord> cur=loadPlayer(u);
            if(cur.status()==Status.CORRUPT)return Status.CORRUPT;
            PlayerRegistryRecord copy=cur.status()==Status.OK?PlayerRegistryRecord.fromMap(cur.value().toMap()):new PlayerRegistryRecord(u);
            if(cur.status()!=Status.OK)copy.setRevision(0);
            if(!Boolean.TRUE.equals(fn.apply(copy)))return Status.OK;
            Status s=writePlayer(copy,server);
            if(s!=Status.STALE||!RegistryMath.mayRetry(attempt))return s;}}
    // ---- settlements (1.2.16: §F15 shards — one file per faction, same protocol as religions/players) ----
    public Loaded<FactionSettlement> loadSettlement(UUID u){
        File f=settlementFile(u); if(!f.exists())return new Loaded<>(Status.MISSING,null,0);
        try{FactionSettlement s=FactionSettlement.fromRegistryMap(readMap(f,"settlement"));return new Loaded<>(Status.OK,s,s.registryRevision());}
        catch(RuntimeException e){appendEvent("REGISTRY_RECORD_CORRUPT record="+u);quarantine(f);return new Loaded<>(Status.CORRUPT,null,0);}}
    /** Revision-checked write, the religion shape minus owner law (a settlement has no owner server — either world may resolve it, the merge rule in SettlementMerge arbitrates). On success revision bumps by 1. */
    public Status writeSettlement(FactionSettlement s,long expectedRevision,String server){
        if(!tryLock("settlement",String.valueOf(s.factionId()),server))return Status.LOCKED;
        try{Loaded<FactionSettlement> cur=loadSettlement(s.factionId());
            if(cur.status()==Status.CORRUPT)return Status.CORRUPT;
            if(cur.status()==Status.OK){
                if(cur.revision()!=expectedRevision)return Status.STALE;
                s.setRegistryRevision(cur.revision()+1);
            } else s.setRegistryRevision(1);
            s.setRegistryWriter(server);
            atomicWrite(settlementFile(s.factionId()),s.toRegistryMap(),"settlement");return Status.OK;
        }catch(IOException e){return Status.CORRUPT;}finally{unlock("settlement",String.valueOf(s.factionId()));}}
    public List<FactionSettlement> loadAllSettlements(){List<FactionSettlement> out=new ArrayList<>();File d=new File(root,"settlements");File[] fs=d.listFiles((a,b)->b.endsWith(".yml"));if(fs!=null)for(File f:fs){try{Loaded<FactionSettlement> l=loadSettlement(UUID.fromString(f.getName().replaceFirst("\\.yml$","")));if(l.status()==Status.OK)out.add(l.value());}catch(IllegalArgumentException ignored){}}return out;}
    /** read-fresh -> modify -> revision-checked write; a MISSING shard is created by the mutation (settlements are born on first sight, §F12). STALE retries ONCE (spine rule 3). */
    public Status mutateSettlement(UUID u,String server,Function<FactionSettlement,Boolean> fn){
        for(int attempt=0;;attempt++){Loaded<FactionSettlement> cur=loadSettlement(u);
            if(cur.status()==Status.CORRUPT)return Status.CORRUPT;
            FactionSettlement copy=cur.status()==Status.OK?FactionSettlement.fromRegistryMap(cur.value().toRegistryMap()):new FactionSettlement(u);
            if(cur.status()!=Status.OK)copy.setRegistryRevision(0);
            if(!Boolean.TRUE.equals(fn.apply(copy)))return Status.OK;
            Status s=writeSettlement(copy,cur.status()==Status.OK?cur.revision():0,server);
            if(s!=Status.STALE||!RegistryMath.mayRetry(attempt))return s;}}
    // ---- summaries / heartbeats / leases ----
    static void moveAtomic(File tmp,File target)throws IOException{
        try{Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
        catch(AtomicMoveNotSupportedException e){Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);}}
    /** Summary line: id|temples|cathedrals|holySiteFlag|priests (fix wave: priests added for the §F6 fade judge; 3-int legacy lines read priests=0). */
    public void writeSummary(String server,Map<String,int[]> byReligion){
        List<String> lines=new ArrayList<>();byReligion.forEach((k,v)->lines.add(k+"|"+v[0]+"|"+v[1]+"|"+v[2]+"|"+(v.length>3?v[3]:0)));
        try{File f=new File(new File(root,"summaries"),safe(server)+".yml");Files.createDirectories(f.toPath().getParent());
            YamlConfiguration y=new YamlConfiguration();y.set("lines",lines);y.set("written-at",System.currentTimeMillis());
            File tmp=new File(f.getParentFile(),f.getName()+".tmp");y.save(tmp);moveAtomic(tmp,f);}catch(IOException ignored){}}
    public Map<String,int[]> readSummary(String server){
        Map<String,int[]> out=new LinkedHashMap<>();File f=new File(new File(root,"summaries"),safe(server)+".yml");if(!f.exists())return out;
        for(String line:YamlConfiguration.loadConfiguration(f).getStringList("lines")){String[] p=line.split("\\|");if(p.length==4||p.length==5)try{out.put(p[0],new int[]{Integer.parseInt(p[1]),Integer.parseInt(p[2]),Integer.parseInt(p[3]),p.length==5?Integer.parseInt(p[4]):0});}catch(NumberFormatException ignored){}}return out;}
    public void heartbeat(String server){try{File f=new File(new File(root,"heartbeats"),safe(server)+".yml");Files.createDirectories(f.toPath().getParent());YamlConfiguration y=new YamlConfiguration();y.set("at",System.currentTimeMillis());File tmp=new File(f.getParentFile(),f.getName()+".tmp");y.save(tmp);moveAtomic(tmp,f);}catch(IOException ignored){}}
    public long heartbeatAgeMillis(String server,long now){File f=new File(new File(root,"heartbeats"),safe(server)+".yml");if(!f.exists())return Long.MAX_VALUE;long at=YamlConfiguration.loadConfiguration(f).getLong("at",0);return at<=0?Long.MAX_VALUE:now-at;}
    /** Create-if-absent lease for one daily cycle, taken UNDER the religion's per-record lock (§6). True = this caller holds beat duty. */
    public boolean claimLease(String religionId,String server,String cycle){
        if(!tryLock("lease",religionId,server))return false;
        try{
        File f=new File(new File(root,"leases"),safe(religionId)+".yml");
        try{Files.createDirectories(f.toPath().getParent());if(f.exists()){YamlConfiguration y=YamlConfiguration.loadConfiguration(f);if(cycle.equals(y.getString("cycle","")))return server.equals(y.getString("server",""));Files.deleteIfExists(f.toPath());}
            YamlConfiguration y=new YamlConfiguration();y.set("server",server);y.set("cycle",cycle);y.set("at",System.currentTimeMillis());File tmp=new File(f.getParentFile(),f.getName()+".tmp");y.save(tmp);Files.move(tmp.toPath(),f.toPath(),StandardCopyOption.ATOMIC_MOVE);return true;}
        catch(IOException e){return false;}
        }finally{unlock("lease",religionId);}}
    public boolean leaseHeld(String religionId,String cycle){File f=new File(new File(root,"leases"),safe(religionId)+".yml");return f.exists()&&cycle.equals(YamlConfiguration.loadConfiguration(f).getString("cycle",""));}
}
