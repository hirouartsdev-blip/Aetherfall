package dev.aetherfall.expeditions.smoke;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.*;
import net.minecraft.network.chat.Component;

/** Runs the real teleport/respawn code, without opening a network socket or replacing teleport methods. */
public final class TestConnection extends ServerGamePacketListenerImpl {
    private static Connection embedded(){
        var connection=new Connection(PacketFlow.SERVERBOUND);
        try{var field=Connection.class.getDeclaredField("channel");field.setAccessible(true);field.set(connection,new io.netty.channel.embedded.EmbeddedChannel());}catch(Exception e){throw new RuntimeException(e);}
        return connection;
    }
    public TestConnection(ServerPlayer player){super(player.getServer(),embedded(),player,CommonListenerCookie.createInitial(player.getGameProfile(),false));}
    @Override public void send(Packet<?> packet){}
    @Override public void disconnect(Component component){}
    @Override public void tick(){}
}
