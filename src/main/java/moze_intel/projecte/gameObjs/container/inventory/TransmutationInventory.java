package moze_intel.projecte.gameObjs.container.inventory;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.math.BigInteger;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider.TargetUpdateType;
import moze_intel.projecte.api.capabilities.PECapabilities;
import moze_intel.projecte.api.capabilities.block_entity.IEmcStorage.EmcAction;
import moze_intel.projecte.api.capabilities.item.IItemEmcHolder;
import moze_intel.projecte.api.emc.ElementalValue;
import moze_intel.projecte.api.emc.PEElement;
import moze_intel.projecte.api.event.PlayerAttemptLearnEvent;
import moze_intel.projecte.api.proxy.IEMCProxy;
import moze_intel.projecte.gameObjs.PETags;
import moze_intel.projecte.gameObjs.registries.PEItems;
import moze_intel.projecte.utils.MathUtils;
import moze_intel.projecte.utils.PlayerHelper;
import moze_intel.projecte.utils.text.SearchQueryParser;
import moze_intel.projecte.utils.text.SearchQueryParser.ISearchQuery;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import org.jetbrains.annotations.NotNull;

public class TransmutationInventory extends CombinedInvWrapper {

	public final Player player;
	public final IKnowledgeProvider provider;
	private final IItemHandlerModifiable inputLocks;
	private final IItemHandlerModifiable learning;
	public final IItemHandlerModifiable outputs;

	private static final int MAX_MATTER_DISPLAY = 12;
	private static final int MAX_FUEL_DISPLAY = 4;

	private static final int LOCK_INDEX = 8;
	private static final int FUEL_START = MAX_MATTER_DISPLAY;
	public int learnFlag = 0;
	public int unlearnFlag = 0;
	public ISearchQuery filter = ISearchQuery.INVALID;
	private int searchPage = 0;
	private boolean hasNextPage;
	private ElementalValue lastAvailableElements = ElementalValue.ZERO;

	public TransmutationInventory(Player player) {
		super((IItemHandlerModifiable) Objects.requireNonNull(player.getCapability(PECapabilities.KNOWLEDGE_CAPABILITY)).getInputAndLocks(),
				new ItemStackHandler(2), new ItemStackHandler(16));
		this.player = player;
		this.provider = Objects.requireNonNull(player.getCapability(PECapabilities.KNOWLEDGE_CAPABILITY));
		this.inputLocks = itemHandler[0];
		this.learning = itemHandler[1];
		this.outputs = itemHandler[2];
		if (isClient()) {
			//Update all targets so that we display the items to the player
			updateClientTargets(false);
		}
	}

	public boolean isServer() {
		return !isClient();
	}

	public boolean isClient() {
		return player.level().isClientSide;
	}

	/**
	 * @apiNote Call on server only
	 * @implNote The passed stack will not be directly modified by this method.
	 */
	public void handleKnowledge(ItemStack stack) {
		if (!stack.isEmpty()) {
			handleKnowledge(ItemInfo.fromStack(stack));
		}
	}

	/**
	 * @apiNote Call on server only
	 */
	public void handleKnowledge(ItemInfo info) {
		ItemInfo cleanedInfo = IEMCProxy.INSTANCE.getPersistentInfo(info);
		//Pass both stacks to the Attempt Learn Event in case a mod cares about the data component/damage difference when comparing
		if (!provider.hasKnowledge(cleanedInfo) && !NeoForge.EVENT_BUS.post(new PlayerAttemptLearnEvent(player, info, cleanedInfo)).isCanceled()) {
			if (provider.addKnowledge(cleanedInfo)) {
				//Only sync the knowledge changed if the provider successfully added it
				provider.syncKnowledgeChange((ServerPlayer) player, cleanedInfo, true);
			}
		}
	}

