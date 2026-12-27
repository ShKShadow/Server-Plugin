package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import com.example.baseplugin.stats.PlayerStats;
import com.example.baseplugin.stats.StatsManager;
import com.example.baseplugin.util.MoneyFormat;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Boutiques sur coffres (données dans shops.yml).
 *
 * Créer      : sneak + clic droit sur un coffre avec l'objet en main, puis taper le prix à l'unité dans le chat.
 * Remettre   : clic droit sur ton coffre à main vide, puis déposer l'objet (seul cet objet est accepté).
 * Acheter    : clic droit sur le coffre = 1 unité ; sneak + clic droit = jusqu'à 64 unités.
 * Protection : seul le propriétaire peut casser son coffre ; les autres ne peuvent pas l'ouvrir ni en retirer le stock.
 */
public final class ChestShopManager implements Listener {

    private static final int MAX_STACK_BUY = 64;
    private static final double MAX_PRICE = 1_000_000_000.0;

    public static final class Shop {
        final String key;
        final UUID owner;
        final String ownerName;
        final Material material;
        final double price;
        final Location location;

        Shop(String key, UUID owner, String ownerName, Material material, double price, Location location) {
            this.key = key;
            this.owner = owner;
            this.ownerName = ownerName;
            this.material = material;
            this.price = price;
            this.location = location;
        }
    }

    private record PendingPrice(Location chest, Material material) {
    }

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final File file;
    private final YamlConfiguration data;
    private final Map<String, Shop> shops = new LinkedHashMap<>();
    private final Map<UUID, PendingPrice> pending = new ConcurrentHashMap<>();

    public ChestShopManager(JavaPlugin plugin, BasePlugin base) {
        this.plugin = plugin;
        this.stats = base.getStatsManager();
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "shops.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        load();
    }

    // ---------- Données ----------

    static String keyOf(Location l) {
        return l.getWorld().getName() + ":" + l.getBlockX() + ":" + l.getBlockY() + ":" + l.getBlockZ();
    }

    static String pretty(Material m) {
        return m.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private void load() {
        ConfigurationSection section = data.getConfigurationSection("shops");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            ConfigurationSection s = section.getConfigurationSection(key);
            if (s == null) continue;
            World world = Bukkit.getWorld(s.getString("world", ""));
            Material material = Material.matchMaterial(s.getString("material", ""));
            UUID owner;
            try {
                owner = UUID.fromString(s.getString("owner", ""));
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (world == null || material == null) continue;
            Location loc = new Location(world, s.getInt("x"), s.getInt("y"), s.getInt("z"));
            shops.put(key, new Shop(key, owner, s.getString("owner-name", "?"),
                    material, s.getDouble("price"), loc));
        }
        plugin.getLogger().info("shops.yml chargé : " + shops.size() + " boutique(s) sur coffre.");
    }

    private void save() {
        data.set("shops", null);
        for (Shop s : shops.values()) {
            String p = "shops." + s.key;
            data.set(p + ".owner", s.owner.toString());
            data.set(p + ".owner-name", s.ownerName);
            data.set(p + ".material", s.material.name());
            data.set(p + ".price", s.price);
            data.set(p + ".world", s.location.getWorld().getName());
            data.set(p + ".x", s.location.getBlockX());
            data.set(p + ".y", s.location.getBlockY());
            data.set(p + ".z", s.location.getBlockZ());
        }
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder shops.yml : " + e.getMessage());
        }
    }

    private Shop shopAt(Block block) {
        if (block.getType() != Material.CHEST) return null;
        return shops.get(keyOf(block.getLocation()));
    }

    private Shop shopOfInventory(Inventory inv) {
        if (inv.getHolder() instanceof Chest chest) {
            return shops.get(keyOf(chest.getLocation()));
        }
        return null;
    }

    private static Chest chestOf(Shop s) {
        Block b = s.location.getBlock();
        return b.getState() instanceof Chest c ? c : null;
    }

    private static int count(Inventory inv, Material m) {
        int n = 0;
        for (ItemStack it : inv.getContents()) {
            if (it != null && it.getType() == m) n += it.getAmount();
        }
        return n;
    }

    private static boolean hasOnlyMaterial(Inventory inv, Material m) {
        for (ItemStack it : inv.getContents()) {
            if (it != null && !it.getType().isAir() && it.getType() != m) return false;
        }
        return true;
    }

