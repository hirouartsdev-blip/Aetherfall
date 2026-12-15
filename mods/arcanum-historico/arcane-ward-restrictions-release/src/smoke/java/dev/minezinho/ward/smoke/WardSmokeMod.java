package dev.minezinho.ward.smoke;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.minezinho.ward.*;
import dev.minezinho.ward.defense.WardDefense;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.util.*;

/** Exists only on the developer smoke source set, excluded from the shipped jar. */
@Mod("arcane_ward_smoke")
public final class WardSmokeMod {
    private static final Logger LOG=LogUtils.getLogger();
    private boolean ran;
    private int assertions;

    public WardSmokeMod() { NeoForge.EVENT_BUS.addListener(this::tick); }

    private void tick(ServerTickEvent.Post event) {
        if (ran || !Boolean.getBoolean("arcane_ward.selftest") || event.getServer().getTickCount()<20) return;
        ran=true;
        try {
            if (!Boolean.getBoolean("arcane_ward.crystalsOnly")) {
                defense(event.getServer().overworld());
                assertions+=ManaSmokeChecks.run(event.getServer().overworld());
            }
            assertions+=CrystalSmokeChecks.run(event.getServer().overworld());
            assertions+=ClusterSmokeChecks.run(event.getServer().overworld());
            LOG.info("[ARCANE_WARD_SMOKE] PASS {} assertions",assertions);
        } catch (Throwable error) {
            LOG.error("[ARCANE_WARD_SMOKE] FAIL after {} assertions",assertions,error);
        } finally { event.getServer().halt(false); }
    }

