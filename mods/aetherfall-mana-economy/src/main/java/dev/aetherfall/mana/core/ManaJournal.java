package dev.aetherfall.mana.core;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.UUID;

/** Per-world, per-UUID authority; a failed/invalid journal stops recovery instead of minting mana. */
public final class ManaJournal {
    private static final Gson JSON=new GsonBuilder().setPrettyPrinting().create();
    private final Path directory;
    public ManaJournal(Path directory){this.directory=directory;}
    public ManaAccount load(UUID id)throws IOException{
        if(Files.exists(directory.resolve(id+".locked")))throw new IOException("Mana account is locked after a failed save; restore a consistent backup before removing the lock");
        Path file=directory.resolve(id+".json");if(!Files.exists(file))return null;
        try{
            var parsed=JsonParser.parseString(Files.readString(file));
            if(!parsed.isJsonObject())throw new IllegalStateException("Mana journal must be an object");
            var object=parsed.getAsJsonObject();
            for(String key:new String[]{"schema","balance","maximum","referenceMillis","lastSleepDay","revision"}){
                if(!object.has(key)||!object.get(key).isJsonPrimitive()||!object.getAsJsonPrimitive(key).isNumber())throw new IllegalStateException("Missing or invalid "+key);
            }
            if(!object.has("deathPending")||!object.get("deathPending").isJsonPrimitive()||!object.getAsJsonPrimitive("deathPending").isBoolean())throw new IllegalStateException("Missing death state");
            if(object.has("pendingRecovery")&&(!object.get("pendingRecovery").isJsonPrimitive()||!object.getAsJsonPrimitive("pendingRecovery").isNumber()))throw new IllegalStateException("Invalid pending recovery");
            ManaAccount row=JSON.fromJson(object,ManaAccount.class);
            if(row==null||row.schema!=1||!Double.isFinite(row.balance)||!Double.isFinite(row.maximum)||row.maximum<0||row.balance<0||row.balance>row.maximum||row.referenceMillis<0||!Double.isFinite(row.pendingRecovery)||row.pendingRecovery<0)throw new IllegalStateException("Invalid mana journal");
            return row;
        }catch(RuntimeException e){throw new IOException("Invalid mana journal for "+id+"; restore its backup before reconnecting",e);}
    }
    public void save(UUID id,ManaAccount row)throws IOException{
        Files.createDirectories(directory);row.revision++;
        Path file=directory.resolve(id+".json"),temp=directory.resolve(id+".json.tmp");
        byte[] bytes=JSON.toJson(row).getBytes(StandardCharsets.UTF_8);
        try(var channel=FileChannel.open(temp,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE)){
            var data=ByteBuffer.wrap(bytes);while(data.hasRemaining())channel.write(data);channel.force(true);
        }
        // Atomic rename is required: silently falling back to partial replacement would allow rollback.
        Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }
    public void block(UUID id,String reason)throws IOException{
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(id+".locked"),reason,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE,StandardOpenOption.SYNC);
    }
}