	/**
	 * @apiNote Call on client only
	 */
	public void itemLearned(ItemInfo learnedItem) {
		learnFlag = 300;
		unlearnFlag = 0;
		if (isServer()) {
			return;
		}
		ElementalValue learnedElements = IEMCProxy.INSTANCE.getElementalValue(learnedItem);
		if (learnedElements.isEmpty() || learnedItem.getItem().is(PEItems.TOME_OF_KNOWLEDGE.getKey())) {
			resetSearchPage();
			updateClientTargets(false);
		} else if (doesItemMatchFilter(learnedItem)) {
			ElementalValue available = getAvailableElementalValueClamped();
			if (available.canAfford(learnedElements)) {
				updateClientTargets(available);
			}
		}
	}

	/**
	 * @apiNote Call on server only
	 * @implNote The passed stack will not be directly modified by this method.
	 */
	public void handleUnlearn(ItemStack stack) {
		if (!stack.isEmpty()) {
			handleUnlearn(ItemInfo.fromStack(stack));
		}
	}

	/**
	 * @apiNote Call on server only
	 */
	public void handleUnlearn(ItemInfo info) {
		ItemInfo cleanedInfo = IEMCProxy.INSTANCE.getPersistentInfo(info);
		if (provider.hasKnowledge(cleanedInfo) && provider.removeKnowledge(cleanedInfo)) {
			//Only sync the knowledge changed if the provider successfully removed it
			provider.syncKnowledgeChange((ServerPlayer) player, cleanedInfo, false);
		}
	}

	/**
	 * @apiNote Call on client only
	 */
	public void itemUnlearned(ItemInfo unlearnedItem) {
		unlearnFlag = 300;
		learnFlag = 0;
		if (isServer()) {
			return;
		}
		ElementalValue unlearnedElements = IEMCProxy.INSTANCE.getElementalValue(unlearnedItem);
		if (unlearnedElements.isEmpty() || unlearnedItem.getItem().is(PEItems.TOME_OF_KNOWLEDGE.getKey())) {
			resetSearchPage();
			updateClientTargets(false);
		} else if (doesItemMatchFilter(unlearnedItem)) {
			updateClientTargets(false);
		}
	}

	/**
	 * @apiNote Call on client only
	 */
	public void checkForUpdates() {
		ElementalValue available = getAvailableElementalValueClamped();
		if (!areDisplayedTargetsAffordable(available)) {
			updateClientTargets(available);
		}
	}

	/**
	 * @apiNote Call on client only
	 */
	private boolean areDisplayedTargetsAffordable(ElementalValue available) {
		for (int i = 0, slots = outputs.getSlots(); i < slots; i++) {
			ItemStack stack = outputs.getStackInSlot(i);
			if (!stack.isEmpty()) {
				ElementalValue req = IEMCProxy.INSTANCE.getElementalValue(stack);
				if (!available.canAfford(req)) {
					return false;
				}
			}
		}
		return true;
	}

	public void updateClientTargets(boolean checkForEmcChange) {
		if (isClient()) {
			ElementalValue available = getAvailableElementalValueClamped();
			if (!checkForEmcChange || !lastAvailableElements.equals(available)) {
				updateClientTargets(available);
			}
		}
	}

