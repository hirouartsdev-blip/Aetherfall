package com.mrcrayfish.goblintraders.spawner;

public interface IGoblinData {
   int getSpawnChance();

   int getSpawnDelay();

   int getSpawnInterval();

   int getDespawnDelay();

   int getMinSpawnYLevel();

   int getMaxSpawnYLevel();

   int getRestockDelay();

   boolean canAttackBack();

   int getGruntNoiseInterval();
}
