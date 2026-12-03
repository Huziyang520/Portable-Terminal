package com.portableterminal.forge.client.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.portableterminal.PortableTerminalMod;
import com.portableterminal.config.BlockListMode;
import com.portableterminal.config.ConfigSchema;
import com.portableterminal.config.ModConfig;
import com.portableterminal.forge.ForgeConfig;
import com.portableterminal.util.PinyinSearch;
import com.sighs.apricityui.element.Input;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.init.Element;
import com.sighs.apricityui.screen.ApricityScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.config.ConfigTracker;

/**
 * 容器方块名单的可视化配置页（黑名单 / 白名单）。
 *
 * <p>页面只提供骨架与样式（基岩版 Ore 主题），数据与交互都在这里：页面脚本要额外的 Rhino
 * 运行时，缺了它页面照样能画，但脚本会整段跳过，所以不能把逻辑写进 {@code <script>}。</p>
 *
 * <p>勾选结果直接写回配置并保存，运行期快照随后刷新，不需要重启。</p>
 */
public final class ContainerBlockListScreen extends ApricityScreen {

	private static final String TEMPLATE = "screens/portableterminal_blocklist.html";
	/** 单次最多渲染的行数；更多靠搜索缩小范围，避免一次塞几千个节点拖慢布局。 */
	private static final int MAX_ROWS = 320;

	private static final String KEY_TITLE = "gui.portableterminal.blocklist.title";
	private static final String KEY_MODE_BLACKLIST = "config.portableterminal.list_mode.blacklist";
	private static final String KEY_MODE_WHITELIST = "config.portableterminal.list_mode.whitelist";
	private static final String KEY_SEARCH = "gui.portableterminal.blocklist.search";
	private static final String KEY_SELECTED = "gui.portableterminal.blocklist.selected";
	private static final String KEY_EMPTY = "gui.portableterminal.blocklist.empty";
	private static final String KEY_TRUNCATED = "gui.portableterminal.blocklist.truncated";
	private static final String KEY_UNKNOWN = "gui.portableterminal.blocklist.unknown";
	private static final String KEY_MANUAL = "gui.portableterminal.blocklist.manual";
	private static final String KEY_ADD = "gui.portableterminal.blocklist.add";
	private static final String KEY_DONE = "gui.portableterminal.blocklist.done";
	private static final String KEY_CANCEL = "gui.portableterminal.blocklist.cancel";
	private static final String KEY_PIN_SELECTED = "gui.portableterminal.blocklist.pin_selected";
	private static final String KEY_SELECT_ALL = "gui.portableterminal.blocklist.select_all";
	private static final String KEY_SELECT_NONE = "gui.portableterminal.blocklist.select_none";
	private static final String KEY_SORT_ASC = "gui.portableterminal.sort.asc";
	private static final String KEY_SORT_DESC = "gui.portableterminal.sort.desc";
	private static final String KEY_SLOW_HINT = "gui.portableterminal.blocklist.slow_hint";
	private static final String[] SORT_KEYS = {
		"gui.portableterminal.blocklist.sort.creative",
		"gui.portableterminal.blocklist.sort.name",
		"gui.portableterminal.blocklist.sort.id"
	};
	private static final String[] VIEW_KEYS = {
		"gui.portableterminal.blocklist.view.list",
		"gui.portableterminal.blocklist.view.grid"
	};

	private static final int SORT_CREATIVE = 0;
	private static final int SORT_NAME = 1;
	private static final int SORT_ID = 2;
	private static final int VIEW_LIST = 0;
	private static final int VIEW_GRID = 1;

	private final Screen parent;

	private boolean wired;
	/** 界面里的当前模式，只在点「完成」时才写回配置。 */
	private boolean whitelistTab;
	private int sortMode;
	private int viewMode;
	private boolean pinSelected;
	private boolean sortDescending;
	private Element listEl;
	private Element countEl;
	private Element noteEl;
	private Element sortEl;
	private Element orderEl;
	private Element viewEl;
	private Element selectEl;
	private Input searchEl;
	private Input manualEl;
	private Element pinEl;
	private final LinkedHashSet<String> blacklistDraft = new LinkedHashSet<>();
	private final LinkedHashSet<String> whitelistDraft = new LinkedHashSet<>();
	private final List<Row> rows = new ArrayList<>();

	/** 一行候选方块；{@code icon} 是物品 id（方块物品不一定和方块同 id），没有物品时为 null。 */
	private record Entry(String id, String name, Item item, String icon) {
	}

	/** 渲染出来的一行；{@code visible} 跟着搜索过滤走，供「全选」判断当前可见范围。 */
	private static final class Row {
		private final Element element;
		private final String id;
		private final String name;
		private boolean visible = true;

