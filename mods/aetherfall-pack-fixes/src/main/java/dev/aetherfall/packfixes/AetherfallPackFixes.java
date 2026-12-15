package dev.aetherfall.packfixes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.neoforged.fml.common.Mod;

@Mod(AetherfallPackFixes.MOD_ID)
public final class AetherfallPackFixes {
    public static final String MOD_ID = "aetherfall_pack_fixes";
    public static final Logger LOGGER = LoggerFactory.getLogger("AetherfallPackFixes");

    public AetherfallPackFixes() {
        LOGGER.info("Aetherfall Pack Fixes loaded. Targeted repairs preserve world data and resource pack selection.");
    }
}
