package moze_intel.projecte.emc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.emc.ElementalValue;
import moze_intel.projecte.api.emc.PEElement;
import moze_intel.projecte.api.nss.NSSFluid;
import moze_intel.projecte.api.nss.NSSItem;
import moze_intel.projecte.api.nss.NormalizedSimpleStack;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.common.Tags;
import org.apache.commons.math3.fraction.BigFraction;
import org.jetbrains.annotations.NotNull;

/**
 * Defines base elemental weight distributions for items, tags, and fluids before recipe propagation.
 * Items can have one or multiple {@link PEElement}s; crafted items inherit and combine the elements of their ingredients.
 */
public final class ElementalDefaults {

	private record TagRule(TagKey<Item> tag, int[] weights) {
	}

	private static final int[] PURE_LIFE = weights(PEElement.LIFE, 1);
	private static final int[] PURE_DEATH = weights(PEElement.DEATH, 1);
	private static final int[] PURE_EARTH = weights(PEElement.EARTH, 1);
	private static final int[] PURE_FIRE = weights(PEElement.FIRE, 1);
	private static final int[] PURE_MAGIC = weights(PEElement.MAGIC, 1);

	private static final int[] LIFE_DEATH = weights(PEElement.LIFE, 1, PEElement.DEATH, 1);
	private static final int[] LIFE_EARTH = weights(PEElement.LIFE, 1, PEElement.EARTH, 1);
	private static final int[] LIFE_FIRE = weights(PEElement.LIFE, 1, PEElement.FIRE, 1);
	private static final int[] LIFE_FIRE_GLOW = weights(PEElement.LIFE, 3, PEElement.FIRE, 1);
	private static final int[] LIFE_MAGIC = weights(PEElement.LIFE, 1, PEElement.MAGIC, 1);

	private static final int[] DEATH_FIRE = weights(PEElement.DEATH, 1, PEElement.FIRE, 1);
	private static final int[] DEATH_MAGIC = weights(PEElement.DEATH, 1, PEElement.MAGIC, 1);
	private static final int[] EARTH_DEATH = weights(PEElement.EARTH, 1, PEElement.DEATH, 1);

	private static final int[] EARTH_FIRE = weights(PEElement.EARTH, 1, PEElement.FIRE, 1);
	private static final int[] COAL_WEIGHTS = weights(PEElement.EARTH, 1, PEElement.FIRE, 3);
	private static final int[] MAGMA_WEIGHTS = weights(PEElement.EARTH, 1, PEElement.FIRE, 3);

	private static final int[] EARTH_MAGIC = weights(PEElement.EARTH, 1, PEElement.MAGIC, 1);
	private static final int[] GEM_EARTH_MAGIC = weights(PEElement.EARTH, 3, PEElement.MAGIC, 1);
	private static final int[] LAPIS_WEIGHTS = weights(PEElement.EARTH, 1, PEElement.MAGIC, 3);

	private static final int[] FIRE_MAGIC = weights(PEElement.FIRE, 1, PEElement.MAGIC, 1);
	private static final int[] NETHER_STAR_WEIGHTS = weights(PEElement.DEATH, 2, PEElement.FIRE, 1, PEElement.MAGIC, 1);
	private static final int[] DRAGON_EGG_WEIGHTS = weights(PEElement.LIFE, 1, PEElement.DEATH, 1, PEElement.MAGIC, 2);

	private static final Map<ResourceLocation, int[]> ITEM_WEIGHTS = new HashMap<>();
	private static final Map<ResourceLocation, int[]> TAG_WEIGHTS = new HashMap<>();
	private static final Map<NormalizedSimpleStack, ElementalValue> CUSTOM_EXACT_VALUES = new HashMap<>();
	private static final List<TagRule> TAG_RULES = new ArrayList<>();

	private static boolean initialized = false;

	private ElementalDefaults() {
	}

	private static int[] weights(PEElement e1, int w1) {
		int[] arr = new int[PEElement.COUNT];
		arr[e1.ordinal()] = w1;
		return arr;
	}

	private static int[] weights(PEElement e1, int w1, PEElement e2, int w2) {
		int[] arr = new int[PEElement.COUNT];
		arr[e1.ordinal()] = w1;
		arr[e2.ordinal()] = w2;
		return arr;
	}