		private Row(Element element, String id, String name) {
			this.element = element;
			this.id = id;
			this.name = name;
		}
	}

	public ContainerBlockListScreen(Screen parent) {
		super(TEMPLATE);
		this.parent = parent;
		this.setPauseGame(false);
		this.setShowDefaultBackground(false);
	}

	@Override
	protected void init() {
		super.init();
		Document document = getLinkedDocument();
		if (document == null) {
			PortableTerminalMod.LOGGER.warn("Block list page {} could not be created.", TEMPLATE);
			return;
		}
		// 窗口尺寸变化会再走一次 init()，此时页面还活着，不能重复挂监听。
		if (this.wired) {
			return;
		}
		Element list = document.getElementById("pt-list");
		if (list == null) {
			PortableTerminalMod.LOGGER.warn("Block list page has no #pt-list element; showing an empty screen.");
			return;
		}
		this.listEl = list;
		this.countEl = document.getElementById("pt-count");
		this.noteEl = document.getElementById("pt-note");
		this.sortEl = document.getElementById("pt-sort");
		this.orderEl = document.getElementById("pt-order");
		this.viewEl = document.getElementById("pt-view");
		this.selectEl = document.getElementById("pt-select");
		this.searchEl = document.getElementById("pt-search") instanceof Input input ? input : null;
		this.manualEl = document.getElementById("pt-manual") instanceof Input input ? input : null;
		this.pinEl = document.getElementById("pt-pin");
		this.whitelistTab = specLoaded() && ModConfig.whitelistMode;
		this.sortMode = Math.floorMod(ModConfig.blockListSort, SORT_KEYS.length);
		this.sortDescending = ModConfig.blockListSortDesc;
		this.viewMode = Math.floorMod(ModConfig.blockListView, VIEW_KEYS.length);
		this.pinSelected = ModConfig.blockListPinSelected;
		loadDrafts();
		this.wired = true;

		setText(document.getElementById("pt-title"), tr(KEY_TITLE));
		setText(document.getElementById("pt-loading"), tr(KEY_SLOW_HINT));
		setText(document.getElementById("pt-mode-blacklist"), tr(KEY_MODE_BLACKLIST));
		setText(document.getElementById("pt-mode-whitelist"), tr(KEY_MODE_WHITELIST));
		setText(document.getElementById("pt-add"), tr(KEY_ADD));
		setText(document.getElementById("pt-done"), tr(KEY_DONE));
		setText(document.getElementById("pt-cancel"), tr(KEY_CANCEL));
		setText(document.getElementById("pt-pin-label"), tr(KEY_PIN_SELECTED));
		if (this.searchEl != null) {
			this.searchEl.setAttribute("placeholder", tr(KEY_SEARCH));
			this.searchEl.addEventListener("input", event -> applyFilter());
		}
		if (this.manualEl != null) {
			this.manualEl.setAttribute("placeholder", tr(KEY_MANUAL));
		}
		if (this.pinEl != null) {
			this.pinEl.getClassList().toggle("on", this.pinSelected);
			this.pinEl.addEventListener("click", event -> togglePin());
			Element pinWrap = document.getElementById("pt-pin-wrap");
			if (pinWrap != null) {
				pinWrap.addEventListener("click", event -> {
					if (event.target != this.pinEl) {
						togglePin();
					}
				});
			}
		}

		bindClick(document, "pt-mode-blacklist", () -> switchTab(false));
		bindClick(document, "pt-mode-whitelist", () -> switchTab(true));
		bindClick(document, "pt-sort", this::cycleSort);
		bindClick(document, "pt-order", this::toggleSortOrder);
		bindClick(document, "pt-view", this::toggleView);
		bindClick(document, "pt-select", this::toggleSelectAll);
		bindClick(document, "pt-add", this::addManual);
		bindClick(document, "pt-cancel", this::onClose);
		bindClick(document, "pt-done", this::commitAndClose);

		refresh();
	}

	/** 进入界面时把配置快照复制成草稿；页面里所有勾选只改草稿。 */
	private void loadDrafts() {
		this.blacklistDraft.clear();
		this.whitelistDraft.clear();
		if (!specLoaded()) {
			return;
		}
		for (String id : ModConfig.blacklist()) {
			if (id != null && !id.isBlank()) {
				this.blacklistDraft.add(id.trim());
			}
		}
		for (String id : ModConfig.whitelist()) {
			if (id != null && !id.isBlank()) {
				this.whitelistDraft.add(id.trim());
			}
		}
	}

