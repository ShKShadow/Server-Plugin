package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Têtes des joueurs principaux : chaque joueur de la liste laisse sa tête à sa mort (donnée au tueur).
 * Qui a les 10 têtes reçoit le Sceptre royal : 1er clic droit dans l'air = boutique gratuite 10 minutes.
 * Ensuite, clic droit sur un bloc = feux d'artifice et chunk détruit (comme le destructeur).
 */
public final class HeadManager implements Listener {

    public static final List<String> ROYAL = List.of("Frauptis", "ShK_Shadow", "darknono72100", "Grogouille54",
            "suffy87", "Daniello357", "GAB74930", "Darkrai1725", "LeeLou50", "Thelightning223");
    private static final long ROYAL_MS = 10L * 60L * 1000L;
    private static final Map<UUID, Long> royalUntil = new HashMap<>();

    private final JavaPlugin plugin;
    private final DestructeurManager destructeur;
    private final NamespacedKey sceptreKey;
    private final NamespacedKey fragmentKey;
    private final File file;
    private final YamlConfiguration data;

    public HeadManager(JavaPlugin plugin, DestructeurManager destructeur) {
        this.plugin = plugin;
        this.destructeur = destructeur;
        this.sceptreKey = new NamespacedKey(plugin, "sceptre_royal");
        this.fragmentKey = new NamespacedKey(plugin, "fragment_royal");
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "tetes.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    /** /tetes <joueur|@a|@p|@r> : donne les 10 têtes royales (command block compatible). */
    public org.bukkit.command.CommandExecutor tetesExecutor() {
        return (sender, cmd, label, args) -> {
            if (!sender.hasPermission("serverplugin.tetes")) { sender.sendMessage("Tu n'as pas la permission."); return true; }
            String sel = args.length == 1 ? args[0] : (sender instanceof Player sp ? sp.getName() : null);
            if (sel == null) { sender.sendMessage("Usage : /tetes <joueur|@a|@p|@r>"); return true; }
            var targets = Bukkit.selectEntities(sender, sel).stream().filter(en -> en instanceof Player).map(en -> (Player) en).toList();
            if (targets.isEmpty()) { sender.sendMessage("Aucun joueur trouvé."); return true; }
            for (Player t : targets) {
                for (String n : ROYAL) t.getInventory().addItem(headOf(n));
                t.sendMessage(Component.text("Tu as reçu les 10 têtes royales.", NamedTextColor.GOLD));
            }
            sender.sendMessage("10 têtes données à " + targets.size() + " joueur(s).");
            return true;
        };
    }

    /** Recette du sceptre : 2 blocs de netherite, 1 étoile du Nether, 1 totem (table d'artisanat). */
    public void registerSceptreRecipe() {
        org.bukkit.inventory.ShapedRecipe r = new org.bukkit.inventory.ShapedRecipe(
                new NamespacedKey(plugin, "sceptre_royal_craft"), createSceptre());
        r.shape("NFN", " T ", " N ");
        r.setIngredient('N', Material.NETHERITE_BLOCK);
        r.setIngredient('F', new org.bukkit.inventory.RecipeChoice.ExactChoice(createFragment()));
        r.setIngredient('T', Material.TOTEM_OF_UNDYING);
        org.bukkit.Bukkit.removeRecipe(new NamespacedKey(plugin, "sceptre_royal_craft"));
        org.bukkit.Bukkit.addRecipe(r);
    }

    /** Recette révélée par un op (jour 50). Une fois révélée, elle reste active. */
    public boolean isRecetteRevelee() {
        return data.getBoolean("recette-revelee", false);
    }

    public void revelerRecette() {
        data.set("recette-revelee", true);
        save();
        registerSceptreRecipe();
    }

    /** Empêche de fabriquer un 2e sceptre : une fois créé une fois, personne ne peut le recréer. */
    @EventHandler
    public void onSceptreCraftBlock(org.bukkit.event.inventory.PrepareItemCraftEvent e) {
        if (e.getRecipe() == null || !isSceptre(e.getRecipe().getResult())) return;
        if (data.getBoolean("sceptre-cree", false)) e.getInventory().setResult(null);
    }

    /** Annonce quand quelqu'un fabrique le sceptre. */
    @EventHandler
    public void onSceptreCraft(org.bukkit.event.inventory.CraftItemEvent e) {
        if (!isSceptre(e.getCurrentItem())) return;
        data.set("sceptre-cree", true);
        save();
        Bukkit.broadcast(Component.text(e.getWhoClicked().getName() + " a fabriqué le SCEPTRE ROYAL ! Il ne peut plus être recréé.", NamedTextColor.GOLD, TextDecoration.BOLD));
    }

    public static boolean isRoyal(UUID id) {
        Long until = royalUntil.get(id);
        return until != null && until > System.currentTimeMillis();
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder tetes.yml : " + e.getMessage());
        }
    }

