package moze_intel.projecte.gameObjs.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import moze_intel.projecte.PECore;
import moze_intel.projecte.api.emc.PEElement;
import moze_intel.projecte.gameObjs.container.TransmutationContainer;
import moze_intel.projecte.gameObjs.container.inventory.TransmutationInventory;
import moze_intel.projecte.utils.EMCHelper;
import moze_intel.projecte.utils.TransmutationEMCFormatter;
import moze_intel.projecte.utils.text.PELang;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;

public class GUITransmutation extends PEContainerScreen<TransmutationContainer> {

	private static final BigInteger MAX_EXACT_TRANSMUTATION_DISPLAY = BigInteger.valueOf(1_000_000_000_000L);
	private static final ResourceLocation texture = PECore.rl("textures/gui/transmute.png");

	private final TransmutationInventory inv;
	private EditBox textBoxFilter;
	private Button previous, next;

	public GUITransmutation(TransmutationContainer container, Inventory invPlayer, Component title) {
		super(container, invPlayer, title);
		this.inv = container.transmutationInventory;
		this.imageWidth = 228;
		this.imageHeight = 196;
		this.titleLabelX = 6;
		this.titleLabelY = 8;
	}

	@Override
	public void init() {
		super.init();

		this.textBoxFilter = addWidget(new EditBox(this.font, leftPos + 83, topPos + 8, 55, 10, Component.empty()));
		this.textBoxFilter.setResponder(inv::updateFilter);

		//Note: We don't have to change the filter when changing pages as the filter should already be set
		previous = addRenderableWidget(Button.builder(Component.literal("<"), b -> inv.previousPage())
				.pos(leftPos + 125, topPos + 100)
				.size(14, 14)
				.build());
		next = addRenderableWidget(Button.builder(Component.literal(">"), b -> inv.nextPage())
				.pos(leftPos + 193, topPos + 100)
				.size(14, 14)
				.build());
		updateButtons();
	}

	@Override
	public void resize(@NotNull Minecraft minecraft, int width, int height) {
		String filter = this.textBoxFilter.getValue();
		init(minecraft, width, height);
		this.textBoxFilter.setValue(filter);
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		updateButtons();
	}

	private void updateButtons() {
		if (previous != null) {
			previous.active = inv.hasPreviousPage();
		}
		if (next != null) {
			next.active = inv.hasNextPage();
		}
	}

	@Override
	protected void renderBg(@NotNull GuiGraphics graphics, float partialTicks, int mouseX, int mouseY) {
		graphics.blit(texture, leftPos, topPos, 0, 0, imageWidth, imageHeight);
		this.textBoxFilter.render(graphics, mouseX, mouseY, partialTicks);
	}

	@Override
	protected void renderLabels(@NotNull GuiGraphics graphics, int x, int y) {
		graphics.drawString(font, title, titleLabelX, titleLabelY, 0x404040, false);
		// Render per-element EMC balances in a compact 2-column grid (bottom-left of transmutation area)
		PoseStack pose = graphics.pose();
		pose.pushPose();
		float scale = 0.62F;
		pose.scale(scale, scale, 1.0F);
		for (int i = 0; i < PEElement.COUNT; i++) {
			PEElement element = PEElement.VALUES[i];
			BigInteger amount = inv.getAvailableElementalEmc(element);
			int col = i % 2;
			int row = i / 2;
			int drawX = (int) ((5 + col * 42) / scale);
			int drawY = (int) ((94 + row * 7) / scale);
			Component line = Component.empty()
					.append(element.getDisplayName())
					.append(Component.literal(":").withStyle(ChatFormatting.DARK_GRAY))
					.append(TransmutationEMCFormatter.formatEMC(amount).copy().withStyle(ChatFormatting.BLACK));
			graphics.drawString(font, line, drawX, drawY, 0x404040, false);
		}
		pose.popPose();

		if (inv.learnFlag > 0) {
			graphics.drawString(font, PELang.TRANSMUTATION_LEARNED_1.translate(), 98, 30, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_LEARNED_2.translate(), 99, 38, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_LEARNED_3.translate(), 100, 46, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_LEARNED_4.translate(), 101, 54, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_LEARNED_5.translate(), 102, 62, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_LEARNED_6.translate(), 103, 70, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_LEARNED_7.translate(), 104, 78, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_LEARNED_8.translate(), 107, 86, 0x404040, false);

			inv.learnFlag--;
		}

		if (inv.unlearnFlag > 0) {
			graphics.drawString(font, PELang.TRANSMUTATION_UNLEARNED_1.translate(), 97, 22, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_UNLEARNED_2.translate(), 98, 30, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_UNLEARNED_3.translate(), 99, 38, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_UNLEARNED_4.translate(), 100, 46, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_UNLEARNED_5.translate(), 101, 54, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_UNLEARNED_6.translate(), 102, 62, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_UNLEARNED_7.translate(), 103, 70, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_UNLEARNED_8.translate(), 104, 78, 0x404040, false);
			graphics.drawString(font, PELang.TRANSMUTATION_UNLEARNED_9.translate(), 107, 86, 0x404040, false);

			inv.unlearnFlag--;
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (textBoxFilter.isFocused()) {
			//Manually make it so that hitting escape when the filter is focused will exit the focus
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				textBoxFilter.setFocused(false);
				return true;
			}
			//Otherwise have it handle the key press
			//This is where key combos and deletion is handled, and where we bypass the inventory key closing the screen
			return textBoxFilter.keyPressed(keyCode, scanCode, modifiers);
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double x, double y, int mouseButton) {
		if (textBoxFilter.isMouseOver(x, y)) {
			if (mouseButton == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
				//Note: Clearing filter will be handled by the text box's responder
				this.textBoxFilter.setValue("");
			}
		} else if (textBoxFilter.isFocused()) {
			if (hoveredSlot == null || (!hoveredSlot.hasItem() && menu.getCarried().isEmpty())) {
				textBoxFilter.setFocused(false);
			}
		}
		return super.mouseClicked(x, y, mouseButton);
	}

	@Override
	public void removed() {
		super.removed();
		inv.learnFlag = 0;
		inv.unlearnFlag = 0;
	}

	@Override
	protected void renderTooltip(@NotNull GuiGraphics graphics, int mouseX, int mouseY) {
		int emcLeft = leftPos + 4;
		int emcRight = leftPos + 86;
		int emcTop = topPos + 92;
		int emcBottom = topPos + 115;

		if (mouseX >= emcLeft && mouseX <= emcRight && mouseY >= emcTop && mouseY <= emcBottom) {
			List<Component> lines = new ArrayList<>(PEElement.COUNT);
			for (PEElement element : PEElement.VALUES) {
				BigInteger amount = inv.getAvailableElementalEmc(element);
				lines.add(Component.empty()
						.append(element.getDisplayName())
						.append(Component.literal(": " + EMCHelper.formatEmc(amount)).withStyle(ChatFormatting.WHITE)));
			}
			graphics.renderTooltip(font, lines, Optional.empty(), mouseX, mouseY);
		} else {
			super.renderTooltip(graphics, mouseX, mouseY);
		}
	}
}