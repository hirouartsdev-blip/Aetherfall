package dev.aetherfall.lwe.sim.economy;

import dev.aetherfall.lwe.sim.id.Key;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** O que os NPCs sabem cultivar, criar e cozinhar. Montado pelo mod a partir dos dados do servidor. */
public final class FoodBook {
    public static final FoodBook EMPTY = new FoodBook(List.of(), List.of(), List.of());

    private final Map<Key, CropDef> crops = new LinkedHashMap<>();
    private final Map<Key, AnimalDef> animals = new LinkedHashMap<>();
    private final List<CookRecipe> recipes;

    public FoodBook(List<CropDef> crops, List<AnimalDef> animals, List<CookRecipe> recipes) {
        for (CropDef c : crops) this.crops.put(c.id(), c);
        for (AnimalDef a : animals) this.animals.put(a.id(), a);
        this.recipes = List.copyOf(recipes);
    }

    public Collection<CropDef> crops() { return Collections.unmodifiableCollection(crops.values()); }
    public Optional<CropDef> crop(Key id) { return Optional.ofNullable(crops.get(id)); }
    public Collection<AnimalDef> animals() { return Collections.unmodifiableCollection(animals.values()); }
    public Optional<AnimalDef> animal(Key id) { return Optional.ofNullable(animals.get(id)); }
    public List<CookRecipe> recipes() { return recipes; }
}