	private static int[] weights(PEElement e1, int w1, PEElement e2, int w2, PEElement e3, int w3) {
		int[] arr = new int[PEElement.COUNT];
		arr[e1.ordinal()] = w1;
		arr[e2.ordinal()] = w2;
		arr[e3.ordinal()] = w3;
		return arr;
	}

	private static void registerItem(ItemLike item, int[] weightProfile) {
		ResourceLocation id = BuiltInRegistries.ITEM.getKey(item.asItem());
		ITEM_WEIGHTS.put(id, weightProfile);
	}

	private static void registerItems(int[] weightProfile, ItemLike... items) {
		for (ItemLike item : items) {
			registerItem(item, weightProfile);
		}
	}

	private static void registerTag(TagKey<Item> tag, int[] weightProfile) {
		TAG_WEIGHTS.put(tag.location(), weightProfile);
		TAG_RULES.add(new TagRule(tag, weightProfile));
	}

	/**
	 * Registers a custom explicit {@link ElementalValue} for a given {@link NormalizedSimpleStack}.
	 */
	public static synchronized void registerCustomElementalValue(@NotNull NormalizedSimpleStack stack, @NotNull ElementalValue value) {
		ensureInitialized();
		if (value.isEmpty()) {
			CUSTOM_EXACT_VALUES.remove(stack);
		} else {
			CUSTOM_EXACT_VALUES.put(stack, value);
		}
	}

	/**
	 * Registers custom elemental weight ratios for a specific item.
	 */
	public static synchronized void registerItemWeights(@NotNull ItemLike item, @NotNull ElementalValue weights) {
		ensureInitialized();
		int[] arr = new int[PEElement.COUNT];
		for (int i = 0; i < PEElement.COUNT; i++) {
			arr[i] = (int) Math.min(Integer.MAX_VALUE, weights.getValue(PEElement.VALUES[i]));
		}
		registerItem(item, arr);
	}

