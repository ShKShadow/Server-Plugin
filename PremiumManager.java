package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import com.example.baseplugin.pass.PassManager;
import com.example.baseplugin.stats.PlayerStats;
import com.example.baseplugin.stats.StatsManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * /premiumgive <pseudo> <premium|premium+> (ops).
 * Durée : 1 mois. Données dans premium.yml (ne touche pas aux stats).
 *
 * premium  : armure premium (donnée une fois, sinon à la prochaine connexion)
 * premium+ : armure premium + 1 000 000 $ + passe de combat au niveau 10 (sinon à la prochaine connexion)
 *
 * Pas encore inclus : x2 XP métier, x1.5 argent, étoile et pseudo arc-en-ciel (demandent des hooks dans BasePlugin).
 */
public final class PremiumManager implements CommandExecutor, Listener {

    private static final long MONTH_MS = 30L * 24L * 3600L * 1000L;

    /** Fin de la saison : le 1er du mois suivant, 00h00 (heure de Paris). */
    public static long seasonEnd() {
        java.time.ZonedDateTime next = java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Paris"))
                .withDayOfMonth(1).toLocalDate().plusMonths(1).atStartOfDay(java.time.ZoneId.of("Europe/Paris"));
        return next.toInstant().toEpochMilli();
    }
    private static final double PLUS_MONEY = 1_000_000.0;
    private static final int PLUS_PASS_LEVEL = 10;

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final PassManager pass;
    private final File file;
    private final YamlConfiguration data;

