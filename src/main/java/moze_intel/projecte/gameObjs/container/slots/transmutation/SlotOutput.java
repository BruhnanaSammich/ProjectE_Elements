package moze_intel.projecte.gameObjs.container.slots.transmutation;

import moze_intel.projecte.api.emc.ElementalValue;
import moze_intel.projecte.api.proxy.IEMCProxy;
import moze_intel.projecte.gameObjs.container.inventory.TransmutationInventory;
import moze_intel.projecte.gameObjs.container.slots.InventoryContainerSlot;
import moze_intel.projecte.utils.ItemHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

public class SlotOutput extends InventoryContainerSlot {

	private final TransmutationInventory inv;

	public SlotOutput(TransmutationInventory inv, int index, int x, int y) {
		super(inv, index, x, y);
		this.inv = inv;
	}

	@Override
	protected void onSwapCraft(int amount) {
		remove(amount);
	}

	@NotNull
	@Override
	public ItemStack remove(int amount) {
		if (amount <= 0) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = ItemHelper.size(getItem(), amount);
		ElementalValue elementalValue = IEMCProxy.INSTANCE.getElementalValue(stack);
		if (!inv.canAfford(elementalValue, amount)) {
			//Requesting more elemental EMC than available for one or more required elements
			return ItemStack.EMPTY;
		}
		if (inv.isServer()) {
			inv.removeElementalEmc(elementalValue, amount);
		}
		return stack;
	}

	@Override
	public void initialize(@NotNull ItemStack stack) {
	}

	@Override
	public void set(@NotNull ItemStack stack) {
	}

	@Override
	public boolean mayPlace(@NotNull ItemStack stack) {
		return false;
	}

	@Override
	public boolean mayPickup(@NotNull Player player) {
		return !hasItem() || inv.canAfford(IEMCProxy.INSTANCE.getElementalValue(getItem()), 1);
	}
}