	private static synchronized void ensureInitialized() {
		if (initialized) {
			return;
		}
		initialized = true;

		// =====================================================================
		// 1. LIFE: Plants, crops, wood, flora, fungi, peaceful animal products
		// =====================================================================
		registerItems(PURE_LIFE,
				Items.CACTUS, Items.VINE, Items.MOSS_BLOCK, Items.PINK_PETALS,
				Items.LILY_PAD, Items.SMALL_DRIPLEAF, Items.BIG_DRIPLEAF,
				Items.RED_MUSHROOM, Items.BROWN_MUSHROOM, Items.SUGAR_CANE, Items.BAMBOO,
				Items.SHORT_GRASS, Items.TALL_GRASS, Items.FERN, Items.LARGE_FERN,
				Items.SEAGRASS, Items.KELP, Items.SEA_PICKLE, Items.SPONGE,
				Items.SPORE_BLOSSOM, Items.MANGROVE_ROOTS, Items.HANGING_ROOTS,
				Items.TUBE_CORAL_BLOCK, Items.BRAIN_CORAL_BLOCK, Items.BUBBLE_CORAL_BLOCK, Items.HORN_CORAL_BLOCK,
				Items.TUBE_CORAL_FAN, Items.BRAIN_CORAL_FAN, Items.BUBBLE_CORAL_FAN, Items.HORN_CORAL_FAN,
				Items.TUBE_CORAL, Items.BRAIN_CORAL, Items.BUBBLE_CORAL, Items.HORN_CORAL,
				Items.MELON_SLICE, Items.SWEET_BERRIES, Items.APPLE, Items.CARROT, Items.POTATO, Items.BEETROOT,
				Items.WHEAT, Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS, Items.MELON_SEEDS, Items.PUMPKIN_SEEDS,
				Items.TORCHFLOWER_SEEDS, Items.TORCHFLOWER, Items.PITCHER_POD, Items.PITCHER_PLANT,
				Items.PUMPKIN, Items.CARVED_PUMPKIN, Items.COCOA_BEANS,
				Items.HONEY_BOTTLE, Items.HONEYCOMB, Items.EGG, Items.TURTLE_EGG, Items.SNIFFER_EGG,
				Items.TURTLE_SCUTE, Items.ARMADILLO_SCUTE, Items.GOAT_HORN, Items.MILK_BUCKET
		);

		// =====================================================================
		// 2. DEATH: Undead & hostile mob drops, bones, skulls, decay
		// =====================================================================
		registerItems(PURE_DEATH,
				Items.ROTTEN_FLESH, Items.BONE, Items.BONE_MEAL, Items.BONE_BLOCK,
				Items.STRING, Items.COBWEB, Items.SPIDER_EYE, Items.PHANTOM_MEMBRANE,
				Items.SKELETON_SKULL, Items.WITHER_SKELETON_SKULL, Items.ZOMBIE_HEAD, Items.CREEPER_HEAD, Items.PIGLIN_HEAD,
				Items.DEAD_BUSH,
				Items.DEAD_TUBE_CORAL_BLOCK, Items.DEAD_BRAIN_CORAL_BLOCK, Items.DEAD_BUBBLE_CORAL_BLOCK, Items.DEAD_FIRE_CORAL_BLOCK, Items.DEAD_HORN_CORAL_BLOCK,
				Items.DEAD_TUBE_CORAL_FAN, Items.DEAD_BRAIN_CORAL_FAN, Items.DEAD_BUBBLE_CORAL_FAN, Items.DEAD_FIRE_CORAL_FAN, Items.DEAD_HORN_CORAL_FAN,
				Items.DEAD_TUBE_CORAL, Items.DEAD_BRAIN_CORAL, Items.DEAD_BUBBLE_CORAL, Items.DEAD_FIRE_CORAL, Items.DEAD_HORN_CORAL
		);

		// =====================================================================
		// 3. EARTH: Stone, soil, sand, gravel, clay, ores, base metals
		// =====================================================================
		registerItems(PURE_EARTH,
				Items.COBBLESTONE, Items.STONE, Items.GRANITE, Items.DIORITE, Items.ANDESITE,
				Items.POINTED_DRIPSTONE, Items.DRIPSTONE_BLOCK, Items.COBBLED_DEEPSLATE, Items.DEEPSLATE,
				Items.TUFF, Items.CALCITE, Items.DIRT, Items.COARSE_DIRT, Items.ROOTED_DIRT, Items.MUD,
				Items.SAND, Items.RED_SAND, Items.GRAVEL, Items.FLINT, Items.CLAY_BALL, Items.CLAY,
				Items.SNOW, Items.SNOWBALL, Items.SNOW_BLOCK, Items.ICE, Items.PACKED_ICE, Items.BLUE_ICE,
				Items.OBSIDIAN, Items.PRISMARINE_SHARD,
				Items.IRON_INGOT, Items.COPPER_INGOT, Items.GOLD_INGOT,
				Items.RAW_IRON, Items.RAW_COPPER, Items.RAW_GOLD
		);

		// =====================================================================
		// 4. Multi-Element Base Items: LIFE + DEATH (Raw meats, fish, animal drops, blighted crops)
		// =====================================================================
		registerItems(LIFE_DEATH,
				Items.PORKCHOP, Items.BEEF, Items.CHICKEN, Items.RABBIT, Items.MUTTON,
				Items.COD, Items.SALMON, Items.TROPICAL_FISH, Items.PUFFERFISH,
				Items.FEATHER, Items.RABBIT_HIDE, Items.LEATHER, Items.INK_SAC, Items.SLIME_BALL,
				Items.POISONOUS_POTATO, Items.SADDLE
		);

		// =====================================================================
		// 5. Multi-Element Base Items: LIFE + EARTH (Fossil/mineralized shells, grassy earth)
		// =====================================================================
		registerItems(LIFE_EARTH,
				Items.NAUTILUS_SHELL, Items.GRASS_BLOCK, Items.PODZOL, Items.MYCELIUM
		);

		// =====================================================================
		// 6. Multi-Element Base Items: LIFE + FIRE (Nether crimson flora, fire coral, bioluminescence)
		// =====================================================================
		registerItems(LIFE_FIRE,
				Items.NETHER_WART, Items.NETHER_WART_BLOCK, Items.NETHER_SPROUTS,
				Items.CRIMSON_ROOTS, Items.CRIMSON_FUNGUS, Items.WEEPING_VINES,
				Items.FIRE_CORAL_BLOCK, Items.FIRE_CORAL_FAN, Items.FIRE_CORAL
		);
		registerItems(LIFE_FIRE_GLOW,
				Items.GLOW_BERRIES, Items.GLOW_LICHEN
		);

		// =====================================================================
		// 7. Multi-Element Base Items: LIFE + MAGIC (End flora, warped flora, brewing animal reagents)
		// =====================================================================
		registerItems(LIFE_MAGIC,
				Items.CHORUS_PLANT, Items.CHORUS_FLOWER, Items.CHORUS_FRUIT,
				Items.WARPED_ROOTS, Items.WARPED_FUNGUS, Items.WARPED_WART_BLOCK, Items.TWISTING_VINES,
				Items.RABBIT_FOOT
		);

		// =====================================================================
		// 8. Multi-Element Base Items: DEATH + FIRE (Blaze, gunpowder)
		// =====================================================================
		registerItems(DEATH_FIRE,
				Items.BLAZE_ROD, Items.BLAZE_POWDER, Items.GUNPOWDER
		);

		// =====================================================================
		// 9. Multi-Element Base Items: DEATH + MAGIC (End/Nether/Sculk mob drops & relics)
		// =====================================================================
		registerItems(DEATH_MAGIC,
				Items.ENDER_PEARL, Items.SHULKER_SHELL, Items.GHAST_TEAR, Items.BREEZE_ROD,
				Items.SCULK, Items.SCULK_VEIN, Items.SCULK_CATALYST, Items.SCULK_SHRIEKER, Items.SCULK_SENSOR,
				Items.ECHO_SHARD, Items.DISC_FRAGMENT_5, Items.DRAGON_BREATH
		);

		// =====================================================================
		// 10. Multi-Element Base Items: EARTH + DEATH (Soul sand/soil)
		// =====================================================================
		registerItems(EARTH_DEATH,
				Items.SOUL_SAND, Items.SOUL_SOIL
		);

		// =====================================================================
		// 11. Multi-Element Base Items: EARTH + FIRE (Fuels, Nether stone/minerals)
		// =====================================================================
		registerItems(COAL_WEIGHTS, Items.COAL, Items.CHARCOAL);
		registerItems(MAGMA_WEIGHTS, Items.MAGMA_BLOCK, Items.LAVA_BUCKET);
		registerItems(EARTH_FIRE,
				Items.NETHERRACK, Items.BASALT, Items.BLACKSTONE,
				Items.QUARTZ, Items.NETHERITE_SCRAP
		);

		// =====================================================================
		// 12. Multi-Element Base Items: EARTH + MAGIC (Precious gems, End stone, enchanting/relics)
		// =====================================================================
		registerItems(LAPIS_WEIGHTS, Items.LAPIS_LAZULI);
		registerItems(GEM_EARTH_MAGIC, Items.DIAMOND, Items.EMERALD);
		registerItems(EARTH_MAGIC,
				Items.AMETHYST_SHARD, Items.END_STONE, Items.CRYING_OBSIDIAN, Items.PRISMARINE_CRYSTALS,
				Items.TRIDENT, Items.HEART_OF_THE_SEA, Items.HEAVY_CORE,
				Items.NAME_TAG, Items.FILLED_MAP,
				Items.PIGLIN_BANNER_PATTERN, Items.FLOW_BANNER_PATTERN, Items.GUSTER_BANNER_PATTERN,
				Items.MUSIC_DISC_CREATOR, Items.MUSIC_DISC_CREATOR_MUSIC_BOX, Items.MUSIC_DISC_OTHERSIDE,
				Items.MUSIC_DISC_PIGSTEP, Items.MUSIC_DISC_PRECIPICE, Items.MUSIC_DISC_RELIC,
				Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE,
				Items.EYE_ARMOR_TRIM_SMITHING_TEMPLATE, Items.SENTRY_ARMOR_TRIM_SMITHING_TEMPLATE,
				Items.DUNE_ARMOR_TRIM_SMITHING_TEMPLATE, Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE,
				Items.WILD_ARMOR_TRIM_SMITHING_TEMPLATE, Items.SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE,
				Items.TIDE_ARMOR_TRIM_SMITHING_TEMPLATE, Items.WARD_ARMOR_TRIM_SMITHING_TEMPLATE,
				Items.SPIRE_ARMOR_TRIM_SMITHING_TEMPLATE, Items.COAST_ARMOR_TRIM_SMITHING_TEMPLATE,
				Items.RIB_ARMOR_TRIM_SMITHING_TEMPLATE, Items.WAYFINDER_ARMOR_TRIM_SMITHING_TEMPLATE,
				Items.SHAPER_ARMOR_TRIM_SMITHING_TEMPLATE, Items.HOST_ARMOR_TRIM_SMITHING_TEMPLATE,
				Items.RAISER_ARMOR_TRIM_SMITHING_TEMPLATE, Items.SNOUT_ARMOR_TRIM_SMITHING_TEMPLATE,
				Items.FLOW_ARMOR_TRIM_SMITHING_TEMPLATE, Items.BOLT_ARMOR_TRIM_SMITHING_TEMPLATE
		);

		// =====================================================================
		// 13. Multi-Element Base Items: FIRE + MAGIC (Redstone, Glowstone)
		// =====================================================================
		registerItems(FIRE_MAGIC, Items.REDSTONE, Items.GLOWSTONE_DUST);

		// =====================================================================
		// 14. 3-Element Apex Items
		// =====================================================================
		registerItems(NETHER_STAR_WEIGHTS, Items.NETHER_STAR);
		registerItems(DRAGON_EGG_WEIGHTS, Items.DRAGON_EGG);

		// =====================================================================
		// 15. Tag Rules (checked in priority order for tags and modded items)
		// =====================================================================
		// Specific multi-element tags first
		registerTag(Tags.Items.NETHER_STARS, NETHER_STAR_WEIGHTS);
		registerTag(Tags.Items.RODS_BLAZE, DEATH_FIRE);
		registerTag(Tags.Items.RODS_BREEZE, DEATH_MAGIC);
		registerTag(Tags.Items.ENDER_PEARLS, DEATH_MAGIC);
		registerTag(ItemTags.CREEPER_DROP_MUSIC_DISCS, DEATH_MAGIC);
		registerTag(Tags.Items.CROPS_NETHER_WART, LIFE_FIRE);
		registerTag(Tags.Items.DUSTS_REDSTONE, FIRE_MAGIC);
		registerTag(Tags.Items.DUSTS_GLOWSTONE, FIRE_MAGIC);
		registerTag(Tags.Items.GEMS_QUARTZ, EARTH_FIRE);
		registerTag(Tags.Items.GEMS_LAPIS, LAPIS_WEIGHTS);
		registerTag(Tags.Items.GEMS_AMETHYST, EARTH_MAGIC);
		registerTag(Tags.Items.GEMS_DIAMOND, GEM_EARTH_MAGIC);
		registerTag(Tags.Items.GEMS_EMERALD, GEM_EARTH_MAGIC);
		registerTag(Tags.Items.GEMS, GEM_EARTH_MAGIC);
		registerTag(ItemTags.TRIM_TEMPLATES, EARTH_MAGIC);
		registerTag(Tags.Items.FOODS_RAW_MEAT, LIFE_DEATH);
		registerTag(Tags.Items.FOODS_RAW_FISH, LIFE_DEATH);
		registerTag(Tags.Items.FEATHERS, LIFE_DEATH);
		registerTag(Tags.Items.LEATHERS, LIFE_DEATH);
		registerTag(Tags.Items.SLIME_BALLS, LIFE_DEATH);

		// Pure Death tags
		registerTag(Tags.Items.BONES, PURE_DEATH);
		registerTag(ItemTags.SKULLS, PURE_DEATH);
		registerTag(Tags.Items.STRINGS, PURE_DEATH);
		registerTag(Tags.Items.GUNPOWDERS, DEATH_FIRE);

		// Pure Life tags
		registerTag(ItemTags.LOGS, PURE_LIFE);
		registerTag(ItemTags.PLANKS, PURE_LIFE);
		registerTag(ItemTags.SAPLINGS, PURE_LIFE);
		registerTag(ItemTags.LEAVES, PURE_LIFE);
		registerTag(Tags.Items.RODS_WOODEN, PURE_LIFE);
		registerTag(ItemTags.SMALL_FLOWERS, PURE_LIFE);
		registerTag(ItemTags.TALL_FLOWERS, PURE_LIFE);
		registerTag(ItemTags.FLOWERS, PURE_LIFE);
		registerTag(Tags.Items.SEEDS, PURE_LIFE);
		registerTag(Tags.Items.CROPS, PURE_LIFE);
		registerTag(Tags.Items.MUSHROOMS, PURE_LIFE);
		registerTag(Tags.Items.PUMPKINS, PURE_LIFE);
		registerTag(ItemTags.WOOL, PURE_LIFE);
		registerTag(Tags.Items.EGGS, PURE_LIFE);

		// Radioactive modded metals
		TAG_WEIGHTS.put(Tags.Items.INGOTS.location().withSuffix("/uranium"), EARTH_FIRE);
		TAG_WEIGHTS.put(Tags.Items.INGOTS.location().withSuffix("/cyanite"), EARTH_FIRE);

		// Pure Earth tags
		registerTag(Tags.Items.INGOTS, PURE_EARTH);
		registerTag(Tags.Items.NUGGETS, PURE_EARTH);
		registerTag(Tags.Items.RAW_MATERIALS, PURE_EARTH);
		registerTag(Tags.Items.ORES, PURE_EARTH);
		registerTag(Tags.Items.STONES, PURE_EARTH);
		registerTag(Tags.Items.COBBLESTONES, PURE_EARTH);
		registerTag(Tags.Items.SANDS, PURE_EARTH);
		registerTag(Tags.Items.GRAVELS, PURE_EARTH);
		registerTag(ItemTags.DECORATED_POT_SHERDS, PURE_EARTH);
	}

