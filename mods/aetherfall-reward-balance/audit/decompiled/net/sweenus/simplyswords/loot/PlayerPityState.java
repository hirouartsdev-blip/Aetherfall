package net.sweenus.simplyswords.loot;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;

public final class PlayerPityState {
   private int uniqueMisses;
   private int tabletMisses;
   private boolean ignoreRegionRestriction;
   private final Map<String, Set<Long>> uniqueRegions = new HashMap<>();
   private final Map<String, Set<Long>> tabletRegions = new HashMap<>();

   public int uniqueMisses() {
      return this.uniqueMisses;
   }

   public int tabletMisses() {
      return this.tabletMisses;
   }

   public boolean ignoresRegionRestriction() {
      return this.ignoreRegionRestriction;
   }

   public void setUniqueMisses(int misses) {
      this.uniqueMisses = Math.max(0, misses);
   }

   public void setTabletMisses(int misses) {
      this.tabletMisses = Math.max(0, misses);
   }

   public void setIgnoreRegionRestriction(boolean ignore) {
      this.ignoreRegionRestriction = ignore;
   }

   public void resetUnique() {
      this.uniqueMisses = 0;
   }

   public void resetTablet() {
      this.tabletMisses = 0;
   }

   public void missUnique() {
      this.uniqueMisses++;
   }

   public void missTablet() {
      this.tabletMisses++;
   }

   public void clearUniqueProgress() {
      this.resetUnique();
      this.uniqueRegions.clear();
   }

   public void clearTabletProgress() {
      this.resetTablet();
      this.tabletRegions.clear();
   }

   public boolean creditUnique(String dimension, long region) {
      return this.uniqueRegions.computeIfAbsent(dimension, key -> new HashSet<>()).add(region);
   }

   public boolean creditTablet(String dimension, long region) {
      return this.tabletRegions.computeIfAbsent(dimension, key -> new HashSet<>()).add(region);
   }

   public boolean hasCreditedUnique(String dimension, long region) {
      Set<Long> regions = this.uniqueRegions.get(dimension);
      return regions != null && regions.contains(region);
   }

   public boolean hasCreditedTablet(String dimension, long region) {
      Set<Long> regions = this.tabletRegions.get(dimension);
      return regions != null && regions.contains(region);
   }

   public PlayerPityState copy() {
      PlayerPityState copy = new PlayerPityState();
      copy.uniqueMisses = this.uniqueMisses;
      copy.tabletMisses = this.tabletMisses;
      copy.ignoreRegionRestriction = this.ignoreRegionRestriction;
      this.uniqueRegions.forEach((key, value) -> copy.uniqueRegions.put(key, new HashSet<>(value)));
      this.tabletRegions.forEach((key, value) -> copy.tabletRegions.put(key, new HashSet<>(value)));
      return copy;
   }

   public CompoundTag writeNbt() {
      CompoundTag root = new CompoundTag();
      root.putInt("UniqueMisses", this.uniqueMisses);
      root.putInt("TabletMisses", this.tabletMisses);
      root.put("UniqueRegions", writeRegions(this.uniqueRegions));
      root.put("TabletRegions", writeRegions(this.tabletRegions));
      return root;
   }

   public static PlayerPityState readNbt(CompoundTag root) {
      PlayerPityState state = new PlayerPityState();
      state.uniqueMisses = Math.max(0, root.getInt("UniqueMisses"));
      state.tabletMisses = Math.max(0, root.getInt("TabletMisses"));
      readRegions(root.getCompound("UniqueRegions"), state.uniqueRegions);
      readRegions(root.getCompound("TabletRegions"), state.tabletRegions);
      return state;
   }

   private static CompoundTag writeRegions(Map<String, Set<Long>> regions) {
      CompoundTag compound = new CompoundTag();
      regions.forEach((dimension, values) -> {
         long[] packed = new long[values.size()];
         int index = 0;

         for (long value : values) {
            packed[index++] = value;
         }

         compound.putLongArray(dimension, packed);
      });
      return compound;
   }

   private static void readRegions(CompoundTag compound, Map<String, Set<Long>> destination) {
      for (String key : compound.getAllKeys()) {
         Set<Long> values = new HashSet<>();

         for (long packed : compound.getLongArray(key)) {
            values.add(packed);
         }

         destination.put(key, values);
      }
   }
}
