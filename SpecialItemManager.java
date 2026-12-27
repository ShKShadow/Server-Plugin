package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Items spéciaux.
 * /givespecial <item> [pseudo]  (ops) — items : pioche_exaltee
 *
 * Pioche exaltée : casse un carré 3x3 (dans le plan du bloc visé), en respectant les claims de ville.
 * Chaque bloc cassé en plus use la pioche d'un point de durabilité.
 */
public final class SpecialItemManager implements CommandExecutor, Listener {

    private static final String PICKAXE_ID = "pioche_exaltee";
    private static final String POTATO_ID = "patate_nucleaire";
    private static final String BOMB_ID = "bombe_nucleaire";

    private final JavaPlugin plugin;
    private final VilleManager villes;
    private final NukeManager nuke;
    private final ExtraItemsManager extra;
    private final NamespacedKey key;
    private ExaltedManager exalted;
    private DestructeurManager destructeur;
    private ContainerLogManager logs;
    public void setLogs(ContainerLogManager l) { this.logs = l; }
    private HeadManager heads;
    private SharinganManager sharingan;
    public void setHeads(HeadManager h) { this.heads = h; }
    public void setSharingan(SharinganManager s) { this.sharingan = s; }
    public void setDestructeur(DestructeurManager d) { this.destructeur = d; }

    public void setExalted(ExaltedManager exalted) {
        this.exalted = exalted;
    }

    public SpecialItemManager(JavaPlugin plugin, VilleManager villes, NukeManager nuke, ExtraItemsManager extra) {
        this.extra = extra;
        this.plugin = plugin;
        this.villes = villes;
        this.nuke = nuke;
        this.key = new NamespacedKey(plugin, "special_item");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("serverplugin.givespecial")) {
            sender.sendMessage("§cTu n'as pas la permission.");
            return true;
        }
        if (args.length < 2 || args.length > 3 || !(args[0].equalsIgnoreCase("ITEM") || args[0].equalsIgnoreCase("PACK"))) {
            sender.sendMessage("§cUsage : /givespecial <ITEM|PACK> <nom> [pseudo ou @a/@p/@r]");
            sender.sendMessage("§7Items : pioche_archange, patate_nucleaire, bombe_nucleaire, bague_invisibilite, hache_archange, poudre_os_infinie, catalyseur, caisse_exaltee, cle_exaltee, outil_epee_exaltee, outil_pioche_exaltee, outil_hache_exaltee, outil_pelle_exaltee, outil_houe_exaltee, casque_exalte, plastron_exalte, jambieres_exaltees, bottes_exaltees");
            sender.sendMessage("§7Packs : exaltesbox (caisse + clé), exalte (armure et outils exaltés)");
            return true;
        }
        boolean pack = args[0].equalsIgnoreCase("PACK");
        String name = args[1].toLowerCase(Locale.ROOT);

        List<ItemStack> items = new ArrayList<>();
        if (pack) {
            switch (name) {
                case "exaltesbox" -> {
                    items.add(exalted.create(ExaltedManager.CRATE_ID));
                    items.add(exalted.create(ExaltedManager.KEY_ID));
                }
                case "noel" -> items.addAll(NoelManager.armure());
                case "exalte" -> {
                    for (String id : ExaltedManager.ARMOR_IDS) items.add(exalted.create(id));
                    for (String id : List.of("outil_epee_exaltee", "outil_pioche_exaltee", "outil_hache_exaltee", "outil_pelle_exaltee", "outil_houe_exaltee")) {
                        items.add(exalted.create(id));
                    }
                }
                default -> {
                    sender.sendMessage("§cPack inconnu. Packs : exaltesbox, exalte, noel");
                    return true;
                }
            }
        } else {
            ItemStack one = itemFor(name);
            if (one == null) {
                sender.sendMessage("§cItem inconnu. Utilise /givespecial sans argument pour la liste.");
                return true;
            }
            items.add(one);
        }

        List<Player> targets = new ArrayList<>();
        if (args.length == 3) {
            for (org.bukkit.entity.Entity en : Bukkit.selectEntities(sender, args[2])) {
                if (en instanceof Player pl) targets.add(pl);
            }
            if (targets.isEmpty()) {
                sender.sendMessage("§cAucun joueur trouvé pour « " + args[2] + " ».");
                return true;
            }
        } else if (sender instanceof Player me) {
            targets.add(me);
        } else {
            sender.sendMessage("§cDepuis la console, indique un pseudo ou un sélecteur.");
            return true;
        }