	@NotNull
	public static ElementalFraction getBaseElementalFraction(@NotNull NormalizedSimpleStack stack, @NotNull BigFraction totalEmc) {
		ensureInitialized();
		if (totalEmc.compareTo(BigFraction.ZERO) <= 0) {
			return ElementalFraction.ZERO;
		}
		ElementalValue customExact = CUSTOM_EXACT_VALUES.get(stack);
		if (customExact != null && !customExact.isEmpty()) {
			return ElementalFraction.fromElementalValue(customExact).normalizeToTotal(totalEmc);
		}
		int[] weights = resolveWeights(stack);
		return ElementalFraction.fromWeights(totalEmc, weights);
	}

	@NotNull
	public static ElementalValue getFallbackElementalValue(@NotNull ItemInfo info, long totalEmc) {
		if (totalEmc <= 0L) {
			return ElementalValue.ZERO;
		}
		return getBaseElementalFraction(info.toNSS(), new BigFraction(totalEmc)).toElementalValue();
	}

	private static int[] resolveWeights(@NotNull NormalizedSimpleStack stack) {
		if (stack instanceof NSSItem nssItem) {
			ResourceLocation id = nssItem.getResourceLocation();
			if (nssItem.representsTag()) {
				int[] tagMatch = TAG_WEIGHTS.get(id);
				if (tagMatch != null) {
					return tagMatch;
				}
				String path = id.getPath();
				if (path.startsWith("gems/")) {
					return GEM_EARTH_MAGIC;
				} else if (path.startsWith("ingots/") || path.startsWith("ores/") || path.startsWith("raw_materials/")) {
					return PURE_EARTH;
				} else if (path.startsWith("SEEDS") || path.startsWith("seeds/") || path.startsWith("crops/")) {
					return PURE_LIFE;
				}
				return PURE_EARTH;
			}
			int[] directMatch = ITEM_WEIGHTS.get(id);
			if (directMatch != null) {
				return directMatch;
			}
			Optional<Holder.Reference<Item>> holderOpt = BuiltInRegistries.ITEM.getHolder(id);
			if (holderOpt.isPresent()) {
				Holder.Reference<Item> holder = holderOpt.get();
				for (TagRule rule : TAG_RULES) {
					if (holder.is(rule.tag())) {
						return rule.weights();
					}
				}
			}
			return PURE_EARTH;
		} else if (stack instanceof NSSFluid nssFluid) {
			ResourceLocation id = nssFluid.getResourceLocation();
			if (id.equals(FluidTags.LAVA.location()) || id.getPath().contains("lava")) {
				return MAGMA_WEIGHTS;
			} else if (id.equals(Tags.Fluids.MILK.location()) || id.getPath().contains("milk")) {
				return PURE_LIFE;
			}
			return PURE_EARTH;
		}
		return PURE_EARTH;
	}
}
