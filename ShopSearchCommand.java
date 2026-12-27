package fr.monserveur.plugin;

import com.example.baseplugin.util.MoneyFormat;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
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
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /recherche [objet] : panneau des boutiques sur coffre.
 * Tri (prix croissant, prix décroissant, vendeur) avec le bouton du bas.
 * Recherche en français ou en anglais (bouton « Rechercher », puis texte dans le chat).
 * Clic sur un objet : téléportation au coffre.
 */
public final class ShopSearchCommand implements CommandExecutor, Listener {

    private static final int PER_PAGE = 45;
    private static final int PREV = 45;
    private static final int SORT = 46;
    private static final int SEARCH = 49;
    private static final int NEXT = 53;

    private static final Map<String, String> FR_EN = new HashMap<>();
    static {
        String[][] pairs = {
                {"diamant", "diamond"}, {"fer", "iron"}, {"or", "gold"}, {"charbon", "coal"},
                {"émeraude", "emerald"}, {"emeraude", "emerald"}, {"pomme", "apple"}, {"pain", "bread"},
                {"bois", "wood"}, {"pierre", "stone"}, {"cuir", "leather"}, {"épée", "sword"}, {"epee", "sword"},
                {"pioche", "pickaxe"}, {"hache", "axe"}, {"pelle", "shovel"}, {"houe", "hoe"},
                {"casque", "helmet"}, {"plastron", "chestplate"}, {"jambières", "leggings"}, {"jambieres", "leggings"},
                {"bottes", "boots"}, {"bouclier", "shield"}, {"arc", "bow"}, {"flèche", "arrow"}, {"fleche", "arrow"},
                {"lingot", "ingot"}, {"bloc", "block"}, {"verre", "glass"}, {"laine", "wool"}, {"sable", "sand"},
                {"terre", "dirt"}, {"obsidienne", "obsidian"}, {"netherite", "netherite"}, {"cristal", "crystal"}
        };
        for (String[] p : pairs) FR_EN.put(p[0], p[1]);
    }

    private enum Sort {
        PRICE_ASC("prix croissant"), PRICE_DESC("prix décroissant"), SELLER("vendeur A-Z");

        final String label;

        Sort(String label) {
            this.label = label;
        }

        Sort next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private static final class SearchHolder implements InventoryHolder {
        final String query;
        final Sort sort;
        final int page;

        SearchHolder(String query, Sort sort, int page) {
            this.query = query;
            this.sort = sort;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final JavaPlugin plugin;
    private final ChestShopManager shops;
    private final LangManager lang;
    private final Map<UUID, Boolean> awaitingSearch = new ConcurrentHashMap<>();

    public ShopSearchCommand(JavaPlugin plugin, ChestShopManager shops, LangManager lang) {
        this.plugin = plugin;
        this.shops = shops;
        this.lang = lang;
    }

    /** Traduit les mots français connus en anglais (les autres restent tels quels). */
    static String translate(String query) {
        StringBuilder out = new StringBuilder();
        for (String word : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(FR_EN.getOrDefault(word, word));
        }
        return out.toString();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        String query = translate(String.join(" ", args));
        open(p, query, Sort.PRICE_ASC, 0);
        return true;
    }

    private List<ChestShopManager.Shop> results(String query, Sort sort) {
        List<ChestShopManager.Shop> list = new ArrayList<>(shops.search(query));
        switch (sort) {
            case PRICE_ASC -> list.sort(Comparator.comparingDouble(s -> s.price));
            case PRICE_DESC -> list.sort(Comparator.comparingDouble((ChestShopManager.Shop s) -> s.price).reversed());
            case SELLER -> list.sort(Comparator.comparing((ChestShopManager.Shop s) -> s.ownerName, String.CASE_INSENSITIVE_ORDER));
        }
        return list;
    }

    private void open(Player p, String query, Sort sort, int requestedPage) {
        List<ChestShopManager.Shop> all = results(query, sort);
        int pages = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));

        Inventory inv = Bukkit.createInventory(new SearchHolder(query, sort, page), 54,
                Component.text(lang.t(p, "shop.title") + " (" + (page + 1) + "/" + pages + ")",
                        NamedTextColor.DARK_AQUA, TextDecoration.BOLD));

        if (all.isEmpty()) {
            inv.setItem(22, named(Material.BARRIER, lang.t(p, "shop.empty"), NamedTextColor.RED));
        }
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = page * PER_PAGE + i;
            if (idx >= all.size()) break;
            inv.setItem(i, shopItem(p, all.get(idx)));
        }

