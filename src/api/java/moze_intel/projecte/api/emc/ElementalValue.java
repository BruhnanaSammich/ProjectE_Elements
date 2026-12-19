package moze_intel.projecte.api.emc;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import moze_intel.projecte.api.codec.IPECodecHelper;
import net.minecraft.network.VarLong;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

/**
 * Immutable multi-elemental EMC value container. Each item with EMC can have values across one or more {@link PEElement}s.
 */
public final class ElementalValue implements Comparable<ElementalValue> {

	public static final ElementalValue ZERO = new ElementalValue(new long[PEElement.COUNT]);

	private static final Codec<ElementalValue> MAP_CODEC = Codec.unboundedMap(PEElement.CODEC, IPECodecHelper.INSTANCE.nonNegativeLong())
			.xmap(ElementalValue::fromMap, ElementalValue::asMap);

	/**
	 * Codec supporting either an element map (e.g. {@code {"life": 16, "death": 16}}) or a single non-negative long (assigned to {@link PEElement#EARTH}).
	 */
	public static final Codec<ElementalValue> CODEC = Codec.either(MAP_CODEC, IPECodecHelper.INSTANCE.nonNegativeLong()).xmap(
			either -> either.map(Function.identity(), val -> of(PEElement.EARTH, val)),
			Either::left
	);

	/**
	 * Compact network stream codec: writes a 1-byte bitmask of non-zero elements followed by a VarLong for each non-zero element.
	 */
	public static final StreamCodec<ByteBuf, ElementalValue> STREAM_CODEC = new StreamCodec<>() {
		@NotNull
		@Override
		public ElementalValue decode(@NotNull ByteBuf buf) {
			int mask = buf.readUnsignedByte();
			if (mask == 0) {
				return ZERO;
			}
			long[] values = new long[PEElement.COUNT];
			for (int i = 0; i < PEElement.COUNT; i++) {
				if ((mask & (1 << i)) != 0) {
					values[i] = Math.max(0L, VarLong.read(buf));
				}
			}
			return fromTrustedArray(values);
		}

		@Override
		public void encode(@NotNull ByteBuf buf, @NotNull ElementalValue value) {
			int mask = 0;
			for (int i = 0; i < PEElement.COUNT; i++) {
				if (value.values[i] > 0) {
					mask |= (1 << i);
				}
			}
			buf.writeByte(mask);
			if (mask != 0) {
				for (int i = 0; i < PEElement.COUNT; i++) {
					if (value.values[i] > 0) {
						VarLong.write(buf, value.values[i]);
					}
				}
			}
		}
	};

	private final long[] values;
	private final long total;

	private ElementalValue(long[] values) {
		this.values = values;
		long sum = 0L;
		for (long v : values) {
			sum = saturatedAdd(sum, v);
		}
		this.total = sum;
	}

	private static long saturatedAdd(long a, long b) {
		long r = a + b;
		if (((a ^ r) & (b ^ r)) < 0L) {
			return Long.MAX_VALUE;
		}
		return r;
	}

	private static long saturatedMultiply(long a, long b) {
		if (a <= 0L || b <= 0L) {
			return 0L;
		}
		if (a > Long.MAX_VALUE / b) {
			return Long.MAX_VALUE;
		}
		return a * b;
	}

	@NotNull
	private static ElementalValue fromTrustedArray(long[] values) {
		boolean allZero = true;
		for (int i = 0; i < PEElement.COUNT; i++) {
			if (values[i] < 0L) {
				values[i] = 0L;
			} else if (values[i] > 0L) {
				allZero = false;
			}
		}
		return allZero ? ZERO : new ElementalValue(values);
	}

	@NotNull
	public static ElementalValue of(@NotNull PEElement element, @Range(from = 0, to = Long.MAX_VALUE) long value) {
		Objects.requireNonNull(element, "element");
		if (value <= 0L) {
			return ZERO;
		}
		long[] arr = new long[PEElement.COUNT];
		arr[element.ordinal()] = value;
		return new ElementalValue(arr);
	}

	@NotNull
	public static ElementalValue of(@NotNull PEElement e1, @Range(from = 0, to = Long.MAX_VALUE) long v1,
			@NotNull PEElement e2, @Range(from = 0, to = Long.MAX_VALUE) long v2) {
		Objects.requireNonNull(e1, "e1");
		Objects.requireNonNull(e2, "e2");
		long[] arr = new long[PEElement.COUNT];
		if (v1 > 0L) {
			arr[e1.ordinal()] = saturatedAdd(arr[e1.ordinal()], v1);
		}
		if (v2 > 0L) {
			arr[e2.ordinal()] = saturatedAdd(arr[e2.ordinal()], v2);
		}
		return fromTrustedArray(arr);
	}

