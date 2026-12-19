package moze_intel.projecte.emc;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import moze_intel.projecte.api.emc.ElementalValue;
import moze_intel.projecte.api.emc.PEElement;
import moze_intel.projecte.impl.capability.KnowledgeImpl;
import moze_intel.projecte.impl.capability.KnowledgeImpl.KnowledgeAttachment;
import moze_intel.projecte.api.mapper.arithmetic.IValueArithmetic;
import moze_intel.projecte.api.mapper.collector.IExtendedMappingCollector;
import moze_intel.projecte.emc.arithmetic.HiddenBigFractionArithmetic;
import moze_intel.projecte.emc.collector.LongToBigFractionCollector;
import moze_intel.projecte.emc.generator.BigFractionToLongGenerator;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Items;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.apache.commons.math3.fraction.BigFraction;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(EphemeralTestServerProvider.class)
@DisplayName("Test Elemental EMC System")
class ElementalEMCTest {

	@Test
	@DisplayName("Test ElementalValue operations, scaling, and affordability")
	void testElementalValueOperations() {
		ElementalValue lifeAndDeath = ElementalValue.of(PEElement.LIFE, 32, PEElement.DEATH, 32);
		Assertions.assertEquals(64L, lifeAndDeath.getTotal());
		Assertions.assertEquals(2, lifeAndDeath.getElementCount());
		Assertions.assertEquals(32L, lifeAndDeath.getValue(PEElement.LIFE));
		Assertions.assertEquals(32L, lifeAndDeath.getValue(PEElement.DEATH));
		Assertions.assertEquals(0L, lifeAndDeath.getValue(PEElement.EARTH));

		ElementalValue earth = ElementalValue.of(PEElement.EARTH, 16);
		ElementalValue combined = lifeAndDeath.add(earth);
		Assertions.assertEquals(80L, combined.getTotal());
		Assertions.assertEquals(3, combined.getElementCount());
		Assertions.assertTrue(combined.canAfford(lifeAndDeath));
		Assertions.assertFalse(lifeAndDeath.canAfford(combined));

		// Proportional scaling preserves exact target total via Largest Remainder Method
		ElementalValue scaled = combined.scaleToTotal(41L);
		Assertions.assertEquals(41L, scaled.getTotal());
		Assertions.assertTrue(scaled.getValue(PEElement.LIFE) > 0);
		Assertions.assertTrue(scaled.getValue(PEElement.DEATH) > 0);
		Assertions.assertTrue(scaled.getValue(PEElement.EARTH) > 0);
	}

	@Test
	@DisplayName("Test ElementalValue Codec and StreamCodec round-trip")
	void testElementalValueSerialization() {
		ElementalValue original = ElementalValue.of(PEElement.LIFE, 128, PEElement.DEATH, 64, PEElement.MAGIC, 512);

		JsonElement json = ElementalValue.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
		ElementalValue decodedJson = ElementalValue.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		Assertions.assertEquals(original, decodedJson);

		ByteBuf buf = Unpooled.buffer();
		try {
			ElementalValue.STREAM_CODEC.encode(buf, original);
			ElementalValue decodedStream = ElementalValue.STREAM_CODEC.decode(buf);
			Assertions.assertEquals(original, decodedStream);
		} finally {
			buf.release();
		}
	}

