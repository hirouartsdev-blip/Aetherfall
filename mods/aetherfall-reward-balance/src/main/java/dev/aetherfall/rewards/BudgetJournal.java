package dev.aetherfall.rewards;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.*;

/** Durable, conservative accounting: a forced write precedes every delivery. No reset or refund operation. */
public final class BudgetJournal implements AutoCloseable {
    public static final int HARD_CAP = 10, HARD_STRONG_CAP = 5, HARD_EXCEPTIONAL_CAP = 2;
    private static final Gson JSON = new Gson();
    public record Region(UUID id, String dimension, int minX, int minY, int minZ,
                         int maxX, int maxY, int maxZ, int difficulty) {
        public Region {
            Objects.requireNonNull(id); Objects.requireNonNull(dimension);
            if (!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || minX>maxX || minY>maxY || minZ>maxZ
                    || difficulty<1 || difficulty>5) throw new IllegalArgumentException("Invalid expedition region");
        }
        public boolean contains(String dim, double x, double y, double z) {
            return dimension.equals(dim) && x>=minX && x<(double)maxX+1 && y>=minY && y<(double)maxY+1 && z>=minZ && z<(double)maxZ+1;
        }
        public boolean overlaps(Region b) {
            return dimension.equals(b.dimension) && minX<=b.maxX && maxX>=b.minX && minY<=b.maxY && maxY>=b.minY && minZ<=b.maxZ && maxZ>=b.minZ;
        }
    }
    private final FileChannel file;
    private final FileLock lock;
    private final Map<UUID,Region> regions = new LinkedHashMap<>();
    private final Map<UUID,Integer> used = new HashMap<>();
    private final Map<UUID,Integer> strongUsed = new HashMap<>(), exceptionalUsed = new HashMap<>();
    private final Map<UUID,Integer> transactions = new HashMap<>();
    private final Map<String,UUID> locations=new HashMap<>();
    private boolean failed;

