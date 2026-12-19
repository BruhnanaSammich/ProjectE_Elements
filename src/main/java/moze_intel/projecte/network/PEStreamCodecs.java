package moze_intel.projecte.network;

import io.netty.buffer.ByteBuf;
import java.math.BigInteger;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.IntFunction;
import moze_intel.projecte.api.emc.PEElement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

public final class PEStreamCodecs {

	private PEStreamCodecs() {
	}

	public static final StreamCodec<ByteBuf, BigInteger> EMC_VALUE = ByteBufCodecs.STRING_UTF8.map(
			emc -> emc.isEmpty() ? BigInteger.ZERO : new BigInteger(emc),
			BigInteger::toString
	);

	public static final StreamCodec<ByteBuf, Map<PEElement, BigInteger>> ELEMENTAL_EMC_MAP = new StreamCodec<>() {
		@NotNull
		@Override
		public Map<PEElement, BigInteger> decode(@NotNull ByteBuf buf) {
			int mask = buf.readUnsignedByte();
			if (mask == 0) {
				return Collections.emptyMap();
			}
			EnumMap<PEElement, BigInteger> map = new EnumMap<>(PEElement.class);
			for (int i = 0; i < PEElement.COUNT; i++) {
				if ((mask & (1 << i)) != 0) {
					BigInteger val = EMC_VALUE.decode(buf);
					if (val.signum() > 0) {
						map.put(PEElement.VALUES[i], val);
					}
				}
			}
			return map;
		}

		@Override
		public void encode(@NotNull ByteBuf buf, @NotNull Map<PEElement, BigInteger> map) {
			int mask = 0;
			for (int i = 0; i < PEElement.COUNT; i++) {
				BigInteger val = map.getOrDefault(PEElement.VALUES[i], BigInteger.ZERO);
				if (val != null && val.signum() > 0) {
					mask |= (1 << i);
				}
			}
			buf.writeByte(mask);
			if (mask != 0) {
				for (int i = 0; i < PEElement.COUNT; i++) {
					if ((mask & (1 << i)) != 0) {
						EMC_VALUE.encode(buf, map.get(PEElement.VALUES[i]));
					}
				}
			}
		}
	};

	public static final StreamCodec<ByteBuf, InteractionHand> INTERACTION_HAND = ByteBufCodecs.BOOL.map(
			bool -> bool ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND,
			hand -> hand == InteractionHand.MAIN_HAND
	);

	public static final StreamCodec<ByteBuf, Vec3> VEC_3 = StreamCodec.composite(
			ByteBufCodecs.DOUBLE, Vec3::x,
			ByteBufCodecs.DOUBLE, Vec3::y,
			ByteBufCodecs.DOUBLE, Vec3::z,
			Vec3::new
	);

	public static StreamCodec<RegistryFriendlyByteBuf, ItemStackHandler> handlerStreamCodec(int handlerSize) {
		return new StreamCodec<>() {
			@Override
			public void encode(@NotNull RegistryFriendlyByteBuf buffer, @NotNull ItemStackHandler handler) {
				for (int slot = 0; slot < handlerSize; slot++) {
					ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, handler.getStackInSlot(slot));
				}
			}

			@NotNull
			@Override
			public ItemStackHandler decode(@NotNull RegistryFriendlyByteBuf buffer) {
				ItemStackHandler locks = new ItemStackHandler(handlerSize);
				for (int slot = 0; slot < handlerSize; slot++) {
					locks.setStackInSlot(slot, ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer));
				}
				return locks;
			}
		};
	}

	public static <B extends ByteBuf, V> StreamCodec.CodecOperation<B, V, V[]> array(IntFunction<V[]> factory) {
		return codec -> array(factory, codec, Integer.MAX_VALUE);
	}

	public static <B extends ByteBuf, V> StreamCodec<B, V[]> array(IntFunction<V[]> factory, StreamCodec<? super B, V> codec, int maxSize) {
		return new StreamCodec<>() {
			@Override
			public V @NotNull[] decode(@NotNull B buffer) {
				V[] array = factory.apply(ByteBufCodecs.readCount(buffer, maxSize));
				for (int i = 0; i < array.length; i++) {
					array[i] = codec.decode(buffer);
				}
				return array;
			}

			@Override
			public void encode(@NotNull B buffer, V @NotNull[] array) {
				ByteBufCodecs.writeCount(buffer, array.length, maxSize);
				for (V v : array) {
					codec.encode(buffer, v);
				}
			}
		};
	}
}