    /** Stock actuel d'une boutique. */
    public int stock(Shop s) {
        Chest c = chestOf(s);
        return c == null ? 0 : count(c.getInventory(), s.material);
    }

    /** Boutiques en stock dont le nom d'item contient la recherche, triées par prix. */
    public List<Shop> search(String query) {
        String q = query.toLowerCase(Locale.ROOT).trim().replace(' ', '_');
        List<Shop> found = new ArrayList<>();
        for (Shop s : shops.values()) {
            if (!s.material.name().toLowerCase(Locale.ROOT).contains(q)) continue;
            if (stock(s) <= 0) continue;
            found.add(s);
        }
        found.sort(Comparator.comparingDouble(s -> s.price));
        return found;
    }

    // ---------- Clic droit sur un coffre ----------

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = e.getClickedBlock();
        if (block == null || block.getType() != Material.CHEST) return;

        Player p = e.getPlayer();
        Shop shop = shopAt(block);
        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean holding = !hand.getType().isAir();

        // Sneak + objet en main : créer (ou modifier) une boutique
        if (p.isSneaking() && holding) {
            e.setCancelled(true);
            if (shop != null && !shop.owner.equals(p.getUniqueId())) {
                p.sendMessage("§cCe coffre appartient à " + shop.ownerName + ".");
                return;
            }
            Chest chest = (Chest) block.getState();
            if (!hasOnlyMaterial(chest.getInventory(), hand.getType())) {
                p.sendMessage("§cCe coffre contient d'autres objets. Vide-le avant de créer la boutique.");
                return;
            }
            pending.put(p.getUniqueId(), new PendingPrice(block.getLocation(), hand.getType()));
            p.sendMessage("§eTape dans le chat le prix à l'unité de §f" + pretty(hand.getType()) + " §e(ou §fannuler§e).");
            return;
        }

        if (shop == null) return; // coffre normal : on ne touche à rien
        e.setCancelled(true);     // coffre de boutique : on n'ouvre pas le coffre par le clic

        if (shop.owner.equals(p.getUniqueId())) {
            Chest chest = (Chest) block.getState();
            p.openInventory(chest.getInventory());
            p.sendMessage("§7Dépose ici ton stock de §f" + pretty(shop.material) + "§7 (seul cet objet est accepté).");
            return;
        }

