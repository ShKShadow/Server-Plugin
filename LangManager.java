package fr.monserveur.plugin;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Langue par joueur (fr, en, pl, de) pour les messages des commandes de ServerPlugin. */
public final class LangManager implements CommandExecutor {

    private static final List<String> LANGS = List.of("fr", "en", "pl", "de");
    private static final Map<String, Map<String, String>> T = new HashMap<>();

    static {
        put("lang.changed", "Langue définie : Français", "Language set: English", "Język ustawiony: Polski", "Sprache gesetzt: Deutsch");
        put("lang.usage", "Usage : /langue <fr|en|pl|de>", "Usage: /langue <fr|en|pl|de>", "Użycie: /langue <fr|en|pl|de>", "Verwendung: /langue <fr|en|pl|de>");
        put("lang.invalid", "Langue inconnue.", "Unknown language.", "Nieznany język.", "Unbekannte Sprache.");
        put("shop.title", "Boutiques", "Shops", "Sklepy", "Shops");
        put("shop.empty", "Aucun objet en vente.", "No items for sale.", "Brak przedmiotów na sprzedaż.", "Keine Artikel im Angebot.");
        put("shop.sort", "Tri : {0}", "Sort: {0}", "Sortowanie: {0}", "Sortierung: {0}");
        put("shop.search", "Rechercher", "Search", "Szukaj", "Suchen");
        put("shop.search.prompt", "Tape le nom de l'objet dans le chat (FR ou EN), ou « annuler ».", "Type the item name in chat (FR or EN), or « cancel ».", "Wpisz nazwę przedmiotu na czacie (FR lub EN) albo « anuluj ».", "Gib den Itemnamen im Chat ein (FR oder EN) oder « abbrechen ».");
        put("shop.teleported", "Téléporté au shop.", "Teleported to the shop.", "Przeteleportowano do sklepu.", "Zum Shop teleportiert.");
        put("shop.stock", "stock {0}", "stock {0}", "zapas {0}", "Bestand {0}");
        put("shop.price", "{0} / unité", "{0} / unit", "{0} / szt.", "{0} / Stück");
        put("shop.seller", "Vendeur : {0}", "Seller: {0}", "Sprzedawca: {0}", "Verkäufer: {0}");
        put("shop.sort.price_asc", "prix croissant", "price ascending", "cena rosnąco", "Preis aufsteigend");
        put("shop.sort.price_desc", "prix décroissant", "price descending", "cena malejąco", "Preis absteigend");
        put("shop.sort.seller", "vendeur A-Z", "seller A-Z", "sprzedawca A-Z", "Verkäufer A-Z");
        put("shop.cancelled", "Recherche annulée.", "Search cancelled.", "Anulowano wyszukiwanie.", "Suche abgebrochen.");
    }

    private static void put(String key, String fr, String en, String pl, String de) {
        Map<String, String> m = new HashMap<>();
        m.put("fr", fr);
        m.put("en", en);
        m.put("pl", pl);
        m.put("de", de);
        T.put(key, m);
    }

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public LangManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "lang.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public String langOf(UUID id) {
        return data.getString("lang." + id, "fr");
    }

    /** Texte traduit pour un joueur. {0}, {1}... sont remplacés par les arguments. */
    public String t(Player p, String key, Object... args) {
        Map<String, String> m = T.get(key);
        String text = m == null ? key : m.getOrDefault(langOf(p.getUniqueId()), m.get("fr"));
        for (int i = 0; i < args.length; i++) {
            text = text.replace("{" + i + "}", String.valueOf(args[i]));
        }
        return text;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (args.length != 1) {
            p.sendMessage(t(p, "lang.usage"));
            return true;
        }
        String code = args[0].toLowerCase(java.util.Locale.ROOT);
        if (!LANGS.contains(code)) {
            p.sendMessage(t(p, "lang.invalid"));
            return true;
        }
        data.set("lang." + p.getUniqueId(), code);
        save();
        p.sendMessage(t(p, "lang.changed"));
        return true;
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder lang.yml : " + e.getMessage());
        }
    }
}
