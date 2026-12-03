// Portions of this code (terminal item click handling)
// are based on work by tom5454 (Tom's Simple Storage Mod),
// distributed under the MIT License. See LICENSE.toms-simple-storage for details.
package com.portableterminal.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import com.portableterminal.PortableTerminalMod;
import com.portableterminal.menu.PortableTerminalMenu;

/**
 * 终端物品格的一次点击。
 *
 * <p>带的是**整份模板栈**而不只是物品 id：同一 id 但组件不同的物品（附魔书、带损伤的工具、
 * 自定义名的物品）在聚合列表里是分开的几行，只按 id 找会落到第一行上，点哪本都拿到同一本。</p>
 *
 * <p>空栈表示「把光标上的物品存入容器」，见 {@link #deposit()}。</p>
 */
public record TerminalSlotClickPacket(ItemStack template, int button, boolean shift) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<TerminalSlotClickPacket> TYPE =
		new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(PortableTerminalMod.MOD_ID, "terminal_slot_click"));

	public static final StreamCodec<RegistryFriendlyByteBuf, TerminalSlotClickPacket> CODEC = StreamCodec.of(
		(buf, val) -> {
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, val.template());
			buf.writeByte(val.button());
			buf.writeBoolean(val.shift());
		},
		buf -> new TerminalSlotClickPacket(
			ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
			buf.readByte(),
			buf.readBoolean()
		)
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public static TerminalSlotClickPacket deposit() {
		return new TerminalSlotClickPacket(ItemStack.EMPTY, 0, false);
	}

	public boolean isDeposit() {
		return this.template.isEmpty();
	}

	/** Server side handling; invoked by the loader's packet bootstrap. */
	public static void handleServer(ServerPlayer player, TerminalSlotClickPacket packet) {
		AbstractContainerMenu menu = player.containerMenu;
		if (!(menu instanceof PortableTerminalMenu psm)) return;

		ItemStack carried = menu.getCarried();

		if (packet.isDeposit()) {
			if (carried.isEmpty()) return;
			ItemStack remaining = psm.insertIntoContainers(carried.copy());
			menu.setCarried(remaining);
			psm.markItemsDirty();
			menu.broadcastChanges();
			return;
		}

		// 按组件精确匹配；匹配不到就什么也不做，绝不退回「同 id 的第一个」。
		ItemStack template = null;
		for (ItemStack stack : psm.getAggregatedItems()) {
			if (ItemStack.isSameItemSameComponents(stack, packet.template())) {
				template = stack;
				break;
			}
		}
		if (template == null || template.isEmpty()) return;

		int count;
		if (packet.shift()) {
			count = Math.min(template.getMaxStackSize(), 64);
		} else {
			count = switch (packet.button()) {
				case 0 -> Math.min(template.getMaxStackSize(), 64);
				case 1 -> Math.min(32, (template.getCount() + 1) / 2);
				default -> 1;
			};
		}

		if (packet.shift()) {
			// 原版 shift 取物在背包放不下时是「什么都不发生」，而
			// Inventory.placeItemBackInInventory 会把装不下的部分丢到地上，
			// 所以先算清楚背包还能装多少，只取这么多。
			int space = freeSpaceIn(player, template);
			if (space <= 0) {
				return;
			}
			count = Math.min(count, space);
		}

		ItemStack extracted = psm.extractFromContainers(template, count);
		if (!extracted.isEmpty()) {
			if (packet.shift()) {
				ItemStack leftover = extracted.copy();
				player.getInventory().add(leftover);
				if (!leftover.isEmpty()) {
					// 兜底：放回容器，绝不丢出
					psm.insertIntoContainers(leftover);
				}
			} else {
				if (!carried.isEmpty()) {
					if (ItemStack.isSameItemSameComponents(carried, extracted)) {
						int space = carried.getMaxStackSize() - carried.getCount();
						int add = Math.min(space, extracted.getCount());
						carried.grow(add);
						extracted.shrink(add);
						if (!extracted.isEmpty()) {
							psm.insertIntoContainers(extracted);
						}
					} else {
						psm.insertIntoContainers(carried);
						menu.setCarried(extracted);
					}
				} else {
					menu.setCarried(extracted);
				}
			}
		}

		psm.markItemsDirty();
		menu.broadcastChanges();
	}

	/** 玩家背包（36 格，不含装备与副手）还能装下多少个这种物品。 */
	private static int freeSpaceIn(ServerPlayer player, ItemStack template) {
		Inventory inventory = player.getInventory();
		int space = 0;
		for (int i = 0; i < Math.min(36, inventory.getContainerSize()); i++) {
			ItemStack inSlot = inventory.getItem(i);
			if (inSlot.isEmpty()) {
				space += template.getMaxStackSize();
			} else if (ItemStack.isSameItemSameComponents(inSlot, template)) {
				space += Math.max(0, inSlot.getMaxStackSize() - inSlot.getCount());
			}
		}
		return space;
	}
}
