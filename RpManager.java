package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import com.example.baseplugin.clan.Clan;
import com.example.baseplugin.grade.Grade;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Personnage RP et métiers.
 * /rp panel  : choisir son métier          /rp reset : retirer son métier
 * /nom <nom> : choisir son nom RP          /nom reset : supprimer son nom RP
 *
 * Tab : [Grade] [CLA] nom RP (ou pseudo), le [CLA] = 3 premières lettres du clan.
 * Nametag (au-dessus de la tête, sans entité) : [Métier] Nom RP (pseudo)
 */
public final class RpManager implements CommandExecutor, Listener {

    private static final int MAX_NAME = 16;

    /** Métiers proposés, avec leur couleur. */
    private static final Map<String, NamedTextColor> ROLES = new LinkedHashMap<>();
    static {
        ROLES.put("Policier", NamedTextColor.BLUE);
        ROLES.put("Médecin", NamedTextColor.RED);
        ROLES.put("Boulanger", NamedTextColor.GOLD);
        ROLES.put("Mineur", NamedTextColor.GRAY);
        ROLES.put("Forgeron", NamedTextColor.DARK_GRAY);
        ROLES.put("Marchand", NamedTextColor.GREEN);
        ROLES.put("Aubergiste", NamedTextColor.YELLOW);
        ROLES.put("Bûcheron", NamedTextColor.DARK_GREEN);
        ROLES.put("Garde", NamedTextColor.AQUA);
        ROLES.put("Voleur", NamedTextColor.DARK_PURPLE);
        ROLES.put("Traqueur", NamedTextColor.DARK_RED);
        ROLES.put("Bibliothécaire", NamedTextColor.LIGHT_PURPLE);
    }

    /** Item représentatif de chaque métier, affiché dans le panel. */
    private static final Map<String, Material> ROLE_ITEMS = Map.ofEntries(
            Map.entry("Policier", Material.IRON_SWORD),
            Map.entry("Médecin", Material.GOLDEN_APPLE),
            Map.entry("Boulanger", Material.BREAD),
            Map.entry("Mineur", Material.IRON_PICKAXE),
            Map.entry("Forgeron", Material.ANVIL),
            Map.entry("Marchand", Material.EMERALD),
            Map.entry("Aubergiste", Material.CAKE),
            Map.entry("Bûcheron", Material.IRON_AXE),
            Map.entry("Garde", Material.SHIELD),
            Map.entry("Voleur", Material.ENDER_PEARL),
            Map.entry("Traqueur", Material.TRIPWIRE_HOOK),
            Map.entry("Bibliothécaire", Material.BOOKSHELF));

    private static final class MenuHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final JavaPlugin plugin;
    private final BasePlugin base;
    private final TabOrderManager tab;
    private final File file;
    private final YamlConfiguration data;
    private BukkitTask task;
    private VilleManager villes;
    private PremiumManager premium;
    private LangManager lang;

    public RpManager(JavaPlugin plugin, BasePlugin base, TabOrderManager tab) {
        this.plugin = plugin;
        this.base = base;
        this.tab = tab;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "rp.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public void setVilles(VilleManager villes) {
        this.villes = villes;
    }

    public void setPremium(PremiumManager premium) {
        this.premium = premium;
    }

    public void setLang(LangManager lang) {
        this.lang = lang;
    }

    private String flagOf(Player p) {
        if (lang == null) return "";
        return switch (lang.langOf(p.getUniqueId())) {
            case "en" -> " 🇬🇧";
            case "pl" -> " 🇵🇱";
            case "de" -> " 🇩🇪";
            default -> " 🇫🇷";
        };
    }

