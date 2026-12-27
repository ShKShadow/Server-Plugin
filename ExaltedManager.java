package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Objets exaltés (zip 1) :
 * - Catalyseur d'enchantement : /catalyseur ouvre un menu avec les enchantements de l'objet tenu en main.
 *   Un clic monte l'enchantement d'un niveau (au-delà du maximum vanilla, +2 niveaux max, plafond 10).
 *   Coût : 1 catalyseur + (50 rubis x niveau visé).
 * - Caisse des Exaltés (grise) : clic droit avec la caisse en main, une clé exaltée dans l'inventaire.
 *   Donne un objet exalté au hasard.
 * - Pièces d'armure exaltées (netherite, Protection V, Solidité IV).
 */
public final class ExaltedManager implements CommandExecutor, Listener {

    public static final String CATALYST_ID = "catalyseur";
    public static final String CRATE_ID = "caisse_exaltee";
    public static final String KEY_ID = "cle_exaltee";
    public static final List<String> ARMOR_IDS = List.of("casque_exalte", "plastron_exalte",
            "jambieres_exaltees", "bottes_exaltees");

    /** Tous les ids que /givespecial peut donner via ce manager. */
    public static final List<String> ALL_IDS = List.of("outil_epee_exaltee", "outil_pioche_exaltee", "outil_hache_exaltee", "outil_pelle_exaltee", "outil_houe_exaltee", CATALYST_ID, CRATE_ID, KEY_ID,
            "casque_exalte", "plastron_exalte", "jambieres_exaltees", "bottes_exaltees");

    private static final int EXTRA_LEVELS = 2;
    private static final int HARD_CAP = 10;
    private static final long RUBIS_PER_LEVEL = 50;

    private static final class CatalystHolder implements InventoryHolder {
        final Map<Integer, Enchantment> slots = new LinkedHashMap<>();

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final JavaPlugin plugin;
    private final RubisManager rubis;
    private final NamespacedKey key;
    private ExtraItemsManager extra;
    private SpecialItemManager special;

    public ExaltedManager(JavaPlugin plugin, RubisManager rubis) {
        this.plugin = plugin;
        this.rubis = rubis;
        this.key = new NamespacedKey(plugin, "exalted_item");
    }

    public void setItems(ExtraItemsManager extra, SpecialItemManager special) {
        this.extra = extra;
        this.special = special;
    }

    // ---------- Création des objets ----------

    /** Enregistre la recette « livre enchanté + catalyseur » ; le résultat réel est calculé dans PrepareItemCraftEvent. */
    public void registerBookRecipe() {
        org.bukkit.inventory.ShapelessRecipe recipe = new org.bukkit.inventory.ShapelessRecipe(
                new NamespacedKey(plugin, "livre_ameliore"), new ItemStack(Material.ENCHANTED_BOOK));
        recipe.addIngredient(new org.bukkit.inventory.RecipeChoice.ExactChoice(create(CATALYST_ID)));
        recipe.addIngredient(Material.ENCHANTED_BOOK);
        org.bukkit.Bukkit.removeRecipe(new NamespacedKey(plugin, "livre_ameliore"));
        org.bukkit.Bukkit.addRecipe(recipe);
    }

    @EventHandler
    public void onPrepareBookUpgrade(org.bukkit.event.inventory.PrepareItemCraftEvent e) {
        ItemStack[] matrix = e.getInventory().getMatrix();
        ItemStack catalyst = null;
        ItemStack target = null;
        for (ItemStack it : matrix) {
            if (it == null || it.getType().isAir()) continue;
            if (is(it, CATALYST_ID)) { if (catalyst != null) return; catalyst = it; }
            else { if (target != null) return; target = it; }
        }
        if (catalyst == null || target == null) return;
        ItemStack upgraded = target.clone();
        if (target.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta sm) {
            if (sm.getStoredEnchants().isEmpty()) return;
            org.bukkit.inventory.meta.EnchantmentStorageMeta out = (org.bukkit.inventory.meta.EnchantmentStorageMeta) upgraded.getItemMeta();
            for (java.util.Map.Entry<Enchantment, Integer> en : sm.getStoredEnchants().entrySet()) {
                out.addStoredEnchant(en.getKey(), en.getValue() + 1, true);
            }
            upgraded.setItemMeta(out);
        } else {
            return;
        }
        e.getInventory().setResult(upgraded);
    }

    /** Recettes « outil + catalyseur » pour les outils et armures en netherite. */
    public void registerToolRecipes() {
        for (Material mat : List.of(Material.NETHERITE_PICKAXE, Material.NETHERITE_SWORD, Material.NETHERITE_AXE,
                Material.NETHERITE_SHOVEL, Material.NETHERITE_HOE, Material.NETHERITE_HELMET,
                Material.NETHERITE_CHESTPLATE, Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS)) {
            NamespacedKey k = new NamespacedKey(plugin, "ameliore_" + mat.name().toLowerCase(java.util.Locale.ROOT));
            org.bukkit.inventory.ShapelessRecipe recipe = new org.bukkit.inventory.ShapelessRecipe(k, new ItemStack(mat));
            recipe.addIngredient(new org.bukkit.inventory.RecipeChoice.ExactChoice(create(CATALYST_ID)));
            recipe.addIngredient(mat);
            org.bukkit.Bukkit.removeRecipe(k);
            org.bukkit.Bukkit.addRecipe(recipe);
        }
    }

