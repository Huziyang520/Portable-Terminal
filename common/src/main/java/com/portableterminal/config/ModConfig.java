package com.portableterminal.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.portableterminal.PortableTerminalMod;
import com.portableterminal.menu.PortableTerminalLayout;
import com.portableterminal.platform.Services;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 运行期配置快照。
 *
 * <p>设置项来自各加载器注册的 spec（NeoForge 原生 / Fabric 走 FCAP / Forge 1.20.1 走 NCP），
 * 业务代码只读这里的静态字段。排序偏好与界面行数属于玩家状态，仍保存在 JSON 里。</p>
 */
public final class ModConfig {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String STATE_FILE = "portable_terminal_client.json";

	public static volatile int scanRadius = ConfigSchema.DEFAULT_SCAN_RADIUS;
	public static volatile boolean masterSwitch = ConfigSchema.DEFAULT_MASTER_SWITCH;
	public static volatile boolean craftingEnabled = ConfigSchema.DEFAULT_CRAFTING;
	public static volatile boolean showRecipeBook = ConfigSchema.DEFAULT_SHOW_RECIPE_BOOK;
	/** 合成取料来源 / 清空去向：玩家偏好，存在状态文件里。 */
	public static volatile int craftSource = ConfigSchema.DEFAULT_CRAFT_SOURCE;
	public static volatile int clearDestination = ConfigSchema.DEFAULT_CLEAR_DEST;
	public static volatile int terminalRows = ConfigSchema.DEFAULT_TERMINAL_ROWS;
	public static volatile String sortConfig = "";
	public static volatile String insertOrder = ConfigSchema.DEFAULT_INSERT_ORDER;
	/** 编辑列表页的排序方式：0 创造模式顺序 / 1 名称 / 2 注册 ID。 */
	public static volatile int blockListSort = 0;
	/** 编辑列表页的显示方式：0 列表 / 1 图标网格。 */
	public static volatile int blockListView = 0;
	/** 编辑列表页是否把已勾选的条目排到最前面。 */
	public static volatile boolean blockListPinSelected = false;
	/** 编辑列表页的排序方向：false 正序 / true 倒序。 */
	public static volatile boolean blockListSortDesc = false;

	private static final List<String> BLACKLIST = new ArrayList<>();
	private static final List<String> WHITELIST = new ArrayList<>();
	/** 白名单模式：只扫描 {@link #WHITELIST} 里的方块。 */
	public static volatile boolean whitelistMode = false;

	private ModConfig() {
	}

	public static List<String> blacklist() {
		return BLACKLIST;
	}

	public static List<String> whitelist() {
		return WHITELIST;
	}

	/**
	 * 扫描过滤：黑名单模式排除命中的方块，白名单模式只留命中的方块。
	 *
	 * <p>白名单为空时一个容器都不扫——「仅扫描白名单内的容器」的严格含义，
	 * 不做「空名单等于全放行」的兜底，否则玩家切到白名单却什么都没选时会看到全部容器。</p>
	 */
	public static boolean isBlockAllowed(String blockId) {
		if (blockId == null) {
			return true;
		}
		return whitelistMode ? WHITELIST.contains(blockId) : !BLACKLIST.contains(blockId);
	}

	/** spec 载入/重载后把值刷进快照；缺项落回登记表默认值并夹到范围内。 */
	public static void applyAll(boolean master, int radius, List<String> blacklist, boolean whitelistMode,
			List<String> whitelist, String order, boolean crafting, boolean recipeBook) {
		masterSwitch = master;
		craftingEnabled = crafting;
		showRecipeBook = recipeBook;
		insertOrder = order != null ? order : ConfigSchema.DEFAULT_INSERT_ORDER;
		scanRadius = Math.max(ConfigSchema.MIN_SCAN_RADIUS, Math.min(ConfigSchema.MAX_SCAN_RADIUS, radius));
		ModConfig.whitelistMode = whitelistMode;
		fill(BLACKLIST, blacklist);
		fill(WHITELIST, whitelist);
	}

	private static void fill(List<String> target, List<String> source) {
		target.clear();
		if (source == null) {
			return;
		}
		for (String id : source) {
			if (id != null && !id.isBlank()) {
				target.add(id.trim());
			}
		}
	}

	/** 界面上的 +/- 改行数：写进玩家状态文件，下次开终端沿用。 */
	public static void setRows(int rows) {
		int next = PortableTerminalLayout.clampRows(rows);
		if (next == terminalRows) {
			return;
		}
		terminalRows = next;
		saveState();
	}

	public static void loadState() {
		Path path = statePath();
		if (!Files.exists(path)) {
			return;
		}
		try {
			String raw = Files.readString(path);
			StringBuilder sb = new StringBuilder();
			for (String line : raw.split("\n")) {
				if (!line.trim().startsWith("//")) {
					sb.append(line).append("\n");
				}
			}
			JsonObject obj = GSON.fromJson(sb.toString(), JsonObject.class);
			if (obj == null) {
				return;
			}
			if (obj.has("sortConfig")) {
				sortConfig = obj.get("sortConfig").getAsString();
			}
			if (obj.has("terminalRows")) {
				terminalRows = PortableTerminalLayout.clampRows(obj.get("terminalRows").getAsInt());
			}
			// floorMod：手改过状态文件（负数或越界）时也要落回合法档位，不能抛下标异常。
			if (obj.has("craftSource")) {
				craftSource = Math.floorMod(obj.get("craftSource").getAsInt(), ConfigSchema.CRAFT_SOURCE_COUNT);
			}
			if (obj.has("clearDestination")) {
				clearDestination = Math.floorMod(obj.get("clearDestination").getAsInt(), ConfigSchema.CLEAR_DEST_COUNT);
			}
			if (obj.has("blockListSort")) {
				blockListSort = Math.floorMod(obj.get("blockListSort").getAsInt(), 3);
			}
			if (obj.has("blockListView")) {
				blockListView = Math.floorMod(obj.get("blockListView").getAsInt(), 2);
			}
			if (obj.has("blockListPinSelected")) {
				blockListPinSelected = obj.get("blockListPinSelected").getAsBoolean();
			}
			if (obj.has("blockListSortDesc")) {
				blockListSortDesc = obj.get("blockListSortDesc").getAsBoolean();
			}
		} catch (Exception e) {
			PortableTerminalMod.LOGGER.error("Failed to read the terminal state file, keeping defaults.", e);
		}
	}

	public static void saveState() {
		JsonObject obj = new JsonObject();
		obj.addProperty("sortConfig", sortConfig);
		obj.addProperty("terminalRows", terminalRows);
		obj.addProperty("craftSource", craftSource);
		obj.addProperty("clearDestination", clearDestination);
		obj.addProperty("blockListSort", blockListSort);
		obj.addProperty("blockListView", blockListView);
		obj.addProperty("blockListPinSelected", blockListPinSelected);
		obj.addProperty("blockListSortDesc", blockListSortDesc);
		try {
			Files.writeString(statePath(), GSON.toJson(obj));
		} catch (IOException e) {
			PortableTerminalMod.LOGGER.error("Failed to write the terminal state file.", e);
		}
	}

	private static Path statePath() {
		return Services.PLATFORM.getConfigDir().resolve(STATE_FILE);
	}
}
