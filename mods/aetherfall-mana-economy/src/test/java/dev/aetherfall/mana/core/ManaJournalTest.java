package dev.aetherfall.mana.core;
import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
final class ManaJournalTest {
    @TempDir Path dir;
    @Test void restartReconnectCannotCreditSameHoursTwice()throws Exception{
        var id=UUID.randomUUID();var a=new ManaAccount(0,400,1800000000000L);var disk=new ManaJournal(dir);disk.save(id,a);
        var restart=new ManaJournal(dir);a=restart.load(id);a.advance(1800014400000L,400,1,28800);assertEquals(200,a.balance);restart.save(id,a);
        a=new ManaJournal(dir).load(id);a.advance(1800014400000L,400,1,28800);assertEquals(200,a.balance);a.advance(1800028800000L,400,1,28800);assertEquals(400,a.balance);
    }
    @Test void persistedDebitOverridesStalePlayerData()throws Exception{
        var id=UUID.randomUUID();var a=new ManaAccount(100,400,1800000000000L);a.observe(100,20);new ManaJournal(dir).save(id,a);assertEquals(20,new ManaJournal(dir).load(id).balance);
    }
    @Test void interruptedTempNeverOverridesCommittedBalance()throws Exception{
        var id=UUID.randomUUID();new ManaJournal(dir).save(id,new ManaAccount(10,100,1800000000000L));Files.writeString(dir.resolve(id+".json.tmp"),"{incomplete");assertEquals(10,new ManaJournal(dir).load(id).balance);
    }
    @Test void corruptOrMissingFieldsCannotMintMana()throws Exception{
        var id=UUID.randomUUID();Files.writeString(dir.resolve(id+".json"),"broken");assertThrows(java.io.IOException.class,()->new ManaJournal(dir).load(id));
    }
    @Test void lockedAccountCannotRecoverAfterRestart()throws Exception{
        var id=UUID.randomUUID();var journal=new ManaJournal(dir);journal.save(id,new ManaAccount(50,100,1800000000000L));journal.block(id,"simulated failed commit");assertThrows(java.io.IOException.class,()->new ManaJournal(dir).load(id));
    }
    @Test void incompleteValidJsonCannotCreditFromEpochOrForgetSleep()throws Exception{
        var id=UUID.randomUUID();
        for(String contents:new String[]{"{}","{\"balance\":0,\"maximum\":400}","{\"schema\":1,\"balance\":0,\"maximum\":400,\"referenceMillis\":1800000000000}"}){
            Files.writeString(dir.resolve(id+".json"),contents);assertThrows(java.io.IOException.class,()->new ManaJournal(dir).load(id));
        }
    }
}
