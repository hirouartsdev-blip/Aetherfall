package dev.minezinho.ward;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.InteractionHand;
import dev.minezinho.ward.spell.ManaTransferHold;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.HashMap;
import java.util.function.Consumer;

/** Common-side packets. Client callbacks keep dedicated servers free of client class loading. */
public final class WardNetwork {
    public static final int MAX_WARDS = 128, MAX_ALLOWED = 128;
    public static final int GEOMETRY_PREFETCH=64,PREVIEW_DURATION_SECONDS=30;
    public static Consumer<View> viewReceiver = ignored -> {};
    public static Consumer<Geometry> geometryReceiver = ignored -> {};
    public static Consumer<Impact> impactReceiver = ignored -> {};
    public static Consumer<Transfer> transferReceiver = ignored -> {};
    public static Consumer<Preview> previewReceiver = ignored -> {};
    private static final Map<ServerPlayer,Long> TRANSFER_TIMES=new WeakHashMap<>();
    public record Allowed(UUID id, String name, boolean manager) {}
    public record Shape(BlockPos pos, Vec3 center, double radius, WardShape shape) {}

    /** A short held-button lease; the server independently validates the equipped spell and mana. */
    public record Held(boolean held,InteractionHand hand) implements CustomPacketPayload {
        public static final Type<Held> TYPE=WardNetwork.type("held");
        public static final StreamCodec<RegistryFriendlyByteBuf,Held> CODEC=StreamCodec.of(
            (b,p)->{b.writeBoolean(p.held);b.writeEnum(p.hand);},
            b->new Held(b.readBoolean(),b.readEnum(InteractionHand.class)));
        @Override public Type<Held> type(){return TYPE;}
    }

