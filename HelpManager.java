package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/**
 * /help : panel par sujet. Le titre et les noms de sujets suivent la langue du joueur (/langue).
 * Le contenu détaillé est en français pour l'instant.
 */
public final class HelpManager implements CommandExecutor, Listener {

    private record Topic(String key, Material icon, String fr, String en, String pl, String de, String[] lines) {
    }

    private static final List<Topic> TOPICS = List.of(
            new Topic("villes", Material.RED_BED, "Villes", "Cities", "Miasta", "Städte", new String[]{
                    "/ville create <nom> : crée ta ville (chef de clan)",
                    "/ville claim : claim le chunk où tu es (250 $, puis 250 $ par semaine)",
                    "/ville viewclaim : affiche le contour de la ville (re-tape pour l'enlever)"}),
            new Topic("rubis", Material.EMERALD, "Rubis", "Rubies", "Rubiny", "Rubine", new String[]{
                    "/rubis : panneau des rubis et de la boutique rubis",
                    "/rubis acheter <nombre> : achète des rubis avec ton argent",
                    "100 rubis = 0,99 € en réel"}),
            new Topic("bombe", Material.STONE_BUTTON, "Bombe nucléaire", "Nuclear bomb", "Bomba jądrowa", "Atombombe", new String[]{
                    "Craft : TNT aux coins, patate nucléaire sur les côtés, bâton de feu au centre (table d'artisanat)",
                    "Clic droit sur un bloc avec la bombe : 1000 TNT, explosion dans 30 s",
                    "Une utilisation par jour par joueur"}),
            new Topic("rp", Material.NAME_TAG, "Personnage RP", "RP character", "Postać RP", "RP-Charakter", new String[]{
                    "/rp panel : choisis ton métier",
                    "/nom <nom> : ton nom RP (16 caractères max)",
                    "/nom reset : supprime ton nom RP"}),
            new Topic("metiers", Material.WRITABLE_BOOK, "Quêtes", "Quests", "Zadania", "Quests", new String[]{
                    "/metiers : tes quêtes de métier (facile, moyen, difficile)",
                    "Les quêtes rapportent 1 à 3 rubis, automatiquement","Premium : x1,5 ; Premium+ : x2 sur les récompenses de quêtes"}),
            new Topic("boutique", Material.GOLD_INGOT, "Boutique", "Shop", "Sklep", "Shop", new String[]{
                    "/boutique : Premium, Premium+ et Passe Omega, avec des rubis",
                    "/recherche <item> : boutiques sur coffre",
                    "/ec et /craft : enderchest et établi portables (premium)"}),
            new Topic("social", Material.PLAYER_HEAD, "Social", "Social", "Społeczne", "Sozial", new String[]{
                    "/bloque <pseudo> : ne plus voir le chat d'un joueur",
                    "/tpahere <pseudo> : demande à un joueur de venir à toi",
                    "/atm : ta banque personnelle"}),
            new Topic("serveur", Material.COMPASS, "Serveur", "Server", "Serwer", "Server", new String[]{
                    "/rule : les règles du serveur",
                    "/wiki : toutes les commandes accessibles",
                    "/sugg <texte> : envoie une suggestion au staff",
                    "/langue fr|en|pl|de : change la langue"}));

    private static final class HelpHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final LangManager lang;

    public HelpManager(LangManager lang) {
        this.lang = lang;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        String l = lang.langOf(p.getUniqueId());
        Inventory inv = Bukkit.createInventory(new HelpHolder(), 27,
                Component.text(title(l), NamedTextColor.DARK_AQUA, TextDecoration.BOLD));
        int slot = 10;
        for (Topic t : TOPICS) {
            ItemStack item = new ItemStack(t.icon());
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text(name(t, l), NamedTextColor.YELLOW, TextDecoration.BOLD));
            item.setItemMeta(meta);
            inv.setItem(slot++, item);
        }
        p.openInventory(inv);
        return true;
    }

    private static String title(String l) {
        return switch (l) {
            case "en" -> "Help";
            case "pl" -> "Pomoc";
            case "de" -> "Hilfe";
            default -> "Aide";
        };
    }

    private static String name(Topic t, String l) {
        return switch (l) {
            case "en" -> t.en();
            case "pl" -> t.pl();
            case "de" -> t.de();
            default -> t.fr();
        };
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof HelpHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        int index = e.getSlot() - 10;
        if (index < 0 || index >= TOPICS.size()) return;
        Topic t = TOPICS.get(index);
        p.closeInventory();
        p.sendMessage(Component.text("== " + name(t, lang.langOf(p.getUniqueId())) + " ==", NamedTextColor.GOLD, TextDecoration.BOLD));
        for (String line : t.lines()) p.sendMessage(Component.text(line, NamedTextColor.WHITE));
    }
}
