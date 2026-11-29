package com.portableterminal.network;

import com.portableterminal.menu.PortableTerminalLayout;
import com.portableterminal.menu.PortableTerminalMenu;
import com.portableterminal.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import com.portableterminal.platform.TerminalPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * Asks the server to open the terminal.
 *
 * <p>1.20.1 没有 {@code StreamCodec}/{@code RegistryFriendlyByteBuf}：一个载荷就是
 * {@code id()} + {@code write(FriendlyByteBuf)}，读取端是交给加载器注册入口的
 * {@code FriendlyByteBuf.Reader}。字段设计与其它分支一致：{@code rows} 是客户端的行数设置，
 * 两端必须按同一套槽位布局建菜单；{@code craftSource} / {@code clearDestination} 是客户端偏好，
 * 但配方摆放与清空网格都在服务端执行，所以也要一起带上；{@code crafting} 决定服务端是否允许摆料。</p>
 */
public record OpenTerminalPacket(int rows, int craftSource, int clearDestination, boolean crafting)
	implements TerminalPayload {

	public static final ResourceLocation ID = ResourceLocation.tryBuild("portableterminal", "open_terminal");

public ResourceLocation id() {
		return ID;
	}

public void write(FriendlyByteBuf buf) {
		buf.writeByte(PortableTerminalLayout.clampRows(rows));
		buf.writeByte(craftSource);
		buf.writeByte(clearDestination);
		buf.writeBoolean(crafting);
	}

	public static OpenTerminalPacket read(FriendlyByteBuf buf) {
		return new OpenTerminalPacket(buf.readByte(), buf.readByte(), buf.readByte(), buf.readBoolean());
	}

	/** Server side handling; invoked by the loader's packet bootstrap. */
	public static void handleServer(ServerPlayer player, int rows, int craftSource, int clearDestination,
			boolean crafting) {
		int clampedRows = PortableTerminalLayout.clampRows(rows);
		List<BlockPos> containers = PortableTerminalMenu.scanNearbyContainers(player);

		if (containers.isEmpty()) {
			player.sendSystemMessage(Component.translatable("msg.portableterminal.no_containers"));
			return;
		}

		PortableTerminalMenu.setPendingPositions(player, containers);
		// 切行数时（当前已经是终端菜单）不要走 openMenu 里的 closeContainer：那会多发一个
		// ClientboundContainerClosePacket，客户端会先 setScreen(null) 再 setScreen(新界面)，
		// 中间那一帧既没有压暗层也没有面板，表现就是切行数时「遮罩闪烁」。
		// doCloseContainer() 与 closeContainer() 做的事完全一样，只是不发那个关闭包；
		// openMenu 见当前已是 inventoryMenu 就不会再关一次，客户端直接由打开包换到新界面。
		if (player.containerMenu instanceof PortableTerminalMenu) {
			player.doCloseContainer();
		}
		player.openMenu(new PortableTerminalMenuProvider(containers, clampedRows, craftSource, clearDestination,
			crafting));

		if (player.containerMenu instanceof PortableTerminalMenu psm) {
			psm.rebuildAggregatedItems();
			Services.PLATFORM.sendToPlayer(player, TerminalItemsSyncPacket.fromItemStacks(psm.getAggregatedItems()));
		}
	}

	private static class PortableTerminalMenuProvider implements net.minecraft.world.MenuProvider {
		private final List<BlockPos> containers;
		private final int rows;
		private final int craftSource;
		private final int clearDestination;
		private final boolean crafting;

		public PortableTerminalMenuProvider(List<BlockPos> containers, int rows, int craftSource,
				int clearDestination, boolean crafting) {
			this.containers = containers;
			this.rows = rows;
			this.craftSource = craftSource;
			this.clearDestination = clearDestination;
			this.crafting = crafting;
		}

		@Override
		public PortableTerminalMenu createMenu(int containerId, net.minecraft.world.entity.player.Inventory inventory, net.minecraft.world.entity.player.Player player) {
			PortableTerminalMenu menu = new PortableTerminalMenu(containerId, inventory, containers, rows);
			menu.setCraftingModes(craftSource, clearDestination);
			// 服务端也要知道合成带是否显示：关掉时不能往看不见的格子里摆配方
			menu.applyViewLayout(rows, crafting);
			return menu;
		}

		@Override
		public Component getDisplayName() {
			return Component.translatable("gui.portableterminal.title");
		}
	}
}
