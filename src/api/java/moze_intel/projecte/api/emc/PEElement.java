package moze_intel.projecte.api.emc;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import java.util.function.IntFunction;
import moze_intel.projecte.api.ProjectEAPI;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNull;

/**
 * Represents the fundamental elemental aspects of EMC that items can possess.
 */
public enum PEElement implements StringRepresentable {
	/**
	 * Flora, crops, wood, living creatures, and organic vitality.
	 */
	LIFE("life", "Life", ChatFormatting.GREEN),
	/**
	 * Mob drops, bones, flesh, skulls, decay, and necrotic matter.
	 */
	DEATH("death", "Death", ChatFormatting.DARK_RED),
	/**
	 * Stone, soil, ores, metals, crystals, and physical matter.
	 */
	EARTH("earth", "Earth", ChatFormatting.GOLD),
	/**
	 * Fuel, heat, explosives, Nether materials, and energetic flux.
	 */
	FIRE("fire", "Fire", ChatFormatting.RED),
	/**
	 * Arcane reagents, enchanting, End materials, soul/sculk, and mystic power.
	 */
	MAGIC("magic", "Magic", ChatFormatting.LIGHT_PURPLE);

	public static final PEElement[] VALUES = values();
	public static final int COUNT = VALUES.length;

	public static final IntFunction<PEElement> BY_ID = ByIdMap.continuous(PEElement::ordinal, VALUES, ByIdMap.OutOfBoundsStrategy.WRAP);
	public static final Codec<PEElement> CODEC = StringRepresentable.fromEnum(() -> VALUES);
	public static final StreamCodec<ByteBuf, PEElement> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, PEElement::ordinal);

	private final String name;
	private final String defaultEnglishName;
	private final ChatFormatting color;
	private final String translationKey;

	PEElement(String name, String defaultEnglishName, ChatFormatting color) {
		this.name = name.toLowerCase(Locale.ROOT);
		this.defaultEnglishName = defaultEnglishName;
		this.color = color;
		this.translationKey = Util.makeDescriptionId("element", ResourceLocation.fromNamespaceAndPath(ProjectEAPI.PROJECTE_MODID, this.name));
	}

	@NotNull
	@Override
	public String getSerializedName() {
		return name;
	}

	@NotNull
	public String getDefaultEnglishName() {
		return defaultEnglishName;
	}

	@NotNull
	public ChatFormatting getColor() {
		return color;
	}

	@NotNull
	public String getTranslationKey() {
		return translationKey;
	}

	@NotNull
	public MutableComponent getDisplayName() {
		return Component.translatable(translationKey).withStyle(color);
	}
}
