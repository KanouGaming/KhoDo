package vn.server.khodo;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class KhoDoPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private final Map<UUID, LinkedHashMap<Material, Integer>> playerStorage = new HashMap<>();
    private final Set<UUID> autoPickupDisabled = new HashSet<>();
    private File dataFolder;

    @Override
    public void onEnable() {
        dataFolder = new File(getDataFolder(), "userdata");
        if (!dataFolder.exists()) dataFolder.mkdirs();
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("kho")).setExecutor(this);
        getLogger().info("KhoDo v1.0 da kich hoat thanh cong!");
    }

    @Override
    public void onDisable() {
        for (UUID uuid : playerStorage.keySet()) {
            savePlayerData(uuid);
        }
    }

    private int getMaxPerSlot(Player p) {
        if (p.hasPermission("khodo.rank.daigia") || p.isOp()) return 5000;
        if (p.hasPermission("khodo.rank.trungnong")) return 1000;
        return 500;
    }

    private LinkedHashMap<Material, Integer> getStorage(UUID uuid) {
        return playerStorage.computeIfAbsent(uuid, this::loadPlayerData);
    }

    private LinkedHashMap<Material, Integer> loadPlayerData(UUID uuid) {
        LinkedHashMap<Material, Integer> map = new LinkedHashMap<>();
        File file = new File(dataFolder, uuid + ".yml");
        if (!file.exists()) return map;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        for (String key : cfg.getKeys(false)) {
            Material mat = Material.matchMaterial(key);
            int amt = cfg.getInt(key);
            if (mat != null && amt > 0) map.put(mat, amt);
        }
        return map;
    }

    private void savePlayerData(UUID uuid) {
        LinkedHashMap<Material, Integer> map = playerStorage.get(uuid);
        if (map == null) return;
        File file = new File(dataFolder, uuid + ".yml");
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<Material, Integer> entry : map.entrySet()) {
            if (entry.getValue() > 0) cfg.set(entry.getKey().name(), entry.getValue());
        }
        try { cfg.save(file); } catch (IOException ignored) {}
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        savePlayerData(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDrop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        if (autoPickupDisabled.contains(p.getUniqueId())) return;

        LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
        int maxSlot = getMaxPerSlot(p);
        Iterator<Item> it = e.getItems().iterator();

        while (it.hasNext()) {
            Item itemEntity = it.next();
            ItemStack stack = itemEntity.getItemStack();
            Material mat = stack.getType();
            if (mat == Material.BEDROCK || stack.hasItemMeta()) continue;

            int current = map.getOrDefault(mat, 0);
            if (current == 0 && map.size() >= 225) continue;

            int canAdd = Math.min(stack.getAmount(), maxSlot - current);
            if (canAdd > 0) {
                map.put(mat, current + canAdd);
                if (canAdd >= stack.getAmount()) {
                    it.remove();
                } else {
                    stack.setAmount(stack.getAmount() - canAdd);
                }
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        openKho(p, 1);
        return true;
    }

    public void openKho(Player p, int page) {
        int safePage = Math.max(1, Math.min(5, page));
        KhoHolder holder = new KhoHolder(safePage);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text("Kho - Trang " + safePage + "/5").color(NamedTextColor.GOLD).decorate(TextDecoration.BOLD));
        holder.setInventory(inv);

        LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
        List<Map.Entry<Material, Integer>> entries = new ArrayList<>(map.entrySet());
        int maxSlot = getMaxPerSlot(p);

        int start = (safePage - 1) * 45;
        for (int i = 0; i < 45; i++) {
            int idx = start + i;
            if (idx >= entries.size()) break;
            Map.Entry<Material, Integer> entry = entries.get(idx);
            ItemStack icon = new ItemStack(entry.getKey());
            ItemMeta meta = icon.getItemMeta();
            meta.lore(List.of(
                    Component.text("Đang chứa: ", NamedTextColor.GRAY).append(Component.text(entry.getValue() + " / " + maxSlot + " cái", NamedTextColor.YELLOW)).decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("▸ Chuột Trái: Rút 1 cái", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false),
                    Component.text("▸ Chuột Phải: Rút 64 cái", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false),
                    Component.text("▸ Shift + Trái: Rút tối đa đầy túi", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false)
            ));
            icon.setItemMeta(meta);
            inv.setItem(i, icon);
        }

        ItemStack glass = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta gm = glass.getItemMeta();
        gm.displayName(Component.text(" "));
        glass.setItemMeta(gm);
        for (int s = 45; s <= 53; s++) inv.setItem(s, glass);

        if (safePage > 1) {
            inv.setItem(45, createButton(Material.ARROW, "◀ Trang Trước", NamedTextColor.YELLOW));
        }

        ItemStack hopper = new ItemStack(Material.HOPPER);
        ItemMeta hm = hopper.getItemMeta();
        hm.displayName(Component.text("Sắp xếp & Nén kho", NamedTextColor.GREEN).decorate(TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        hm.lore(List.of(
                Component.text("Gộp theo rank: " + maxSlot + " cái/ô", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("▸ Nhấn để cất toàn bộ đồ từ túi vào kho & sắp xếp!", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
        ));
        hopper.setItemMeta(hm);
        inv.setItem(47, hopper);

        boolean enabled = !autoPickupDisabled.contains(p.getUniqueId());
        inv.setItem(49, createButton(enabled ? Material.LIME_DYE : Material.GRAY_DYE,
                enabled ? "Tự động hút: ĐANG BẬT" : "Tự động hút: ĐANG TẮT",
                enabled ? NamedTextColor.GREEN : NamedTextColor.RED));

        if (safePage < 5) {
            inv.setItem(53, createButton(Material.ARROW, "Trang Sau ▶", NamedTextColor.YELLOW));
        }

        p.openInventory(inv);
    }

    private ItemStack createButton(Material mat, String name, NamedTextColor color) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color).decorate(TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof KhoHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getInventory()) return;

        int slot = e.getSlot();
        int page = holder.page;

        if (slot == 45 && page > 1) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
            openKho(p, page - 1);
            return;
        }
        if (slot == 53 && page < 5) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
            openKho(p, page + 1);
            return;
        }
        if (slot == 49) {
            if (autoPickupDisabled.contains(p.getUniqueId())) autoPickupDisabled.remove(p.getUniqueId());
            else autoPickupDisabled.add(p.getUniqueId());
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1f);
            openKho(p, page);
            return;
        }
        if (slot == 47) {
            LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
            int maxSlot = getMaxPerSlot(p);
            for (int i = 0; i < 36; i++) {
                ItemStack invItem = p.getInventory().getItem(i);
                if (invItem == null || invItem.getType() == Material.AIR || invItem.hasItemMeta()) continue;
                Material mat = invItem.getType();
                int cur = map.getOrDefault(mat, 0);
                if (cur == 0 && map.size() >= 225) continue;
                int add = Math.min(invItem.getAmount(), maxSlot - cur);
                if (add > 0) {
package vn.server.khodo;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class KhoDoPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private final Map<UUID, LinkedHashMap<Material, Integer>> playerStorage = new HashMap<>();
    private final Set<UUID> autoPickupDisabled = new HashSet<>();
    private File dataFolder;

    @Override
    public void onEnable() {
        dataFolder = new File(getDataFolder(), "userdata");
        if (!dataFolder.exists()) dataFolder.mkdirs();
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("kho")).setExecutor(this);
        getLogger().info("KhoDo v1.0 da kich hoat thanh cong!");
    }

    @Override
    public void onDisable() {
        for (UUID uuid : playerStorage.keySet()) {
            savePlayerData(uuid);
        }
    }

    private int getMaxPerSlot(Player p) {
        if (p.hasPermission("khodo.rank.daigia") || p.isOp()) return 5000;
        if (p.hasPermission("khodo.rank.trungnong")) return 1000;
        return 500;
    }

    private LinkedHashMap<Material, Integer> getStorage(UUID uuid) {
        return playerStorage.computeIfAbsent(uuid, this::loadPlayerData);
    }

    private LinkedHashMap<Material, Integer> loadPlayerData(UUID uuid) {
        LinkedHashMap<Material, Integer> map = new LinkedHashMap<>();
        File file = new File(dataFolder, uuid + ".yml");
        if (!file.exists()) return map;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        for (String key : cfg.getKeys(false)) {
            Material mat = Material.matchMaterial(key);
            int amt = cfg.getInt(key);
            if (mat != null && amt > 0) map.put(mat, amt);
        }
        return map;
    }

    private void savePlayerData(UUID uuid) {
        LinkedHashMap<Material, Integer> map = playerStorage.get(uuid);
        if (map == null) return;
        File file = new File(dataFolder, uuid + ".yml");
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<Material, Integer> entry : map.entrySet()) {
            if (entry.getValue() > 0) cfg.set(entry.getKey().name(), entry.getValue());
        }
        try { cfg.save(file); } catch (IOException ignored) {}
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        savePlayerData(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDrop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        if (autoPickupDisabled.contains(p.getUniqueId())) return;

        LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
        int maxSlot = getMaxPerSlot(p);
        Iterator<Item> it = e.getItems().iterator();

        while (it.hasNext()) {
            Item itemEntity = it.next();
            ItemStack stack = itemEntity.getItemStack();
            Material mat = stack.getType();
            if (mat == Material.BEDROCK || stack.hasItemMeta()) continue;

            int current = map.getOrDefault(mat, 0);
            if (current == 0 && map.size() >= 225) continue;

            int canAdd = Math.min(stack.getAmount(), maxSlot - current);
            if (canAdd > 0) {
                map.put(mat, current + canAdd);
                if (canAdd >= stack.getAmount()) {
                    it.remove();
                } else {
                    stack.setAmount(stack.getAmount() - canAdd);
                }
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        openKho(p, 1);
        return true;
    }

    public void openKho(Player p, int page) {
        int safePage = Math.max(1, Math.min(5, page));
        KhoHolder holder = new KhoHolder(safePage);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text("Kho - Trang " + safePage + "/5").color(NamedTextColor.GOLD).decorate(TextDecoration.BOLD));
        holder.setInventory(inv);

        LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
        List<Map.Entry<Material, Integer>> entries = new ArrayList<>(map.entrySet());
        int maxSlot = getMaxPerSlot(p);

        int start = (safePage - 1) * 45;
        for (int i = 0; i < 45; i++) {
            int idx = start + i;
            if (idx >= entries.size()) break;
            Map.Entry<Material, Integer> entry = entries.get(idx);
            ItemStack icon = new ItemStack(entry.getKey());
            ItemMeta meta = icon.getItemMeta();
            meta.lore(List.of(
                    Component.text("Đang chứa: ", NamedTextColor.GRAY).append(Component.text(entry.getValue() + " / " + maxSlot + " cái", NamedTextColor.YELLOW)).decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("▸ Chuột Trái: Rút 1 cái", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false),
                    Component.text("▸ Chuột Phải: Rút 64 cái", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false),
                    Component.text("▸ Shift + Trái: Rút tối đa đầy túi", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false)
            ));
            icon.setItemMeta(meta);
            inv.setItem(i, icon);
        }

        ItemStack glass = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta gm = glass.getItemMeta();
        gm.displayName(Component.text(" "));
        glass.setItemMeta(gm);
        for (int s = 45; s <= 53; s++) inv.setItem(s, glass);

        if (safePage > 1) {
            inv.setItem(45, createButton(Material.ARROW, "◀ Trang Trước", NamedTextColor.YELLOW));
        }

        ItemStack hopper = new ItemStack(Material.HOPPER);
        ItemMeta hm = hopper.getItemMeta();
        hm.displayName(Component.text("Sắp xếp & Nén kho", NamedTextColor.GREEN).decorate(TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        hm.lore(List.of(
                Component.text("Gộp theo rank: " + maxSlot + " cái/ô", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("▸ Nhấn để cất toàn bộ đồ từ túi vào kho & sắp xếp!", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
        ));
        hopper.setItemMeta(hm);
        inv.setItem(47, hopper);

        boolean enabled = !autoPickupDisabled.contains(p.getUniqueId());
        inv.setItem(49, createButton(enabled ? Material.LIME_DYE : Material.GRAY_DYE,
                enabled ? "Tự động hút: ĐANG BẬT" : "Tự động hút: ĐANG TẮT",
                enabled ? NamedTextColor.GREEN : NamedTextColor.RED));

        if (safePage < 5) {
            inv.setItem(53, createButton(Material.ARROW, "Trang Sau ▶", NamedTextColor.YELLOW));
        }

        p.openInventory(inv);
    }

    private ItemStack createButton(Material mat, String name, NamedTextColor color) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color).decorate(TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof KhoHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getInventory()) return;

        int slot = e.getSlot();
        int page = holder.page;

        if (slot == 45 && page > 1) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
            openKho(p, page - 1);
            return;
        }
        if (slot == 53 && page < 5) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
            openKho(p, page + 1);
            return;
        }
        if (slot == 49) {
            if (autoPickupDisabled.contains(p.getUniqueId())) autoPickupDisabled.remove(p.getUniqueId());
            else autoPickupDisabled.add(p.getUniqueId());
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1f);
            openKho(p, page);
            return;
        }
        if (slot == 47) {
            LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
            int maxSlot = getMaxPerSlot(p);
            for (int i = 0; i < 36; i++) {
                ItemStack invItem = p.getInventory().getItem(i);
                if (invItem == null || invItem.getType() == Material.AIR || invItem.hasItemMeta()) continue;
                Material mat = invItem.getType();
                int cur = map.getOrDefault(mat, 0);
                if (cur == 0 && map.size() >= 225) continue;
                int add = Math.min(invItem.getAmount(), maxSlot - cur);
                if (add > 0) {
                    map.put(mat, cur + add);
                    invItem.setAmount(invItem.getAmount() - add);
                }
            }
            TreeMap<Material, Integer> sorted = new TreeMap<>(Comparator.comparing(Enum::name));
            sorted.putAll(map);
            map.clear();
            map.putAll(sorted);
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
            openKho(p, page);
            return;
        }

        if (slot >= 0 && slot < 45 && e.getCurrentItem() != null && e.getCurrentItem().getType() != Material.AIR) {
            Material mat = e.getCurrentItem().getType();
            LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
            int cur = map.getOrDefault(mat, 0);
            if (cur <= 0) return;

            int want = 1;
            if (e.getClick() == ClickType.RIGHT) want = 64;
            else if (e.getClick().isShiftClick()) want = cur;

            int toGive = Math.min(cur, want);
            HashMap<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack(mat, toGive));
            int notFit = left.values().stream().mapToInt(ItemStack::getAmount).sum();
            int actualGiven = toGive - notFit;

            if (actualGiven > 0) {
                int remain = cur - actualGiven;
                if (remain <= 0) map.remove(mat);
                else map.put(mat, remain);
                p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.2f);
                openKho(p, page);
            }
        }
    }

    private static class KhoHolder implements InventoryHolder {
        final int page;
        private Inventory inv;
        KhoHolder(int page) { this.page = page; }
        void setInventory(Inventory inv) { this.inv = inv; }
        @Override public Inventory getInventory() { return inv; }
    }
}