	/** 点「完成」才真正写回配置；点「取消」或直接 Esc 都走 {@link #onClose()}，不落盘。 */
	private void commitAndClose() {
		if (specLoaded()) {
			saveConfig();
		}
		onClose();
	}

	@Override
	public void onClose() {
		Screen target = this.parent;
		super.onClose();
		if (this.minecraft != null) {
			this.minecraft.setScreen(target);
		}
	}

	// ==================== 页面构建 ====================

	private void refresh() {
		if (!this.wired) {
			return;
		}
		updateModeButtons();
		setText(this.sortEl, tr(SORT_KEYS[this.sortMode]));
		setText(this.orderEl, tr(this.sortDescending ? KEY_SORT_DESC : KEY_SORT_ASC));
		setText(this.viewEl, tr(VIEW_KEYS[this.viewMode]));
		applyViewMode();
		renderRows();
		applyFilter();
		updateCount();
	}

	private void applyViewMode() {
		this.listEl.getClassList().toggle("grid", this.viewMode == VIEW_GRID);
	}

	private void updateModeButtons() {
		Document document = getLinkedDocument();
		if (document == null) {
			return;
		}
		Element blacklist = document.getElementById("pt-mode-blacklist");
		Element whitelist = document.getElementById("pt-mode-whitelist");
		if (blacklist != null) {
			blacklist.getClassList().toggle("on", !this.whitelistTab);
		}
		if (whitelist != null) {
			whitelist.getClassList().toggle("on", this.whitelistTab);
		}
	}

	private void renderRows() {
		List<Entry> entries = buildEntries();
		LinkedHashSet<String> selected = currentIds();
		int limit = Math.min(entries.size(), MAX_ROWS);

		StringBuilder html = new StringBuilder(limit * 128);
		for (int i = 0; i < limit; i++) {
			Entry entry = entries.get(i);
			boolean on = selected.contains(entry.id());
			html.append("<div class=\"pt-row");
			if (on) {
				html.append(" on");
			}
			html.append("\" data-id=\"").append(escape(entry.id())).append("\">");
			if (entry.icon() != null) {
				html.append("<item class=\"pt-icon\">").append(escape(entry.icon())).append("</item>");
			} else {
				html.append("<div class=\"pt-noicon\"></div>");
			}
			html.append("<span class=\"pt-name\">").append(escape(entry.name())).append("</span>");
			html.append("<span class=\"pt-id\">").append(escape(entry.id())).append("</span>");
			html.append("</div>");
		}
		if (limit == 0) {
			html.append("<div id=\"pt-empty\">").append(escape(tr(KEY_EMPTY))).append("</div>");
		}
		this.listEl.setInnerHTML(html.toString());

		this.rows.clear();
		for (Element row : this.listEl.querySelectorAll(".pt-row")) {
			String id = row.getAttribute("data-id");
			if (id == null) {
				continue;
			}
			String name = id;
			Element nameEl = row.querySelector(".pt-name");
			if (nameEl != null) {
				name = nameEl.getTextContent();
			}
			String searchName = name == null ? id : name;
			this.rows.add(new Row(row, id, searchName));
			row.addEventListener("click", event -> toggle(id));
		}

		setText(this.noteEl, entries.size() > limit ? tr(KEY_TRUNCATED, limit, entries.size()) : "");
	}

	private List<Entry> buildEntries() {
		ContainerBlockCandidates.prepareIconComponents();
		List<Entry> entries = new ArrayList<>();
		LinkedHashSet<String> selected = currentIds();
		// 名单里有、但不在候选集里的 id（原生列表页手填的、只有能力系统没有 Container 的容器）
		// 必须照样列出来，否则玩家能看到它在配置里却没法取消。
		for (String id : selected) {
			if (ContainerBlockCandidates.isCandidate(id)) {
				continue;
			}
			Block block = lookup(id);
			entries.add(new Entry(id, block != null ? block.getName().getString() : id,
				block == null ? null : block.asItem(), iconOf(block)));
		}

		List<Entry> candidates = new ArrayList<>();
		for (Block block : ContainerBlockCandidates.all()) {
			Item item = block.asItem();
			candidates.add(new Entry(BuiltInRegistries.BLOCK.getKey(block).toString(),
				block.getName().getString(), item == Items.AIR ? null : item, iconOf(block)));
		}
		candidates.sort((a, b) -> compareWithPin(a, b, selected));
		entries.addAll(candidates);
		return entries;
	}

