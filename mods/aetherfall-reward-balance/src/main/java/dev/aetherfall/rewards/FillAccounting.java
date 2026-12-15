package dev.aetherfall.rewards;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import java.util.*;
/** Preserve original fill/shuffle RNG and existing slots; account only after new items occupy their slots. */
public final class FillAccounting {
    public static final ThreadLocal<Integer> FILLING=ThreadLocal.withInitial(()->0);
    private static final ThreadLocal<Set<Container>> INSPECTING=ThreadLocal.withInitial(()->Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final Map<Container,SimpleContainer> SHADOWS=new IdentityHashMap<>();
    public static boolean inspecting(Container c){return INSPECTING.get().contains(c);}
    public static boolean[] emptySlots(Container c){
        var inspecting=INSPECTING.get();boolean added=inspecting.add(c);
        try{boolean[] empty=new boolean[c.getContainerSize()];for(int i=0;i<empty.length;i++)empty[i]=c.getItem(i).isEmpty();return empty;}
        finally{if(added)inspecting.remove(c);if(inspecting.isEmpty())INSPECTING.remove();}
    }
    public static SimpleContainer copy(Container c){var copy=new SimpleContainer(c.getContainerSize());for(int i=0;i<c.getContainerSize();i++)copy.setItem(i,c.getItem(i).copy());return copy;}
    public static void capture(Container c){if(SHADOWS.size()>=128)SHADOWS.remove(SHADOWS.keySet().iterator().next());SHADOWS.put(c,copy(c));}
    public static SimpleContainer takeShadow(Container c){var shadow=SHADOWS.remove(c);return shadow==null?copy(c):shadow;}
    public static void filter(Container c,boolean[] wasEmpty,ServerLevel level,Vec3 origin,boolean reference){
        var engine=AetherfallRewards.engine(level.getServer());if(engine==null)return;
        for(int i=0;i<c.getContainerSize();i++)if(wasEmpty[i]){var source=c.getItem(i);if(reference)source=RewardEngine.clearReceipts(source);var result=engine.process(source,level,origin,true);if(result!=c.getItem(i))c.setItem(i,result);}
        c.setChanged();
    }
    public static boolean insert(Container c,ItemStack stack){for(int i=0;i<c.getContainerSize();i++){var current=c.getItem(i);if(current.isEmpty()){c.setItem(i,stack.copy());return true;}if(ItemStack.isSameItemSameComponents(current,stack)&&current.getCount()<current.getMaxStackSize()){int moved=Math.min(stack.getCount(),current.getMaxStackSize()-current.getCount());current.grow(moved);stack.shrink(moved);if(stack.isEmpty())return true;}}return false;}
    static void clear(){SHADOWS.clear();}
}
