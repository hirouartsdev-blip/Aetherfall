package com.mrcrayfish.goblintraders.util;

import com.mrcrayfish.goblintraders.Constants;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public class Utils {
   public static ResourceLocation resource(String name) {
      return ResourceLocation.fromNamespaceAndPath("goblintraders", name);
   }

   public static MutableComponent translation(String category, String path, Object... params) {
      return Component.translatable(String.format("%s.%s.%s", category, "goblintraders", path), params);
   }

   @Nullable
   public static UUID parseUuid(String value) {
      try {
         return UUID.fromString(value);
      } catch (Exception var2) {
         Constants.LOG.error("Failed to parse UUID", var2);
         return null;
      }
   }
}