	@NotNull
	public static ElementalValue of(@NotNull PEElement e1, @Range(from = 0, to = Long.MAX_VALUE) long v1,
			@NotNull PEElement e2, @Range(from = 0, to = Long.MAX_VALUE) long v2,
			@NotNull PEElement e3, @Range(from = 0, to = Long.MAX_VALUE) long v3) {
		Objects.requireNonNull(e1, "e1");
		Objects.requireNonNull(e2, "e2");
		Objects.requireNonNull(e3, "e3");
		long[] arr = new long[PEElement.COUNT];
		if (v1 > 0L) {
			arr[e1.ordinal()] = saturatedAdd(arr[e1.ordinal()], v1);
		}
		if (v2 > 0L) {
			arr[e2.ordinal()] = saturatedAdd(arr[e2.ordinal()], v2);
		}
		if (v3 > 0L) {
			arr[e3.ordinal()] = saturatedAdd(arr[e3.ordinal()], v3);
		}
		return fromTrustedArray(arr);
	}

	@NotNull
	public static ElementalValue of(@Range(from = 0, to = Long.MAX_VALUE) long life,
			@Range(from = 0, to = Long.MAX_VALUE) long death,
			@Range(from = 0, to = Long.MAX_VALUE) long earth,
			@Range(from = 0, to = Long.MAX_VALUE) long fire,
			@Range(from = 0, to = Long.MAX_VALUE) long magic) {
		long[] arr = new long[]{
				Math.max(0L, life),
				Math.max(0L, death),
				Math.max(0L, earth),
				Math.max(0L, fire),
				Math.max(0L, magic)
		};
		return fromTrustedArray(arr);
	}

	@NotNull
	public static ElementalValue fromArray(long[] rawValues) {
		Objects.requireNonNull(rawValues, "rawValues");
		long[] copy = new long[PEElement.COUNT];
		int len = Math.min(rawValues.length, PEElement.COUNT);
		for (int i = 0; i < len; i++) {
			copy[i] = Math.max(0L, rawValues[i]);
		}
		return fromTrustedArray(copy);
	}

	@NotNull
	public static ElementalValue fromMap(@NotNull Map<PEElement, Long> map) {
		if (map.isEmpty()) {
			return ZERO;
		}
		long[] arr = new long[PEElement.COUNT];
		for (Map.Entry<PEElement, Long> entry : map.entrySet()) {
			PEElement key = entry.getKey();
			Long val = entry.getValue();
			if (key != null && val != null && val > 0L) {
				arr[key.ordinal()] = saturatedAdd(arr[key.ordinal()], val);
			}
		}
		return fromTrustedArray(arr);
	}

	@NotNull
	public static Builder builder() {
		return new Builder();
	}

	@Range(from = 0, to = Long.MAX_VALUE)
	public long getValue(@NotNull PEElement element) {
		return values[element.ordinal()];
	}

	@Range(from = 0, to = Long.MAX_VALUE)
	public long getTotal() {
		return total;
	}

	public boolean isEmpty() {
		return total == 0L;
	}

	public boolean hasValue() {
		return total > 0L;
	}

	public boolean hasElement(@NotNull PEElement element) {
		return values[element.ordinal()] > 0L;
	}

	public int getElementCount() {
		int count = 0;
		for (long v : values) {
			if (v > 0L) {
				count++;
			}
		}
		return count;
	}

	/**
	 * Returns true if this elemental value has at least as much of every element as {@code required}.
	 */
	public boolean canAfford(@NotNull ElementalValue required) {
		for (int i = 0; i < PEElement.COUNT; i++) {
			if (this.values[i] < required.values[i]) {
				return false;
			}
		}
		return true;
	}

	@NotNull
	public Map<PEElement, Long> asMap() {
		if (isEmpty()) {
			return Collections.emptyMap();
		}
		EnumMap<PEElement, Long> map = new EnumMap<>(PEElement.class);
		for (PEElement element : PEElement.VALUES) {
			long v = values[element.ordinal()];
			if (v > 0L) {
				map.put(element, v);
			}
		}
		return Collections.unmodifiableMap(map);
	}

	@NotNull
	public ElementalValue add(@NotNull ElementalValue other) {
		if (other.isEmpty()) {
			return this;
		}
		if (this.isEmpty()) {
			return other;
		}
		long[] result = new long[PEElement.COUNT];
		for (int i = 0; i < PEElement.COUNT; i++) {
			result[i] = saturatedAdd(this.values[i], other.values[i]);
		}
		return new ElementalValue(result);
	}

	@NotNull
	public ElementalValue add(@NotNull PEElement element, @Range(from = 0, to = Long.MAX_VALUE) long amount) {
		if (amount <= 0L) {
			return this;
		}
		long[] result = Arrays.copyOf(this.values, PEElement.COUNT);
		int idx = element.ordinal();
		result[idx] = saturatedAdd(result[idx], amount);
		return new ElementalValue(result);
	}

	@NotNull
	public ElementalValue subtract(@NotNull ElementalValue other) {
		if (other.isEmpty() || this.isEmpty()) {
			return this;
		}
		long[] result = new long[PEElement.COUNT];
		for (int i = 0; i < PEElement.COUNT; i++) {
			result[i] = Math.max(0L, this.values[i] - other.values[i]);
		}
		return fromTrustedArray(result);
	}