	/**
	 * @apiNote Call on client only
	 */
	private void updateClientTargets(ElementalValue availableElements) {
		lastAvailableElements = availableElements;
		for (int i = 0, slots = outputs.getSlots(); i < slots; i++) {
			outputs.setStackInSlot(i, ItemStack.EMPTY);
		}
		record EmcData(ItemInfo info, ElementalValue elements) {
		}
		Predicate<EmcData> filterPredicate;
		ItemStack lockStack = inputLocks.getStackInSlot(LOCK_INDEX);
		int matterCounter = 0;
		int fuelCounter = 0;
		if (lockStack.isEmpty()) {
			filterPredicate = data -> data.elements().hasValue() && availableElements.canAfford(data.elements());
		} else {
			ItemInfo lockInfo = IEMCProxy.INSTANCE.getPersistentInfo(ItemInfo.fromStack(lockStack));
			ElementalValue reqElements = IEMCProxy.INSTANCE.getElementalValue(lockInfo);
			if (reqElements.isEmpty()) {
				filterPredicate = data -> data.elements().hasValue() && availableElements.canAfford(data.elements());
			} else if (!availableElements.canAfford(reqElements)) {
				// Filter to items the player can afford that also fit within the lock item's elemental profile
				filterPredicate = data -> data.elements().hasValue() && availableElements.canAfford(data.elements()) && reqElements.canAfford(data.elements());
			} else if (provider.hasKnowledge(lockInfo)) {
				if (lockInfo.getItem().is(PETags.Items.COLLECTOR_FUEL)) {
					outputs.setStackInSlot(FUEL_START + fuelCounter++, lockInfo.createStack());
				} else {
					outputs.setStackInSlot(matterCounter++, lockInfo.createStack());
				}
				filterPredicate = data -> {
					ElementalValue elem = data.elements();
					if (elem.hasValue() && availableElements.canAfford(elem) && reqElements.canAfford(elem)) {
						return !data.info().equals(lockInfo);
					}
					return false;
				};
			} else {
				filterPredicate = data -> data.elements().hasValue() && availableElements.canAfford(data.elements()) && reqElements.canAfford(data.elements());
			}
		}

		List<ItemInfo> knowledge = provider.getKnowledge().stream()
				.map(info -> new EmcData(info, IEMCProxy.INSTANCE.getElementalValue(info)))
				.filter(filterPredicate)
				.sorted(Comparator.comparing(EmcData::elements).reversed())
				.map(EmcData::info)
				.toList();

		int fuelPageCounter = 0;
		int matterPageCounter = 0;
		//Take into account if the lock is being displayed at the top of each page for how many fuel/matter fits on a singular page
		int desiredFuelPage = searchPage * (MAX_FUEL_DISPLAY - fuelCounter);
		int desiredMatterPage = searchPage * (MAX_MATTER_DISPLAY - matterCounter);
		hasNextPage = false;
		for (ItemInfo info : knowledge) {
			//Note: We can just check the tag, as we know it has an emc value
			if (info.getItem().is(PETags.Items.COLLECTOR_FUEL)) {
				if (fuelCounter < MAX_FUEL_DISPLAY) {
					if (doesItemMatchFilter(info)) {
						if (fuelPageCounter == desiredFuelPage) {
							outputs.setStackInSlot(FUEL_START + fuelCounter++, info.createStack());
						} else {
							fuelPageCounter++;
						}
					}
				} else {
					hasNextPage = true;
					if (matterCounter == MAX_MATTER_DISPLAY) {//We have all the fuel and matter that we need to display
						break;
					}
				}
			} else if (matterCounter < MAX_MATTER_DISPLAY) {
				if (doesItemMatchFilter(info)) {
					if (matterPageCounter == desiredMatterPage) {
						outputs.setStackInSlot(matterCounter++, info.createStack());
					} else {
						//Increment the page counter if the item would be in our filter
						matterPageCounter++;
					}
				}
			} else {
				hasNextPage = true;
				if (fuelCounter == MAX_FUEL_DISPLAY) {//We have all the fuel and matter that we need to display
					break;
				}
			}
		}
	}

	/**
	 * @apiNote Call on client only
	 */
	private boolean doesItemMatchFilter(ItemInfo info) {
		return filter.isInvalid() || filter.test(player.level(), player, info.createStack());
	}

	/**
	 * @apiNote Call on server only
	 */
	public void writeIntoOutputSlot(int slot, ItemStack item) {
		ElementalValue elementalValue = IEMCProxy.INSTANCE.getElementalValue(item);
		if (elementalValue.hasValue() && canAfford(elementalValue, 1) && provider.hasKnowledge(item)) {
			outputs.setStackInSlot(slot, item);
		} else {
			outputs.setStackInSlot(slot, ItemStack.EMPTY);
		}
	}

	/**
	 * @return Stored EMC for the given {@link PEElement} in the player's knowledge provider.
	 */
	public BigInteger getAvailableElementalEmc(@NotNull PEElement element) {
		return provider.getElementalEmc(element);
	}

