package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Panneau d'installation de Dream Displays.
 *
 * - À chaque connexion, le panneau s'ouvre tant que le joueur n'a pas cliqué sur « J'ai déjà le mod ».
 * - Les canaux du client sont écrits dans la console à la connexion (pour vérifier le nom exact du mod).
 * - /tvmod : rouvre le panneau. /tvcheck <pseudo> (OP) : affiche les canaux et l'état du joueur.
 * - /tvcheck <pseudo> reset (OP) : le joueur verra de nouveau le panneau à sa prochaine connexion.
 */
public final class TvModPromptManager implements Listener, CommandExecutor {

    private static final String DREAM_URL = "https://modrinth.com/mod/dreamdisplays";
    private static final String FABRIC_API_URL = "https://modrinth.com/mod/fabric-api";

    private static final int CHOICE_START = 10;
    private static final int HAS_MOD_SLOT = 21;
    private static final int OK_SLOT = 23;
    private static final int LATER_SLOT = 25;

    private record Launcher(String name, Material icon, String note, boolean supported, boolean needsFabricApi) {
    }

    private static final List<Launcher> LAUNCHERS = List.of(
            new Launcher("T-Launcher", Material.GRASS_BLOCK, "Crée un profil Fabric, puis installe le mod", true, true),
            new Launcher("Fabric", Material.STRING, "Fabric Loader + Fabric API", true, true),
            new Launcher("NeoForge", Material.ANVIL, "NeoForge (version compatible 26.3)", true, false),
            new Launcher("Quilt", Material.WHITE_WOOL, "Quilt Loader", true, true),
            new Launcher("Lunar Client", Material.PUMPKIN, "Vérifie la compatibilité Fabric, sinon T-Launcher", true, true),
            new Launcher("Forge", Material.IRON_BLOCK, "Dream Displays n'est pas disponible pour Forge", false, false));

    private static final class PromptHolder implements InventoryHolder {
        final Set<String> selected = new HashSet<>();

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public TvModPromptManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "tvmod.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    private boolean declaredInstalled(UUID id) {
        return data.getBoolean("installed." + id, false);
    }

    private void setInstalled(UUID id, boolean value) {
        data.set("installed." + id, value ? true : null);
        save();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder tvmod.yml : " + e.getMessage());
        }
    }

    // ---------- Connexion ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        // Laisse au client le temps d'enregistrer ses canaux
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            plugin.getLogger().info("[TV] Canaux de " + p.getName() + " : " + p.getListeningPluginChannels());
            if (!declaredInstalled(p.getUniqueId())) openPrompt(p);
        }, 80L);
    }

    // ---------- Commandes ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("tvcheck")) {
            if (!sender.hasPermission("serverplugin.tvcheck")) {
                sender.sendMessage("§cTu n'as pas la permission.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage("§cUsage : /tvcheck <pseudo> [reset]");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (args.length == 2 && args[1].equalsIgnoreCase("reset")) {
                setInstalled(Bukkit.getOfflinePlayer(args[0]).getUniqueId(), false);
                sender.sendMessage("§aLe panneau TV réapparaîtra à la prochaine connexion de " + args[0] + ".");
                return true;
            }
            if (target == null) {
                sender.sendMessage("§cJoueur introuvable (il doit être connecté).");
                return true;
            }
            sender.sendMessage("§eCanaux de " + target.getName() + " : §f" + target.getListeningPluginChannels());
            sender.sendMessage("§eA déclaré avoir le mod : " + (declaredInstalled(target.getUniqueId()) ? "§aoui" : "§cnon"));
            return true;
        }

        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        openPrompt(p);
        return true;
    }

    // ---------- Panneau ----------

    private void openPrompt(Player p) {
        PromptHolder holder = new PromptHolder();
        Inventory inv = Bukkit.createInventory(holder, 36,
                Component.text("Installer Dream Displays (TV)", NamedTextColor.DARK_AQUA, TextDecoration.BOLD));
        for (int i = 0; i < LAUNCHERS.size(); i++) {
            inv.setItem(CHOICE_START + i, launcherItem(LAUNCHERS.get(i), false));
        }
        inv.setItem(HAS_MOD_SLOT, button(Material.BOOK, "J'ai déjà le mod", NamedTextColor.AQUA));
        inv.setItem(OK_SLOT, button(Material.LIME_WOOL, "OK : afficher les liens", NamedTextColor.GREEN));
        inv.setItem(LATER_SLOT, button(Material.RED_WOOL, "Plus tard", NamedTextColor.RED));
        p.openInventory(inv);
    }

    private static ItemStack launcherItem(Launcher l, boolean selected) {
        ItemStack item = new ItemStack(l.icon());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text((selected ? "✔ " : "") + l.name(),
                l.supported() ? NamedTextColor.GREEN : NamedTextColor.RED, TextDecoration.BOLD));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(l.note(), NamedTextColor.GRAY));
        lore.add(Component.text("Clique pour choisir", NamedTextColor.DARK_GRAY));
        meta.lore(lore);
        if (selected) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack button(Material material, String label, NamedTextColor color) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(label, color, TextDecoration.BOLD));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof PromptHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        int slot = e.getSlot();
        int idx = slot - CHOICE_START;
        if (idx >= 0 && idx < LAUNCHERS.size()) {
            Launcher l = LAUNCHERS.get(idx);
            if (!holder.selected.remove(l.name())) holder.selected.add(l.name());
            e.getInventory().setItem(slot, launcherItem(l, holder.selected.contains(l.name())));
        } else if (slot == HAS_MOD_SLOT) {
            setInstalled(p.getUniqueId(), true);
            p.closeInventory();
            p.sendMessage(Component.text("Merci ! Le panneau ne s'affichera plus. Tape /tvmod pour le rouvrir.", NamedTextColor.GREEN));
        } else if (slot == OK_SLOT) {
            sendLinks(p, holder);
            p.closeInventory();
        } else if (slot == LATER_SLOT) {
            p.closeInventory();
        }
    }

    private static Component link(String label, String url) {
        return Component.text(label, NamedTextColor.AQUA, TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.openUrl(url));
    }

    private static void sendLinks(Player p, PromptHolder holder) {
        if (holder.selected.isEmpty()) {
            p.sendMessage(Component.text("Choisis au moins un launcher.", NamedTextColor.RED));
            return;
        }
        p.sendMessage(Component.text("[Dream Displays] Liens de téléchargement :", NamedTextColor.GOLD, TextDecoration.BOLD));
        for (Launcher l : LAUNCHERS) {
            if (!holder.selected.contains(l.name())) continue;
            if (!l.supported()) {
                p.sendMessage(Component.text(l.name() + " : " + l.note(), NamedTextColor.RED));
                continue;
            }
            Component line = Component.text(l.name() + " : ", NamedTextColor.GRAY).append(link("[Dream Displays]", DREAM_URL));
            if (l.needsFabricApi()) {
                line = line.append(Component.text("  + ", NamedTextColor.GRAY)).append(link("[Fabric API]", FABRIC_API_URL));
            }
            p.sendMessage(line);
        }
        p.sendMessage(Component.text("Installe le mod, puis reconnecte-toi.", NamedTextColor.GRAY));
    }
}