	private int compareWithPin(Entry a, Entry b, LinkedHashSet<String> selected) {
		if (this.pinSelected) {
			boolean aPinned = selected.contains(a.id());
			boolean bPinned = selected.contains(b.id());
			if (aPinned != bPinned) {
				return aPinned ? -1 : 1;
			}
		}
		int cmp = compare(a, b);
		return this.sortDescending ? -cmp : cmp;
	}

	private int compare(Entry a, Entry b) {
		int cmp;
		if (this.sortMode == SORT_CREATIVE) {
			cmp = Integer.compare(creativeIndex(a.item()), creativeIndex(b.item()));
		} else if (this.sortMode == SORT_ID) {
			cmp = a.id().compareTo(b.id());
		} else {
			cmp = a.name().compareToIgnoreCase(b.name());
		}
		return cmp != 0 ? cmp : a.name().compareToIgnoreCase(b.name());
	}

	private static int creativeIndex(Item item) {
		if (item == null) {
			return Integer.MAX_VALUE;
		}
		Map<Item, Integer> order = ContainerBlockCandidates.creativeOrder();
		Integer index = order.get(item);
		return index != null ? index : Integer.MAX_VALUE;
	}

	private void applyFilter() {
		String query = searchText();
		for (Row row : this.rows) {
			row.visible = query.isEmpty() || matches(row, query);
			row.element.setInlineStyleProperty("display", row.visible ? "flex" : "none");
		}
		updateSelectButton();
	}

	private boolean matches(Row row, String query) {
		if (PinyinSearch.matches(row.name, query)) {
			return true;
		}
		return row.id.toLowerCase(Locale.ROOT).contains(query);
	}

	private void updateCount() {
		setText(this.countEl, tr(KEY_SELECTED, currentIds().size()));
		updateSelectButton();
	}

	private void updateSelectButton() {
		LinkedHashSet<String> selected = currentIds();
		boolean allOn = !this.rows.isEmpty();
		for (Row row : this.rows) {
			if (row.visible && !selected.contains(row.id)) {
				allOn = false;
				break;
			}
		}
		setText(this.selectEl, tr(allOn ? KEY_SELECT_NONE : KEY_SELECT_ALL));
	}

	// ==================== 交互 ====================

	private void switchTab(boolean whitelist) {
		if (this.whitelistTab == whitelist) {
			return;
		}
		this.whitelistTab = whitelist;
		refresh();
	}

	private void cycleSort() {
		this.sortMode = (this.sortMode + 1) % SORT_KEYS.length;
		ModConfig.blockListSort = this.sortMode;
		ModConfig.saveState();
		refresh();
	}

	private void toggleSortOrder() {
		this.sortDescending = !this.sortDescending;
		ModConfig.blockListSortDesc = this.sortDescending;
		ModConfig.saveState();
		refresh();
	}

	private void togglePin() {
		playClickSound();
		this.pinSelected = !this.pinSelected;
		if (this.pinEl != null) {
			this.pinEl.getClassList().toggle("on", this.pinSelected);
		}
		ModConfig.blockListPinSelected = this.pinSelected;
		ModConfig.saveState();
		refresh();
	}

	private void toggleView() {
		this.viewMode = (this.viewMode + 1) % VIEW_KEYS.length;
		ModConfig.blockListView = this.viewMode;
		ModConfig.saveState();
		refresh();
	}

	/** 一键全选 / 全不选：只作用于当前搜索可见的行。 */
	private void toggleSelectAll() {
		LinkedHashSet<String> selected = currentIds();
		boolean allOn = !this.rows.isEmpty();
		for (Row row : this.rows) {
			if (row.visible && !selected.contains(row.id)) {
				allOn = false;
				break;
			}
		}
		for (Row row : this.rows) {
			if (!row.visible) {
				continue;
			}
			if (allOn) {
				selected.remove(row.id);
			} else {
				selected.add(row.id);
			}
		}
		write(selected);
		if (this.pinSelected) {
			refresh();
			return;
		}
		for (Row row : this.rows) {
			row.element.getClassList().toggle("on", selected.contains(row.id));
		}
		updateCount();
	}

	private void toggle(String blockId) {
		playClickSound();
		LinkedHashSet<String> selected = currentIds();
		if (!selected.remove(blockId)) {
			selected.add(blockId);
		}
		write(selected);
		if (this.pinSelected) {
			refresh();
			return;
		}
		if (ContainerBlockCandidates.isCandidate(blockId)) {
			for (Row row : this.rows) {
				if (row.id.equals(blockId)) {
					row.element.getClassList().toggle("on", selected.contains(blockId));
				}
			}
		} else {
			// 手填的额外条目一旦取消就从列表里消失，需要重建。
			refresh();
			return;
		}
		updateCount();
	}