    public PremiumManager(JavaPlugin plugin, BasePlugin base) {
        this.plugin = plugin;
        this.stats = base.getStatsManager();
        this.pass = base.getPassManager();
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "premium.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::removeExpired, 200L, 20L * 60 * 60);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("serverplugin.premiumgive")) {
            sender.sendMessage("§cTu n'as pas la permission.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("premiumtime")) {
            if (args.length != 1) { sender.sendMessage("§cUsage : /premiumtime <pseudo>"); return true; }
            UUID id = Bukkit.getOfflinePlayer(args[0]).getUniqueId();
            long until = data.getLong("premium." + id + ".until", 0L);
            long left = until - System.currentTimeMillis();
            if (tierOf(id) == null) { sender.sendMessage("§c" + args[0] + " n'a pas de premium actif."); return true; }
            long days = left / 86_400_000L, hours = (left % 86_400_000L) / 3_600_000L;
            sender.sendMessage("§e" + args[0] + " (" + tierOf(id) + ") : il reste " + days + " j " + hours + " h.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("delpremium")) {
            if (args.length != 1) {
                sender.sendMessage("§cUsage : /delpremium <pseudo>");
                return true;
            }
            UUID id = Bukkit.getOfflinePlayer(args[0]).getUniqueId();
            data.set("premium." + id, null);
            save();
            sender.sendMessage("§aPremium retiré à " + args[0] + ".");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("completepremium")) {
            if (args.length != 1) {
                sender.sendMessage("§cUsage : /completepremium <pseudo>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage("§cJoueur introuvable (il doit être connecté).");
                return true;
            }
            List<String> all = new ArrayList<>(PIECE_IDS);
            data.set("premium." + target.getUniqueId() + ".pieces", all);
            save();
            for (String id : PIECE_IDS) target.getInventory().addItem(piece(id));
            sender.sendMessage("§aToute l'armure et les outils premium+ donnés à " + args[0] + ".");
            return true;
        }
        if (args.length != 2) {
            sender.sendMessage("§cUsage : /premiumgive <pseudo> <premium|premium+>");
            return true;
        }
        String tier = args[1].toLowerCase(Locale.ROOT);
        if (!tier.equals("premium") && !tier.equals("premium+")) {
            sender.sendMessage("§cPalier inconnu. Utilise premium ou premium+.");
            return true;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        UUID id = target.getUniqueId();
        String path = "premium." + id;
        data.set(path + ".tier", tier);
        data.set(path + ".until", seasonEnd());
        data.set(path + ".armor-pending", true);
        data.set(path + ".pass-pending", tier.equals("premium+"));
        if (tier.equals("premium+")) {
            PlayerStats ps = stats.get(id);
            ps.setMoney(ps.getMoney() + PLUS_MONEY);
            stats.save();
        }
        save();

        Player online = target.getPlayer();
        if (online != null) applyPending(online);
        if (tier.equals("premium")) {
            Player targetOnline = Bukkit.getPlayerExact(args[0]);
            if (targetOnline != null) givePremiumArmor(targetOnline);
        }
        sender.sendMessage("§aPremium " + tier + " donné à " + args[0] + " pour 1 mois.");
        return true;
    }

    /** "premium", "premium+" ou null (pas de premium ou expiré). */
    public String tierOf(UUID id) {
        String path = "premium." + id;
        if (!data.contains(path)) return null;
        if (data.getLong(path + ".until", 0L) < System.currentTimeMillis()) return null;
        return data.getString(path + ".tier");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> applyPending(p), 40L);
    }

    /** Donne les récompenses en attente (armure, passe) au joueur, si connecté. */
    private void applyPending(Player p) {
        String path = "premium." + p.getUniqueId();
        if (!data.contains(path)) return;

        if (data.getBoolean(path + ".armor-pending", false)) {
            p.getInventory().addItem(armor());
            data.set(path + ".armor-pending", false);
        }
        if (data.getBoolean(path + ".piece-pending", false)) {
            grantMissingPiece(p);
            data.set(path + ".piece-pending", false);
        }
        if (data.getBoolean(path + ".pass-pending", false)) {
            pass.addXp(p, PassManager.totalXpForLevel(PLUS_PASS_LEVEL));
            data.set(path + ".pass-pending", false);
        }
        save();
    }

    private ItemStack armor() {
        ItemStack item = new ItemStack(Material.NETHERITE_CHESTPLATE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Armure Premium", NamedTextColor.GOLD, TextDecoration.BOLD));
        meta.addEnchant(Enchantment.PROTECTION, 4, true);
        item.setItemMeta(meta);
        return item;
    }

    /** Pièces premium+ (armure et outils), obtenues une par mois puis toutes avec /completepremium. */
    static final List<String> PIECE_IDS = List.of("plastron", "casque", "jambieres", "bottes",
            "epee", "pioche", "hache", "pelle", "houe");

    static Component rainbow(String text) {
        NamedTextColor[] colors = {NamedTextColor.RED, NamedTextColor.GOLD, NamedTextColor.YELLOW,
                NamedTextColor.GREEN, NamedTextColor.AQUA, NamedTextColor.BLUE, NamedTextColor.LIGHT_PURPLE};
        Component out = Component.empty();
        for (int i = 0; i < text.length(); i++) {
            out = out.append(Component.text(String.valueOf(text.charAt(i)), colors[i % colors.length], TextDecoration.BOLD));
        }
        return out;
    }

    /** Crée une pièce premium+ : armure en netherite (Protection VI, Solidité IV) ou outil (enchantements hors vanilla). */
    public ItemStack piece(String id) {
        Material mat;
        String label;
        boolean armor = true;
        switch (id) {
            case "plastron" -> { mat = Material.NETHERITE_CHESTPLATE; label = "Plastron premium+"; }
            case "jambieres" -> { mat = Material.NETHERITE_LEGGINGS; label = "Jambières premium+"; }
            case "bottes" -> { mat = Material.NETHERITE_BOOTS; label = "Bottes premium+"; }
            case "epee" -> { mat = Material.NETHERITE_SWORD; label = "Épée premium+"; armor = false; }
            case "pioche" -> { mat = Material.NETHERITE_PICKAXE; label = "Pioche premium+"; armor = false; }
            case "hache" -> { mat = Material.NETHERITE_AXE; label = "Hache premium+"; armor = false; }
            case "pelle" -> { mat = Material.NETHERITE_SHOVEL; label = "Pelle premium+"; armor = false; }
            case "houe" -> { mat = Material.NETHERITE_HOE; label = "Houe premium+"; armor = false; }
            default -> { mat = Material.NETHERITE_HELMET; label = "Casque premium+"; }
        }
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(rainbow(label));
        meta.lore(rarete());
        item.setItemMeta(meta);
        // Premium+ : enchantements boostés (épée plus forte que dans le passe)
        if (armor) {
            item.addUnsafeEnchantment(Enchantment.PROTECTION, 8);
            item.addUnsafeEnchantment(Enchantment.UNBREAKING, 6);
        } else {
            item.addUnsafeEnchantment(Enchantment.UNBREAKING, 6);
            switch (id) {
                case "pioche" -> {
                    item.addUnsafeEnchantment(Enchantment.EFFICIENCY, 8);
                    item.addUnsafeEnchantment(Enchantment.FORTUNE, 4);
                }
                case "epee", "hache" -> item.addUnsafeEnchantment(Enchantment.SHARPNESS, 8);
                case "pelle" -> item.addUnsafeEnchantment(Enchantment.EFFICIENCY, 8);
                default -> { }
            }
        }
        return SpecialLore.apply(item);
    }

    /** Armure premium (sans +) : enchantements plus légers, donnée une fois à l'activation. */
    private static java.util.List<net.kyori.adventure.text.Component> rarete() {
        return java.util.List.of(net.kyori.adventure.text.Component.text("Rareté : Saison 1 - 1er mois d'adhésion", NamedTextColor.LIGHT_PURPLE));
    }

    public ItemStack premiumArmor(String piece) {
        Material mat = switch (piece) {
            case "plastron" -> Material.NETHERITE_CHESTPLATE;
            case "jambieres" -> Material.NETHERITE_LEGGINGS;
            case "bottes" -> Material.NETHERITE_BOOTS;
            default -> Material.NETHERITE_HELMET;
        };
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Armure du Voyageur", NamedTextColor.GOLD, TextDecoration.BOLD));
        meta.lore(rarete());
        item.setItemMeta(meta);
        item.addUnsafeEnchantment(Enchantment.PROTECTION, 4);
        item.addUnsafeEnchantment(Enchantment.UNBREAKING, 3);
        return SpecialLore.apply(item);
    }

    /** Donne l'armure premium complète (casque, plastron, jambières, bottes) au joueur. */
    public void givePremiumArmor(Player p) {
        for (String piece : List.of("casque", "plastron", "jambieres", "bottes")) {
            p.getInventory().addItem(premiumArmor(piece));
        }
    }

    /** Donne une pièce premium+ qui n'a pas encore été donnée à ce joueur. */
    public void grantMissingPiece(Player p) {
        String path = "premium." + p.getUniqueId() + ".pieces";
        List<String> owned = new ArrayList<>(data.getStringList(path));
        List<String> missing = new ArrayList<>();
        for (String id : PIECE_IDS) if (!owned.contains(id)) missing.add(id);
        if (missing.isEmpty()) {
            p.sendMessage("§dTu as déjà toutes les pièces premium+.");
            return;
        }
        String pick = missing.get(0);
        owned.add(pick);
        data.set(path, owned);
        save();
        p.getInventory().addItem(piece(pick));
        p.sendMessage("§dPièce premium+ reçue : §f" + pick + "§d.");
    }

    /** Abonnement acheté (boutique ou /premiumgive) : 1 mois, les récompenses sont données maintenant ou à la connexion. */
    public void grant(UUID id, String tier) {
        String path = "premium." + id;
        data.set(path + ".tier", tier);
        data.set(path + ".until", seasonEnd());
        data.set(path + ".armor-pending", true);
        data.set(path + ".pass-pending", tier.equals("premium+"));
        data.set(path + ".piece-pending", tier.equals("premium+"));
        if (tier.equals("premium+")) {
            PlayerStats ps = stats.get(id);
            ps.setMoney(ps.getMoney() + PLUS_MONEY);
            stats.save();
        }
        save();
        Player online = Bukkit.getPlayer(id);
        if (online != null) applyPending(online);
    }

    private void removeExpired() {
        ConfigurationSection section = data.getConfigurationSection("premium");
        if (section == null) return;
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (String key : section.getKeys(false)) {
            if (section.getLong(key + ".until", 0L) < now) {
                data.set("premium." + key, null);
                changed = true;
            }
        }
        if (changed) save();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder premium.yml : " + e.getMessage());
        }
    }
}