	/**
	 * @return Stored EMC for the given {@link PEElement} clamped to {@link Long#MAX_VALUE}.
	 */
	public long getAvailableElementalEmcAsLong(@NotNull PEElement element) {
		return MathUtils.clampToLong(getAvailableElementalEmc(element));
	}

	/**
	 * @return An {@link ElementalValue} representing the player's available per-element EMC clamped to {@link Long#MAX_VALUE}.
	 */
	@NotNull
	public ElementalValue getAvailableElementalValueClamped() {
		long[] values = new long[PEElement.COUNT];
		for (PEElement element : PEElement.VALUES) {
			values[element.ordinal()] = getAvailableElementalEmcAsLong(element);
		}
		return ElementalValue.fromArray(values);
	}

	/**
	 * Checks whether the player has enough of every required element to craft {@code count} of an item with {@code required} elemental cost.
	 */
	public boolean canAfford(@NotNull ElementalValue required, int count) {
		if (required.isEmpty() || count <= 0) {
			return false;
		}
		if (count == 1) {
			return getAvailableElementalValueClamped().canAfford(required);
		}
		BigInteger factor = BigInteger.valueOf(count);
		for (PEElement element : PEElement.VALUES) {
			long req = required.getValue(element);
			if (req > 0L) {
				if (BigInteger.valueOf(req).multiply(factor).compareTo(getAvailableElementalEmc(element)) > 0) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Returns the maximum number of items (up to {@code maxCount}) the player can afford given {@code required} elemental cost per item.
	 */
	public int getMaxAffordableCount(@NotNull ElementalValue required, int maxCount) {
		if (required.isEmpty() || maxCount <= 0) {
			return 0;
		}
		int affordable = maxCount;
		for (PEElement element : PEElement.VALUES) {
			long req = required.getValue(element);
			if (req > 0L) {
				BigInteger avail = getAvailableElementalEmc(element);
				BigInteger maxForElem = avail.divide(BigInteger.valueOf(req));
				if (maxForElem.compareTo(BigInteger.valueOf(affordable)) < 0) {
					affordable = maxForElem.intValue();
					if (affordable <= 0) {
						return 0;
					}
				}
			}
		}
		return affordable;
	}

	/**
	 * @apiNote Call on server only
	 */
	public void addElementalEmc(@NotNull ElementalValue value, int count) {
		if (value.isEmpty() || count <= 0) {
			return;
		}
		BigInteger factor = BigInteger.valueOf(count);
		boolean changed = false;
		for (PEElement element : PEElement.VALUES) {
			long v = value.getValue(element);
			if (v > 0L) {
				BigInteger addAmount = BigInteger.valueOf(v).multiply(factor);
				provider.setElementalEmc(element, provider.getElementalEmc(element).add(addAmount));
				changed = true;
			}
		}
		if (changed) {
			provider.syncEmc((ServerPlayer) player);
			PlayerHelper.updateScore((ServerPlayer) player, PlayerHelper.SCOREBOARD_EMC, provider.getEmc());
		}
	}

	/**
	 * @apiNote Call on server only
	 */
	public void removeElementalEmc(@NotNull ElementalValue value, int count) {
		if (value.isEmpty() || count <= 0) {
			return;
		}
		BigInteger factor = BigInteger.valueOf(count);
		boolean changed = false;
		for (PEElement element : PEElement.VALUES) {
			long v = value.getValue(element);
			if (v > 0L) {
				BigInteger subAmount = BigInteger.valueOf(v).multiply(factor);
				BigInteger updated = provider.getElementalEmc(element).subtract(subAmount);
				if (updated.signum() < 0) {
					updated = BigInteger.ZERO;
				}
				provider.setElementalEmc(element, updated);
				changed = true;
			}
		}
		if (changed) {
			provider.syncEmc((ServerPlayer) player);
			PlayerHelper.updateScore((ServerPlayer) player, PlayerHelper.SCOREBOARD_EMC, provider.getEmc());
		}
	}

	/**
	 * @apiNote Call on server only
	 */
	public void addEmc(BigInteger value) {
		if (value.signum() == 0) {//value == 0
			//Optimization to not look at the items if nothing will happen anyway
			return;
		} else if (value.signum() == -1) {//value < 0
			//Make sure it is using the correct method so that it handles the klein stars properly
			removeEmc(value.negate());
			return;
		}
		IntList inputLocksChanged = new IntArrayList();
		//Start by trying to add it to the EMC items on the left
		for (int slotIndex = 0, slots = inputLocks.getSlots(); slotIndex < slots; slotIndex++) {
			if (slotIndex == LOCK_INDEX) {
				continue;
			}
			ItemStack stack = inputLocks.getStackInSlot(slotIndex);
			IItemEmcHolder emcHolder = stack.getCapability(PECapabilities.EMC_HOLDER_ITEM_CAPABILITY);
			if (emcHolder != null) {
				long shrunkenValue = MathUtils.clampToLong(value);
				long actualInserted = emcHolder.insertEmc(stack, shrunkenValue, EmcAction.EXECUTE);
				if (actualInserted > 0) {
					inputLocksChanged.add(slotIndex);
					value = value.subtract(BigInteger.valueOf(actualInserted));
					if (value.signum() == 0) {//value == 0
						//If we fit it all then sync the changes to the client and exit
						syncChangedSlots(inputLocksChanged, TargetUpdateType.ALL);
						return;
					}
				}
			}
		}
		syncChangedSlots(inputLocksChanged, TargetUpdateType.NONE);
		//Note: We act as if there is no "max" EMC for the player given we use a BigInteger
		// This means we don't have to try to put the overflow into the lock slot if there is an EMC storage item there
		updateEmcAndSync(provider.getEmc().add(value));
	}

	/**
	 * @apiNote Call on server only
	 */
	public void removeEmc(BigInteger value) {
		if (value.signum() == 0) {//value == 0
			//Optimization to not look at the items if nothing will happen anyway
			return;
		} else if (value.signum() == -1) {//value < 0
			//Make sure it is using the correct method so that it handles the klein stars properly
			addEmc(value.negate());
			return;
		}
		BigInteger currentEmc = provider.getEmc();
		//Note: We act as if there is no "max" EMC for the player given we use a BigInteger
		// This means we don't need to first try removing it from the lock slot as it will auto drain from the lock slot
		if (value.compareTo(currentEmc) > 0) {
			//Remove from provider first
			//This code runs first to simplify the logic
			//But it simulates removal first by extracting the amount from value and then removing that excess from items
			IntList inputLocksChanged = new IntArrayList();
			BigInteger toRemove = value.subtract(currentEmc);
			value = currentEmc;
			for (int slotIndex = 0, slots = inputLocks.getSlots(); slotIndex < slots; slotIndex++) {
				if (slotIndex == LOCK_INDEX) {
					continue;
				}
				ItemStack stack = inputLocks.getStackInSlot(slotIndex);
				IItemEmcHolder emcHolder = stack.getCapability(PECapabilities.EMC_HOLDER_ITEM_CAPABILITY);
				if (emcHolder != null) {
					long shrunkenToRemove = MathUtils.clampToLong(toRemove);
					long actualExtracted = emcHolder.extractEmc(stack, shrunkenToRemove, EmcAction.EXECUTE);
					if (actualExtracted > 0) {
						inputLocksChanged.add(slotIndex);
						toRemove = toRemove.subtract(BigInteger.valueOf(actualExtracted));
						if (toRemove.signum() == 0) {//toRemove == 0
							//The EMC that is being removed that the provider does not contain is satisfied by this IItemEMC
							//Remove it and then stop checking other input slots as we were able to provide all that was needed
							syncChangedSlots(inputLocksChanged, TargetUpdateType.IF_NEEDED);
							if (currentEmc.signum() == 1) {//currentEmc > 0
								updateEmcAndSync(BigInteger.ZERO);
							}
							return;
						}
					}
				}
			}
			//Sync the changed slots if any have changed
			syncChangedSlots(inputLocksChanged, TargetUpdateType.NONE);
		}
		updateEmcAndSync(currentEmc.subtract(value));
	}

	/**
	 * @apiNote Call on server only
	 */
	public void syncChangedSlots(IntList slotsChanged, TargetUpdateType updateTargets) {
		provider.syncInputAndLocks((ServerPlayer) player, slotsChanged, updateTargets);
	}

	/**
	 * @apiNote Call on server only
	 */
	private void updateEmcAndSync(BigInteger emc) {
		if (emc.signum() == -1) {//emc < 0
			//Clamp the emc, should never be less than zero but just in case make sure to fix it
			emc = BigInteger.ZERO;
		}
		provider.setEmc(emc);
		provider.syncEmc((ServerPlayer) player);
		PlayerHelper.updateScore((ServerPlayer) player, PlayerHelper.SCOREBOARD_EMC, emc);
	}

	public IItemHandlerModifiable getHandlerForSlot(int slot) {
		return super.getHandlerFromIndex(super.getIndexForSlot(slot));
	}

	public int getIndexFromSlot(int slot) {
		for (IItemHandlerModifiable h : itemHandler) {
			if (slot >= h.getSlots()) {
				slot -= h.getSlots();
			}
		}
		return slot;
	}

	/**
	 * @return EMC available from the Provider + any klein stars in the input slots clamped to max long.
	 */
	public long getAvailableEmcAsLong() {
		long emc = MathUtils.clampToLong(provider.getEmc());
		if (emc == Long.MAX_VALUE || inputLocks.getSlots() == 0) {
			//If we already are at max or somehow don't have any slots
			return emc;
		}
		long emcToMax = Long.MAX_VALUE - emc;
		for (int i = 0, slots = inputLocks.getSlots(); i < slots; i++) {
			if (i == LOCK_INDEX) {
				//Skip it even though this technically could add to available EMC.
				//This is because this case can only happen if the provider is already at max EMC
				continue;
			}
			ItemStack stack = inputLocks.getStackInSlot(i);
			IItemEmcHolder emcHolder = stack.getCapability(PECapabilities.EMC_HOLDER_ITEM_CAPABILITY);
			if (emcHolder != null) {
				long storedEmc = emcHolder.getStoredEmc(stack);
				if (storedEmc >= emcToMax) {
					return Long.MAX_VALUE;
				}
				emcToMax -= storedEmc;
			}
		}
		return Long.MAX_VALUE - emcToMax;
	}

	/**
	 * @return EMC available from the Provider + any klein stars in the input slots.
	 */
	public BigInteger getAvailableEmc() {
		BigInteger emc = provider.getEmc();
		for (int i = 0, slots = inputLocks.getSlots(); i < slots; i++) {
			if (i == LOCK_INDEX) {
				//Skip it even though this technically could add to available EMC.
				//This is because this case can only happen if the provider is already at max EMC
				continue;
			}
			ItemStack stack = inputLocks.getStackInSlot(i);
			IItemEmcHolder emcHolder = stack.getCapability(PECapabilities.EMC_HOLDER_ITEM_CAPABILITY);
			if (emcHolder != null) {
				emc = emc.add(BigInteger.valueOf(emcHolder.getStoredEmc(stack)));
			}
		}
		return emc;
	}

	public void updateFilter(String text) {
		String search = text.trim().toLowerCase(Locale.ROOT);
		ISearchQuery query = SearchQueryParser.parse(search);
		if (!filter.equals(query)) {
			filter = query;
			resetSearchPage();
			updateClientTargets(false);
		}
	}

	public boolean hasPreviousPage() {
		return searchPage > 0;
	}

	public boolean hasNextPage() {
		return hasNextPage;
	}

	private void resetSearchPage() {
		searchPage = 0;
	}

	public void previousPage() {
		if (hasPreviousPage()) {
			searchPage--;
			//TODO: Can we optimize updating the targets based on what are currently displaying? Probably not in a way that is worth it
			updateClientTargets(false);
		}
	}

	public void nextPage() {
		if (hasNextPage()) {
			searchPage++;
			//TODO: Can we optimize updating the targets based on what are currently displaying? Probably not in a way that is worth it
			updateClientTargets(false);
		}
	}
}