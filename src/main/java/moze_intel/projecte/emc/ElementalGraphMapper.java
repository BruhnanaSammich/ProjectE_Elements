package moze_intel.projecte.emc;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import moze_intel.projecte.api.emc.ElementalValue;
import moze_intel.projecte.api.mapper.arithmetic.IValueArithmetic;
import moze_intel.projecte.emc.collector.MappingCollector;
import org.apache.commons.math3.fraction.BigFraction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Propagates multi-elemental {@link ElementalFraction} values across a solved {@link SimpleGraphMapper} conversion graph.
 * Base items receive their initial elemental breakdown from {@code baseClassifier}, and derived items combine the elemental values of their ingredients.
 */
public final class ElementalGraphMapper {

	private ElementalGraphMapper() {
	}

	@NotNull
	public static <T, A extends IValueArithmetic<BigFraction>> Map<T, ElementalValue> generateElementalValues(
			@NotNull SimpleGraphMapper<T, BigFraction, A> mapper,
			@NotNull Map<T, BigFraction> scalarValues,
			@NotNull BiFunction<T, BigFraction, ElementalFraction> baseClassifier) {
		Map<T, ElementalFraction> elementalFractions = generateElementalFractions(mapper, scalarValues, baseClassifier);
		Map<T, ElementalValue> result = new HashMap<>(elementalFractions.size());
		for (Map.Entry<T, ElementalFraction> entry : elementalFractions.entrySet()) {
			ElementalValue val = entry.getValue().toElementalValue();
			if (!val.isEmpty()) {
				result.put(entry.getKey(), val);
			}
		}
		return result;
	}

	@NotNull
	public static <T, A extends IValueArithmetic<BigFraction>> Map<T, ElementalFraction> generateElementalFractions(
			@NotNull SimpleGraphMapper<T, BigFraction, A> mapper,
			@NotNull Map<T, BigFraction> scalarValues,
			@NotNull BiFunction<T, BigFraction, ElementalFraction> baseClassifier) {
		Map<T, ElementalFraction> elementalFractions = new HashMap<>(scalarValues.size());
		Set<T> changedKeys = new HashSet<>();

		// 1. Seed all base values (fixValueBeforeInherit) that survived into scalarValues
		for (Map.Entry<T, BigFraction> entry : mapper.fixValueBeforeInherit.entrySet()) {
			T key = entry.getKey();
			BigFraction fixedVal = entry.getValue();
			BigFraction actualVal = scalarValues.get(key);
			if (actualVal != null && actualVal.compareTo(BigFraction.ZERO) > 0 && actualVal.compareTo(fixedVal) == 0) {
				ElementalFraction baseElem = baseClassifier.apply(key, actualVal).normalizeToTotal(actualVal);
				elementalFractions.put(key, baseElem);
				changedKeys.add(key);
			}
		}

		// 2. Propagate elemental values along winning conversions (matching the solved scalar value)
		propagateConversions(mapper, scalarValues, elementalFractions, changedKeys, true);

		// 3. Apply fixValueAfterInherit overrides
		for (Map.Entry<T, BigFraction> entry : mapper.fixValueAfterInherit.entrySet()) {
			T key = entry.getKey();
			BigFraction afterVal = entry.getValue();
			if (afterVal != null && afterVal.compareTo(BigFraction.ZERO) > 0) {
				ElementalFraction existing = elementalFractions.get(key);
				ElementalFraction updated;
				if (existing != null && !existing.isZero()) {
					updated = existing.normalizeToTotal(afterVal);
				} else {
					updated = baseClassifier.apply(key, afterVal).normalizeToTotal(afterVal);
				}
				elementalFractions.put(key, updated);
				changedKeys.add(key);
			} else {
				elementalFractions.remove(key);
			}
		}

		// 4. If any conversions depend on items whose values were set or relaxed above, propagate without strict equality if needed
		if (!changedKeys.isEmpty()) {
			propagateConversions(mapper, scalarValues, elementalFractions, changedKeys, false);
		}

		// 5. Fallback for any remaining item in scalarValues with positive EMC (e.g. cyclic tags or standalone items)
		for (Map.Entry<T, BigFraction> entry : scalarValues.entrySet()) {
			T key = entry.getKey();
			BigFraction val = entry.getValue();
			if (val != null && val.compareTo(BigFraction.ZERO) > 0 && !elementalFractions.containsKey(key)) {
				ElementalFraction derived = tryComputeFromAnyResolvedConversion(mapper, scalarValues, elementalFractions, key, val);
				if (derived == null) {
					derived = baseClassifier.apply(key, val).normalizeToTotal(val);
				}
				elementalFractions.put(key, derived);
			}
		}

		return elementalFractions;
	}