	@NotNull
	public ElementalValue multiply(@Range(from = 0, to = Long.MAX_VALUE) long factor) {
		if (factor <= 0L || this.isEmpty()) {
			return ZERO;
		}
		if (factor == 1L) {
			return this;
		}
		long[] result = new long[PEElement.COUNT];
		for (int i = 0; i < PEElement.COUNT; i++) {
			result[i] = saturatedMultiply(this.values[i], factor);
		}
		return new ElementalValue(result);
	}

	@NotNull
	public ElementalValue divide(@Range(from = 1, to = Long.MAX_VALUE) long divisor) {
		if (divisor <= 0L) {
			throw new IllegalArgumentException("divisor must be > 0");
		}
		if (divisor == 1L || this.isEmpty()) {
			return this;
		}
		return scaleToTotal(this.total / divisor);
	}

	/**
	 * Scales the elemental values proportionally so that their sum equals {@code targetTotal}, using the Largest Remainder Method to preserve exact totals.
	 */
	@NotNull
	public ElementalValue scaleToTotal(@Range(from = 0, to = Long.MAX_VALUE) long targetTotal) {
		if (targetTotal <= 0L) {
			return ZERO;
		}
		if (this.total == targetTotal) {
			return this;
		}
		if (this.isEmpty()) {
			return of(PEElement.EARTH, targetTotal);
		}
		BigInteger bigTarget = BigInteger.valueOf(targetTotal);
		BigInteger bigTotal = BigInteger.valueOf(this.total);
		long[] scaled = new long[PEElement.COUNT];
		BigInteger[] remainders = new BigInteger[PEElement.COUNT];
		long currentSum = 0L;
		for (int i = 0; i < PEElement.COUNT; i++) {
			long v = this.values[i];
			if (v > 0L) {
				BigInteger[] divRem = BigInteger.valueOf(v).multiply(bigTarget).divideAndRemainder(bigTotal);
				long fl = divRem[0].longValue();
				scaled[i] = fl;
				remainders[i] = divRem[1];
				currentSum = saturatedAdd(currentSum, fl);
			} else {
				remainders[i] = BigInteger.ZERO;
			}
		}
		long diff = targetTotal - currentSum;
		while (diff > 0L) {
			int bestIdx = -1;
			BigInteger bestRem = BigInteger.ZERO;
			for (int i = 0; i < PEElement.COUNT; i++) {
				if (this.values[i] > 0L && remainders[i].compareTo(bestRem) > 0) {
					bestRem = remainders[i];
					bestIdx = i;
				}
			}
			if (bestIdx == -1) {
				for (int i = 0; i < PEElement.COUNT; i++) {
					if (this.values[i] > 0L) {
						bestIdx = i;
						break;
					}
				}
			}
			scaled[bestIdx] = saturatedAdd(scaled[bestIdx], 1L);
			remainders[bestIdx] = BigInteger.ZERO;
			diff--;
		}
		return fromTrustedArray(scaled);
	}

	@Override
	public int compareTo(@NotNull ElementalValue other) {
		int cmp = Long.compare(this.total, other.total);
		if (cmp != 0) {
			return cmp;
		}
		for (int i = 0; i < PEElement.COUNT; i++) {
			cmp = Long.compare(this.values[i], other.values[i]);
			if (cmp != 0) {
				return cmp;
			}
		}
		return 0;
	}

	@Override
	public boolean equals(Object o) {
		return this == o || (o instanceof ElementalValue other && this.total == other.total && Arrays.equals(this.values, other.values));
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(this.values);
	}

	@Override
	public String toString() {
		if (isEmpty()) {
			return "ElementalValue[0]";
		}
		StringBuilder sb = new StringBuilder("ElementalValue[total=").append(total);
		for (PEElement element : PEElement.VALUES) {
			long v = values[element.ordinal()];
			if (v > 0L) {
				sb.append(", ").append(element.getSerializedName()).append('=').append(v);
			}
		}
		return sb.append(']').toString();
	}

	public static final class Builder {
		private final long[] values = new long[PEElement.COUNT];

		private Builder() {
		}

		@NotNull
		public Builder add(@NotNull PEElement element, @Range(from = 0, to = Long.MAX_VALUE) long amount) {
			Objects.requireNonNull(element, "element");
			if (amount > 0L) {
				int idx = element.ordinal();
				values[idx] = saturatedAdd(values[idx], amount);
			}
			return this;
		}

		@NotNull
		public Builder set(@NotNull PEElement element, @Range(from = 0, to = Long.MAX_VALUE) long amount) {
			Objects.requireNonNull(element, "element");
			values[element.ordinal()] = Math.max(0L, amount);
			return this;
		}

		@NotNull
		public ElementalValue build() {
			return fromTrustedArray(Arrays.copyOf(values, PEElement.COUNT));
		}
	}
}