    private void defense(ServerLevel level) throws Exception {
        BlockPos base=new BlockPos(0,180,0), marker=base.offset(5,1,0), contactWall=base.offset(25,0,0);
        Vec3 center=WardBlocks.crystalPosition(base), outside=center.add(60,-.9,0);
        UUID ownerId=UUID.fromString("d5f911de-bb4d-4bc7-8dd7-724a139dc801");
        UUID strangerId=UUID.fromString("d5f911de-bb4d-4bc7-8dd7-724a139dc802");
        UUID managerId=UUID.fromString("d5f911de-bb4d-4bc7-8dd7-724a139dc804");
        var data=WardService.get(level);
        check(data.at(base)==null,"isolated test coordinate has no existing ward");
        for (int x=-2;x<=4;x++) level.getChunk(x,0);
        Map<BlockPos,BlockState> original=new LinkedHashMap<>();
        for (BlockPos pos:List.of(base,base.above(),base.above(2),marker,contactWall)) original.put(pos,level.getBlockState(pos));
        List<Entity> entities=new ArrayList<>();
        FakePlayer owner=FakePlayerFactory.get(level,new GameProfile(ownerId,"WardSmokeOwner"));
        FakePlayer stranger=FakePlayerFactory.get(level,new GameProfile(strangerId,"WardSmokeGuest"));
        try {
            WardRecord ward=new WardRecord(base,ownerId,"WardSmokeOwner");
            ward.radius(24); data.put(ward);
            check(!ward.active(),"an unfunded ward has no barrier");

            Zombie resident=zombie(level,center.add(0,-.9,0)); entities.add(resident);
            check(level.addFreshEntity(resident),"preexisting hostile is initially present");
            Villager villager=EntityType.VILLAGER.create(level); entities.add(villager);
            villager.setNoAi(true);villager.setNoGravity(true);villager.setPos(center.add(2,-.9,0));
            check(level.addFreshEntity(villager),"preexisting village inhabitant joins");
            ward.addMana(200); check(ward.active(),"mana activates the sphere");
            check(!resident.isRemoved() && !villager.isRemoved(),"activation preserves all residents");

            Zombie newMonster=zombie(level,center.add(4,-.9,0));entities.add(newMonster);
            check(!level.addFreshEntity(newMonster),"new monster cannot spawn inside");
            EntityJoinLevelEvent loaded=new EntityJoinLevelEvent(resident,level,true);
            NeoForge.EVENT_BUS.post(loaded);
            check(!loaded.isCanceled(),"loading an existing saved hostile is permitted");
            Villager newborn=EntityType.VILLAGER.create(level);entities.add(newborn);
            newborn.setNoAi(true);newborn.setNoGravity(true);newborn.setPos(center.add(-2,-.9,0));
            check(level.addFreshEntity(newborn),"passive births and village population remain possible");

            Zombie attacker=zombie(level,outside);entities.add(attacker);
            check(level.addFreshEntity(attacker),"outside attacker can exist normally");
            attacker.move(MoverType.SELF,new Vec3(-100,0,0));
            check(attacker.getX()>=center.x+24 && !WardDefense.contains(ward,attacker.position()),"transformed Entity.move stops full fast living hull before entry");
            double before=attacker.getX();
            attacker.setPos(center.x,center.y-.9,center.z);
            check(attacker.getX()>=center.x+24 && attacker.getX()<=before+1e-6,"direct setPos cannot tunnel through the shell");
            attacker.setPosRaw(center.x,center.y-.9,center.z);
            check(attacker.getX()>=center.x+24,"direct setPosRaw cannot bypass the shell");

            villager.move(MoverType.SELF,new Vec3(60,0,0));
            check(villager.getX()>center.x+50,"resident is free to leave");
            villager.move(MoverType.SELF,new Vec3(-100,0,0));
            check(villager.getX()>=center.x+24,"a creature that left cannot reenter");
            EntityTeleportEvent teleport=new EntityTeleportEvent.EnderEntity(attacker,center.x,center.y-.9,center.z);
            NeoForge.EVENT_BUS.post(teleport);
            check(teleport.isCanceled(),"NeoForge teleport entry is canceled");
            check(!attacker.teleportTo(level,center.x,center.y-.9,center.z,Set.of(),0,0),"transformed direct living teleport is rejected");

            owner.setPos(outside);owner.onAddedToLevel();entities.add(owner);
            stranger.setPos(outside.add(0,0,2));stranger.onAddedToLevel();entities.add(stranger);
            stranger.move(MoverType.SELF,new Vec3(-60,0,0));
            check(!WardDefense.contains(ward,stranger.position()),"unlisted player cannot enter");
            ward.allow(strangerId,"WardSmokeGuest");
            stranger.move(MoverType.SELF,center.add(0,-.9,0).subtract(stranger.position()));
            check(WardDefense.contains(ward,stranger.position()),"invited player can enter");
            ward.revoke(strangerId);
            stranger.move(MoverType.SELF,new Vec3(60,0,0));
            check(!WardDefense.contains(ward,stranger.position()),"revoked player can leave");
            stranger.move(MoverType.SELF,new Vec3(-100,0,0));
            check(!WardDefense.contains(ward,stranger.position()),"revoked player cannot reenter");
            owner.move(MoverType.SELF,new Vec3(-60,0,0));
            check(WardDefense.contains(ward,owner.position()),"owner permission is inherent");

            // Use the real transformed listener rather than FakePlayer's no-op
            // network override. Only its transport is replaced with packet capture.
            FakePlayer networkPlayer=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"WardNetProbe"));
            networkPlayer.setPos(center.add(24.6,-.9,0));networkPlayer.onAddedToLevel();entities.add(networkPlayer);
            networkPlayer.setLastSectionPos(SectionPos.of(networkPlayer));
            CaptureConnection wire=new CaptureConnection();
            ServerGamePacketListenerImpl listener=new ServerGamePacketListenerImpl(level.getServer(),wire,networkPlayer,
                    CommonListenerCookie.createInitial(networkPlayer.getGameProfile(),false));
            listener.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(center.x+24,networkPlayer.getY(),center.z,90,30,false));
            check(!WardDefense.contains(ward,networkPlayer.position()) && wire.positions.size()==1,"real movement packet receives a single physical barrier correction");
            var corrected=wire.positions.getLast();
            check(Math.abs(corrected.getX()-networkPlayer.getX())<1e-7 && corrected.getYRot()==90 && corrected.getXRot()==30,
                    "network correction matches accepted position and preserves rotations");
            Vec3 pending=networkPlayer.position();
            listener.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(center.x,networkPlayer.getY(),center.z,false));
            check(networkPlayer.position().equals(pending) && wire.positions.size()==1,"packets cannot move a player awaiting teleport confirmation");
            listener.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(corrected.getId()));
            listener.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(center.x,networkPlayer.getY(),center.z,false));
            check(networkPlayer.position().equals(pending) && wire.positions.size()==2,"vanilla extreme-packet speed validation remains in force");
            listener.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(wire.positions.getLast().getId()));
            networkPlayer.setPos(center.add(26,-.9,0));networkPlayer.setLastSectionPos(SectionPos.of(networkPlayer));listener.resetPosition();
            level.setBlock(contactWall,Blocks.STONE.defaultBlockState(),3);
            listener.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(center.x+24,networkPlayer.getY(),center.z,false));
            check(networkPlayer.getX()>=26.3-1e-5 && !WardDefense.contains(ward,networkPlayer.position()),
                    "barrier packet correction also respects ordinary solid block collisions");
            listener.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(wire.positions.getLast().getId()));
            level.setBlock(contactWall,original.get(contactWall),3);

            Snowball snowball=new Snowball(EntityType.SNOWBALL,level); entities.add(snowball);
            snowball.setPos(outside);snowball.setDeltaMovement(-150,0,0);
            check(level.addFreshEntity(snowball),"projectile starts outside");
            EntityTickEvent.Pre shot=new EntityTickEvent.Pre(snowball);NeoForge.EVENT_BUS.post(shot);
            check(shot.isCanceled() && snowball.isRemoved(),"projectile with both endpoints outside is absorbed before its tick");
            Entity tnt=EntityType.TNT.create(level);entities.add(tnt);tnt.setPos(outside);tnt.setDeltaMovement(-150,0,0);
            check(level.addFreshEntity(tnt),"propelled explosive begins outside");
            EntityTickEvent.Pre explosive=new EntityTickEvent.Pre(tnt);NeoForge.EVENT_BUS.post(explosive);
            check(explosive.isCanceled() && tnt.isRemoved(),"propelled TNT is absorbed before it can detonate inside");
            Entity falling=EntityType.FALLING_BLOCK.create(level);entities.add(falling);falling.setPos(outside);falling.setDeltaMovement(-150,0,0);
            check(level.addFreshEntity(falling),"thrown falling block begins outside");
            EntityTickEvent.Pre anvil=new EntityTickEvent.Pre(falling);NeoForge.EVENT_BUS.post(anvil);
            check(anvil.isCanceled() && falling.isRemoved(),"falling-block attacks are absorbed");

            AreaEffectCloud cloud=new AreaEffectCloud(level,center.x,center.y,center.z);entities.add(cloud);cloud.setOwner(attacker);
            check(!level.addFreshEntity(cloud),"remote AreaEffectCloud conjuration cannot originate inside");
            float health=resident.getHealth();
            resident.hurt(level.damageSources().mobAttack(attacker),4);
            check(resident.getHealth()==health,"outside AoE or melee source cannot damage residents");
            resident.hurt(level.damageSources().mobAttack(newborn),4);
            check(resident.getHealth()<health,"ordinary combat between inside residents remains possible");

            level.setBlock(marker,Blocks.STONE.defaultBlockState(),3);
            int fire=resident.getRemainingFireTicks(), frozen=resident.getTicksFrozen();
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(attacker));
            try {
                Villager remoteSummon=EntityType.VILLAGER.create(level);entities.add(remoteSummon);
                remoteSummon.setPos(center.add(-4,-.9,0));
                check(!level.addFreshEntity(remoteSummon),"remote living summons cannot materialize inside the perimeter");
                check(!level.setBlock(marker,Blocks.AIR.defaultBlockState(),3),"dragon/spell direct block writes from outside are denied");
                check(level.getBlockState(marker).is(Blocks.STONE),"denied mutation leaves protected blocks intact");
                check(!level.destroyBlock(marker,false,attacker),"direct outside destroyBlock is denied before drops");
                resident.setRemainingFireTicks(fire+200);resident.setTicksFrozen(frozen+150);
                check(resident.getRemainingFireTicks()==fire && resident.getTicksFrozen()==frozen,"outside dragon fire and freezing are blocked");
                check(!resident.addEffect(new MobEffectInstance(MobEffects.POISON,200),attacker),"outside status effects cannot leak through");
            } finally { NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(attacker)); }
            check(WardDefense.currentSource()==null,"tick context is cleared after effects");

            Explosion blast=new Explosion(level,null,outside.x,outside.y,outside.z,4,false,Explosion.BlockInteraction.DESTROY,
                    new ArrayList<>(List.of(marker,new BlockPos(60,180,0))));
            var victims=new ArrayList<Entity>(List.of(resident,attacker));
            NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level,blast,victims));
            check(!blast.getToBlow().contains(marker) && blast.getToBlow().size()==1,"outside explosion filters protected blocks but preserves outside effects");
            check(!victims.contains(resident) && victims.contains(attacker),"outside explosion filters protected residents");

            ward.grantManager(managerId,"WardAdmin");
            check(ward.canManage(managerId) && ward.allows(managerId),"delegated administrator gains management and entry permissions");
            ward.demoteManager(managerId);
            check(!ward.canManage(managerId) && ward.allows(managerId),"demotion retains guest entry but removes delegated management rights");
            ward.grantManager(managerId,"WardAdmin");
            UUID promotedGuest=UUID.fromString("d5f911de-bb4d-4bc7-8dd7-724a139dc806");
            ward.allow(promotedGuest,"WardRoleProbe");int countBeforePromotion=ward.accessCount();
            ward.grantManager(promotedGuest,"WardRoleProbe");
            check(ward.accessCount()==countBeforePromotion && !ward.allowedNames().containsKey(promotedGuest),"promotion counts one identity and avoids duplicate guest/admin roles");
            ward.revoke(promotedGuest);
            check(!ward.canManage(promotedGuest) && !ward.allows(promotedGuest),"revoking an administrator removes both management and entry");
            ward.demoteManager(ownerId);ward.revoke(ownerId);
            check(ward.owner().equals(ownerId) && ward.canManage(ownerId) && ward.allows(ownerId),"owner identity and authority cannot be demoted or revoked");

            ward.setEnabled(false);
            double pausedReserve=ward.mana();
            check(!ward.enabled() && !ward.active() && pausedReserve>0,"manual disable removes the barrier while preserving its bank");
            Zombie disabledVisitor=zombie(level,outside);entities.add(disabledVisitor);
            check(level.addFreshEntity(disabledVisitor),"outside creatures can approach a manually disabled ward");
            disabledVisitor.move(MoverType.SELF,center.add(0,-.9,0).subtract(disabledVisitor.position()));
            check(WardDefense.contains(ward,disabledVisitor.position()),"manual disable permits actual outside creature entry");
            Snowball disabledShot=new Snowball(EntityType.SNOWBALL,level);entities.add(disabledShot);
            disabledShot.setPos(outside);disabledShot.setDeltaMovement(-150,0,0);
            check(level.addFreshEntity(disabledShot),"outside projectile can exist while manually disabled");
            EntityTickEvent.Pre disabledTick=new EntityTickEvent.Pre(disabledShot);NeoForge.EVENT_BUS.post(disabledTick);
            try { check(!disabledTick.isCanceled() && !disabledShot.isRemoved(),"manual disable permits a high-speed projectile tick"); }
            finally { if (!disabledTick.isCanceled()) NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(disabledShot)); }
            disabledShot.setPos(center);
            check(!disabledShot.isRemoved() && WardDefense.contains(ward,disabledShot.position()),"manual disable lets outside projectiles pass into the area");
            Zombie disabledSpawn=zombie(level,center.add(-5,-.9,0));entities.add(disabledSpawn);
            check(level.addFreshEntity(disabledSpawn),"manual disable restores normal hostile spawning");
            CompoundTag pausedTag=ward.save();
            pausedTag.putLong("updatedMs",System.currentTimeMillis()-8*60*60*1000L);
            WardRecord resumedFromDisk=WardRecord.load(pausedTag);
            check(!resumedFromDisk.enabled() && !resumedFromDisk.active() && Math.abs(resumedFromDisk.mana()-pausedReserve)<1e-8,
                    "a paused saved ward consumes no mana across eight elapsed hours");
            check(resumedFromDisk.canManage(managerId) && resumedFromDisk.managerNames().containsKey(managerId),
                    "paused persistence restores delegated administrator roles");
            check(Math.abs(ward.mana()-pausedReserve)<1e-8,"repeated inspection does not drain a disabled bank");
            ward.setEnabled(true);
            check(ward.enabled() && ward.active(),"manual enable restores a funded barrier");
            check(!disabledVisitor.isRemoved() && !disabledSpawn.isRemoved(),"re-enabling preserves creatures that entered while disabled");

            ward.allow(UUID.fromString("d5f911de-bb4d-4bc7-8dd7-724a139dc803"),"SavedGuest");
            CompoundTag saved=data.save(new CompoundTag(),level.registryAccess());
            WardSavedData roundTrip=WardSavedData.load(saved,level.registryAccess());
            WardRecord restored=roundTrip.at(base.above(WardTotemBlock.HEIGHT-1));
            check(restored!=null && restored.owner().equals(ownerId) && restored.radius()==24,"SavedData restores geometry, owner and both vertical totem parts");
            check(roundTrip.at(base.above(WardTotemBlock.HEIGHT))==null,"compact totem reserves exactly two blocks of height");
            check(restored.allowedNames().containsValue("SavedGuest") && restored.mana()>0 && restored.mana()<=200,"SavedData preserves invitations and real-time mana");
            check(restored.enabled() && restored.canManage(managerId) && restored.managerNames().containsKey(managerId),"SavedData preserves active switch and administrator delegation");
            check(roundTrip.within(new AABB(center,center).inflate(1)).contains(restored),"SavedData restores the spatial index");

            // Totem ownership outlives its depleted barrier. Owner removal of one
            // segment must safely clean the whole multiblock and its SavedData.
            WardRecord empty=new WardRecord(base,ownerId,"WardSmokeOwner");empty.radius(24);data.put(empty);
            for (int i=0;i<WardTotemBlock.HEIGHT;i++) level.setBlock(base.above(i),WardBlocks.TOTEM.get().defaultBlockState().setValue(WardTotemBlock.PART,i),3);
            BlockEvent.BreakEvent strangerBreak=new BlockEvent.BreakEvent(level,base.above(),level.getBlockState(base.above()),stranger);
            NeoForge.EVENT_BUS.post(strangerBreak);
            check(strangerBreak.isCanceled(),"depleted totem remains owner protected");
            Explosion inactiveBlast=new Explosion(level,null,center.x,center.y,center.z,4,false,Explosion.BlockInteraction.DESTROY,
                    new ArrayList<>(List.of(base,base.above(),marker)));
            NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level,inactiveBlast,new ArrayList<>()));
            check(inactiveBlast.getToBlow().equals(List.of(marker)),"explosions cannot destroy any depleted totem segment");
            // Upgrade a previously placed three-block shrine without creating a second item or losing its owner/reserve.
            empty.addMana(100); empty.allow(strangerId,"SavedGuest");
            var legacyState=WardBlocks.TOTEM.get().defaultBlockState().setValue(WardTotemBlock.PART,2);
            level.setBlock(base.above(2),legacyState,3);
            var legacyDrops=net.minecraft.world.level.block.Block.getDrops(legacyState,level,base.above(2),null,owner,ItemStack.EMPTY);
            check(legacyDrops.isEmpty(),"obsolete third part cannot duplicate the totem item");
            double reserveBefore=empty.mana();
            WardTotemBlock.removeLegacyCap(level,base);
            check(level.getBlockState(base.above(2)).isAir() && level.getBlockState(base).is(WardBlocks.TOTEM.get())
                && level.getBlockState(base.above()).is(WardBlocks.TOTEM.get()),"upgrade removes only the obsolete third part");
            check(data.at(base)==empty && empty.owner().equals(ownerId) && empty.allowedNames().containsKey(strangerId)
                && empty.mana()>reserveBefore-.1,"compact upgrade preserves owner, invited players and stored mana");

            FakePlayer administrator=FakePlayerFactory.get(level,new GameProfile(managerId,"WardAdmin"));
            administrator.setPos(center.add(1,-.9,0));administrator.onAddedToLevel();entities.add(administrator);
            FakePlayer nested=FakePlayerFactory.get(level,new GameProfile(UUID.randomUUID(),"WardNestedAdmin"));
            nested.setPos(center.add(-1,-.9,0));nested.onAddedToLevel();entities.add(nested);
            empty.grantManager(managerId,"WardAdmin");
            action(administrator,base,2,"20");
            check(empty.radius()==20,"delegated administrator can change radius through server actions");
            action(administrator,base,5,"false");
            check(!empty.enabled() && !empty.active() && empty.mana()>0,"delegated administrator can manually disable through server actions");
            check(level.getBlockEntity(base) instanceof WardTotemBlockEntity be && be.isPowered(),"stored mana keeps the crystal powered while the barrier is manually disabled");
            // The public player list is an unmodifiable view. The developer
            // fixture accesses its backing list for a synchronous native name
            // lookup and always removes itself before this isolated run ends.
            var online=onlinePlayerFixture(level);
            online.add(nested);
            try { action(administrator,base,6,nested.getGameProfile().getName()); }
            finally { online.remove(nested); }
            check(empty.canManage(nested.getUUID()) && empty.allows(nested.getUUID()),"delegated administrator can appoint another full administrator through server actions");
            action(nested,base,5,"true");
            check(empty.enabled() && empty.active(),"newly delegated administrator can re-enable the barrier");
            action(nested,base,7,ownerId.toString());
            check(empty.owner().equals(ownerId) && empty.canManage(ownerId),"delegated server actions cannot remove original owner authority");
            action(nested,base,4,ownerId.toString());
            check(empty.owner().equals(ownerId) && empty.allows(ownerId),"delegated revocation requests cannot remove original owner entry");
            action(nested,base,4,strangerId.toString());
            check(!empty.allows(strangerId),"delegated administrator can revoke an ordinary guest through server actions");
            empty.setEnabled(false);
            MagicData ownerMana=MagicData.getPlayerMagicData(owner);ownerMana.setServerPlayer(owner);ownerMana.setMana(100);
            double bankBefore=empty.mana();
            action(owner,base,1,"");
            check(ownerMana.getMana()==100 && Math.abs(empty.mana()-bankBefore)<1e-8,"removed instant deposit action never moves player mana into the bank");
            action(stranger,base,5,"true");
            check(!empty.enabled(),"ordinary or revoked player cannot toggle a barrier through server actions");
            BlockEvent.BreakEvent adminBreak=new BlockEvent.BreakEvent(level,base.above(),level.getBlockState(base.above()),administrator);
            NeoForge.EVENT_BUS.post(adminBreak);
            check(!adminBreak.isCanceled(),"delegated administrator may dismantle a disabled totem");
            check(level.destroyBlock(base.above(),false,administrator),"delegated administrator removal changes the block");
            check(data.at(base)==null && level.getBlockState(base).isAir() && level.getBlockState(base.above()).isAir(),
                    "delegated administrator removal cleans both parts and persistence");

            WardRecord finalEmpty=new WardRecord(base,ownerId,"WardSmokeOwner");data.put(finalEmpty);
            for (int i=0;i<WardTotemBlock.HEIGHT;i++) level.setBlock(base.above(i),WardBlocks.TOTEM.get().defaultBlockState().setValue(WardTotemBlock.PART,i),3);
            BlockEvent.BreakEvent ownerBreak=new BlockEvent.BreakEvent(level,base.above(),level.getBlockState(base.above()),owner);
            NeoForge.EVENT_BUS.post(ownerBreak);
            check(!ownerBreak.isCanceled(),"owner may remove a depleted totem");
            check(level.destroyBlock(base.above(),false,owner),"owner removal changes the block");
            check(data.at(base)==null && level.getBlockState(base).isAir() && level.getBlockState(base.above()).isAir()
                    && level.getBlockState(base.above(2)).isAir(),"owner removal cleans both parts and persistence");
        } finally {
            for (Entity entity:entities) if (entity!=null) { entity.discard(); if (entity instanceof FakePlayer) entity.onRemovedFromLevel(); }
            data.remove(base);
            for (var entry:original.entrySet()) level.setBlock(entry.getKey(),entry.getValue(),3);
        }
    }

    private Zombie zombie(ServerLevel level,Vec3 pos) {
        Zombie result=EntityType.ZOMBIE.create(level);
        result.setNoAi(true);result.setNoGravity(true);result.setPos(pos);
        return result;
    }
    private static void action(FakePlayer actor,BlockPos base,int action,String value) throws InterruptedException {
        // Exercise the same real-time request throttle as a client, solely in
        // this isolated developer server. No production bypass or test hooks.
        Thread.sleep(175);
        WardService.handleAction(actor,base,action,value);
    }
    @SuppressWarnings("unchecked")
    private static List<net.minecraft.server.level.ServerPlayer> onlinePlayerFixture(ServerLevel level) throws ReflectiveOperationException {
        var field=net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
        field.setAccessible(true);
        return (List<net.minecraft.server.level.ServerPlayer>)field.get(level.getServer().getPlayerList());
    }
    private void check(boolean condition,String name) {
        if (!condition) throw new IllegalStateException(name);
        assertions++;
        LOG.info("[ARCANE_WARD_SMOKE] check {}: {}",assertions,name);
    }

    private static final class CaptureConnection extends Connection {
        final List<ClientboundPlayerPositionPacket> positions=new ArrayList<>();
        CaptureConnection() { super(PacketFlow.SERVERBOUND); }
        @Override public void send(Packet<?> packet,PacketSendListener listener,boolean flush) {
            if (packet instanceof ClientboundPlayerPositionPacket correction) positions.add(correction);
        }
    }
}
