package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import com.example.baseplugin.stats.PlayerStats;
import com.example.baseplugin.stats.StatsManager;
import com.example.baseplugin.util.MoneyFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Monnaie Rubis.
 * - Affichée sous l'argent dans le panneau de droite.
 * - /admin rubis add|set|remove <pseudo> <montant> (ops, en jeu ou en console).
 * - /rubis : panneau (offres + boutique rubis).
 * - /rubis acheter <nombre> : achète des rubis avec l'argent en jeu (prix dans config.yml : rubis.price-money).
 * - /rubis shop : boutique d'objets payés en rubis.
 */
public final class RubisManager implements CommandExecutor, Listener {

    private static final String OBJECTIVE = "flsmp";
    private static final String MONEY_TEAM = "line_money";
    private static final String LINE_TEAM = "line_rubis";
    /** Entrée invisible (comme celles de BasePlugin) : sinon son nom s'affiche après le préfixe. */
    private static final String LINE_ENTRY = "\u00a7e\u00a7r";
    /** Ancienne entrée visible, à retirer des scoreboards déjà créés. */
    private static final String OLD_LINE_ENTRY = "rubis_line";

    private record Offer(int rubis, String eur, String ingame) {
    }

    private static final List<Offer> OFFERS = List.of(
            new Offer(100, "0,99 €", "500 000 $"),
            new Offer(250, "2,49 €", "1 000 000 $"),
            new Offer(500, "4,50 €", "1 000 000 $"),
            new Offer(1000, "8,50 €", "2 000 000 $"));

    private record ShopItem(Material material, String name, long price) {
    }

    private static final List<ShopItem> SHOP = List.of(
            new ShopItem(Material.NETHERITE_SWORD, "Épée en netherite", 40),
            new ShopItem(Material.NETHERITE_PICKAXE, "Pioche en netherite", 40),
            new ShopItem(Material.ENCHANTED_GOLDEN_APPLE, "Pomme dorée enchantée", 25),
            new ShopItem(Material.ELYTRA, "Élytres", 80),
            new ShopItem(Material.BEACON, "Balise", 60),
            new ShopItem(Material.TOTEM_OF_UNDYING, "Totem d'immortalité", 30));

    private static final class MenuHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private static final class ShopHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final JavaPlugin plugin;
    private final BasePlugin base;
    private ExaltedManager exalted;
    public void setExalted(ExaltedManager exalted) { this.exalted = exalted; }
    private static final int CRATE_SLOT = 16;
    private static final long CRATE_PRICE = 250;
    private final File file;
    private final YamlConfiguration data;

    public RubisManager(JavaPlugin plugin, BasePlugin base) {
        this.plugin = plugin;
        this.base = base;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "rubis.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> Bukkit.getOnlinePlayers().forEach(this::refresh), 40L, 20L);
    }

    // ---------- Données ----------

    /** Format court : 1500 -> 1,5k ; 2000000 -> 2M ; 3000000000 -> 3Mlrd. */
    public static String fmt(long n) {
        if (n >= 1_000_000_000L) return trim(n / 1_000_000_000.0) + "Mlrd";
        if (n >= 1_000_000L) return trim(n / 1_000_000.0) + "M";
        if (n >= 1_000L) return trim(n / 1_000.0) + "k";
        return String.valueOf(n);
    }

    private static String trim(double v) {
        String s = String.format(java.util.Locale.FRANCE, "%.1f", v);
        return s.endsWith(",0") ? s.substring(0, s.length() - 2) : s;
    }

    public long get(UUID id) {
        return data.getLong("rubis." + id, 0L);
    }

