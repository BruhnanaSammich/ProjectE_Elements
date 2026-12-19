package moze_intel.projecte.emc;

import java.math.BigInteger;
import java.util.Arrays;
import moze_intel.projecte.api.emc.ElementalValue;
import moze_intel.projecte.api.emc.PEElement;
import moze_intel.projecte.utils.MathUtils;
import org.apache.commons.math3.fraction.BigFraction;
import org.jetbrains.annotations.NotNull;

/**
 * Exact rational multi-elemental EMC representation used during graph mapping before flooring to {@link ElementalValue}.
 */
public final class ElementalFraction {

	private static final BigFraction[] ZERO_ARRAY = new BigFraction[PEElement.COUNT];

	static {
		Arrays.fill(ZERO_ARRAY, BigFraction.ZERO);
	}

	public static final ElementalFraction ZERO = new ElementalFraction(ZERO_ARRAY);

	private final BigFraction[] values;
	private final BigFraction total;

	private ElementalFraction(BigFraction[] values) {
		this.values = values;
		BigFraction sum = BigFraction.ZERO;
		for (BigFraction v : values) {
			sum = sum.add(v);
		}
		this.total = sum;
	}

	@NotNull
	public static ElementalFraction of(@NotNull PEElement element, @NotNull BigFraction value) {
		if (value.compareTo(BigFraction.ZERO) <= 0) {
			return ZERO;
		}
		BigFraction[] arr = Arrays.copyOf(ZERO_ARRAY, PEElement.COUNT);
		arr[element.ordinal()] = value;
		return new ElementalFraction(arr);
	}

	@NotNull
	public static ElementalFraction fromWeights(@NotNull BigFraction totalValue, int[] weights) {
		if (totalValue.compareTo(BigFraction.ZERO) <= 0) {
			return ZERO;
		}
		long weightSum = 0L;
		for (int i = 0; i < PEElement.COUNT && i < weights.length; i++) {
			if (weights[i] > 0) {
				weightSum += weights[i];
			}
		}
		if (weightSum <= 0L) {
			return of(PEElement.EARTH, totalValue);
		}
		BigFraction[] arr = new BigFraction[PEElement.COUNT];
		for (int i = 0; i < PEElement.COUNT; i++) {
			int w = i < weights.length ? weights[i] : 0;
			if (w > 0) {
				arr[i] = totalValue.multiply(new BigFraction(w, weightSum));
			} else {
				arr[i] = BigFraction.ZERO;
			}
		}
		return new ElementalFraction(arr);
	}

	@NotNull
	public static ElementalFraction fromElementalValue(@NotNull ElementalValue value) {
		if (value.isEmpty()) {
			return ZERO;
		}
		BigFraction[] arr = new BigFraction[PEElement.COUNT];
		for (int i = 0; i < PEElement.COUNT; i++) {
			long v = value.getValue(PEElement.VALUES[i]);
			arr[i] = v > 0L ? new BigFraction(v) : BigFraction.ZERO;
		}
		return new ElementalFraction(arr);
	}

	@NotNull
	public BigFraction getValue(@NotNull PEElement element) {
		return values[element.ordinal()];
	}

	@NotNull
	public BigFraction getTotal() {
		return total;
	}

	public boolean isZero() {
		return total.compareTo(BigFraction.ZERO) <= 0;
	}

	@NotNull
	public ElementalFraction add(@NotNull ElementalFraction other) {
		if (other == ZERO) {
			return this;
		}
		if (this == ZERO) {
			return other;
		}
		BigFraction[] arr = new BigFraction[PEElement.COUNT];
		for (int i = 0; i < PEElement.COUNT; i++) {
			arr[i] = this.values[i].add(other.values[i]);
		}
		return new ElementalFraction(arr);
	}

	@NotNull
	public ElementalFraction multiply(int factor) {
		if (factor == 0 || this == ZERO) {
			return ZERO;
		}
		if (factor == 1) {
			return this;
		}
		BigFraction[] arr = new BigFraction[PEElement.COUNT];
		for (int i = 0; i < PEElement.COUNT; i++) {
			arr[i] = this.values[i].multiply(factor);
		}
		return new ElementalFraction(arr);
	}

