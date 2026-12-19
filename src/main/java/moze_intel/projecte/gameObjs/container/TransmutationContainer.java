package moze_intel.projecte.gameObjs.container;

import java.util.ArrayList;
import java.util.List;
import moze_intel.projecte.api.capabilities.PECapabilities;
import moze_intel.projecte.api.emc.ElementalValue;
import moze_intel.projecte.api.proxy.IEMCProxy;
import moze_intel.projecte.gameObjs.container.inventory.TransmutationInventory;
import moze_intel.projecte.gameObjs.container.slots.transmutation.SlotConsume;
import moze_intel.projecte.gameObjs.container.slots.transmutation.SlotInput;
import moze_intel.projecte.gameObjs.container.slots.transmutation.SlotLock;
import moze_intel.projecte.gameObjs.container.slots.transmutation.SlotOutput;
import moze_intel.projecte.gameObjs.container.slots.transmutation.SlotUnlearn;
import moze_intel.projecte.gameObjs.items.Tome;
import moze_intel.projecte.gameObjs.registries.PEContainerTypes;
import moze_intel.projecte.network.packets.to_server.SearchUpdatePKT;
import moze_intel.projecte.utils.ItemHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities.ItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

public class TransmutationContainer extends PEHandContainer {

	private final List<SlotInput> inputSlots = new ArrayList<>();
	public final TransmutationInventory transmutationInventory;
	private SlotUnlearn unlearn;

	public static TransmutationContainer fromNetwork(int windowId, Inventory playerInv, FriendlyByteBuf buf) {
		if (buf.readBoolean()) {
			return new TransmutationContainer(windowId, playerInv, buf.readEnum(InteractionHand.class), buf.readByte());
		}
		return new TransmutationContainer(windowId, playerInv);
	}

	public TransmutationContainer(int windowId, Inventory playerInv) {
		super(PEContainerTypes.TRANSMUTATION_CONTAINER, windowId, playerInv, null, 0);
		//Hand is technically null safe
		this.transmutationInventory = new TransmutationInventory(this.playerInv.player);
		initSlots();
	}

	public TransmutationContainer(int windowId, Inventory playerInv, InteractionHand hand, int selected) {
		super(PEContainerTypes.TRANSMUTATION_CONTAINER, windowId, playerInv, hand, selected);
		this.transmutationInventory = new TransmutationInventory(this.playerInv.player);
		initSlots();
	}

	private void initSlots() {
		// Transmutation Inventory
		this.addSlot(new SlotInput(transmutationInventory, 0, 43, 23));
		this.addSlot(new SlotInput(transmutationInventory, 1, 34, 41));
		this.addSlot(new SlotInput(transmutationInventory, 2, 52, 41));
		this.addSlot(new SlotInput(transmutationInventory, 3, 16, 50));
		this.addSlot(new SlotInput(transmutationInventory, 4, 70, 50));
		this.addSlot(new SlotInput(transmutationInventory, 5, 34, 59));
		this.addSlot(new SlotInput(transmutationInventory, 6, 52, 59));
		this.addSlot(new SlotInput(transmutationInventory, 7, 43, 77));
		this.addSlot(new SlotLock(transmutationInventory, 8, 158, 50));
		this.addSlot(new SlotConsume(transmutationInventory, 9, 107, 97));
		this.addSlot(unlearn = new SlotUnlearn(transmutationInventory, 10, 89, 97));
		this.addSlot(new SlotOutput(transmutationInventory, 11, 158, 9));
		this.addSlot(new SlotOutput(transmutationInventory, 12, 176, 13));
		this.addSlot(new SlotOutput(transmutationInventory, 13, 193, 30));
		this.addSlot(new SlotOutput(transmutationInventory, 14, 199, 50));
		this.addSlot(new SlotOutput(transmutationInventory, 15, 193, 70));
		this.addSlot(new SlotOutput(transmutationInventory, 16, 176, 87));
		this.addSlot(new SlotOutput(transmutationInventory, 17, 158, 91));
		this.addSlot(new SlotOutput(transmutationInventory, 18, 140, 87));
		this.addSlot(new SlotOutput(transmutationInventory, 19, 123, 70));
		this.addSlot(new SlotOutput(transmutationInventory, 20, 116, 50));
		this.addSlot(new SlotOutput(transmutationInventory, 21, 123, 30));
		this.addSlot(new SlotOutput(transmutationInventory, 22, 140, 13));
		this.addSlot(new SlotOutput(transmutationInventory, 23, 158, 31));
		this.addSlot(new SlotOutput(transmutationInventory, 24, 177, 50));
		this.addSlot(new SlotOutput(transmutationInventory, 25, 158, 69));
		this.addSlot(new SlotOutput(transmutationInventory, 26, 139, 50));
		addPlayerInventory(35, 117);
	}

