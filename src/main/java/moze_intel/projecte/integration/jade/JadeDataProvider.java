package moze_intel.projecte.integration.jade;

import moze_intel.projecte.api.emc.ElementalValue;
import moze_intel.projecte.api.proxy.IEMCProxy;
import moze_intel.projecte.config.ProjectEConfig;
import moze_intel.projecte.utils.EMCHelper;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

public class JadeDataProvider implements IBlockComponentProvider {

	static final JadeDataProvider INSTANCE = new JadeDataProvider();

	@Override
	public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
		if (ProjectEConfig.server.misc.lookingAtDisplay.get()) {
			ElementalValue elementalValue = IEMCProxy.INSTANCE.getElementalValue(accessor.getBlock());
			if (elementalValue.hasValue()) {
				tooltip.add(EMCHelper.getElementalTextComponent(elementalValue, 1));
			}
		}
	}

	@Override
	public ResourceLocation getUid() {
		return PEJadeConstants.EMC_PROVIDER;
	}
}