	@NotNull
	public ElementalFraction divide(int divisor) {
		if (divisor <= 0) {
			return ZERO;
		}
		if (divisor == 1 || this == ZERO) {
			return this;
		}
		BigFraction[] arr = new BigFraction[PEElement.COUNT];
		for (int i = 0; i < PEElement.COUNT; i++) {
			arr[i] = this.values[i].divide(divisor);
		}
		return new ElementalFraction(arr);
	}

	/**
	 * Clamps any negative components to zero and scales components proportionally so that their sum equals {@code targetTotal}.
	 */
	@NotNull
	public ElementalFraction normalizeToTotal(@NotNull BigFraction targetTotal) {
		if (targetTotal.compareTo(BigFraction.ZERO) <= 0) {
			return ZERO;
		}
		BigFraction[] clamped = new BigFraction[PEElement.COUNT];
		BigFraction clampedSum = BigFraction.ZERO;
		boolean hadNegative = false;
		for (int i = 0; i < PEElement.COUNT; i++) {
			BigFraction v = this.values[i];
			if (v.compareTo(BigFraction.ZERO) > 0) {
				clamped[i] = v;
				clampedSum = clampedSum.add(v);
			} else {
				if (v.compareTo(BigFraction.ZERO) < 0) {
					hadNegative = true;
				}
				clamped[i] = BigFraction.ZERO;
			}
		}
		if (clampedSum.compareTo(BigFraction.ZERO) <= 0) {
			return of(PEElement.EARTH, targetTotal);
		}
		if (!hadNegative && clampedSum.compareTo(targetTotal) == 0) {
			return this;
		}
		if (clampedSum.compareTo(targetTotal) == 0) {
			return new ElementalFraction(clamped);
		}
		BigFraction scale = targetTotal.divide(clampedSum);
		for (int i = 0; i < PEElement.COUNT; i++) {
			if (clamped[i].compareTo(BigFraction.ZERO) > 0) {
				clamped[i] = clamped[i].multiply(scale);
			}
		}
		return new ElementalFraction(clamped);
	}

	/**
	 * Converts this rational vector to a discrete {@link ElementalValue} using the Largest Remainder Method so that the sum of discrete elements equals the
	 * truncated total EMC value.
	 */
	@NotNull
	public ElementalValue toElementalValue() {
		long targetTotal = floorLong(this.total);
		if (targetTotal <= 0L) {
			return ElementalValue.ZERO;
		}
		long[] discrete = new long[PEElement.COUNT];
		BigFraction[] remainders = new BigFraction[PEElement.COUNT];
		long currentSum = 0L;
		for (int i = 0; i < PEElement.COUNT; i++) {
			BigFraction f = this.values[i];
			if (f.compareTo(BigFraction.ZERO) > 0) {
				long fl = floorLong(f);
				discrete[i] = fl;
				remainders[i] = f.subtract(BigInteger.valueOf(fl));
				currentSum += fl;
			} else {
				remainders[i] = BigFraction.ZERO;
			}
		}
		long diff = targetTotal - currentSum;
		while (diff > 0L) {
			int bestIdx = -1;
			BigFraction bestRem = BigFraction.ZERO;
			for (int i = 0; i < PEElement.COUNT; i++) {
				if (remainders[i].compareTo(bestRem) > 0) {
					bestRem = remainders[i];
					bestIdx = i;
				}
			}
			if (bestIdx == -1) {
				for (int i = 0; i < PEElement.COUNT; i++) {
					if (this.values[i].compareTo(BigFraction.ZERO) > 0) {
						bestIdx = i;
						break;
					}
				}
				if (bestIdx == -1) {
					bestIdx = PEElement.EARTH.ordinal();
				}
			}
			discrete[bestIdx]++;
			remainders[bestIdx] = BigFraction.ZERO;
			diff--;
		}
		return ElementalValue.fromArray(discrete);
	}

	static long floorLong(@NotNull BigFraction f) {
		BigInteger num = f.getNumerator();
		if (num.signum() <= 0) {
			return 0L;
		}
		BigInteger div = num.divide(f.getDenominator());
		if (div.signum() <= 0) {
			return 0L;
		}
		if (div.compareTo(MathUtils.MAX_LONG) >= 0) {
			return Long.MAX_VALUE;
		}
		return div.longValue();
	}
}