	@Test
	@DisplayName("Test base elemental assignments for plants, mob drops, minerals, and hybrid items")
	void testBaseElementalDefaults(MinecraftServer server) {
		// Plants -> LIFE
		ElementalValue apple = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.APPLE), 128);
		Assertions.assertEquals(ElementalValue.of(PEElement.LIFE, 128), apple);

		ElementalValue oakLog = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.OAK_LOG), 32);
		Assertions.assertEquals(ElementalValue.of(PEElement.LIFE, 32), oakLog);

		// Mob drops -> DEATH
		ElementalValue rottenFlesh = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.ROTTEN_FLESH), 32);
		Assertions.assertEquals(ElementalValue.of(PEElement.DEATH, 32), rottenFlesh);

		ElementalValue bone = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.BONE), 144);
		Assertions.assertEquals(ElementalValue.of(PEElement.DEATH, 144), bone);

		// Stone & base metals -> EARTH
		ElementalValue cobble = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.COBBLESTONE), 1);
		Assertions.assertEquals(ElementalValue.of(PEElement.EARTH, 1), cobble);

		// Multi-element base items: Raw Beef (LIFE + DEATH), Blaze Rod (DEATH + FIRE), Nether Star (DEATH + FIRE + MAGIC)
		ElementalValue beef = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.BEEF), 64);
		Assertions.assertEquals(ElementalValue.of(PEElement.LIFE, 32, PEElement.DEATH, 32), beef);

		ElementalValue blazeRod = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.BLAZE_ROD), 1536);
		Assertions.assertEquals(ElementalValue.of(PEElement.DEATH, 768, PEElement.FIRE, 768), blazeRod);

		ElementalValue netherStar = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.NETHER_STAR), 139_264);
		Assertions.assertEquals(139_264L, netherStar.getTotal());
		Assertions.assertEquals(3, netherStar.getElementCount());
		Assertions.assertTrue(netherStar.hasElement(PEElement.DEATH));
		Assertions.assertTrue(netherStar.hasElement(PEElement.FIRE));
		Assertions.assertTrue(netherStar.hasElement(PEElement.MAGIC));
	}

	@Test
	@DisplayName("Test recipe propagation combining multiple elements across crafting steps")
	void testElementalGraphPropagation() {
		SimpleGraphMapper<String, BigFraction, IValueArithmetic<BigFraction>> mapper = new SimpleGraphMapper<>(new HiddenBigFractionArithmetic());
		IExtendedMappingCollector<String, Long, IValueArithmetic<BigFraction>> collector = new LongToBigFractionCollector<>(mapper);

		// Base items: log = 32 LIFE, cobblestone = 1 EARTH, bone = 144 DEATH, blaze_rod = 768 DEATH + 768 FIRE
		collector.setValueBefore("log", 32L);
		collector.setValueBefore("cobblestone", 1L);
		collector.setValueBefore("bone", 144L);
		collector.setValueBefore("blaze_rod", 1536L);

		// 1 log -> 4 planks (8 LIFE each)
		collector.addConversion(4, "planks", List.of("log"));
		// 2 planks -> 4 sticks (4 LIFE each)
		collector.addConversion(4, "stick", List.of("planks", "planks"));
		// 3 cobblestone + 2 stick -> 1 stone_pickaxe (3 EARTH + 8 LIFE = 11 total)
		collector.addConversion(1, "stone_pickaxe", List.of("cobblestone", "cobblestone", "cobblestone", "stick", "stick"));
		// 1 blaze_rod + 3 cobblestone -> 1 brewing_stand (768 DEATH + 768 FIRE + 3 EARTH = 1539 total)
		collector.addConversion(1, "brewing_stand", List.of("blaze_rod", "cobblestone", "cobblestone", "cobblestone"));

		Map<String, BigFraction> rawValues = mapper.generateValues();
		Object2LongMap<String> scalarValues = BigFractionToLongGenerator.convertValues(rawValues);
		Map<String, ElementalValue> elementalValues = ElementalGraphMapper.generateElementalValues(mapper, rawValues, (key, val) -> switch (key) {
			case "log" -> ElementalFraction.of(PEElement.LIFE, val);
			case "cobblestone" -> ElementalFraction.of(PEElement.EARTH, val);
			case "bone" -> ElementalFraction.of(PEElement.DEATH, val);
			case "blaze_rod" -> ElementalFraction.fromWeights(val, new int[]{0, 1, 0, 1, 0});
			default -> ElementalFraction.of(PEElement.EARTH, val);
		});

		Assertions.assertEquals(11L, scalarValues.getLong("stone_pickaxe"));
		ElementalValue pickaxeElements = elementalValues.get("stone_pickaxe");
		Assertions.assertEquals(ElementalValue.of(PEElement.LIFE, 8, PEElement.EARTH, 3), pickaxeElements);
		Assertions.assertEquals(11L, pickaxeElements.getTotal());

		Assertions.assertEquals(1539L, scalarValues.getLong("brewing_stand"));
		ElementalValue brewingStandElements = elementalValues.get("brewing_stand");
		Assertions.assertEquals(ElementalValue.of(PEElement.DEATH, 768, PEElement.EARTH, 3, PEElement.FIRE, 768), brewingStandElements);
		Assertions.assertEquals(1539L, brewingStandElements.getTotal());
	}

	@Test
	@DisplayName("Test per-element EMC storage prevents transmuting across different element categories (e.g. Dirt -> Seeds)")
	void testElementalTransmutationSeparation(MinecraftServer server) {
		IKnowledgeProvider provider = KnowledgeImpl.wrapAttachment(new KnowledgeAttachment());

		// Dirt = 1 EARTH, Wheat Seeds = 16 LIFE
		ElementalValue dirtValue = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.DIRT), 1);
		ElementalValue seedsValue = ElementalDefaults.getFallbackElementalValue(ItemInfo.fromItem(Items.WHEAT_SEEDS), 16);
		Assertions.assertEquals(ElementalValue.of(PEElement.EARTH, 1), dirtValue);
		Assertions.assertEquals(ElementalValue.of(PEElement.LIFE, 16), seedsValue);

		// Deposit 16 Dirt -> player has 16 EARTH and 0 LIFE
		provider.setElementalEmc(PEElement.EARTH, BigInteger.valueOf(16));
		Assertions.assertEquals(BigInteger.valueOf(16), provider.getElementalEmc(PEElement.EARTH));
		Assertions.assertEquals(BigInteger.ZERO, provider.getElementalEmc(PEElement.LIFE));

		ElementalValue availableAfterDirt = ElementalValue.of(
				provider.getElementalEmc(PEElement.LIFE).longValue(),
				provider.getElementalEmc(PEElement.DEATH).longValue(),
				provider.getElementalEmc(PEElement.EARTH).longValue(),
				provider.getElementalEmc(PEElement.FIRE).longValue(),
				provider.getElementalEmc(PEElement.MAGIC).longValue()
		);

		// Can afford up to 16 Dirt (EARTH), but CANNOT afford Wheat Seeds (requires 16 LIFE)
		Assertions.assertTrue(availableAfterDirt.canAfford(dirtValue.multiply(16)));
		Assertions.assertFalse(availableAfterDirt.canAfford(seedsValue));
	}
}