        buy(p, shop, p.isSneaking());
    }

    private void buy(Player buyer, Shop shop, boolean stack) {
        Chest chest = chestOf(shop);
        if (chest == null) {
            buyer.sendMessage("§cCette boutique n'existe plus.");
            return;
        }
        Inventory inv = chest.getInventory();
        int stock = count(inv, shop.material);
        if (stock <= 0) {
            buyer.sendMessage("§cRupture de stock.");
            return;
        }

        PlayerStats bstats = stats.get(buyer.getUniqueId());
        int affordable = (int) Math.floor(bstats.getMoney() / shop.price);
        int wanted = stack ? MAX_STACK_BUY : 1;
        int qty = Math.min(Math.min(stock, affordable), wanted);
        if (qty <= 0) {
            buyer.sendMessage("§cTu n'as pas assez d'argent (prix : " + MoneyFormat.formatMoney(shop.price) + " l'unité).");
            return;
        }

        double total = qty * shop.price;
        inv.removeItem(new ItemStack(shop.material, qty));
        bstats.setMoney(bstats.getMoney() - total);
        PlayerStats ownerStats = stats.get(shop.owner);
        ownerStats.setMoney(ownerStats.getMoney() + total);
        stats.save();

        Map<Integer, ItemStack> rest = buyer.getInventory().addItem(new ItemStack(shop.material, qty));
        for (ItemStack r : rest.values()) {
            buyer.getWorld().dropItemNaturally(buyer.getLocation(), r);
        }

        buyer.sendMessage("§aTu as acheté §f" + qty + "x " + pretty(shop.material)
                + " §apour §e" + MoneyFormat.formatMoney(total) + "§a.");
        Player owner = Bukkit.getPlayer(shop.owner);
        if (owner != null) {
            owner.sendMessage("§a" + buyer.getName() + " a acheté " + qty + "x " + pretty(shop.material)
                    + " : +" + MoneyFormat.formatMoney(total) + ".");
        }
    }

    // ---------- Saisie du prix dans le chat ----------

    @EventHandler
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        PendingPrice pend = pending.remove(p.getUniqueId());
        if (pend == null) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> handlePrice(p, pend, text));
    }

    private void handlePrice(Player p, PendingPrice pend, String text) {
        if (!p.isOnline()) return;
        if (text.equalsIgnoreCase("annuler")) {
            p.sendMessage("§7Création de boutique annulée.");
            return;
        }

        double price;
        try {
            price = Double.parseDouble(text.replace(',', '.'));
        } catch (NumberFormatException ex) {
            p.sendMessage("§cPrix invalide. Refais le clic (sneak + clic droit) puis tape un nombre.");
            return;
        }
        if (Double.isNaN(price) || price <= 0 || price > MAX_PRICE) {
            p.sendMessage("§cLe prix doit être supérieur à 0 et inférieur à " + MoneyFormat.formatMoney(MAX_PRICE) + ".");
            return;
        }

        Block block = pend.chest().getBlock();
        if (block.getType() != Material.CHEST) {
            p.sendMessage("§cCe coffre n'existe plus.");
            return;
        }
        Shop existing = shopAt(block);
        if (existing != null && !existing.owner.equals(p.getUniqueId())) {
            p.sendMessage("§cCe coffre appartient à " + existing.ownerName + ".");
            return;
        }
        Chest chest = (Chest) block.getState();
        if (!hasOnlyMaterial(chest.getInventory(), pend.material())) {
            p.sendMessage("§cCe coffre contient d'autres objets. Vide-le avant de créer la boutique.");
            return;
        }

        String key = keyOf(pend.chest());
        shops.put(key, new Shop(key, p.getUniqueId(), p.getName(), pend.material(), price, pend.chest()));
        save();

        p.sendMessage("§aBoutique : §f" + pretty(pend.material()) + " §aà §e"
                + MoneyFormat.formatMoney(price) + " §al'unité.");
        p.sendMessage("§7Pour remettre du stock, clique sur ton coffre à main vide et dépose les objets.");
    }

    // ---------- Protection ----------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        Shop shop = shopOfInventory(top);
        if (shop == null) return;

        boolean inTop = e.getClickedInventory() == top;
        ItemStack cursor = e.getCursor();
        ItemStack current = e.getCurrentItem();

        boolean wrongCursor = inTop && cursor != null && !cursor.getType().isAir()
                && cursor.getType() != shop.material;
        boolean wrongShift = !inTop && e.isShiftClick() && current != null && !current.getType().isAir()
                && current.getType() != shop.material;

        if (wrongCursor || wrongShift) {
            e.setCancelled(true);
            if (e.getWhoClicked() instanceof Player who) {
                who.sendMessage("§cSeul " + pretty(shop.material) + " peut être mis dans cette boutique.");
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        Shop shop = shopOfInventory(top);
        if (shop == null) return;

        for (Map.Entry<Integer, ItemStack> en : e.getNewItems().entrySet()) {
            if (en.getKey() < top.getSize() && en.getValue().getType() != shop.material) {
                e.setCancelled(true);
                if (e.getWhoClicked() instanceof Player who) {
                    who.sendMessage("§cSeul " + pretty(shop.material) + " peut être mis dans cette boutique.");
                }
                return;
            }
        }
    }

    /** Empêche les entonnoirs de poser un autre objet ou de vider le stock. */
    @EventHandler
    public void onMove(InventoryMoveItemEvent e) {
        if (shopOfInventory(e.getSource()) != null) {
            e.setCancelled(true);
            return;
        }
        Shop to = shopOfInventory(e.getDestination());
        if (to != null && e.getItem().getType() != to.material) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        Shop shop = shopAt(e.getBlock());
        if (shop == null) return;

        Player p = e.getPlayer();
        if (shop.owner.equals(p.getUniqueId())) {
            shops.remove(shop.key);
            save();
            p.sendMessage("§eBoutique supprimée (les objets du coffre sont tombés).");
        } else {
            e.setCancelled(true);
            p.sendMessage("§cTu ne peux pas casser le coffre d'une boutique.");
        }
    }
}