    public void start() {
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::refreshAll, 40L, 40L);
    }

    public void stop() {
        if (task != null) task.cancel();
    }

    // ---------- Données ----------

    private String rpName(UUID id) {
        return data.getString("players." + id + ".name", null);
    }

    /** Métier RP du joueur (ou null). Utilisé par les quêtes. */
    public String roleOf(UUID id) {
        return role(id);
    }

    private String role(UUID id) {
        return data.getString("players." + id + ".role", null);
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder rp.yml : " + e.getMessage());
        }
    }

    // ---------- Affichage ----------

    private Component gradePrefix(Player p) {
        Grade grade = base.getGradeManager().gradeOf(p);
        if (grade == null || grade.name().equalsIgnoreCase("Joueur")) return Component.empty();
        return grade.prefix();
    }

    private Component clanTag(Player p) {
        Clan clan = base.getClanManager().clanOf(p.getUniqueId());
        if (clan == null) return Component.empty();
        String name = clan.name();
        String tag = name.substring(0, Math.min(3, name.length())).toUpperCase(java.util.Locale.ROOT);
        return Component.text("[" + tag + "] ", NamedTextColor.GRAY);
    }

    /** Nom affiché dans le tab et le chat : [grade] [CLA] (ville) nom RP, avec étoile et couleurs premium. */
    public void applyName(Player p) {
        String rp = rpName(p.getUniqueId());
        String text = rp != null ? rp : p.getName();
        String tier = premium == null ? null : premium.tierOf(p.getUniqueId());
        Component name = styledName(text, tier);
        Component grade = gradePrefix(p);

        Component flag = Component.text(flagOf(p));
        p.playerListName(grade.append(clanTag(p)).append(name).append(flag));

        Component chat = rp != null
                ? name.append(Component.text(" (" + p.getName() + ")", NamedTextColor.GRAY))
                : name;
        p.displayName(grade.append(chat));
    }

    /** premium : étoile et pseudo dorés. premium+ : étoile dorée et pseudo arc-en-ciel (une lettre par couleur). */
    private static Component styledName(String text, String tier) {
        if (tier == null) return Component.text(text, NamedTextColor.WHITE);
        if (tier.equals("premium")) return Component.text("★ " + text, NamedTextColor.GOLD);
        NamedTextColor[] rainbow = {NamedTextColor.RED, NamedTextColor.GOLD, NamedTextColor.YELLOW,
                NamedTextColor.GREEN, NamedTextColor.AQUA, NamedTextColor.BLUE, NamedTextColor.LIGHT_PURPLE};
        String all = "★ " + text;
        Component out = Component.empty();
        for (int i = 0; i < all.length(); i++) {
            out = out.append(Component.text(String.valueOf(all.charAt(i)), rainbow[i % rainbow.length]));
        }
        return out;
    }

    /** Nametag au-dessus de la tête : [Métier] Nom RP (pseudo). */
    public void placeNametag(Player p) {
        String r = role(p.getUniqueId());
        String rp = rpName(p.getUniqueId());
        String rolePart = "";
        if (r != null) {
            String code = LegacyComponentSerializer.legacySection()
                    .serialize(Component.text("x", ROLES.getOrDefault(r, NamedTextColor.WHITE)))
                    .substring(0, 2);
            rolePart = code + "[" + r + "] ";
        }
        String prefix;
        String suffix;
        if (rp == null) {
            prefix = rolePart;
            suffix = "";
        } else {
            prefix = rolePart + "§f" + rp + " §7(";
            suffix = "§7)";
        }
        tab.place(p, prefix, suffix);
    }

    private void refreshPlayer(Player p) {
        applyName(p);
        placeNametag(p);
    }

    private void refreshAll() {
        Bukkit.getOnlinePlayers().forEach(this::refreshPlayer);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> refreshPlayer(p), 40L);
    }

    // ---------- Commandes ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("nom")) return nom(sender, args);
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("panel")) {
            openPanel(p);
            return true;
        }
        if (args[0].equalsIgnoreCase("reset")) {
            data.set("players." + p.getUniqueId() + ".role", null);
            save();
            refreshPlayer(p);
            p.sendMessage("§7Tu n'as plus de métier RP.");
            return true;
        }
        p.sendMessage("§cUsage : /rp panel | /rp reset  —  /nom <nom> ou /nom reset");
        return true;
    }

    private boolean nom(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (args.length == 0) {
            p.sendMessage("§cUsage : /nom <nom RP> (16 caractères max)  —  /nom reset pour supprimer");
            return true;
        }
        if (args[0].equalsIgnoreCase("reset")) {
            data.set("players." + p.getUniqueId() + ".name", null);
            save();
            refreshPlayer(p);
            p.sendMessage("§7Ton nom RP a été supprimé. Ton pseudo est de nouveau affiché.");
            return true;
        }
        if (args.length >= 2 && p.hasPermission("serverplugin.rp.admin")) {
            org.bukkit.OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
            if (target.hasPlayedBefore() || target.isOnline()) {
                String newName = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
                String path = "players." + target.getUniqueId() + ".name";
                if (newName.equalsIgnoreCase("reset")) {
                    data.set(path, null);
                } else if (newName.length() > MAX_NAME || !newName.matches("[\\p{L}\\p{N} ]+")) {
                    p.sendMessage("§cNom invalide : 16 caractères max, lettres, chiffres et espaces uniquement.");
                    return true;
                } else {
                    data.set(path, newName);
                }
                save();
                if (target.getPlayer() != null) refreshPlayer(target.getPlayer());
                p.sendMessage("§aNom RP de " + target.getName() + " : §f" + (newName.equalsIgnoreCase("reset") ? "supprimé" : newName) + "§a.");
                return true;
            }
        }
        String name = String.join(" ", args).trim();
        if (name.length() > MAX_NAME || !name.matches("[\\p{L}\\p{N} ]+")) {
            p.sendMessage("§cNom invalide : 16 caractères max, lettres, chiffres et espaces uniquement.");
            return true;
        }
        data.set("players." + p.getUniqueId() + ".name", name);
        save();
        refreshPlayer(p);
        p.sendMessage("§aTon nom RP est maintenant §f" + name + "§a.");
        return true;
    }

    private void openPanel(Player p) {
        Inventory inv = Bukkit.createInventory(new MenuHolder(), 27,
                Component.text("Choisis ton métier", NamedTextColor.DARK_AQUA, TextDecoration.BOLD));
        int slot = 10;
        for (Map.Entry<String, NamedTextColor> role : ROLES.entrySet()) {
            ItemStack item = new ItemStack(ROLE_ITEMS.getOrDefault(role.getKey(), Material.PAPER));
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text(role.getKey(), role.getValue(), TextDecoration.BOLD));
            item.setItemMeta(meta);
            inv.setItem(slot++, item);
        }
        p.openInventory(inv);
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof MenuHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getCurrentItem() == null || !e.getCurrentItem().hasItemMeta()) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        String clicked = LegacyComponentSerializer.legacySection().serialize(
                e.getCurrentItem().getItemMeta().displayName());
        String chosen = null;
        for (String r : ROLES.keySet()) {
            if (clicked.contains(r)) {
                chosen = r;
                break;
            }
        }
        if (chosen == null) return;

        data.set("players." + p.getUniqueId() + ".role", chosen);
        save();
        p.closeInventory();
        refreshPlayer(p);
        p.sendMessage("§aTon métier RP est maintenant : §f" + chosen + "§a.");
    }
}