        if (page > 0) inv.setItem(PREV, named(Material.ARROW, "« Page précédente", NamedTextColor.GREEN));
        if (page < pages - 1) inv.setItem(NEXT, named(Material.ARROW, "Page suivante »", NamedTextColor.GREEN));
        inv.setItem(SORT, named(Material.HOPPER, lang.t(p, "shop.sort", sortLabel(p, sort)), NamedTextColor.YELLOW));
        inv.setItem(SEARCH, named(Material.COMPASS, lang.t(p, "shop.search"), NamedTextColor.AQUA));
        p.openInventory(inv);
    }

    private String sortLabel(Player p, Sort sort) {
        return switch (sort) {
            case PRICE_ASC -> lang.t(p, "shop.sort.price_asc");
            case PRICE_DESC -> lang.t(p, "shop.sort.price_desc");
            case SELLER -> lang.t(p, "shop.sort.seller");
        };
    }

    private ItemStack shopItem(Player p, ChestShopManager.Shop s) {
        ItemStack item = new ItemStack(s.material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(ChestShopManager.pretty(s.material), NamedTextColor.WHITE, TextDecoration.BOLD));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(lang.t(p, "shop.price", MoneyFormat.formatMoney(s.price)), NamedTextColor.GREEN));
        lore.add(Component.text(lang.t(p, "shop.stock", shops.stock(s)), NamedTextColor.GRAY));
        lore.add(Component.text(lang.t(p, "shop.seller", s.ownerName), NamedTextColor.GRAY));
        lore.add(Component.text(s.location.getWorld().getName() + " "
                + s.location.getBlockX() + " " + s.location.getBlockY() + " " + s.location.getBlockZ(), NamedTextColor.DARK_GRAY));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack named(Material material, String label, NamedTextColor color) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(label, color, TextDecoration.BOLD));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof SearchHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        int slot = e.getSlot();
        if (slot < PER_PAGE) {
            List<ChestShopManager.Shop> all = results(h.query, h.sort);
            int idx = h.page * PER_PAGE + slot;
            if (idx >= all.size()) return;
            Location loc = all.get(idx).location.clone().add(0.5, 1, 0.5);
            p.teleport(loc);
            p.sendMessage(lang.t(p, "shop.teleported"));
        } else if (slot == PREV) {
            open(p, h.query, h.sort, h.page - 1);
        } else if (slot == NEXT) {
            open(p, h.query, h.sort, h.page + 1);
        } else if (slot == SORT) {
            open(p, h.query, h.sort.next(), 0);
        } else if (slot == SEARCH) {
            awaitingSearch.put(p.getUniqueId(), true);
            p.closeInventory();
            p.sendMessage(lang.t(p, "shop.search.prompt"));
        }
    }

    @EventHandler
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (awaitingSearch.remove(p.getUniqueId()) == null) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (text.equalsIgnoreCase("annuler") || text.equalsIgnoreCase("cancel")
                    || text.equalsIgnoreCase("anuluj") || text.equalsIgnoreCase("abbrechen")) {
                p.sendMessage(lang.t(p, "shop.cancelled"));
                return;
            }
            open(p, translate(text), Sort.PRICE_ASC, 0);
        });
    }
}
