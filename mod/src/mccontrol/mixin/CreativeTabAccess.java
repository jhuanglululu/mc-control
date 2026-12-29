package mccontrol.mixin;

import java.util.Collection;
import java.util.Set;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CreativeModeTab.class)
public interface CreativeTabAccess {
    @Accessor("displayItems")
    Collection<ItemStack> mccontrol$items();

    @Accessor("displayItems")
    void mccontrol$setItems(Collection<ItemStack> items);

    @Accessor("displayItemsSearchTab")
    Set<ItemStack> mccontrol$searchItems();

    @Accessor("displayItemsSearchTab")
    void mccontrol$setSearchItems(Set<ItemStack> items);
}
