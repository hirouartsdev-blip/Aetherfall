package dev.aetherfall.rewards;
import static net.minecraft.commands.Commands.*;
import com.mojang.brigadier.arguments.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
public final class RewardCommands {
    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(literal("aetherrewards").requires(s->s.hasPermission(2))
            .then(literal("status").executes(c->{
                var engine=AetherfallRewards.engine(c.getSource().getServer());
                for(var r:engine.ledger().regions())c.getSource().sendSuccess(()->Component.literal(r.id()+" "+r.dimension()+" difficulty="+r.difficulty()+" used="+engine.ledger().used(r.id())+"/"+engine.policy().cap()),false);
                return 1;
            }))
            .then(literal("validate").requires(s->Boolean.getBoolean("aetherfall.rewards.testMode")).executes(c->{RuntimeValidation.run(c.getSource().getServer());return 1;})));
    }
}
