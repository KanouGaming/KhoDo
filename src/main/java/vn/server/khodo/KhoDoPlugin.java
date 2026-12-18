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

    public static class SlotEntry {
        public Material mat;
        public int amount;
        public SlotEntry(Material mat, int amount) { this.mat = mat; this.amount = amount; }
    }

    private final Map<UUID, List<SlotEntry>> playerStorage = new HashMap<>();
    private final Set<UUID> autoPickupDisabled = new HashSet<>();
    private File dataFolder;
    private Economy econ = null;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("Vault") != null) {
            RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
            if (rsp != null) econ = rsp.getProvider();
        }
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new me.clip.placeholderapi.expansion.PlaceholderExpansion() {
                @Override public String getIdentifier() { return "khodo"; }
                @Override public String getAuthor() { return "ServerVN"; }
                @Override public String getVersion() { return "1.0"; }
                @Override public boolean persist() { return true; }
                @Override public String onRequest(org.bukkit.OfflinePlayer p, String params) {
                    if (p == null) return "0";
                    Material m = Material.matchMaterial(params.toUpperCase());
                    if (m == null) return "0";
                    int sum = 0;
                    for (SlotEntry se : getStorage(p.getUniqueId())) if (se.mat == m) sum += se.amount;
                    if (p.isOnline() && p.getPlayer() != null) {
                        for (ItemStack item : p.getPlayer().getInventory().getContents()) {
                            if (item != null && item.getType() == m && !item.hasItemMeta()) sum += item.getAmount();
                        }
                    }
                    return String.valueOf(sum);
                }
            }.register();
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
            case COBBLED_DEEPSLATE -> Material.DEEPSLATE;
            case SAND, RED_SAND -> Material.GLASS;
            default -> mat;
        };
    }

 private boolean canAutoSmelt(Player p) {
     ItemStack hand = p.getInventory().getItemInMainHand();
     if (!hand.hasItemMeta()) return false;
     ItemMeta meta = hand.getItemMeta();
     if (meta.getAsString().contains("tu_nung")) return true;
     if (meta.hasLore() && meta.lore() != null) {
         for (Component line : meta.lore()) {
             if (net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(line).contains("Tự Nung")) return true;
         }
     }
     return false;
 }

    private List<SlotEntry> getStorage(UUID uuid) {
        return playerStorage.computeIfAbsent(uuid, u -> {
            List<SlotEntry> list = new ArrayList<>();
            File file = new File(dataFolder, u + ".yml");
            if (!file.exists()) return list;
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
            for (String line : cfg.getStringList("slots")) {
                String[] parts = line.split(":");
                if (parts.length == 2) {
                    Material m = Material.matchMaterial(parts[0]);
                    int a = Integer.parseInt(parts[1]);
                    if (m != null && a > 0) list.add(new SlotEntry(m, a));
                }
            }
            return list;
        });
    }

    private void savePlayerData(UUID uuid) {
        List<SlotEntry> list = playerStorage.get(uuid);
        if (list == null) return;
        YamlConfiguration cfg = new YamlConfiguration();
        List<String> lines = new ArrayList<>();
        for (SlotEntry se : list) if (se.amount > 0) lines.add(se.mat.name() + ":" + se.amount);
        cfg.set("slots", lines);
        try { cfg.save(new File(dataFolder, uuid + ".yml")); } catch (IOException ignored) {}
    }

    private int addItemsToStorage(List<SlotEntry> list, Material mat, int amount, int maxSlot) {
        int remaining = amount;
        for (SlotEntry se : list) {
            if (se.mat == mat && se.amount < maxSlot) {
                int add = Math.min(remaining, maxSlot - se.amount);
                se.amount += add;
                remaining -= add;
                if (remaining <= 0) return amount;
            }
        }
        while (remaining > 0 && list.size() < 225) {
            int add = Math.min(remaining, maxSlot);
            list.add(new SlotEntry(mat, add));
            remaining -= add;
        }
        return amount - remaining;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { savePlayerData(e.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockDrop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        boolean smelt = canAutoSmelt(p);
        boolean store = !autoPickupDisabled.contains(p.getUniqueId());
        List<SlotEntry> list = getStorage(p.getUniqueId());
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
            int added = addItemsToStorage(list, m, s.getAmount(), maxSlot);
            if (added > 0) {
                if (added >= s.getAmount()) it.remove();
                else s.setAmount(s.getAmount() - added);
            }
        }
        org.bukkit.block.Block b = e.getBlock();
        boolean nearWaterFence = false;
        for (org.bukkit.block.BlockFace face : new org.bukkit.block.BlockFace[]{
                org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH,
                org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST,
                org.bukkit.block.BlockFace.UP, org.bukkit.block.BlockFace.DOWN}) {
            org.bukkit.block.Block rel = b.getRelative(face);
            if (rel.getType() == Material.WATER || (rel.getBlockData() instanceof org.bukkit.block.data.Waterlogged wl && wl.isWaterlogged())) {
                nearWaterFence = true;
                break;
            }
        }
        final boolean isGen = nearWaterFence;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (isGen && b.getType() == Material.AIR) {
                b.setType(Material.COBBLESTONE, true);
            }
            if (p.isOnline()) p.sendBlockChange(b.getLocation(), b.getBlockData());
        }, 1L);

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload") && sender.hasPermission("khodo.admin")) {
            reloadConfig();
            sender.sendMessage(Component.text("Đã tải lại cấu hình KhoDo!", NamedTextColor.GREEN));
            return true;
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("lay") && sender.hasPermission("khodo.admin")) {
            Player target = Bukkit.getPlayerExact(args[1]);
            Material mat = Material.matchMaterial(args[2].toUpperCase());
            int need = Integer.parseInt(args[3]);
            if (target != null && mat != null && need > 0) {
                List<SlotEntry> list = getStorage(target.getUniqueId());
                for (int i = list.size() - 1; i >= 0 && need > 0; i--) {
                    SlotEntry se = list.get(i);
                    if (se.mat == mat) {
                        int take = Math.min(need, se.amount);
                        se.amount -= take;
                        need -= take;
                        if (se.amount <= 0) list.remove(i);
                    }
                }
                for (int i = 0; i < 36 && need > 0; i++) {
                    ItemStack item = target.getInventory().getItem(i);
                    if (item != null && item.getType() == mat && !item.hasItemMeta()) {
                        int take = Math.min(need, item.getAmount());
                        item.setAmount(item.getAmount() - take);
                        need -= take;
                    }
                }
            }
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

        List<SlotEntry> list = getStorage(p.getUniqueId());
        int maxSlot = getMaxPerSlot(p);
        double mult = getSellMult(p);

        int start = (safePage - 1) * 45;
        for (int i = 0; i < 45 && (start + i) < list.size(); i++) {
            SlotEntry se = list.get(start + i);
            double price = getConfig().getDouble("gia-ban." + se.mat.name(), 0.0) * mult;
            ItemStack icon = new ItemStack(se.mat);
            ItemMeta meta = icon.getItemMeta();
            List<Component> lore = new ArrayList<>(List.of(
                    Component.text("Đang chứa: ", NamedTextColor.GRAY).append(Component.text(se.amount + " / " + maxSlot + " cái", NamedTextColor.YELLOW)).decoration(TextDecoration.ITALIC, false),
                    price > 0 ? Component.text("Giá bán: ", NamedTextColor.GRAY).append(Component.text(String.format("%.1f$ / cái", price), NamedTextColor.GREEN)).decoration(TextDecoration.ITALIC, false)
                              : Component.text("Giá bán: Không thể bán", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("▸ Chuột Trái: Rút 1 | Phải: Rút 64 | Shift+Trái: Rút hết ô", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false)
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
                Component.text("Gộp theo rank: " + maxSlot + " cái/ô (Tối đa 225 ô)", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("▸ Nhấn để sắp xếp & dồn ô trong kho!", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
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
        List<SlotEntry> list = getStorage(p.getUniqueId());
        int maxSlot = getMaxPerSlot(p);

        if (e.getClickedInventory() == p.getInventory()) {
            ItemStack clicked = e.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR || clicked.getType() == Material.BEDROCK || clicked.hasItemMeta()) return;
            int want = e.getClick().isShiftClick() ? clicked.getAmount() : (e.isRightClick() ? Math.min(64, clicked.getAmount()) : 1);
            int added = addItemsToStorage(list, clicked.getType(), want, maxSlot);
            if (added > 0) {
                clicked.setAmount(clicked.getAmount() - added);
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
            TreeMap<Material, Integer> totals = new TreeMap<>(Comparator.comparing(Enum::name));
            for (SlotEntry se : list) totals.merge(se.mat, se.amount, Integer::sum);
            list.clear();
            totals.forEach((m, amt) -> addItemsToStorage(list, m, amt, maxSlot));
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
            openKho(p, page);
            return;
        }
        if (slot == 51) {
            if (econ == null) { p.sendMessage(Component.text("Lỗi: Server chưa cài Vault/EssentialsX!", NamedTextColor.RED)); return; }
            double money = 0; int sold = 0; double mult = getSellMult(p);
            int start = e.isRightClick() ? 0 : (page - 1) * 45;
            int end = e.isRightClick() ? list.size() : Math.min(list.size(), page * 45);
            for (int i = end - 1; i >= start; i--) {
                SlotEntry se = list.get(i);
                double pr = getConfig().getDouble("gia-ban." + se.mat.name(), 0.0);
                if (pr > 0 && se.amount > 0) { money += pr * se.amount * mult; sold += se.amount; list.remove(i); }
            }
            if (sold > 0) {
                econ.depositPlayer(p, money);
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
                p.sendMessage(Component.text("Đã bán " + sold + " vật phẩm và nhận được " + String.format("%.1f$", money) + "!", NamedTextColor.GREEN));
                openKho(p, page);
            }
            return;
        }

        int idx = (page - 1) * 45 + slot;
        if (slot >= 0 && slot < 45 && idx < list.size()) {
            SlotEntry se = list.get(idx);
            if (e.getClick() == ClickType.DROP || e.getClick() == ClickType.CONTROL_DROP) {
                if (econ == null) return;
                double pr = getConfig().getDouble("gia-ban." + se.mat.name(), 0.0);
                if (pr <= 0) return;
                double earned = pr * se.amount * getSellMult(p);
                list.remove(idx); econ.depositPlayer(p, earned);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.3f);
                p.sendMessage(Component.text("Đã bán " + se.amount + "x " + se.mat.name() + " nhận được " + String.format("%.1f$", earned) + "!", NamedTextColor.GREEN));
                openKho(p, page);
                return;
            }
            int want = (e.getClick() == ClickType.RIGHT) ? 64 : (e.getClick().isShiftClick() ? se.amount : 1);
            int toGive = Math.min(se.amount, want);
            HashMap<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack(se.mat, toGive));
            int given = toGive - left.values().stream().mapToInt(ItemStack::getAmount).sum();
            if (given > 0) {
                se.amount -= given;
                if (se.amount <= 0) list.remove(idx);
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
