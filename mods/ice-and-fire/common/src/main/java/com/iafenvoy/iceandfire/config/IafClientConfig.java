package com.iafenvoy.iceandfire.config;

import com.iafenvoy.iceandfire.IceAndFire;
import com.iafenvoy.jupiter.config.container.FileConfigContainer;
import com.iafenvoy.jupiter.config.entry.BooleanEntry;
import net.minecraft.util.Identifier;

public class IafClientConfig extends FileConfigContainer {
    public static final IafClientConfig INSTANCE = new IafClientConfig();
    public final BooleanEntry customMainMenu = BooleanEntry.builder("config.iceandfire.customMainMenu", true).key("customMainMenu").build();
    public final BooleanEntry dragonAuto3rdPerson = BooleanEntry.builder("config.iceandfire.dragonAuto3rdPerson", false).key("dragonAuto3rdPerson").build();
    public final BooleanEntry sirenShader = BooleanEntry.builder("config.iceandfire.siren.shader", true).key("siren.shader").build();
    public final BooleanEntry dragonCameraRoll = BooleanEntry.builder("config.iceandfire.dragonCameraRoll", true).key("dragonCameraRoll").build();
    public final BooleanEntry dragonStaminaHud = BooleanEntry.builder("config.iceandfire.dragonStaminaHud", true).key("dragonStaminaHud").build();
    // Flight chase camera (third person): blocks behind and above the rider's eyes, in the dragon's own frame,
    // for a stage-4 dragon; scaled by dragon size (HiroFlightHud.applyFlightCamera).
    public final com.iafenvoy.jupiter.config.entry.DoubleEntry dragonCameraDistance = com.iafenvoy.jupiter.config.entry.DoubleEntry.builder("config.iceandfire.dragonCameraDistance", 7.0).range(0.8, 20).key("dragonCameraDistance").build();
    public final com.iafenvoy.jupiter.config.entry.DoubleEntry dragonCameraHeight = com.iafenvoy.jupiter.config.entry.DoubleEntry.builder("config.iceandfire.dragonCameraHeight", 3.0).range(0, 8).key("dragonCameraHeight").build();
    // Speed effects: extra FOV (degrees) at top speed, small pull-back (blocks), light wind shake near top speed.
    public final com.iafenvoy.jupiter.config.entry.DoubleEntry dragonSpeedFov = com.iafenvoy.jupiter.config.entry.DoubleEntry.builder("config.iceandfire.dragonSpeedFov", 18).range(0, 40).key("dragonSpeedFov").build();
    public final com.iafenvoy.jupiter.config.entry.DoubleEntry dragonSpeedPullBack = com.iafenvoy.jupiter.config.entry.DoubleEntry.builder("config.iceandfire.dragonSpeedPullBack", 0.6).range(0, 2).key("dragonSpeedPullBack").build();
    public final BooleanEntry dragonSpeedShake = BooleanEntry.builder("config.iceandfire.dragonSpeedShake", true).key("dragonSpeedShake").build();

    public IafClientConfig() {
        super(Identifier.of(IceAndFire.MOD_ID, "client"), "screen.iceandfire.client.title", "./config/iceandfire/iaf-client.json");
    }

    @Override
    public void init() {
        this.createTab("client", "config.iceandfire.client")
                .addEntry(this.customMainMenu)
                .addEntry(this.dragonAuto3rdPerson)
                .addEntry(this.sirenShader)
                .addEntry(this.dragonCameraRoll)
                .addEntry(this.dragonStaminaHud)
                .addEntry(this.dragonCameraDistance)
                .addEntry(this.dragonCameraHeight)
                .addEntry(this.dragonSpeedFov)
                .addEntry(this.dragonSpeedPullBack)
                .addEntry(this.dragonSpeedShake);
    }
}
