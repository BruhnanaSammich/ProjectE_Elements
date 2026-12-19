package moze_intel.projecte.network.packets.to_client;

import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import moze_intel.projecte.PECore;
import moze_intel.projecte.api.ItemInfo;
import moze_intel.projecte.api.emc.ElementalValue;
import moze_intel.projecte.emc.EMCMappingHandler;
import moze_intel.projecte.network.packets.IPEPacket;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

public record SyncEmcPKT(Object2LongMap<ItemInfo> data, Map<ItemInfo, ElementalValue> elementalData) implements IPEPacket {

	public SyncEmcPKT(Object2LongMap<ItemInfo> data) {
		this(data, Collections.emptyMap());
	}

	public static final CustomPacketPayload.Type<SyncEmcPKT> TYPE = new CustomPacketPayload.Type<>(PECore.rl("sync_emc"));
	private static final StreamCodec<RegistryFriendlyByteBuf, Object2LongMap<ItemInfo>> MAP_STREAM_CODEC = ByteBufCodecs.map(Object2LongOpenHashMap::new,
			ItemInfo.STREAM_CODEC,
			ByteBufCodecs.VAR_LONG
	);
	private static final StreamCodec<RegistryFriendlyByteBuf, Map<ItemInfo, ElementalValue>> ELEMENTAL_MAP_STREAM_CODEC = ByteBufCodecs.map(HashMap::new,
			ItemInfo.STREAM_CODEC,
			ElementalValue.STREAM_CODEC
	);
	public static final StreamCodec<RegistryFriendlyByteBuf, SyncEmcPKT> STREAM_CODEC = StreamCodec.composite(
			MAP_STREAM_CODEC, SyncEmcPKT::data,
			ELEMENTAL_MAP_STREAM_CODEC, SyncEmcPKT::elementalData,
			SyncEmcPKT::new
	);

	@NotNull
	@Override
	public CustomPacketPayload.Type<SyncEmcPKT> type() {
		return TYPE;
	}

	@Override
	public void handle(IPayloadContext context) {
		PECore.debugLog("Receiving EMC data from server.");
		if (elementalData.isEmpty()) {
			EMCMappingHandler.updateEmcValues(data);
		} else {
			EMCMappingHandler.updateEmcValues(data, elementalData);
		}
	}

	public static SyncEmcPKT serializeEmcData(RegistryAccess registryAccess) {
		SyncEmcPKT data = EMCMappingHandler.createPacketData();
		//Simulate encoding the EMC packet to get an accurate size
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registryAccess, ConnectionType.NEOFORGE);
		try {
			int index = buf.writerIndex();
			SyncEmcPKT.STREAM_CODEC.encode(buf, data);
			PECore.debugLog("EMC data size: {} bytes", buf.writerIndex() - index);
		} finally {
			buf.release();
		}
		return data;
	}
}