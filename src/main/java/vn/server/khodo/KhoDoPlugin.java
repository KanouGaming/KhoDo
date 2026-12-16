package vn.server.khodo;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class KhoDoPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private final Map<UUID, LinkedHashMap<Material, Integer>> playerStorage = new HashMap<>();
    private final Set<UUID> autoPickupDisabled = new HashSet<>();
    private File dataFolder;
    private Economy econ = null;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("Vault") != null) {
            RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
            if (rsp != null) econ = rsp.getProvider();
        }
        if (!getConfig().contains("gia-ban")) {
            Map<String, Double> p = new LinkedHashMap<>();
            p.put("COBBLESTONE", 1.0); p.put("COBBLED_DEEPSLATE", 1.0); p.put("STONE", 1.0); p.put("DEEPSLATE", 1.0);
            p.put("ANDESITE", 1.0); p.put("DIORITE", 1.0); p.put("GRANITE", 1.0); p.put("DIRT", 1.0);
            p.put("GRAVEL", 1.0); p.put("SAND", 1.0); p.put("NETHERRACK", 1.0); p.put("LAPIS_LAZULI", 2.0);
            p.put("REDSTONE", 3.0); p.put("COAL", 4.0); p.put("RAW_COPPER", 3.0); p.put("COPPER_INGOT", 5.0);
            p.put("RAW_IRON", 5.0); p.put("IRON_INGOT", 8.0); p.put("RAW_GOLD", 8.0); p.put("GOLD_INGOT", 12.0);
            p.put("EMERALD", 18.0); p.put("DIAMOND", 25.0); p.put("QUARTZ", 5.0); p.put("AMETHYST_SHARD", 5.0);
            p.put("ANCIENT_DEBRIS", 60.0); p.put("NETHERITE_SCRAP", 75.0); p.put("NETHERITE_INGOT", 300.0); p.put("OBSIDIAN", 20.0);
            getConfig().createSection("gia-ban", p);
            saveConfig();
        }
        dataFolder = new File(getDataFolder(), "userdata");
        if (!dataFolder.exists()) dataFolder.mkdirs();
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("kho")).setExecutor(this);
    }

    @Override
    public void onDisable() { playerStorage.keySet().forEach(this::savePlayerData); }

    private int getMaxPerSlot(Player p) {
        if (p.hasPermission("khodo.rank.daigia") || p.isOp()) return 5000;
        return p.hasPermission("khodo.rank.trungnong") ? 1000 : 500;
    }

    private double getSellMult(Player p) {
        if (p.hasPermission("khodo.rank.daigia") || p.isOp()) return 1.35;
        return p.hasPermission("khodo.rank.trungnong") ? 1.15 : 1.0;
    }

    private Material smeltMaterial(Material mat) {
        return switch (mat) {
            case RAW_IRON -> Material.IRON_INGOT;
            case RAW_GOLD -> Material.GOLD_INGOT;
            case RAW_COPPER -> Material.COPPER_INGOT;
            case ANCIENT_DEBRIS -> Material.NETHERITE_SCRAP;
            case COBBLESTONE -> Material.STONE;
            case COBBLED_DEEPSLATE -> Material.DEEPSLATE;
            case SAND, RED_SAND -> Material.GLASS;
            default -> mat;
        };
    }

    private boolean canAutoSmelt(Player p) {
        if (p.hasPermission("khodo.autosmelt")) return true;
        ItemStack hand = p.getInventory().getItemInMainHand();
        return hand.hasItemMeta() && String.valueOf(hand.getItemMeta()).contains("tu_nung");
    }

    private LinkedHashMap<Material, Integer> getStorage(UUID uuid) {
        return playerStorage.computeIfAbsent(uuid, u -> {
            LinkedHashMap<Material, Integer> map = new LinkedHashMap<>();
            File file = new File(dataFolder, u + ".yml");
            if (!file.exists()) return map;
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
            for (String k : cfg.getKeys(false)) {
                Material m = Material.matchMaterial(k);
                int a = cfg.getInt(k);
                if (m != null && a > 0) map.put(m, a);
            }
            return map;
        });
    }

    private void savePlayerData(UUID uuid) {
        LinkedHashMap<Material, Integer> map = playerStorage.get(uuid);
        if (map == null) return;
        YamlConfiguration cfg = new YamlConfiguration();
        map.forEach((k, v) -> { if (v > 0) cfg.set(k.name(), v); });
        try { cfg.save(new File(dataFolder, uuid + ".yml")); } catch (IOException ignored) {}
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { savePlayerData(e.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDrop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        boolean smelt = canAutoSmelt(p);
        boolean store = !autoPickupDisabled.contains(p.getUniqueId());
        LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
        int maxSlot = getMaxPerSlot(p);

        Iterator<Item> it = e.getItems().iterator();
        while (it.hasNext()) {
            Item itemEntity = it.next();
            ItemStack s = itemEntity.getItemStack();
            if (s.getType() == Material.BEDROCK || s.hasItemMeta()) continue;
            Material m = smelt ? smeltMaterial(s.getType()) : s.getType();
            s.setType(m);
            itemEntity.setItemStack(s);

            if (!store) continue;
            int cur = map.getOrDefault(m, 0);
            if (cur == 0 && map.size() >= 225) continue;
            int add = Math.min(s.getAmount(), maxSlot - cur);
            if (add > 0) {
                map.put(m, cur + add);
                if (add >= s.getAmount()) it.remove();
                else s.setAmount(s.getAmount() - add);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload") && sender.hasPermission("khodo.admin")) {
            reloadConfig();
            sender.sendMessage(Component.text("Đã tải lại cấu hình KhoDo!", NamedTextColor.GREEN));
            return true;
        }
        if (sender instanceof Player p) openKho(p, 1);
        return true;
    }

    public void openKho(Player p, int page) {
        int safePage = Math.max(1, Math.min(5, page));
        KhoHolder holder = new KhoHolder(safePage);
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text("Kho - Trang " + safePage + "/5").color(NamedTextColor.GOLD).decorate(TextDecoration.BOLD));
        holder.setInventory(inv);

        LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
        List<Map.Entry<Material, Integer>> entries = new ArrayList<>(map.entrySet());
        int maxSlot = getMaxPerSlot(p);
        double mult = getSellMult(p);

        int start = (safePage - 1) * 45;
        for (int i = 0; i < 45 && (start + i) < entries.size(); i++) {
            Map.Entry<Material, Integer> e = entries.get(start + i);
            double price = getConfig().getDouble("gia-ban." + e.getKey().name(), 0.0) * mult;
            ItemStack icon = new ItemStack(e.getKey());
            ItemMeta meta = icon.getItemMeta();
            List<Component> lore = new ArrayList<>(List.of(
                    Component.text("Đang chứa: ", NamedTextColor.GRAY).append(Component.text(e.getValue() + " / " + maxSlot + " cái", NamedTextColor.YELLOW)).decoration(TextDecoration.ITALIC, false),
                    price > 0 ? Component.text("Giá bán: ", NamedTextColor.GRAY).append(Component.text(String.format("%.1f$ / cái", price), NamedTextColor.GREEN)).decoration(TextDecoration.ITALIC, false)
                              : Component.text("Giá bán: Không thể bán", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("▸ Chuột Trái: Rút 1 | Phải: Rút 64 | Shift+Trái: Rút hết", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false)
            ));
            if (price > 0) lore.add(Component.text("▸ Phím Q (Vứt đồ): Bán sạch ô này", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            icon.setItemMeta(meta);
            inv.setItem(i, icon);
        }

        ItemStack glass = createBtn(Material.BLACK_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY, List.of());
        for (int s = 45; s <= 53; s++) inv.setItem(s, glass);
        if (safePage > 1) inv.setItem(45, createBtn(Material.ARROW, "◀ Trang Trước", NamedTextColor.YELLOW, List.of()));
        inv.setItem(47, createBtn(Material.HOPPER, "Sắp xếp & Nén kho", NamedTextColor.GREEN, List.of(
                Component.text("Gộp theo rank: " + maxSlot + " cái/ô", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("▸ Nhấn để cất đồ từ túi vào kho & sắp xếp!", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
        )));
        boolean on = !autoPickupDisabled.contains(p.getUniqueId());
        inv.setItem(49, createBtn(on ? Material.LIME_DYE : Material.GRAY_DYE, on ? "Tự động hút: ĐANG BẬT" : "Tự động hút: ĐANG TẮT", on ? NamedTextColor.GREEN : NamedTextColor.RED, List.of()));
        inv.setItem(51, createBtn(Material.GOLD_INGOT, "Bán Khoáng Sản", NamedTextColor.GOLD, List.of(
                Component.text("Hệ số Rank: " + mult + "x", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("▸ Chuột Trái: Bán TRANG " + safePage + " | Phải: Bán CẢ KHO", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
        )));
        if (safePage < 5) inv.setItem(53, createBtn(Material.ARROW, "Trang Sau ▶", NamedTextColor.YELLOW, List.of()));
        p.openInventory(inv);
    }

    private ItemStack createBtn(Material mat, String name, NamedTextColor color, List<Component> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color).decorate(TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        if (!lore.isEmpty()) meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof KhoHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;

        int page = holder.page;
        LinkedHashMap<Material, Integer> map = getStorage(p.getUniqueId());
        int maxSlot = getMaxPerSlot(p);

        if (e.getClickedInventory() == p.getInventory()) {
            ItemStack clicked = e.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR || clicked.getType() == Material.BEDROCK || clicked.hasItemMeta()) return;
            int cur = map.getOrDefault(clicked.getType(), 0);
            if (cur == 0 && map.size() >= 225) return;
            int want = e.getClick().isShiftClick() ? clicked.getAmount() : (e.isRightClick() ? Math.min(64, clicked.getAmount()) : 1);
            int add = Math.min(want, maxSlot - cur);
            if (add > 0) {
                map.put(clicked.getType(), cur + add);
                clicked.setAmount(clicked.getAmount() - add);
                p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.4f);
                openKho(p, page);
            }
            return;
        }

        if (e.getClickedInventory() != e.getInventory()) return;
        int slot = e.getSlot();

        if (slot == 45 && page > 1) { openKho(p, page - 1); return; }
        if (slot == 53 && page < 5) { openKho(p, page + 1); return; }
        if (slot == 49) {
            if (!autoPickupDisabled.remove(p.getUniqueId())) autoPickupDisabled.add(p.getUniqueId());
            openKho(p, page);
            return;
        }
        if (slot == 47) {
            for (int i = 0; i < 36; i++) {
                ItemStack invItem = p.getInventory().getItem(i);
                if (invItem == null || invItem.getType() == Material.AIR || invItem.hasItemMeta()) continue;
                int cur = map.getOrDefault(invItem.getType(), 0);
                if (cur == 0 && map.size() >= 225) continue;
                int add = Math.min(invItem.getAmount(), maxSlot - cur);
                if (add > 0) { map.put(invItem.getType(), cur + add); invItem.setAmount(invItem.getAmount() - add); }
            }
            TreeMap<Material, Integer> sorted = new TreeMap<>(Comparator.comparing(Enum::name));
            sorted.putAll(map); map.clear(); map.putAll(sorted);
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
            openKho(p, page);
            return;
        }
        if (slot == 51) {
            if (econ == null) { p.sendMessage(Component.text("Lỗi: Server chưa cài Vault/EssentialsX!", NamedTextColor.RED)); return; }
            double money = 0; int sold = 0; double mult = getSellMult(p);
            List<Material> keys = new ArrayList<>(map.keySet());
            int start = e.isRightClick() ? 0 : (page - 1) * 45;
            int end = e.isRightClick() ? keys.size() : Math.min(keys.size(), page * 45);
            for (int i = start; i < end; i++) {
                Material m = keys.get(i);
                double pr = getConfig().getDouble("gia-ban." + m.name(), 0.0);
                int amt = map.getOrDefault(m, 0);
                if (pr > 0 && amt > 0) { money += pr * amt * mult; sold += amt; map.remove(m); }
            }
            if (sold > 0) {
                econ.depositPlayer(p, money);
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
                p.sendMessage(Component.text("Đã bán " + sold + " vật phẩm và nhận được " + String.format("%.1f$", money) + "!", NamedTextColor.GREEN));
                openKho(p, page);
            }
            return;
        }

        if (slot >= 0 && slot < 45 && e.getCurrentItem() != null && e.getCurrentItem().getType() != Material.AIR) {
            Material mat = e.getCurrentItem().getType();
            int cur = map.getOrDefault(mat, 0);
            if (cur <= 0) return;

            if (e.getClick() == ClickType.DROP || e.getClick() == ClickType.CONTROL_DROP) {
                if (econ == null) return;
                double pr = getConfig().getDouble("gia-ban." + mat.name(), 0.0);
                if (pr <= 0) return;
                double earned = pr * cur * getSellMult(p);
                map.remove(mat); econ.depositPlayer(p, earned);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.3f);
                p.sendMessage(Component.text("Đã bán " + cur + "x " + mat.name() + " nhận được " + String.format("%.1f$", earned) + "!", NamedTextColor.GREEN));
                openKho(p, page);
                return;
            }

            int want = (e.getClick() == ClickType.RIGHT) ? 64 : (e.getClick().isShiftClick() ? cur : 1);
            int toGive = Math.min(cur, want);
            HashMap<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack(mat, toGive));
            int given = toGive - left.values().stream().mapToInt(ItemStack::getAmount).sum();
            if (given > 0) {
                if (cur - given <= 0) map.remove(mat); else map.put(mat, cur - given);
                p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.2f);
                openKho(p, page);
            }
        }
    }

    private static class KhoHolder implements InventoryHolder {
        final int page; private Inventory inv;
        KhoHolder(int page) { this.page = page; }
        void setInventory(Inventory inv) { this.inv = inv; }
        @Override public Inventory getInventory() { return inv; }
    }
}