    public ItemStack createSceptre() {
        ItemStack item = new ItemStack(Material.GOLDEN_SHOVEL);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Sceptre royal", NamedTextColor.GOLD, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("1er usage : boutique gratuite 10 min", NamedTextColor.GRAY),
                Component.text("Clic droit sur un bloc : détruit le chunk", NamedTextColor.DARK_RED)));
        meta.getPersistentDataContainer().set(sceptreKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isSceptre(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(sceptreKey, PersistentDataType.BYTE);
    }

    private static ItemStack headOf(String name) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(Bukkit.getOfflinePlayer(name));
        meta.displayName(Component.text("Tête de " + name, NamedTextColor.YELLOW));
        head.setItemMeta(meta);
        return head;
    }

    public ItemStack createFragment() {
        ItemStack item = new ItemStack(Material.ECHO_SHARD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Fragment royal", NamedTextColor.GOLD, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("Ingrédient du sceptre royal", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(fragmentKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isFragment(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(fragmentKey, PersistentDataType.BYTE);
    }

    /** Joueur avec les 10 têtes : ses têtes sont remplacées par un Fragment royal (hors évènement). */
    private void convertHeads(Player p) {
        int removed = 0;
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType() != Material.PLAYER_HEAD || !it.hasItemMeta()) continue;
            String name = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(it.getItemMeta().displayName() == null ? Component.empty() : it.getItemMeta().displayName());
            if (name.startsWith("Tête de ")) {
                p.getInventory().setItem(i, null);
                removed++;
            }
        }
        p.getInventory().addItem(createFragment());
        p.sendMessage(Component.text("Tes " + removed + " têtes ont été remplacées par un Fragment royal.", NamedTextColor.GOLD));
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        String victim = e.getPlayer().getName();
        if (!ROYAL.contains(victim)) return;
        Player killer = e.getPlayer().getKiller();
        if (killer == null) return;
        ItemStack head = headOf(victim);
        killer.getInventory().addItem(head);
        List<String> got = new ArrayList<>(data.getStringList("collected." + killer.getUniqueId()));
        if (!got.contains(victim)) got.add(victim);
        data.set("collected." + killer.getUniqueId(), got);
        save();
        killer.sendMessage(Component.text("Tu as la tête de " + victim + " (" + got.size() + "/" + ROYAL.size() + ").", NamedTextColor.YELLOW));
        if (got.containsAll(ROYAL)) {
            convertHeads(killer);
            Bukkit.broadcast(Component.text(killer.getName() + " possède les 10 têtes et reçoit un Fragment royal !", NamedTextColor.GOLD, TextDecoration.BOLD));
        }
    }

    @EventHandler
    public void onSceptreUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (!isSceptre(p.getInventory().getItemInMainHand())) return;
        e.setCancelled(true);
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            String today = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Paris")).toString();
            if (today.equals(data.getString("sceptre-jour." + p.getUniqueId()))) {
                p.sendMessage(Component.text("Le sceptre ne détruit qu'un chunk par jour. Reviens demain.", NamedTextColor.RED));
                return;
            }
            data.set("sceptre-jour." + p.getUniqueId(), today);
            save();
            Block b = e.getClickedBlock();
            destructeur.start(p, b.getChunk());
            return;
        }
        if (e.getAction() == Action.RIGHT_CLICK_AIR && !royalUntil.containsKey(p.getUniqueId())) {
            royalUntil.put(p.getUniqueId(), System.currentTimeMillis() + ROYAL_MS);
            p.sendMessage(Component.text("Boutique gratuite pendant 10 minutes !", NamedTextColor.GOLD, TextDecoration.BOLD));
        }
    }
}
