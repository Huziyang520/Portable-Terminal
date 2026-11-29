package com.portableterminal.network;

import com.portableterminal.PortableTerminalMod;
import com.portableterminal.menu.PortableTerminalMenu;
import com.portableterminal.platform.TerminalPayload;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;

/**
 * 让 JEI / REI / EMI 的「+」也走服务端的配方摆放。
 *
 * <p>这些配方查看器自己搬物品是直接改客户端的槽位对象，终端的存储是服务端聚合出来的，
 * 改客户端槽位既搬不动存储里的东西，也没法按「合成取料来源」取料。所以这里只把「要摆哪份配方」
 * 送到服务端，由菜单自己的摆放逻辑执行，和配方书那条路径完全一致。</p>
 */
public record TerminalPlaceRecipePacket(ResourceLocation recipeId, boolean maxTransfer) implements TerminalPayload {

	public static final ResourceLocation ID = ResourceLocation.tryBuild(PortableTerminalMod.MOD_ID, "place_recipe");

	public ResourceLocation id() {
		return ID;
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeResourceLocation(recipeId);
		buf.writeBoolean(maxTransfer);
	}

	public static TerminalPlaceRecipePacket read(FriendlyByteBuf buf) {
		return new TerminalPlaceRecipePacket(buf.readResourceLocation(), buf.readBoolean());
	}

	/** Server side handling; invoked by the loader's packet bootstrap. */
	public static void handleServer(ServerPlayer player, TerminalPlaceRecipePacket packet) {
		if (!(player.containerMenu instanceof PortableTerminalMenu menu)) {
			return;
		}
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		// 本档的配方表按 ResourceLocation 索引（没有 RecipeHolder），取回的就是配方本身。
		Recipe<?> recipe = level.getServer().getRecipeManager().byKey(packet.recipeId()).orElse(null);
		if (!(recipe instanceof CraftingRecipe)) {
			return;
		}
		menu.handlePlacement(packet.maxTransfer(), recipe, player);
		menu.broadcastChanges();
	}
}
