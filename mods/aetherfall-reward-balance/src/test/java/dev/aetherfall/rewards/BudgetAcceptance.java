package dev.aetherfall.rewards;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
public final class BudgetAcceptance {
    static int checks;
    static void check(boolean b,String message){checks++;if(!b)throw new AssertionError(message);}
    static BudgetJournal.Region region(UUID id,int x){return new BudgetJournal.Region(id,"test:expeditions",x,-64,0,x+31,320,31,4);}
    public static void main(String[] args)throws Exception {
        Path temp=Files.createTempDirectory("aetherfall-reward-acceptance-");Path path=temp.resolve("budget.journal");UUID id=UUID.randomUUID(),tx=UUID.randomUUID();
        try(var ledger=new BudgetJournal(path)) {
            ledger.register(region(id,0));ledger.register(region(id,0));check(ledger.regions().size()==1,"Idempotent registration");
            try{ledger.register(region(id,64));throw new AssertionError("Identity rebound");}catch(IllegalArgumentException expected){checks++;}
            try{ledger.register(region(UUID.randomUUID(),16));throw new AssertionError("Overlap admitted");}catch(IllegalArgumentException expected){checks++;}
            check(ledger.resolve("test:expeditions",32,0,0).isEmpty(),"Exclusive block boundary");
            check(ledger.resolve("test:expeditions",31.999,0,0).isPresent(),"Inside region");
            check(ledger.resolve("minecraft:overworld",1,0,0).isEmpty(),"Dimension isolation");
            check(ledger.claim(id,tx,3,5)==3,"Count units, not stacks");
            check(ledger.claim(id,tx,3,5)==0,"Duplicate transaction never redelivers");
            check(ledger.claim(id,UUID.randomUUID(),99,5)==2,"Hard shared limit");
            check(ledger.claim(id,UUID.randomUUID(),1,5)==0,"No guarantee or overflow");
            ledger.bindLocation("test:expeditions",123456L,id);check(ledger.location("test:expeditions",123456L).orElseThrow().equals(id)&&ledger.used(id)==5,"Unopened carrier provenance does not spend units");
            try{ledger.claim(id,UUID.randomUUID(),1,11);throw new AssertionError("Cap above ten");}catch(IllegalArgumentException expected){checks++;}
            try(var ignored=new BudgetJournal(path)){throw new AssertionError("Double writer");}catch(java.nio.channels.OverlappingFileLockException expected){checks++;}
        }
        try(var ledger=new BudgetJournal(path)) {
            check(ledger.used(id)==5,"Restart preserves spent units");ledger.register(region(id,0));
            check(ledger.location("test:expeditions",123456L).orElseThrow().equals(id),"Carrier location persists through restart");ledger.bindLocation("test:expeditions",123456L,null);check(ledger.location("test:expeditions",123456L).isEmpty()&&ledger.used(id)==5,"Clearing a replaced carrier does not reset spending");
            check(ledger.claim(id,UUID.randomUUID(),1,5)==0,"Reentry never resets budget");
            UUID concurrent=UUID.randomUUID();ledger.register(region(concurrent,128));AtomicInteger total=new AtomicInteger();
            try(var executor=Executors.newFixedThreadPool(16)) {
                List<Future<?>> futures=new ArrayList<>();
                for(int i=0;i<100;i++)futures.add(executor.submit(()->{try{total.addAndGet(ledger.claim(concurrent,UUID.randomUUID(),1,5));}catch(Exception ex){throw new RuntimeException(ex);}}));
                for(var f:futures)f.get();
            }
            check(total.get()==5&&ledger.used(concurrent)==5,"100 simultaneous requests share five units");
            UUID mixed=UUID.randomUUID();ledger.register(region(mixed,192));
            check(ledger.claim(mixed,UUID.randomUUID(),10,2,10,5,2)==2,"At most two exceptional units");
            check(ledger.claim(mixed,UUID.randomUUID(),10,1,10,5,2)==3,"At most five strong units including exceptional");
            check(ledger.claim(mixed,UUID.randomUUID(),10,0,10,5,2)==5,"Remaining capacity admits lesser magic");
            check(ledger.used(mixed)==10&&ledger.strongUsed(mixed)==5&&ledger.exceptionalUsed(mixed)==2,"Mixed quality counts persist independently");
            for(int i=0;i<100;i++){
                UUID dungeon=UUID.randomUUID();ledger.register(region(dungeon,256+i*64));int cap=i%6;
                int a=ledger.claim(dungeon,UUID.randomUUID(),20,cap),b=ledger.claim(dungeon,UUID.randomUUID(),20,cap);
                check(a+b==cap,"Configured cap including zero");
            }
        }
        Path damaged=temp.resolve("damaged.journal");Files.copy(path,damaged);Files.writeString(damaged,"partial",StandardOpenOption.APPEND);
        try(var ignored=new BudgetJournal(damaged)){throw new AssertionError("Partial journal silently reset");}catch(java.io.IOException expected){checks++;}
        System.out.println("PASS "+checks+" checks; durable restart, units, identity, dimension, caps, concurrency, corruption and writer lock.");
    }
}