    public ItemStack create(String id) {
        return switch (id) {
            case CATALYST_ID -> base(Material.AMETHYST_SHARD, id, "Catalyseur d'enchantement", NamedTextColor.LIGHT_PURPLE,
                    "Dans la table de craft : livre enchanté + catalyseur", "= le livre gagne un niveau");
            case CRATE_ID -> base(Material.GRAY_SHULKER_BOX, id, "Caisse des Exaltés", NamedTextColor.GRAY,
                    "Clic droit avec une clé exaltée", "dans ton inventaire pour l'ouvrir");
            case KEY_ID -> base(Material.TRIPWIRE_HOOK, id, "Clé des Exaltés", NamedTextColor.GOLD,
                    "Ouvre une caisse des Exaltés");
            case "outil_epee_exaltee", "outil_pioche_exaltee", "outil_hache_exaltee", "outil_pelle_exaltee", "outil_houe_exaltee" -> tool(id);
            default -> armor(id);
        };
    }

    private ItemStack base(Material material, String id, String name, NamedTextColor color, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color, TextDecoration.BOLD));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) lines.add(Component.text(l, NamedTextColor.GRAY));
        meta.lore(lines);
        meta.addEnchant(Enchantment.UNBREAKING, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack armor(String id) {
        Material mat;
        String label;
        switch (id) {
            case "plastron_exalte" -> { mat = Material.NETHERITE_CHESTPLATE; label = "Plastron exalté"; }
            case "jambieres_exaltees" -> { mat = Material.NETHERITE_LEGGINGS; label = "Jambières exaltées"; }
            case "bottes_exaltees" -> { mat = Material.NETHERITE_BOOTS; label = "Bottes exaltées"; }
            default -> { mat = Material.NETHERITE_HELMET; label = "Casque exalté"; id = "casque_exalte"; }
        }
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(label, NamedTextColor.DARK_AQUA, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("Pièce d'armure exaltée", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        item.addUnsafeEnchantment(Enchantment.PROTECTION, 5);
        item.addUnsafeEnchantment(Enchantment.UNBREAKING, 4);
        return SpecialLore.apply(item);
    }

    /** Outils exaltés en netherite (enchantements hors vanilla). */
    private ItemStack tool(String id) {
        Material mat;
        String label;
        switch (id) {
            case "outil_pioche_exaltee" -> { mat = Material.NETHERITE_PICKAXE; label = "Pioche exaltée"; }
            case "outil_hache_exaltee" -> { mat = Material.NETHERITE_AXE; label = "Hache exaltée"; }
            case "outil_pelle_exaltee" -> { mat = Material.NETHERITE_SHOVEL; label = "Pelle exaltée"; }
            case "outil_houe_exaltee" -> { mat = Material.NETHERITE_HOE; label = "Houe exaltée"; }
            default -> { mat = Material.NETHERITE_SWORD; label = "Épée exaltée"; }
        }
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(label, NamedTextColor.DARK_AQUA, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("Outil exalté", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        switch (id) {
            case "outil_pioche_exaltee" -> { item.addUnsafeEnchantment(Enchantment.EFFICIENCY, 6); item.addUnsafeEnchantment(Enchantment.FORTUNE, 3); }
            case "outil_hache_exaltee", "outil_pelle_exaltee" -> item.addUnsafeEnchantment(Enchantment.EFFICIENCY, 6);
            case "outil_epee_exaltee" -> item.addUnsafeEnchantment(Enchantment.SHARPNESS, 6);
            default -> { }
        }
        item.addUnsafeEnchantment(Enchantment.UNBREAKING, 4);
        return SpecialLore.apply(item);
    }

    public ItemStack randomArmorPiece() {
        return create(ARMOR_IDS.get(ThreadLocalRandom.current().nextInt(ARMOR_IDS.size())));
    }

    private String idOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    private boolean is(ItemStack item, String id) {
        return id.equals(idOf(item));
    }

    private boolean consumeOne(Player p, String id) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s != null && is(s, id)) {
                if (s.getAmount() <= 1) p.getInventory().setItem(i, null);
                else s.setAmount(s.getAmount() - 1);
                return true;
            }
        }
        return false;
    }

    private boolean has(Player p, String id) {
        for (ItemStack s : p.getInventory().getContents()) {
            if (s != null && is(s, id)) return true;
        }
        return false;
    }

    // ---------- /catalyseur ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        openCatalyst(p);
        return true;
    }

    private int capFor(Enchantment ench) {
        return Math.min(ench.getMaxLevel() + EXTRA_LEVELS, HARD_CAP);
    }

    private void openCatalyst(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir() || hand.getEnchantments().isEmpty()) {
            p.sendMessage("§cTiens en main un objet enchanté.");
            return;
        }
        if (!has(p, CATALYST_ID)) {
            p.sendMessage("§cIl te faut un catalyseur d'enchantement dans ton inventaire.");
            return;
        }
        CatalystHolder holder = new CatalystHolder();
        Inventory inv = Bukkit.createInventory(holder, 27,
                Component.text("Catalyseur d'enchantement", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
        int slot = 10;
        for (Map.Entry<Enchantment, Integer> en : hand.getEnchantments().entrySet()) {
            Enchantment ench = en.getKey();
            int level = en.getValue();
            if (ench.getMaxLevel() <= 1 || slot > 16) continue;
            ItemStack icon = new ItemStack(Material.ENCHANTED_BOOK);
            ItemMeta meta = icon.getItemMeta();
            String name = ench.getKey().getKey().replace('_', ' ');
            int cap = capFor(ench);
            List<Component> lore = new ArrayList<>();
            if (level >= cap) {
                meta.displayName(Component.text(name + " " + level + " (maximum)", NamedTextColor.GRAY));
            } else {
                meta.displayName(Component.text(name + " " + level + " → " + (level + 1), NamedTextColor.GREEN,
                        TextDecoration.BOLD));
                lore.add(Component.text("1 catalyseur + " + (RUBIS_PER_LEVEL * (level + 1)) + " rubis", NamedTextColor.RED));
            }
            meta.lore(lore);
            icon.setItemMeta(meta);
            inv.setItem(slot, icon);
            holder.slots.put(slot, ench);
            slot++;
        }
        if (holder.slots.isEmpty()) {
            p.sendMessage("§cAucun enchantement de cet objet ne peut être monté.");
            return;
        }
        p.openInventory(inv);
    }

    @EventHandler
    public void onCatalystClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof CatalystHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        Enchantment ench = holder.slots.get(e.getSlot());
        if (ench == null) return;

        ItemStack hand = p.getInventory().getItemInMainHand();
        int level = hand.getEnchantmentLevel(ench);
        if (level <= 0) {
            p.closeInventory();
            return;
        }
        if (level >= capFor(ench)) {
            p.sendMessage("§cCet enchantement est déjà au maximum.");
            return;
        }
        long price = RUBIS_PER_LEVEL * (level + 1);
        if (!has(p, CATALYST_ID)) {
            p.sendMessage("§cIl te faut un catalyseur d'enchantement.");
            return;
        }
        if (rubis.get(p.getUniqueId()) < price) {
            p.sendMessage("§cIl te faut " + price + " rubis.");
            return;
        }
        consumeOne(p, CATALYST_ID);
        rubis.set(p.getUniqueId(), rubis.get(p.getUniqueId()) - price);
        rubis.refresh(p);
        hand.addUnsafeEnchantment(ench, level + 1);
        p.sendMessage("§aEnchantement monté au niveau " + (level + 1) + ".");
        p.closeInventory();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (has(p, CATALYST_ID)) openCatalyst(p);
        });
    }

    // ---------- Caisse des Exaltés ----------

    @EventHandler
    public void onCratePlace(BlockPlaceEvent e) {
        String id = idOf(e.getItemInHand());
        // La caisse se pose : on ne bloque pas la pose (CaisseExaltee gère l'hologramme et l'ouverture)
    }

    @EventHandler
    public void onCrateUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR) return; // clic sur un bloc = pose de la caisse, pas d'ouverture
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!is(hand, CRATE_ID)) return;
        e.setCancelled(true);
        if (!has(p, KEY_ID)) {
            p.sendMessage("§cIl te faut une clé exaltée dans ton inventaire.");
            return;
        }
        consumeOne(p, KEY_ID);
        hand.setAmount(hand.getAmount() - 1);
        give(p, roll(p));
    }

    private void give(Player p, ItemStack reward) {
        Map<Integer, ItemStack> left = p.getInventory().addItem(reward);
        for (ItemStack rest : left.values()) p.getWorld().dropItemNaturally(p.getLocation(), rest);
        String name = reward.hasItemMeta() && reward.getItemMeta().hasDisplayName()
                ? net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                        .serialize(reward.getItemMeta().displayName())
                : reward.getType().name();
        p.sendMessage(Component.text("Caisse ouverte : " + name + " ×" + reward.getAmount(),
                NamedTextColor.GOLD, TextDecoration.BOLD));
    }

    private ItemStack roll(Player p) {
        int r = ThreadLocalRandom.current().nextInt(100);
        if (r < 35) {
            long gain = 10;
            rubis.set(p.getUniqueId(), rubis.get(p.getUniqueId()) + gain);
            rubis.refresh(p);
            ItemStack paper = new ItemStack(Material.EMERALD);
            ItemMeta meta = paper.getItemMeta();
            meta.displayName(Component.text("+" + gain + " rubis (crédités)", NamedTextColor.RED));
            paper.setItemMeta(meta);
            return paper;
        }
        if (r < 60) return create(CATALYST_ID);
        if (r < 75) return randomArmorPiece();
        if (extra == null || special == null) return create(CATALYST_ID);
        if (r < 85) return special.createPickaxe();
        if (r < 95) return extra.createAxe();
        return extra.createRing();
    }
}