    public BudgetJournal(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        file=FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        FileLock acquired;
        try { acquired=file.tryLock(); }
        catch (RuntimeException ex) { file.close(); throw ex; }
        if(acquired==null) { file.close(); throw new IOException("Reward journal already in use"); }
        lock=acquired;
        try {
            if(file.size()>Integer.MAX_VALUE)throw new IOException("Reward journal exceeds supported size; archive with a verified migration");
            ByteBuffer input=ByteBuffer.allocate((int)file.size());
            while(input.hasRemaining())if(file.read(input)<0)throw new IOException("Unexpected end of journal");
            byte[] bytes=input.array();
            if(bytes.length>0 && bytes[bytes.length-1]!='\n') throw new IOException("Incomplete reward journal: restore a verified backup; never reset it");
            for(String line:new String(bytes,StandardCharsets.UTF_8).split("\n")) {
                if(line.isBlank()) continue;
                JsonObject envelope=JsonParser.parseString(line).getAsJsonObject();
                String payload=envelope.get("payload").getAsString();
                if(!sha(payload).equals(envelope.get("sha256").getAsString())) throw new IOException("Reward journal checksum mismatch");
                apply(JsonParser.parseString(payload).getAsJsonObject());
            }
            file.position(file.size());
        } catch(Exception ex) { lock.release();file.close();throw new IOException("Cannot recover reward journal",ex); }
    }
    private static String sha(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch(Exception ex) { throw new IllegalStateException(ex); }
    }
    private void append(JsonObject record) throws IOException {
        if(failed) throw new IOException("Journal is failed closed");
        String payload=JSON.toJson(record);JsonObject envelope=new JsonObject();
        envelope.addProperty("payload",payload);envelope.addProperty("sha256",sha(payload));
        ByteBuffer buffer=StandardCharsets.UTF_8.encode(JSON.toJson(envelope)+"\n");
        try { while(buffer.hasRemaining()) file.write(buffer);file.force(true); }
        catch(IOException ex) { failed=true;throw ex; }
        apply(record);
    }
    private void apply(JsonObject r) throws IOException {
        int version=r.get("version").getAsInt();if(version!=1&&version!=2) throw new IOException("Unsupported journal version");
        if(r.get("type").getAsString().equals("register")) {
            Region region=JSON.fromJson(r.get("region"),Region.class);
            if(regions.containsKey(region.id())) throw new IOException("Duplicate registration");
            for(Region other:regions.values()) if(other.overlaps(region)) throw new IOException("Overlapping regions");
            regions.put(region.id(),region);
        } else if(r.get("type").getAsString().equals("grant")) {
            UUID id=UUID.fromString(r.get("expedition").getAsString());
            UUID tx=UUID.fromString(r.get("transaction").getAsString());int amount=r.get("units").getAsInt();
            int quality=r.has("quality")?r.get("quality").getAsInt():1;
            if(!regions.containsKey(id)||transactions.containsKey(tx)||amount<1||quality<0||quality>2||amount>HARD_CAP-used(id)
                ||(quality>=1&&amount>HARD_STRONG_CAP-strongUsed(id))||(quality==2&&amount>HARD_EXCEPTIONAL_CAP-exceptionalUsed(id))) throw new IOException("Invalid grant");
            used.merge(id,amount,Integer::sum);if(quality>=1)strongUsed.merge(id,amount,Integer::sum);if(quality==2)exceptionalUsed.merge(id,amount,Integer::sum);transactions.put(tx,amount);
        } else if(r.get("type").getAsString().equals("location")) {
            String key=r.get("key").getAsString(),value=r.get("expedition").getAsString();
            if(value.isEmpty())locations.remove(key);else {UUID id=UUID.fromString(value);if(!regions.containsKey(id))throw new IOException("Unknown carrier origin");locations.put(key,id);}
        } else throw new IOException("Unknown journal event");
    }
    public synchronized void register(Region region) throws IOException {
        Region old=regions.get(region.id());
        if(old!=null) { if(!old.equals(region)) throw new IllegalArgumentException("Persistent expedition identity cannot be rebound");return; }
        for(Region other:regions.values()) if(other.overlaps(region)) throw new IllegalArgumentException("Expedition regions overlap");
        JsonObject r=new JsonObject();r.addProperty("version",2);r.addProperty("type","register");r.add("region",JSON.toJsonTree(region));append(r);
    }
    public synchronized Optional<Region> resolve(String dimension,double x,double y,double z) {
        return regions.values().stream().filter(r->r.contains(dimension,x,y,z)).findFirst();
    }
    public synchronized int used(UUID id) { return used.getOrDefault(id,0); }
    public synchronized int strongUsed(UUID id) { return strongUsed.getOrDefault(id,0); }
    public synchronized int exceptionalUsed(UUID id) { return exceptionalUsed.getOrDefault(id,0); }
    public synchronized List<Region> regions() { return List.copyOf(regions.values()); }
    public synchronized Optional<Region> region(UUID id){return Optional.ofNullable(regions.get(id));}
    public synchronized Optional<UUID> location(String dimension,long position){return Optional.ofNullable(locations.get(dimension+"#"+position));}
    public synchronized void bindLocation(String dimension,long position,UUID id)throws IOException{
        String key=dimension+"#"+position;if(Objects.equals(locations.get(key),id))return;
        if(id!=null&&!regions.containsKey(id))throw new IllegalArgumentException("Unknown carrier expedition");
        JsonObject r=new JsonObject();r.addProperty("version",2);r.addProperty("type","location");r.addProperty("key",key);r.addProperty("expedition",id==null?"":id.toString());append(r);
    }
    public synchronized boolean failed(){return failed;}
    /** Repeating a transaction is idempotent. The caller must not deliver twice for the same transaction. */
    public synchronized int claim(UUID expedition,UUID transaction,int requested,int configuredCap) throws IOException {
        return claim(expedition,transaction,requested,0,configuredCap,HARD_STRONG_CAP,HARD_EXCEPTIONAL_CAP);
    }
    /** quality: 0 lesser ready magic, 1 strong, 2 exceptional. Materials never enter this accounting. */
    public synchronized int claim(UUID expedition,UUID transaction,int requested,int quality,int configuredCap,int strongCap,int exceptionalCap) throws IOException {
        return claim(expedition,transaction,requested,quality,configuredCap,strongCap,exceptionalCap,10);
    }
    public synchronized int claim(UUID expedition,UUID transaction,int requested,int quality,int configuredCap,int strongCap,int exceptionalCap,int lesserCap) throws IOException {
        if(requested<0||quality<0||quality>2||configuredCap<0||configuredCap>HARD_CAP||strongCap<0||strongCap>HARD_STRONG_CAP||exceptionalCap<0||exceptionalCap>HARD_EXCEPTIONAL_CAP) throw new IllegalArgumentException("Invalid reward request");
        if(lesserCap<0||lesserCap>10)throw new IllegalArgumentException("Invalid lesser cap");
        if(!regions.containsKey(expedition)) throw new IllegalArgumentException("Unregistered expedition");
        if(transactions.containsKey(transaction)) return 0;
        int granted=Math.min(requested,Math.max(0,configuredCap-used(expedition)));
        if(quality==0)granted=Math.min(granted,Math.max(0,lesserCap-(used(expedition)-strongUsed(expedition))));
        if(quality>=1)granted=Math.min(granted,Math.max(0,strongCap-strongUsed(expedition)));
        if(quality==2)granted=Math.min(granted,Math.max(0,exceptionalCap-exceptionalUsed(expedition)));
        if(granted==0) return 0;
        JsonObject r=new JsonObject();r.addProperty("version",2);r.addProperty("type","grant");r.addProperty("expedition",expedition.toString());
        r.addProperty("transaction",transaction.toString());r.addProperty("units",granted);r.addProperty("quality",quality);append(r);return granted;
    }
    @Override public synchronized void close() throws IOException { lock.release();file.close(); }
}