	private void addManual() {
		if (this.manualEl == null) {
			return;
		}
		String raw = this.manualEl.getValue();
		raw = raw == null ? "" : raw.trim();
		if (raw.isEmpty()) {
			return;
		}
		String id = raw.indexOf(':') >= 0 ? raw : "minecraft:" + raw;
		Block block = lookup(id);
		if (block == null) {
			setText(this.noteEl, tr(KEY_UNKNOWN, raw));
			return;
		}
		String normalized = BuiltInRegistries.BLOCK.getKey(block).toString();
		LinkedHashSet<String> selected = currentIds();
		if (selected.add(normalized)) {
			write(selected);
			refresh();
		}
	}

	// ==================== 配置读写 ====================

	private static boolean specLoaded() {
		return ForgeConfig.spec().isLoaded();
	}

	/**
	 * 把草稿写进 Forge 的 CLIENT 配置并落盘。
	 *
	 * <p>1.20.1 没有「按路径取值对象」的公开接口，只能从 ConfigTracker 找到本模组的 ModConfig，
	 * 改它持载的 CommentedConfig，再让 spec 清缓存重读一遍。</p>
	 */
	private void saveConfig() {
		net.minecraftforge.fml.config.ModConfig config = forgeClientConfig();
		if (config == null) {
			PortableTerminalMod.LOGGER.warn("Could not find the client config, the block list was not saved.");
			return;
		}
		CommentedConfig data = config.getConfigData();
		if (data == null) {
			PortableTerminalMod.LOGGER.warn("The client config is not loaded, the block list was not saved.");
			return;
		}
		data.set(List.of(ConfigSchema.SECTION_GENERAL, ConfigSchema.KEY_LIST_MODE),
			(this.whitelistTab ? BlockListMode.WHITELIST : BlockListMode.BLACKLIST).name());
		data.set(List.of(ConfigSchema.SECTION_GENERAL, ConfigSchema.KEY_BLACKLIST),
			new ArrayList<>(this.blacklistDraft));
		data.set(List.of(ConfigSchema.SECTION_GENERAL, ConfigSchema.KEY_WHITELIST),
			new ArrayList<>(this.whitelistDraft));
		// 值对象带缓存，改完数据对象必须让它重读，否则取到的还是旧值。
		ForgeConfig.spec().afterReload();
		ForgeConfig.spec().save();
		ForgeConfig.applyAll();
	}

	private static net.minecraftforge.fml.config.ModConfig forgeClientConfig() {
		for (Set<net.minecraftforge.fml.config.ModConfig> configs : ConfigTracker.INSTANCE.configSets().values()) {
			for (net.minecraftforge.fml.config.ModConfig config : configs) {
				if (config.getType() == net.minecraftforge.fml.config.ModConfig.Type.CLIENT
					&& PortableTerminalMod.MOD_ID.equals(config.getModId())) {
					return config;
				}
			}
		}
		return null;
	}

	/** 返回当前标签页草稿的副本，调用方可放心增删后交给 {@link #write(Collection)}。 */
	private LinkedHashSet<String> currentIds() {
		return new LinkedHashSet<>(this.whitelistTab ? this.whitelistDraft : this.blacklistDraft);
	}

	private void write(Collection<String> ids) {
		LinkedHashSet<String> target = this.whitelistTab ? this.whitelistDraft : this.blacklistDraft;
		target.clear();
		target.addAll(ids);
	}

	// ==================== 小工具 ====================

	private String searchText() {
		if (this.searchEl == null) {
			return "";
		}
		String value = this.searchEl.getValue();
		return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
	}

	private static Block lookup(String blockId) {
		ResourceLocation key = ResourceLocation.tryParse(blockId);
		return key == null ? null : BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
	}

	private static String iconOf(Block block) {
		if (block == null) {
			return null;
		}
		Item item = block.asItem();
		return item == Items.AIR ? null : BuiltInRegistries.ITEM.getKey(item).toString();
	}

	private static void bindClick(Document document, String elementId, Runnable action) {
		Element element = document.getElementById(elementId);
		if (element != null) {
			element.addEventListener("click", event -> {
				playClickSound();
				action.run();
			});
		}
	}

	private static void playClickSound() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft != null) {
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		}
	}

	private static void setText(Element element, String text) {
		if (element != null) {
			element.setTextContent(text == null ? "" : text);
		}
	}

	private static String tr(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static String escape(String text) {
		if (text == null) {
			return "";
		}
		return text.replace("&", "&amp;")
			.replace("<", "&lt;")
			.replace(">", "&gt;")
			.replace("\"", "&quot;");
	}
}