	private static <T, A extends IValueArithmetic<BigFraction>> void propagateConversions(
			SimpleGraphMapper<T, BigFraction, A> mapper,
			Map<T, BigFraction> scalarValues,
			Map<T, ElementalFraction> elementalFractions,
			Set<T> changedKeys,
			boolean requireExactMatch) {
		while (!changedKeys.isEmpty()) {
			Set<T> nextChangedKeys = new HashSet<>();
			for (T key : changedKeys) {
				Set<MappingCollector<T, BigFraction, A>.Conversion> usesFor = mapper.usedIn.get(key);
				if (usesFor == null) {
					continue;
				}
				for (MappingCollector<T, BigFraction, A>.Conversion conversion : usesFor) {
					T output = conversion.output;
					if (elementalFractions.containsKey(output)) {
						continue;
					}
					if (mapper.fixValueAfterInherit.containsKey(output)) {
						continue;
					}
					BigFraction actualOutputVal = scalarValues.get(output);
					if (actualOutputVal == null || actualOutputVal.compareTo(BigFraction.ZERO) <= 0) {
						continue;
					}
					MappingCollector<T, BigFraction, A>.Conversion overwrite = mapper.overwriteConversion.get(output);
					if (overwrite != null && overwrite != conversion) {
						continue;
					}
					BigFraction ingredientScalarCost = mapper.valueForConversion(scalarValues, conversion);
					BigFraction conversionOutputScalar = conversion.arithmeticForConversion.div(ingredientScalarCost, conversion.outnumber);
					if (requireExactMatch && conversionOutputScalar.compareTo(actualOutputVal) != 0) {
						continue;
					}
					ElementalFraction computed = tryComputeConversionElements(scalarValues, elementalFractions, conversion, actualOutputVal);
					if (computed != null) {
						elementalFractions.put(output, computed);
						nextChangedKeys.add(output);
					}
				}
			}
			changedKeys = nextChangedKeys;
		}
	}

	@Nullable
	private static <T, A extends IValueArithmetic<BigFraction>> ElementalFraction tryComputeFromAnyResolvedConversion(
			SimpleGraphMapper<T, BigFraction, A> mapper,
			Map<T, BigFraction> scalarValues,
			Map<T, ElementalFraction> elementalFractions,
			T output,
			BigFraction actualOutputVal) {
		MappingCollector<T, BigFraction, A>.Conversion overwrite = mapper.overwriteConversion.get(output);
		if (overwrite != null) {
			return tryComputeConversionElements(scalarValues, elementalFractions, overwrite, actualOutputVal);
		}
		Set<MappingCollector<T, BigFraction, A>.Conversion> conversions = mapper.conversionsFor.get(output);
		if (conversions == null) {
			return null;
		}
		for (MappingCollector<T, BigFraction, A>.Conversion conversion : conversions) {
			ElementalFraction computed = tryComputeConversionElements(scalarValues, elementalFractions, conversion, actualOutputVal);
			if (computed != null) {
				return computed;
			}
		}
		return null;
	}

	@Nullable
	private static <T, A extends IValueArithmetic<BigFraction>> ElementalFraction tryComputeConversionElements(
			Map<T, BigFraction> scalarValues,
			Map<T, ElementalFraction> elementalFractions,
			MappingCollector<T, BigFraction, A>.Conversion conversion,
			BigFraction actualOutputVal) {
		ElementalFraction sum = ElementalFraction.ZERO;
		for (Iterator<Object2IntMap.Entry<T>> iterator = Object2IntMaps.fastIterator(conversion.ingredientsWithAmount); iterator.hasNext(); ) {
			Object2IntMap.Entry<T> entry = iterator.next();
			T ingredient = entry.getKey();
			int amount = entry.getIntValue();
			if (amount == 0) {
				continue;
			}
			BigFraction ingredientScalar = scalarValues.get(ingredient);
			if (ingredientScalar == null) {
				// Ingredient is free (removed from scalarValues after generateValues) -> contributes 0
				continue;
			}
			if (ingredientScalar.compareTo(BigFraction.ZERO) <= 0) {
				if (amount > 0) {
					return null;
				}
				continue;
			}
			ElementalFraction ingElem = elementalFractions.get(ingredient);
			if (ingElem == null) {
				if (amount > 0) {
					// Positive ingredient not yet resolved
					return null;
				}
				continue;
			}
			sum = sum.add(ingElem.multiply(amount));
		}
		if (sum.isZero()) {
			return null;
		}
		return sum.divide(conversion.outnumber).normalizeToTotal(actualOutputVal);
	}
}