    public void set(UUID id, long amount) {
        data.set("rubis." + id, Math.max(0L, amount));
        save();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder rubis.yml : " + e.getMessage());
        }
    }

    // ---------- Panneau de droite ----------

    /** Ajoute (ou met à jour) la ligne Rubis juste sous l'argent dans la barre latérale du joueur. */
    public void refresh(Player p) {
        Scoreboard sb = p.getScoreboard();
        Objective obj = sb.getObjective(OBJECTIVE);
        Team money = sb.getTeam(MONEY_TEAM);
        if (obj == null || money == null || money.getEntries().isEmpty()) return;

        Team line = sb.getTeam(LINE_TEAM);
        if (line != null && line.hasEntry(OLD_LINE_ENTRY)) {
            int score = obj.getScore(OLD_LINE_ENTRY).getScore();
            line.removeEntry(OLD_LINE_ENTRY);
            sb.resetScores(OLD_LINE_ENTRY);
            line.addEntry(LINE_ENTRY);
            obj.getScore(LINE_ENTRY).setScore(score);
        }
        if (line == null) {
            int moneyScore = obj.getScore(money.getEntries().iterator().next()).getScore();
            for (String entry : sb.getEntries()) {
                Score s = obj.getScore(entry);
                if (s.getScore() < moneyScore) s.setScore(s.getScore() - 1);
            }
            line = sb.registerNewTeam(LINE_TEAM);
            line.addEntry(LINE_ENTRY);
            obj.getScore(LINE_ENTRY).setScore(moneyScore - 1);
        }
        line.setPrefix("     §c♦ §fRubis: §c" + fmt(get(p.getUniqueId())));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> refresh(p), 40L);
    }

    // ---------- /admin rubis (interception avant BasePlugin) ----------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerCommand(PlayerCommandPreprocessEvent e) {
        String msg = e.getMessage().trim();
        if (!msg.toLowerCase(Locale.ROOT).startsWith("/admin rubis")) return;
        Player p = e.getPlayer();
        if (!p.isOp()) return;
        e.setCancelled(true);
        String[] tokens = msg.split("\\s+");
        adminRubis(p, Arrays.copyOfRange(tokens, 2, tokens.length));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onConsoleCommand(ServerCommandEvent e) {
        String cmd = e.getCommand().trim();
        if (!cmd.toLowerCase(Locale.ROOT).startsWith("admin rubis")) return;
        e.setCancelled(true);
        String[] tokens = cmd.split("\\s+");
        adminRubis(e.getSender(), Arrays.copyOfRange(tokens, 2, tokens.length));
    }

    /** args = <add|set|remove> <pseudo> <montant> */
    private void adminRubis(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage("§cUsage : /admin rubis <add|set|remove> <pseudo> <montant>");
            return;
        }
        long amount;
        try {
            amount = Long.parseLong(args[2]);
        } catch (NumberFormatException ex) {
            sender.sendMessage("§cLe montant doit être un nombre entier.");
            return;
        }
        if (amount < 0) {
            sender.sendMessage("§cLe montant doit être positif.");
            return;
        }

        UUID target = Bukkit.getOfflinePlayer(args[1]).getUniqueId();
        long current = get(target);
        long result;
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "add" -> result = current + amount;
            case "set" -> result = amount;
            case "remove" -> result = Math.max(0L, current - amount);
            default -> {
                sender.sendMessage("§cAction inconnue. Utilise add, set ou remove.");
                return;
            }
        }
        set(target, result);

        Player online = Bukkit.getPlayer(target);
        if (online != null) refresh(online);
        sender.sendMessage("§aRubis de " + args[1] + " : §e" + result);
    }

    // ---------- /rubis ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("acheter")) {
            buyWithMoney(p, args);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("shop")) {
            openShop(p);
            return true;
        }
        p.sendMessage("§cTu as §e" + fmt(get(p.getUniqueId())) + " §crubis.");
        openPanel(p);
        return true;
    }

    /** /rubis acheter <nombre> : prix par rubis défini dans config.yml (rubis.price-money). */
    private void buyWithMoney(Player p, String[] args) {
        if (args.length != 2) {
            p.sendMessage("§cUsage : /rubis acheter <nombre>");
            return;
        }
        long amount;
        try {
            amount = Long.parseLong(args[1]);
        } catch (NumberFormatException ex) {
            p.sendMessage("§cNombre invalide.");
            return;
        }
        if (amount <= 0) {
            p.sendMessage("§cLe nombre doit être positif.");
            return;
        }
        double unit = plugin.getConfig().getDouble("rubis.price-money", 10000.0);
        double cost = amount * unit * (HeadManager.isRoyal(p.getUniqueId()) ? 0.2 : 1.0); // sceptre : -80 %
        StatsManager stats = base.getStatsManager();
        PlayerStats ps = stats.get(p.getUniqueId());
        if (ps.getMoney() < cost) {
            p.sendMessage("§cTu n'as pas assez d'argent (" + MoneyFormat.formatMoney(cost) + " requis).");
            return;
        }
        ps.setMoney(ps.getMoney() - cost);
        stats.save();
        set(p.getUniqueId(), get(p.getUniqueId()) + amount);
        refresh(p);
        p.sendMessage("§aTu as acheté §e" + amount + " §arubis pour §e" + MoneyFormat.formatMoney(cost) + "§a.");
    }

    private void openPanel(Player p) {
        Inventory inv = Bukkit.createInventory(new MenuHolder(), 27,
                Component.text("Rubis", NamedTextColor.RED, TextDecoration.BOLD));
        int[] slots = {10, 12, 14, 16};
        for (int i = 0; i < OFFERS.size(); i++) {
            inv.setItem(slots[i], offerItem(OFFERS.get(i)));
        }
        ItemStack shopButton = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = shopButton.getItemMeta();
        meta.displayName(Component.text("Boutique rubis", NamedTextColor.GOLD, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("/rubis shop", NamedTextColor.GRAY)));
        shopButton.setItemMeta(meta);
        inv.setItem(22, shopButton);
        p.openInventory(inv);
    }

    private ItemStack offerItem(Offer offer) {
        ItemStack item = new ItemStack(Material.EMERALD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(offer.rubis() + " Rubis", NamedTextColor.RED, TextDecoration.BOLD));
        meta.lore(List.of(
                Component.text("Prix : " + offer.eur(), NamedTextColor.GREEN),
                Component.text("ou " + MoneyFormat.formatMoney(offer.rubis() * plugin.getConfig().getDouble("rubis.price-money", 5000.0)) + " en jeu", NamedTextColor.YELLOW),
                Component.text("Paiement bientôt disponible", NamedTextColor.GRAY)));
        item.setItemMeta(meta);
        return item;
    }

    private void openShop(Player p) {
        Inventory inv = Bukkit.createInventory(new ShopHolder(), 27,
                Component.text("Boutique rubis", NamedTextColor.GOLD, TextDecoration.BOLD));
        int[] slots = {10, 11, 12, 13, 14, 15};
        for (int i = 0; i < SHOP.size() && i < slots.length; i++) {
            ShopItem si = SHOP.get(i);
            ItemStack item = new ItemStack(si.material());
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text(si.name(), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
            meta.lore(List.of(Component.text(si.price() + " rubis", NamedTextColor.RED)));
            item.setItemMeta(meta);
            inv.setItem(slots[i], item);
        }
        if (exalted != null) {
            ItemStack crate = exalted.create(ExaltedManager.CRATE_ID);
            ItemMeta cm = crate.getItemMeta();
            List<net.kyori.adventure.text.Component> lore = new java.util.ArrayList<>(cm.lore() == null ? List.of() : cm.lore());
            lore.add(Component.text(CRATE_PRICE + " rubis", NamedTextColor.RED));
            cm.lore(lore);
            crate.setItemMeta(cm);
            inv.setItem(CRATE_SLOT, crate);
        }
        p.openInventory(inv);
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof ShopHolder) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p)) return;
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            int[] slots = {10, 11, 12, 13, 14, 15};
            if (e.getSlot() == CRATE_SLOT && exalted != null) {
                long have = get(p.getUniqueId());
                if (have < CRATE_PRICE) {
                    p.sendMessage("§cTu n'as pas assez de rubis (" + CRATE_PRICE + " requis).");
                    return;
                }
                set(p.getUniqueId(), have - CRATE_PRICE);
                refresh(p);
                p.getInventory().addItem(exalted.create(ExaltedManager.CRATE_ID));
                p.sendMessage("§aAchat : §fCaisse des Exaltés §apour §e" + CRATE_PRICE + " rubis§a.");
                return;
            }
            int index = Arrays.stream(slots).boxed().toList().indexOf(e.getSlot());
            if (index < 0 || index >= SHOP.size()) return;
            ShopItem si = SHOP.get(index);
            long have = get(p.getUniqueId());
            if (have < si.price()) {
                p.sendMessage("§cTu n'as pas assez de rubis (" + si.price() + " requis).");
                return;
            }
            set(p.getUniqueId(), have - si.price());
            refresh(p);
            p.getInventory().addItem(new ItemStack(si.material()));
            p.sendMessage("§aAchat : §f" + si.name() + " §apour §e" + si.price() + " rubis§a.");
            return;
        }
        if (!(e.getView().getTopInventory().getHolder() instanceof MenuHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getCurrentItem() == null) return;
        if (e.getSlot() == 22) {
            openShop(p);
        } else if (e.getClickedInventory() == e.getView().getTopInventory()) {
            p.sendMessage("§eLe paiement des rubis arrive bientôt. Pour en acheter avec ton argent : /rubis acheter <nombre>");
        }
    }
}