	@NotNull
	@Override
	protected Slot addSlot(@NotNull Slot slot) {
		if (slot instanceof SlotInput input) {
			inputSlots.add(input);
		}
		return super.addSlot(slot);
	}

	@Override
	public void removed(@NotNull Player player) {
		super.removed(player);
		if (!player.isAlive() || player instanceof ServerPlayer serverPlayer && serverPlayer.hasDisconnected()) {
			player.drop(unlearn.getItem(), false);
		} else {
			player.getInventory().placeItemBackInInventory(unlearn.getItem());
		}
	}

	@NotNull
	@Override
	public ItemStack quickMoveStack(@NotNull Player player, int slotIndex) {
		if (slotIndex < 9 || slotIndex == 10) {
			//Input Slots, lock slot, and unlearn slot, defer to super (allow basic sneak clicking out of container)
			return super.quickMoveStack(player, slotIndex);
		}
		Slot currentSlot = tryGetSlot(slotIndex);
		if (currentSlot == null || !currentSlot.hasItem()) {
			return ItemStack.EMPTY;
		}
		if (slotIndex >= 11 && slotIndex <= 26) {
			ItemStack stack = currentSlot.getItem().copy();
			// Output Slots: require per-element EMC affordability
			ElementalValue itemElements = IEMCProxy.INSTANCE.getElementalValue(stack);
			if (itemElements.hasValue()) {
				stack.setCount(stack.getMaxStackSize());
				int itemsRoomFor = stack.getCount() - ItemHelper.simulateFit(player.getInventory().items, stack);
				itemsRoomFor = transmutationInventory.getMaxAffordableCount(itemElements, itemsRoomFor);
				if (itemsRoomFor <= 0) {
					return ItemStack.EMPTY;
				}
				if (transmutationInventory.isServer()) {
					transmutationInventory.removeElementalEmc(itemElements, itemsRoomFor);
				}
				stack.setCount(itemsRoomFor);
				ItemHandlerHelper.insertItemStacked(player.getCapability(ItemHandler.ENTITY), stack, false);
			}
		} else if (slotIndex > 26) {
			ItemStack slotStack = currentSlot.getItem();
			ItemStack stackToInsert = slotStack;
			if (stackToInsert.getCapability(PECapabilities.EMC_HOLDER_ITEM_CAPABILITY) != null) {
				//We are in the main inventory or the hot bar and are handling an item that can store EMC
				//Start by trying to insert it into the input slots, first attempting to stack with other items
				stackToInsert = insertItem(inputSlots, stackToInsert, true);
				if (slotStack.getCount() == stackToInsert.getCount()) {
					//Then as long as if we still have the same number of items (failed to insert), try to insert it into the input slots allowing for empty items
					stackToInsert = insertItem(inputSlots, stackToInsert, false);
				}
				if (slotStack.getCount() != stackToInsert.getCount()) {
					return transferSuccess(currentSlot, player, slotStack, stackToInsert);
				}
			}
			//Else if we failed to do that also, transfer to the learn slot if the item has elemental EMC
			ElementalValue sellElements = IEMCProxy.INSTANCE.getElementalSellValue(stackToInsert);
			if (sellElements.hasValue() || stackToInsert.getItem() instanceof Tome) {
				if (transmutationInventory.isServer()) {
					transmutationInventory.handleKnowledge(stackToInsert);
					transmutationInventory.addElementalEmc(sellElements, stackToInsert.getCount());
				}
				currentSlot.set(ItemStack.EMPTY);
			}
		}
		return ItemStack.EMPTY;
	}

	@Override
	public void clickPostValidate(int slotIndex, int dragType, @NotNull ClickType clickType, @NotNull Player player) {
		if (player.level().isClientSide && transmutationInventory.getHandlerForSlot(slotIndex) == transmutationInventory.outputs) {
			Slot slot = tryGetSlot(slotIndex);
			if (slot != null) {
				PacketDistributor.sendToServer(new SearchUpdatePKT(transmutationInventory.getIndexFromSlot(slotIndex), slot.getItem()));
			}
		}
		super.clickPostValidate(slotIndex, dragType, clickType, player);
	}

	@Override
	public boolean canDragTo(@NotNull Slot slot) {
		return !(slot instanceof SlotConsume || slot instanceof SlotUnlearn || slot instanceof SlotInput || slot instanceof SlotLock || slot instanceof SlotOutput);
	}
}