    public record Action(BlockPos pos, int action, String value) implements CustomPacketPayload {
        public static final Type<Action> TYPE = WardNetwork.type("action");
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.of(
            (b,p) -> { b.writeBlockPos(p.pos); b.writeVarInt(p.action); b.writeUtf(p.value,64); },
            b -> new Action(b.readBlockPos(),b.readVarInt(),b.readUtf(64)));
        @Override public Type<Action> type() { return TYPE; }
    }
    public record View(ResourceLocation dimension, BlockPos pos, String ownerName, boolean editable,boolean open,
                       double mana, double capacity, double remainingSeconds, double radius,
                       boolean active, boolean enabled, List<Allowed> allowed, WardShape shape, double maxExtent) implements CustomPacketPayload {
        public View { allowed = List.copyOf(allowed); }
        public static final Type<View> TYPE = WardNetwork.type("view");
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.of((b,p) -> {
            b.writeResourceLocation(p.dimension); b.writeBlockPos(p.pos); b.writeUtf(p.ownerName,64);
            b.writeBoolean(p.editable);b.writeBoolean(p.open); b.writeDouble(p.mana); b.writeDouble(p.capacity);
            b.writeDouble(p.remainingSeconds); b.writeDouble(p.radius); b.writeBoolean(p.active);b.writeBoolean(p.enabled);
            b.writeVarInt(p.allowed.size());
            for (Allowed a:p.allowed) { b.writeUUID(a.id); b.writeUtf(a.name,64);b.writeBoolean(a.manager); }
            writeShape(b,p.shape);b.writeDouble(p.maxExtent);
        }, b -> {
            var dimension=b.readResourceLocation(); var pos=b.readBlockPos(); String owner=b.readUtf(64);
            boolean edit=b.readBoolean(),open=b.readBoolean(); double mana=b.readDouble(),cap=b.readDouble(),time=b.readDouble(),r=b.readDouble();
            boolean active=b.readBoolean(),enabled=b.readBoolean(); int count=bounded(b.readVarInt(),MAX_ALLOWED); var allowed=new ArrayList<Allowed>(count);
            for(int i=0;i<count;i++) allowed.add(new Allowed(b.readUUID(),b.readUtf(64),b.readBoolean()));
            return new View(dimension,pos,owner,edit,open,mana,cap,time,r,active,enabled,allowed,readShape(b),b.readDouble());
        });
        @Override public Type<View> type() { return TYPE; }
    }
    public record Geometry(ResourceLocation dimension, List<Shape> shapes) implements CustomPacketPayload {
        public Geometry { shapes = List.copyOf(shapes); }
        public static final Type<Geometry> TYPE = WardNetwork.type("geometry");
        public static final StreamCodec<RegistryFriendlyByteBuf, Geometry> CODEC=StreamCodec.of((b,p)->{
            b.writeResourceLocation(p.dimension); b.writeVarInt(p.shapes.size());
            for(Shape s:p.shapes) { b.writeBlockPos(s.pos); vec(b,s.center); b.writeDouble(s.radius);writeShape(b,s.shape); }
        },b->{
            var dimension=b.readResourceLocation(); int count=bounded(b.readVarInt(),MAX_WARDS); var shapes=new ArrayList<Shape>(count);
            for(int i=0;i<count;i++) shapes.add(new Shape(b.readBlockPos(),vec(b),b.readDouble(),readShape(b)));
            return new Geometry(dimension,shapes);
        });
        @Override public Type<Geometry> type() { return TYPE; }
    }
    public record Impact(ResourceLocation dimension, BlockPos ward, Vec3 center, double radius,
                         Vec3 point, float strength, WardShape shape) implements CustomPacketPayload {
        public static final Type<Impact> TYPE = WardNetwork.type("impact");
        public static final StreamCodec<RegistryFriendlyByteBuf, Impact> CODEC=StreamCodec.of((b,p)->{
            b.writeResourceLocation(p.dimension); b.writeBlockPos(p.ward); vec(b,p.center); b.writeDouble(p.radius);
            vec(b,p.point); b.writeFloat(p.strength);
            writeShape(b,p.shape);
        },b->new Impact(b.readResourceLocation(),b.readBlockPos(),vec(b),b.readDouble(),vec(b),b.readFloat(),readShape(b)));
        @Override public Type<Impact> type() { return TYPE; }
    }
    public record Transfer(ResourceLocation dimension, UUID donor, Vec3 source, Vec3 target,
                           int rgb, float amount) implements CustomPacketPayload {
        public static final Type<Transfer> TYPE=WardNetwork.type("transfer");
        public static final StreamCodec<RegistryFriendlyByteBuf,Transfer> CODEC=StreamCodec.of((b,p)->{
            b.writeResourceLocation(p.dimension);b.writeUUID(p.donor);vec(b,p.source);vec(b,p.target);
            b.writeInt(p.rgb);b.writeFloat(p.amount);
        },b->new Transfer(b.readResourceLocation(),b.readUUID(),vec(b),vec(b),b.readInt(),b.readFloat()));
        @Override public Type<Transfer> type(){return TYPE;}
    }
    public record Preview(ResourceLocation dimension,BlockPos ward,Vec3 center,double radius,int durationSeconds,WardShape shape) implements CustomPacketPayload {
        public static final Type<Preview> TYPE=WardNetwork.type("preview");
        public static final StreamCodec<RegistryFriendlyByteBuf,Preview> CODEC=StreamCodec.of((b,p)->{
            b.writeResourceLocation(p.dimension);b.writeBlockPos(p.ward);vec(b,p.center);b.writeDouble(p.radius);b.writeVarInt(p.durationSeconds);writeShape(b,p.shape);
        },b->new Preview(b.readResourceLocation(),b.readBlockPos(),vec(b),b.readDouble(),bounded(b.readVarInt(),PREVIEW_DURATION_SECONDS),readShape(b)));
        @Override public Type<Preview> type(){return TYPE;}
    }
    public static void register(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent e)-> {
            var r=e.registrar("3");
            r.playToServer(Action.TYPE,Action.CODEC,(p,c)->c.enqueueWork(()-> {
                if (c.player() instanceof ServerPlayer player && p.action>=0 && p.action<=9)
                    WardService.handleAction(player,p.pos,p.action,p.value);
            }));
            r.playToServer(Held.TYPE,Held.CODEC,(p,c)->c.enqueueWork(()->{
                if(c.player() instanceof ServerPlayer player)ManaTransferHold.handle(player,p.held,p.hand);
            }));
            r.playToClient(View.TYPE,View.CODEC,(p,c)->c.enqueueWork(()->viewReceiver.accept(p)));
            r.playToClient(Geometry.TYPE,Geometry.CODEC,(p,c)->c.enqueueWork(()->geometryReceiver.accept(p)));
            r.playToClient(Impact.TYPE,Impact.CODEC,(p,c)->c.enqueueWork(()->impactReceiver.accept(p)));
            r.playToClient(Transfer.TYPE,Transfer.CODEC,(p,c)->c.enqueueWork(()->transferReceiver.accept(p)));
            r.playToClient(Preview.TYPE,Preview.CODEC,(p,c)->c.enqueueWork(()->previewReceiver.accept(p)));
        });
    }
    public static void open(ServerPlayer player, WardRecord ward) {
        view(player,ward,true);
    }
    public static void update(ServerPlayer player,WardRecord ward){view(player,ward,false);}
    public static void preview(ServerPlayer player,WardRecord ward){
        PacketDistributor.sendToPlayer(player,new Preview(player.level().dimension().location(),ward.pos(),ward.center(),ward.radius(),PREVIEW_DURATION_SECONDS,ward.shape()));
    }
    private static void view(ServerPlayer player,WardRecord ward,boolean open){
        boolean editable=ward.canManage(player.getUUID());
        var names=new HashMap<>(ward.allowedNames());names.putAll(ward.managerNames());
        List<Allowed> allowed=editable?names.entrySet().stream().limit(MAX_ALLOWED)
            .map(e->new Allowed(e.getKey(),e.getValue(),ward.managerNames().containsKey(e.getKey())))
            .sorted(Comparator.comparing(Allowed::manager).reversed().thenComparing(Allowed::name)).toList():List.of();
        PacketDistributor.sendToPlayer(player,new View(player.level().dimension().location(),ward.pos(),ward.ownerName(),editable,open,
            ward.mana(),ward.capacity(),ward.remainingSeconds(),ward.radius(),ward.active(),ward.enabled(),allowed,ward.shape(),WardConfig.MAX_RADIUS.get()));
    }
    public static void sync(ServerPlayer player, WardSavedData data) {
        Vec3 position=player.position();
        var nearby=data.within(new AABB(position,position).inflate(GEOMETRY_PREFETCH)).stream().filter(WardRecord::active)
            .filter(w->w.center().distanceToSqr(position)<=Math.pow(w.radius()+GEOMETRY_PREFETCH,2))
            .sorted(Comparator.comparingDouble(w->w.shape().approximateSurfaceDistance(w.center(),position)))
            .limit(MAX_WARDS).map(w->new Shape(w.pos(),w.center(),w.radius(),w.shape())).toList();
        PacketDistributor.sendToPlayer(player,new Geometry(player.level().dimension().location(),nearby));
    }
    public static void impact(ServerLevel level, WardRecord ward, Vec3 point, float strength) {
        var payload=new Impact(level.dimension().location(),ward.pos(),ward.center(),ward.radius(),point,
            Math.max(.2f,Math.min(2,strength)),ward.shape());
        for(ServerPlayer p:level.players()) if(p.position().distanceToSqr(point)<96*96)
            PacketDistributor.sendToPlayer(p,payload);
    }
    /** Called only after a successful server-authorized mana transfer. No particle entities. */
    public static void transfer(ServerLevel level,ServerPlayer donor,Vec3 target,int rgb,float amount){
        long now=level.getServer().getTickCount(),previous=TRANSFER_TIMES.getOrDefault(donor,Long.MIN_VALUE/2);
        if(now-previous<4)return; // At most five visual packets per donor per second.
        TRANSFER_TIMES.put(donor,now);
        Vec3 forward=donor.getLookAngle(); Vec3 side=new Vec3(-forward.z,0,forward.x).normalize();
        Vec3 source=donor.position().add(0,1.25,0).add(side.scale(.28));
        var payload=new Transfer(level.dimension().location(),donor.getUUID(),source,target,rgb&0xFFFFFF,amount);
        for(ServerPlayer p:level.players()) if(p.position().distanceToSqr(source)<64*64 || p.position().distanceToSqr(target)<64*64)
            PacketDistributor.sendToPlayer(p,payload);
    }
    /** Stop packets bypass the visual throttle, so a released cast does not keep drawing mana. */
    public static void stopTransfer(ServerLevel level,ServerPlayer donor){
        TRANSFER_TIMES.remove(donor);
        Vec3 source=donor.position().add(0,donor.getBbHeight()*.65,0);
        var payload=new Transfer(level.dimension().location(),donor.getUUID(),source,source,0,0);
        for(ServerPlayer p:level.players())if(p.position().distanceToSqr(source)<88*88)PacketDistributor.sendToPlayer(p,payload);
    }
    private static int bounded(int n,int max) { if(n<0||n>max) throw new IllegalArgumentException("Ward packet exceeds limit"); return n; }
    private static void writeShape(RegistryFriendlyByteBuf b,WardShape s) {
        b.writeDouble(s.east());b.writeDouble(s.west());b.writeDouble(s.up());
        b.writeDouble(s.down());b.writeDouble(s.south());b.writeDouble(s.north());
    }
    private static WardShape readShape(RegistryFriendlyByteBuf b) {
        return new WardShape(extent(b),extent(b),extent(b),extent(b),extent(b),extent(b));
    }
    private static double extent(RegistryFriendlyByteBuf b) {
        double value=b.readDouble();
        if(!Double.isFinite(value)||value<1||value>512)throw new IllegalArgumentException("Invalid ward extent");
        return value;
    }
    private static void vec(RegistryFriendlyByteBuf b,Vec3 p) { b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z); }
    private static Vec3 vec(RegistryFriendlyByteBuf b) { return new Vec3(b.readDouble(),b.readDouble(),b.readDouble()); }
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID,name));
    }
    private WardNetwork() {}
}