        for (Player t : targets) {
            for (ItemStack it : items) t.getInventory().addItem(it.clone());
            t.sendMessage(Component.text("Tu as reçu " + (pack ? "le pack " : "l'objet ") + name + ".", NamedTextColor.LIGHT_PURPLE));
        }
        sender.sendMessage("§a" + (pack ? "Pack " : "Objet ") + name + " donné à " + targets.size() + " joueur(s).");
        return true;
    }

    /** Item spécial par identifiant, ou null si inconnu. */
    private ItemStack itemFor(String id) {
        if (ExaltedManager.ALL_IDS.contains(id)) return exalted == null ? null : exalted.create(id);
        return switch (id) {
            case "pioche_archange" -> createPickaxe();
            case "pioche_exaltee" -> createPickaxe();
            case "patate_nucleaire" -> createPotato();
            case "bombe_nucleaire" -> nuke.createWand();
            case "bague_invisibilite" -> extra.createRing();
            case "hache_archange" -> extra.createAxe();
            case "hache_exaltee" -> extra.createAxe();
            case "poudre_os_infinie" -> extra.createBoneMeal();
            case "baton_des_logs" -> logs == null ? null : logs.createBaton();
            case "sceptre_royal" -> null; // le sceptre ne se donne que via les têtes (1 par joueur)
            case "mangekyo_sharingan" -> sharingan == null ? null : sharingan.create();
            default -> null;
        };
    }

    public ItemStack createPickaxe() {
        ItemStack item = new ItemStack(Material.DIAMOND_PICKAXE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Pioche Archange", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
        meta.addEnchant(Enchantment.EFFICIENCY, 5, true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, PICKAXE_ID);
        item.setItemMeta(meta);
        return SpecialLore.apply(item);
    }

    private boolean isPickaxe(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return PICKAXE_ID.equals(item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (!isPickaxe(tool)) return;

        Block origin = e.getBlock();
        Vector dir = p.getEyeLocation().getDirection();
        int plane; // 0 = horizontal (XZ), 1 = mur orienté X (YZ), 2 = mur orienté Z (XY)
        if (Math.abs(dir.getY()) > 0.7) plane = 0;
        else if (Math.abs(dir.getX()) > Math.abs(dir.getZ())) plane = 1;
        else plane = 2;

        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0) continue;
                int dx, dy, dz;
                if (plane == 0) { dx = a; dy = 0; dz = b; }
                else if (plane == 1) { dx = 0; dy = a; dz = b; }
                else { dx = a; dy = b; dz = 0; }

                Block target = origin.getRelative(dx, dy, dz);
                if (target.getType().isAir()) continue;
                if (target.getType().getHardness() < 0) continue; // ex. bedrock
                if (!villes.canBreak(p, target)) continue;

                target.breakNaturally(tool);
                damage(p, tool);
            }
        }
    }

    private void damage(Player p, ItemStack tool) {
        if (!(tool.getItemMeta() instanceof Damageable d)) return;
        d.setDamage(d.getDamage() + 1);
        tool.setItemMeta((ItemMeta) d);
        if (d.getDamage() >= tool.getType().getMaxDurability()) {
            p.getInventory().setItemInMainHand(null);
            p.sendMessage(Component.text("Ta pioche exaltée est cassée.", NamedTextColor.RED));
        }
    }

    public ItemStack createPotato() {
        ItemStack item = new ItemStack(Material.POTATO);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Patate nucléaire", NamedTextColor.RED, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("Ingrédient de la bombe nucléaire", NamedTextColor.GRAY)));
        meta.addEnchant(Enchantment.UNBREAKING, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, POTATO_ID);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isPotato(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return POTATO_ID.equals(item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    /** Recette : TNT aux coins, patate nucléaire sur les côtés, bâton de feu au centre -> bombe nucléaire. */
    public void registerRecipes() {
        ShapedRecipe recipe = new ShapedRecipe(new NamespacedKey(plugin, "bombe_nucleaire_craft"), nuke.createWand());
        recipe.shape("TPT", "PBP", "TPT");
        recipe.setIngredient('T', Material.TNT);
        recipe.setIngredient('P', Material.POTATO);
        recipe.setIngredient('B', Material.BLAZE_ROD);
        Bukkit.removeRecipe(new NamespacedKey(plugin, "bombe_nucleaire_craft"));
        Bukkit.addRecipe(recipe);
    }

    private boolean isPatate(ItemStack it) {
        return it != null && it.hasItemMeta()
                && POTATO_ID.equals(it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    /** Vérifie la recette : la patate doit être une vraie patate nucléaire (pas une patate normale). */
    @EventHandler
    public void onNukeCraft(org.bukkit.event.inventory.PrepareItemCraftEvent e) {
        if (e.getRecipe() == null || e.getRecipe().getResult().getType() != Material.STONE_BUTTON) return;
        ItemStack[] m = e.getInventory().getMatrix();
        if (m.length < 9) return;
        boolean ok = true;
        for (int i = 0; i < 9 && ok; i++) {
            ItemStack it = m[i];
            boolean corner = i == 0 || i == 2 || i == 6 || i == 8;
            boolean center = i == 4;
            if (corner) ok = it != null && it.getType() == Material.TNT;
            else if (center) ok = it != null && it.getType() == Material.BLAZE_ROD;
            else ok = isPatate(it);
        }
        e.getInventory().setResult(ok ? nuke.createWand() : null);
    }

    @EventHandler
    public void onEventRegistration(org.bukkit.event.player.PlayerJoinEvent e) {
        // inutile : garde l'événement pour éviter un warning d'import
    }
}
